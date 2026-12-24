package com.superflix.app.engine

import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.superflix.app.App
import com.superflix.app.data.Fmt
import com.superflix.app.data.PState
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread
import kotlinx.coroutines.launch

/**
 * "Añadir desde el móvil": una pequeña página web, solo dentro de tu wifi y protegida con un código,
 * para pegar enlaces magnet o subir .torrent sin usar el mando. La tele muestra un QR que la abre.
 * Está encendida mientras superFLIX está abierta, y se apaga a los 15 minutos de salir si no se usa.
 */
object PhoneServer {
    const val PORT = 8687
    var running by mutableStateOf(false); private set
    var address by mutableStateOf(""); private set
    var code by mutableStateOf(""); private set
    /** Mostrar la ventana "Manual" (dirección y código) en la tele. */
    var showManual by mutableStateOf(false)
    /** Dirección que lleva el QR: corta (menos cuadritos, se lee mejor de lejos) y ya desbloqueada. */
    val link: String get() = "$address/$code"
    private var server: ServerSocket? = null
    @Volatile private var stopAt = 0L

    private fun bump() { stopAt = System.currentTimeMillis() + 15 * 60_000L }

    private var watching = false

    /**
     * Vigila la red mientras superFLIX está abierta: si la wifi tarda en conectar al encender, o la TV Box
     * cambia de dirección, la página y el QR se ponen al día solos.
     */
    private fun watch() {
        if (watching) return
        watching = true
        thread(name = "superflix-web-red", isDaemon = true) {
            while (true) {
                Thread.sleep(5_000)
                try {
                    if (App.visible) start() else if (running && System.currentTimeMillis() > stopAt) stop()
                } catch (_: Throwable) { }
            }
        }
    }

    @Synchronized
    fun start() {
        watch()
        if (running) {
            bump()
            localIp()?.let { val a = "http://$it:$PORT"; if (a != address) address = a }
            return
        }
        val ip = localIp() ?: run { address = ""; return }
        if (code.isEmpty()) newCode()
        address = "http://$ip:$PORT"
        bump()
        try {
            val s = ServerSocket(PORT)
            server = s
            running = true
            thread(name = "superflix-web", isDaemon = true) {
                while (running && !s.isClosed) {
                    try {
                        val c = s.accept()
                        thread(isDaemon = true) { try { handle(c) } catch (_: Throwable) { } }
                    } catch (_: Exception) { }
                }
            }
        } catch (e: Exception) { running = false; address = "" }
    }

    /**
     * Código nuevo (y QR nuevo) cada vez que se abre superFLIX: los móviles que ya estaban
     * conectados dejan de tener acceso y hay que volver a escanear.
     */
    fun newCode() {
        var c: String
        do { c = (100000..999999).random().toString() } while (c == code)
        code = c
        showManual = false
    }

    @Synchronized
    fun stop() {
        running = false
        showManual = false
        try { server?.close() } catch (_: Exception) { }
        server = null
    }

    private fun localIp(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.name.startsWith("tun") && !it.name.startsWith("wg") }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    } catch (e: Exception) { null }

    private class Req(val method: String, val path: String, val query: List<Pair<String, String>>, val form: List<Pair<String, String>>) {
        fun q(k: String) = form.firstOrNull { it.first == k }?.second ?: query.firstOrNull { it.first == k }?.second
        fun all(k: String) = form.filter { it.first == k }.map { it.second }
    }

    private fun handle(sock: Socket) {
        sock.use { s ->
            s.soTimeout = 20_000
            val input = BufferedInputStream(s.getInputStream())
            val head = ByteArrayOutputStream()
            var last4 = 0
            while (true) {
                val b = input.read()
                if (b < 0) break
                head.write(b)
                last4 = (last4 shl 8) or b
                if (last4 == 0x0D0A0D0A || head.size() > 16_384) break
            }
            val h = head.toString("UTF-8")
            val parts = (h.lineSequence().firstOrNull() ?: return).split(' ')
            val method = parts.getOrNull(0) ?: "GET"
            val full = parts.getOrNull(1) ?: "/"
            val len = Regex("(?i)content-length:\\s*(\\d+)").find(h)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val body = if (len > 0) {
                val buf = ByteArray(minOf(len, 30_000_000)); var read = 0
                while (read < buf.size) { val n = input.read(buf, read, buf.size - read); if (n < 0) break; read += n }
                String(buf, 0, read, Charsets.UTF_8)
            } else ""
            val req = Req(method, full.substringBefore('?'), parse(full.substringAfter('?', "")), parse(body))
            val (status, type, out) = route(req)
            val bytes = out.toByteArray(Charsets.UTF_8)
            val o = s.getOutputStream()
            o.write("HTTP/1.1 $status\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n".toByteArray())
            o.write(bytes); o.flush()
        }
    }

    private fun route(r: Req): Triple<String, String, String> {
        val ok = "200 OK"
        // El QR abre http://IP:PUERTO/CÓDIGO: entra directamente
        if (r.path == "/$code") return Triple("200 OK", "text/html", redirect("/?k=$code"))
        if (r.q("k") != code) {
            if (r.path == "/s") return Triple(ok, "text/html", "<div class=c><b>⚠ El código de la tele ha cambiado</b><p class=s>Vuelve a escanear el QR para seguir.</p></div>")
            com.superflix.app.data.Diag.step("Móvil: código caducado o incorrecto en ${r.path}")
            // Si venía con un magnet o un .torrent, no se pierde: se añade al escribir el código nuevo
            val keep = if (r.path != "/add") "" else listOf("magnet", "t", "tn").joinToString("") { n ->
                r.q(n)?.takeIf { it.isNotBlank() }?.let { "<input type=\"hidden\" name=\"$n\" value=\"${esc(it)}\">" } ?: ""
            }
            return Triple(ok, "text/html", page("El código ha cambiado", """
            <p>${if (keep.isEmpty()) "Vuelve a escanear el QR de la tele o escribe el código." else "<b>Aún no se ha añadido.</b> Escribe el código que sale en la tele (Torrents → Manual) y se añadirá sin tener que pegarlo otra vez."}</p>
            <form method="${if (keep.isEmpty()) "get" else "post"}" action="${if (keep.isEmpty()) "/" else "/add"}">$keep<input name="k" inputmode="numeric" placeholder="Código de 6 cifras" autofocus>
            <button>${if (keep.isEmpty()) "Entrar" else "Añadir"}</button></form>"""))
        }
        bump()
        val k = code
        val e = App.engine
        return when (r.path) {
            "/s" -> Triple(ok, "text/html", status(k))
            "/add" -> {
                val magnet = r.q("magnet").orEmpty().trim()
                val b64 = r.q("t").orEmpty()
                val id = when {
                    b64.isNotEmpty() -> try {
                        e.addTorrentBytes(Base64.decode(b64.substringAfter("base64,"), Base64.DEFAULT), r.q("tn") ?: "Archivo .torrent")
                    } catch (_: Exception) { null }
                    magnet.isNotEmpty() -> e.addMagnet(magnet)
                    else -> null
                }
                if (id == null) Triple(ok, "text/html", page("Algo no ha ido bien", "<p>No es un enlace magnet ni un .torrent válido. El enlace tiene que empezar por «magnet:?».</p><p><a href=\"/?k=$k\">Volver</a></p>"))
                else Triple(ok, "text/html", redirect("/p?id=$id&k=$k"))
            }
            "/p" -> Triple(ok, "text/html", pendingPage(r.q("id")?.toIntOrNull() ?: -1, k))
            "/ok" -> {
                val id = r.q("id")?.toIntOrNull() ?: -1
                val sel = r.all("f").mapNotNull { it.toIntOrNull() }.toSet()
                val err = runOnMain { e.confirm(id, sel, r.q("auto") == "1", r.q("dest") == "direct") }
                if (err != null) Triple(ok, "text/html", page("No se pudo empezar", "<p>${esc(err)}</p><p><a href=\"/p?id=$id&k=$k\">Volver</a></p>"))
                else Triple(ok, "text/html", redirect("/?k=$k"))
            }
            "/tmdb" -> {
                val key = r.q("key").orEmpty().trim()
                val err = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { com.superflix.app.data.Tmdb.check(key) }
                if (err != null) Triple(ok, "text/html", page("Clave de TMDB", "<p>⚠ ${esc(err)}</p><p><a href=\"/?k=$k\">Volver</a></p>"))
                else {
                    runOnMain { App.prefs.changeTmdbKey(key); com.superflix.app.data.Tmdb.refreshAll() }
                    Triple(ok, "text/html", page("Clave guardada ✓", "<p>La tele ya está buscando las carátulas.</p><p><a href=\"/?k=$k\">Volver</a></p>"))
                }
            }
            "/informe" -> {
                val rep = com.superflix.app.data.Diag.report()
                Triple(ok, "text/html", page("Informe del último cierre", if (rep.isEmpty()) "<p>No hay ningún informe: la app no se ha cerrado de golpe.</p><p><a href=\"/?k=$k\">Volver</a></p>" else """
                    <p class=s>Pulsa «Copiar» y pégalo en el chat con Claude.</p>
                    <button onclick="var t=document.getElementById('r');t.select();t.setSelectionRange(0,t.value.length);var ok=false;try{ok=document.execCommand('copy')}catch(e){};this.textContent=ok?'Copiado ✓':'Mantén pulsado el texto y elige Copiar'">Copiar</button>
                    <textarea id="r" readonly rows="22" style="width:100%;box-sizing:border-box;margin-top:12px;background:#121826;color:#F2F6FC;border:1px solid #2A3447;border-radius:12px;padding:10px;font:12px monospace">${esc(rep)}</textarea>
                    <p><a href="/?k=$k">Volver</a></p>"""))
            }
            "/diag" -> {
                val rep = runOnMain { com.superflix.app.data.Diag.now() }
                Triple(ok, "text/html", page("Diagnóstico", """
                    <p class=s>Copia este texto y pégalo en el chat con Claude.</p>
                    <button onclick="var t=document.getElementById('r');t.select();t.setSelectionRange(0,t.value.length);var ok=false;try{ok=document.execCommand('copy')}catch(e){};this.textContent=ok?'Copiado ✓':'Mantén pulsado el texto y elige Copiar'">Copiar</button>
                    <textarea id="r" readonly rows="22" style="width:100%;box-sizing:border-box;margin-top:12px;background:#121826;color:#F2F6FC;border:1px solid #2A3447;border-radius:12px;padding:10px;font:12px monospace">${esc(rep)}</textarea>
                    <p><a href="/?k=$k">Volver</a></p>"""))
            }
            "/canales" -> Triple(ok, "text/html", channelsPage(k, null))
            "/clista" -> {
                val url = r.q("url").orEmpty().trim()
                val name = r.q("name").orEmpty().trim()
                val msg = runOnMain {
                    when {
                        url.contains("#EXTINF") -> {
                            val n = com.superflix.app.tv.data.ListsIO.importText(App.inst, url); "$n lista(s) importada(s)"
                        }
                        url.startsWith("http", true) -> { com.superflix.app.tv.App.prefs.addCustomList(url); "Lista «${name.ifBlank { url.take(40) }}» guardada" }
                        else -> "Pega una dirección que empiece por http, o el contenido de un archivo M3U"
                    }
                }
                com.superflix.app.tv.App.scope.launch { com.superflix.app.tv.App.channels.load(true) }
                Triple(ok, "text/html", channelsPage(k, msg))
            }
            "/ccanal" -> {
                val name = r.q("name").orEmpty().trim(); val url = r.q("url").orEmpty().trim(); val cat = r.q("cat").orEmpty().ifBlank { "General" }
                val msg = if (name.isBlank() || !url.startsWith("http", true)) "Falta el nombre o la dirección (http…)" else runOnMain {
                    val m3u = "#EXTM3U\n#EXTINF:-1 group-title=\"$cat\",$name\n$url\n"
                    com.superflix.app.tv.data.ListsIO.importText(App.inst, m3u); "Canal «$name» añadido"
                }
                com.superflix.app.tv.App.scope.launch { com.superflix.app.tv.App.channels.load(true) }
                Triple(ok, "text/html", channelsPage(k, msg))
            }
            "/cquitar" -> {
                val i = r.q("i")?.toIntOrNull() ?: -1
                runOnMain { com.superflix.app.tv.App.prefs.customLists.getOrNull(i)?.let { com.superflix.app.tv.App.prefs.removeCustomList(it) } }
                com.superflix.app.tv.App.scope.launch { com.superflix.app.tv.App.channels.load(true) }
                Triple(ok, "text/html", channelsPage(k, "Lista quitada"))
            }
            "/x" -> { e.cancelPending(r.q("id")?.toIntOrNull() ?: -1); Triple(ok, "text/html", redirect("/?k=$k")) }
            "/act" -> {
                val hash = r.q("h").orEmpty()
                runOnMain {
                    when (r.q("a")) {
                        "pause" -> e.pause(hash)
                        "resume" -> e.resume(hash)
                        "auto1" -> e.setAutoPlay(hash, true)
                        "auto0" -> e.setAutoPlay(hash, false)
                    }
                }
                Triple(ok, "text/html", redirect("/?k=$k"))
            }
            else -> Triple(ok, "text/html", home(k))
        }
    }

    private fun <T> runOnMain(f: () -> T): T = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Main) { f() }

    private fun tabs(k: String, active: String) = """<nav style="display:flex;gap:8px;margin:4px 0 10px">""" +
        listOf("Descargas" to "/?k=$k", "Canales" to "/canales?k=$k").joinToString("") { (n, h) ->
            val on = n == active
            "<a href=\"$h\" style=\"flex:1;text-align:center;padding:9px 0;border-radius:10px;font-weight:700;text-decoration:none;${if (on) "background:#FF4D6A;color:#07090F" else "background:#121826;color:#F2F6FC"}\">$n</a>"
        } + "</nav>"

    private fun home(k: String) = page("Añadir descarga", tabs(k, "Descargas") + """
        <form method="post" action="/add"><input type="hidden" name="k" value="$k">
        <label>Pega el enlace magnet</label>
        <textarea name="magnet" rows="4" placeholder="magnet:?xt=urn:btih:..."></textarea>
        <button>Añadir</button></form>
        <form method="post" action="/add" id="tf"><input type="hidden" name="k" value="$k">
        <input type="hidden" name="t" id="t"><input type="hidden" name="tn" id="tn">
        <label>…o sube un archivo .torrent</label>
        <input type="file" accept=".torrent,application/x-bittorrent" id="file">
        </form>
        ${if (com.superflix.app.data.Diag.reportFile.exists()) "<div class=c><b>⚠ superFLIX se cerró de golpe</b><p class=s><a href=\"/informe?k=$k\">Informe del último cierre →</a></p></div>" else ""}
        <h2>Descargas</h2><div id="st">${status(k)}</div>
        <h2>Carátulas (TMDB)</h2>
        <p class=s>${if (App.prefs.tmdbKey.isBlank()) "Sin clave todavía." else "✓ Clave guardada (…${App.prefs.tmdbKey.takeLast(4)}). Puedes cambiarla."}</p>
        <form method="post" action="/tmdb"><input type="hidden" name="k" value="$k">
        <label>Pega tu «API Key» de TMDB (32 caracteres)</label>
        <input name="key" autocomplete="off" autocapitalize="off" spellcheck="false" style="width:100%;box-sizing:border-box;background:#121826;color:#F2F6FC;border:1px solid #2A3447;border-radius:12px;padding:12px;font-size:15px">
        <button>Guardar clave</button></form>
        <p class=s><a href="/diag?k=$k">Diagnóstico →</a> (si algo no funciona)</p>
        <p class=s>Esta página solo funciona dentro de tu wifi y se apaga sola a los 15 minutos sin uso.</p>
        <script>
        document.getElementById('file').onchange=function(ev){var f=ev.target.files[0];if(!f)return;
          var r=new FileReader();r.onload=function(){document.getElementById('t').value=r.result;
          document.getElementById('tn').value=f.name.replace(/\.torrent${'$'}/i,'');document.getElementById('tf').submit();};r.readAsDataURL(f);};
        setInterval(function(){fetch('/s?k=$k').then(function(x){return x.text()}).then(function(h){document.getElementById('st').innerHTML=h})},3000);
        </script>""")

    private fun status(k: String): String {
        val e = App.engine
        val sb = StringBuilder()
        e.pending.toList().forEach { p ->
            val what = when (p.state) {
                PState.RESOLVING -> "Obteniendo la lista de archivos…"
                PState.READY -> "<a href=\"/p?id=${p.id}&k=$k\"><b>Elegir archivos →</b></a>"
                PState.ERROR -> "⚠ ${esc(p.error ?: "")} · <a href=\"/p?id=${p.id}&k=$k\">ver</a>"
            }
            sb.append("<div class=c><b>${esc(p.name.ifBlank { p.label })}</b><p class=s>$what</p></div>")
        }
        if (e.items.isEmpty() && e.pending.isEmpty()) sb.append("<p class=s>Aún no hay descargas.</p>")
        e.items.toList().forEach { d ->
            val l = e.live[d.hash]
            val prog = if (d.done) 1f else l?.progress ?: 0f
            val line = when {
                d.done -> "✓ Terminada · ${Fmt.size(d.wanted)}"
                l?.error != null -> "⚠ ${esc(l.error)}"
                else -> "${l?.state ?: "En cola"} · ${Fmt.pct(prog)} de ${Fmt.size(d.wanted)} · ↓ ${Fmt.speed(l?.down ?: 0)} · queda ${Fmt.eta(l?.etaSec ?: -1)}"
            }
            val acts = if (d.done) "" else {
                val pr = if (d.paused) "<a href=\"/act?a=resume&h=${d.hash}&k=$k\">Reanudar</a>" else "<a href=\"/act?a=pause&h=${d.hash}&k=$k\">Pausar</a>"
                val au = if (d.autoPlay) "<a href=\"/act?a=auto0&h=${d.hash}&k=$k\">☑ Reproducir al terminar</a>" else "<a href=\"/act?a=auto1&h=${d.hash}&k=$k\">☐ Reproducir al terminar</a>"
                "<p class=s>$pr · $au</p>"
            }
            sb.append("<div class=c><b>${esc(d.name)}</b><div class=bar><i style=\"width:${(prog * 100).toInt()}%\"></i></div><p class=s>$line</p>$acts</div>")
        }
        return sb.toString()
    }

    private fun pendingPage(id: Int, k: String): String {
        val p = App.engine.pending.firstOrNull { it.id == id } ?: return redirect("/?k=$k")
        return when (p.state) {
            PState.RESOLVING -> page("Un momento…", """<meta http-equiv="refresh" content="3">
                <p><b>${esc(p.label)}</b></p><p>Obteniendo la lista de archivos. Puede tardar hasta 3 minutos si hay pocas fuentes.</p>
                <p><a href="/x?id=$id&k=$k">Cancelar</a></p>""")
            PState.ERROR -> page("No se pudo leer", "<p>${esc(p.error ?: "")}</p><p><a href=\"/x?id=$id&k=$k\">Quitar</a> · <a href=\"/?k=$k\">Volver</a></p>")
            PState.READY -> {
                val rows = p.files.joinToString("") { f ->
                    "<label class=f><input type=checkbox name=f value=${f.index}${if (f.selected) " checked" else ""}> ${esc(f.path)} <span class=s>${Fmt.size(f.size)}</span></label>"
                }
                page("Elige qué descargar", """
                    <p><b>${esc(p.name)}</b></p>
                    <form method="post" action="/ok"><input type="hidden" name="k" value="$k"><input type="hidden" name="id" value="$id">
                    <p class=s><a href="#" onclick="t(true);return false">Todos</a> · <a href="#" onclick="t(false);return false">Ninguno</a></p>
                    $rows
                    <h3 style="font-size:15px;margin:16px 0 6px">¿Dónde se descarga?</h3>
                    <label class=f><input type=radio name=dest value=staged${if (App.prefs.stagedDefault) " checked" else ""}> Memoria interna y luego al disco <span class=s>(recomendado)</span></label>
                    <label class=f><input type=radio name=dest value=direct${if (!App.prefs.stagedDefault) " checked" else ""}> Directo al disco duro <span class=s>(descargas muy grandes)</span></label>
                    <label class=f><input type=checkbox name=auto value=1> <b>Reproducir automáticamente al terminar</b></label>
                    <p class=s>Destino final: ${esc(com.superflix.app.data.Storage.libraryDir(App.inst).path)}</p>
                    <button>Descargar</button></form>
                    <p><a href="/x?id=$id&k=$k">Cancelar</a></p>
                    <script>function t(v){document.querySelectorAll('input[name=f]').forEach(function(c){c.checked=v})}</script>""")
            }
        }
    }

    private fun channelsPage(k: String, msg: String?): String {
        val lists = com.superflix.app.tv.App.prefs.customLists
        val rows = lists.mapIndexed { i, u ->
            val label = if (u.startsWith("file:")) "Lista importada (${u.substringAfterLast('/')})" else u
            "<div class=c><b style=\"word-break:break-all\">${esc(label)}</b><p class=s><a href=\"/cquitar?i=$i&k=$k\">Quitar</a></p></div>"
        }.joinToString("")
        val cats = listOf("General", "Noticias", "Deportes", "Cine", "Series", "Infantil", "Documentales", "Música")
        return page("Mis canales", tabs(k, "Canales") + (if (msg != null) "<div class=c><b>${esc(msg)}</b></div>" else "") + """
            <h2>Añadir una lista</h2>
            <form method="post" action="/clista"><input type="hidden" name="k" value="$k">
            <label>Nombre (opcional)</label><input name="name" style="width:100%;box-sizing:border-box;background:#121826;color:#F2F6FC;border:1px solid #2A3447;border-radius:12px;padding:12px;font-size:15px">
            <label>Dirección de la lista (M3U) o pega su contenido</label>
            <textarea name="url" rows="4" placeholder="https://… .m3u   o   #EXTM3U…"></textarea>
            <button>Guardar en la tele</button></form>
            <h2>Añadir un canal suelto</h2>
            <form method="post" action="/ccanal"><input type="hidden" name="k" value="$k">
            <label>Nombre del canal</label><input name="name" style="width:100%;box-sizing:border-box;background:#121826;color:#F2F6FC;border:1px solid #2A3447;border-radius:12px;padding:12px;font-size:15px">
            <label>Dirección del vídeo (m3u8)</label><input name="url" style="width:100%;box-sizing:border-box;background:#121826;color:#F2F6FC;border:1px solid #2A3447;border-radius:12px;padding:12px;font-size:15px">
            <label>Categoría</label><select name="cat" style="width:100%;background:#121826;color:#F2F6FC;border:1px solid #2A3447;border-radius:12px;padding:12px;font-size:15px">${cats.joinToString("") { "<option>$it</option>" }}</select>
            <button>Añadir canal</button></form>
            <h2>Mis listas</h2>${rows.ifEmpty { "<p class=s>Aún no has añadido ninguna.</p>" }}""")
    }

    private fun redirect(to: String) = "<!doctype html><meta http-equiv=\"refresh\" content=\"0;url=$to\"><a href=\"$to\">Continuar</a>"

    private fun dec(s: String): String = try { URLDecoder.decode(s, "UTF-8") } catch (e: Exception) { s }

    private fun parse(q: String): List<Pair<String, String>> = q.split('&').filter { it.contains('=') }
        .map { dec(it.substringBefore('=')) to dec(it.substringAfter('=')) }
        .filter { it.first.isNotEmpty() }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun page(title: String, content: String) = """<!doctype html><html lang="es"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>superFLIX</title>
<style>body{margin:0;font-family:system-ui,sans-serif;background:#07090F;color:#F2F6FC;padding:20px;max-width:720px}
h1{font-size:22px}h1 b{color:#FF4D6A}h2{font-size:17px;margin-top:28px}label{display:block;margin:16px 0 6px;color:#A9B3C4;font-size:14px}
textarea,input[type=text],input[name=k]{width:100%;box-sizing:border-box;background:#121826;color:#F2F6FC;border:1px solid #2A3447;border-radius:12px;padding:12px;font-size:15px}
button{margin-top:16px;width:100%;padding:14px;border:0;border-radius:12px;background:#FF4D6A;color:#07090F;font-weight:700;font-size:16px}
a{color:#FF4D6A}.s{color:#8A94A6;font-size:13px;margin:4px 0}.c{background:#121826;border:1px solid #2A3447;border-radius:12px;padding:12px;margin:10px 0;word-break:break-word}
.bar{height:8px;background:#2A3447;border-radius:4px;margin:8px 0;overflow:hidden}.bar i{display:block;height:100%;background:#FF4D6A}
label.f{color:#F2F6FC;margin:8px 0;word-break:break-all}input[type=checkbox]{transform:scale(1.3);margin-right:8px}</style></head>
<body><h1>super<b>FLIX</b> · $title</h1>$content</body></html>"""
}
