package com.superflix.app.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.superflix.app.App
import com.superflix.app.data.Diag
import com.superflix.app.data.Download
import com.superflix.app.data.Fmt
import com.superflix.app.data.Live
import com.superflix.app.data.PState
import com.superflix.app.data.Pending
import com.superflix.app.data.Storage
import com.superflix.app.data.TFile
import com.superflix.app.data.Vpn
import org.json.JSONObject
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.AlertListener
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.FileErrorAlert
import org.libtorrent4j.alerts.SaveResumeDataAlert
import org.libtorrent4j.alerts.TorrentAlert
import org.libtorrent4j.alerts.TorrentErrorAlert
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * El gestor de torrents. Usa libtorrent (el mismo motor que qBittorrent o LibreTorrent).
 *
 * - Cada descarga se guarda en disco (datos + .torrent + "resume") y se reanuda al volver a abrir.
 * - Al terminar deja de compartir (se quita de la sesión sin borrar los archivos).
 * - Con "Solo con VPN" se pausa todo si no hay VPN.
 */
class TorrentEngine(private val ctx: Context) {
    private val TAG = "superFLIX"
    private val main = Handler(Looper.getMainLooper())
    private fun ui(f: () -> Unit) { if (Looper.myLooper() == Looper.getMainLooper()) f() else main.post(f) }

    /** Todas las tareas que tocan libtorrent van por este hilo, una detrás de otra. */
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "superflix-engine") }

    private val dir = File(ctx.filesDir, "torrents").apply { mkdirs() }
    private val tmp = File(ctx.cacheDir, "magnet").apply { mkdirs() }

    private var sm: SessionManager? = null
    private val handles = ConcurrentHashMap<String, TorrentHandle>()
    /** Descargas que son nuestras (para reconocerlas en los avisos de libtorrent sin esperar a la interfaz). */
    private val known = ConcurrentHashMap<String, Boolean>()

    val items = mutableStateListOf<Download>()
    val live = mutableStateMapOf<String, Live>()
    val pending = mutableStateListOf<Pending>()
    var totalDown by mutableIntStateOf(0); private set
    var totalUp by mutableIntStateOf(0); private set
    var vpnBlocked by mutableStateOf(false); private set
    var started by mutableStateOf(false); private set
    private val nextId = AtomicInteger(1)

    // ---------------------------------------------------------------- arranque

    /** Se abre en cuanto alguien pide algo: el motor deja de esperar y arranca ya. */
    private val hurry = java.util.concurrent.CountDownLatch(1)
    @Volatile var startError: String? = null; private set
    val ready: Boolean get() = sm != null

    fun start() {
        exec.execute {
            try {
                // Arranque escalonado: el motor espera unos segundos para no quitarle potencia a la portada
                // (si mientras tanto se añade algo, arranca en ese mismo momento)
                hurry.await(4, java.util.concurrent.TimeUnit.SECONDS)
                Diag.step("Motor: arrancando libtorrent")
                val sp = SettingsPack()
                    .uploadRateLimit(App.prefs.upKBps * 1024)
                    .downloadRateLimit(App.prefs.downKBps * 1024)
                    .activeDownloads(8)
                    .activeSeeds(0)
                    .connectionsLimit(200)
                val params = SessionParams(sp)
                // E/S de disco "clásica": más fiable en discos USB/NTFS que el modo mmap.
                params.setPosixDiskIO()
                val s = SessionManager(false)
                s.addListener(listener)
                s.start(params)
                sm = s
                Diag.step("Motor: libtorrent en marcha")
                var saved = loadSaved()
                // Modo seguro: si la app se cerró de golpe, las descargas pendientes se quedan en pausa
                if (Diag.safeMode) {
                    saved = saved.map { if (!it.done && !it.paused) it.copy(paused = true).also { d -> persist(d) } else it }
                    Diag.step("Modo seguro: descargas pausadas")
                }
                Diag.step("Motor: ${saved.size} descargas guardadas, ${saved.count { !it.done && !it.paused }} activas")
                ui {
                    items.clear(); items.addAll(saved)
                    started = true
                }
                main.post { TorrentService.ensure(ctx) }
                saved.filter { !it.done && !it.moving }.forEach { addToSession(it) }
                main.post { saved.filter { it.moving }.forEach { moveToDisk(it.hash) } }
                thread(name = "superflix-poll", isDaemon = true) { pollLoop() }
            } catch (e: Throwable) {
                startError = e.message ?: e.toString()
                Diag.step("Motor: ERROR al arrancar: $e")
                Log.e(TAG, "No arranca el motor", e)
                ui { com.superflix.app.ui.Toast.show("No se pudo iniciar el motor torrent: ${e.message}") }
            }
        }
    }

    fun applyLimits() {
        exec.execute {
            sm?.uploadRateLimit(App.prefs.upKBps * 1024)
            sm?.downloadRateLimit(App.prefs.downKBps * 1024)
        }
    }

    // ---------------------------------------------------------------- guardar / cargar

    private fun jsonFile(h: String) = File(dir, "$h.json")
    private fun torrentFile(h: String) = File(dir, "$h.torrent")
    private fun resumeFile(h: String) = File(dir, "$h.resume")

    private fun loadSaved(): List<Download> = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .mapNotNull { f -> try { Download.fromJson(JSONObject(f.readText())) } catch (_: Exception) { null } }
        .sortedByDescending { it.addedAt }

    private fun persist(d: Download) {
        try {
            val f = jsonFile(d.hash); val t = File(f.path + ".tmp")
            t.writeText(d.toJson().toString()); t.renameTo(f)
        } catch (e: Exception) { Log.w(TAG, "No se pudo guardar ${d.name}", e) }
    }

    private fun update(hash: String, f: (Download) -> Download): Download? {
        val i = items.indexOfFirst { it.hash == hash }
        if (i < 0) return null
        val n = f(items[i]); items[i] = n; persist(n); return n
    }

    fun find(hash: String): Download? = items.firstOrNull { it.hash == hash }

    // ---------------------------------------------------------------- añadir

    /** Añade un enlace magnet: primero se descarga la lista de archivos para que elijas. */
    fun addMagnet(raw: String): Int? {
        val uri = raw.trim().let { if (it.startsWith("magnet:", true)) it else it.substringAfter("magnet:", "").let { r -> if (r.isEmpty()) "" else "magnet:$r" } }
        if (!uri.startsWith("magnet:?", true) || !uri.contains("xt=", true)) {
            com.superflix.app.ui.Toast.show("Eso no parece un enlace magnet")
            return null
        }
        val label = Regex("[?&]dn=([^&]+)").find(uri)?.groupValues?.get(1)?.let { dec(it) } ?: "Enlace magnet"
        val id = nextId.getAndIncrement()
        ui { pending.add(0, Pending(id, label, PState.RESOLVING, source = uri)) }
        resolve(id, uri)
        return id
    }

    fun retry(id: Int) {
        val p = pending.firstOrNull { it.id == id } ?: return
        if (p.source.isEmpty()) return
        setPending(id) { it.copy(state = PState.RESOLVING, error = null) }
        resolve(id, p.source)
    }

    private fun resolve(id: Int, uri: String) {
        thread(name = "superflix-magnet-$id", isDaemon = true) {
            hurry.countDown()
            var waited = 0
            while (sm == null && startError == null && waited < 120) { Thread.sleep(500); waited++ }
            val s = sm
            if (s == null) { setPending(id) { it.copy(state = PState.ERROR, error = "El motor torrent no arranca${startError?.let { e -> ": $e" } ?: ""}. Cierra y vuelve a abrir superFLIX.") }; return@thread }
            if (vpnBlocked) { setPending(id) { it.copy(state = PState.ERROR, error = "No hay VPN activa y tienes marcado «Solo con VPN»") }; return@thread }
            try {
                Diag.step("Magnet: buscando la lista de archivos")
                val bytes = s.fetchMagnet(uri, 180, tmp)
                Diag.step("Magnet: ${if (bytes == null) "sin respuesta" else "lista recibida (${bytes.size} bytes)"}")
                if (bytes == null) {
                    setPending(id) { it.copy(state = PState.ERROR, error = "No se encontró a nadie que comparta este enlace (en 3 minutos). Prueba más tarde.") }
                } else ready(id, bytes)
            } catch (e: Throwable) {
                setPending(id) { it.copy(state = PState.ERROR, error = "Enlace no válido: ${e.message}") }
            }
        }
    }

    /** Añade un archivo .torrent (desde el móvil o abierto con superFLIX). */
    fun addTorrentBytes(bytes: ByteArray, label: String = "Archivo .torrent"): Int? {
        hurry.countDown()
        val id = nextId.getAndIncrement()
        ui { pending.add(0, Pending(id, label, PState.RESOLVING)) }
        return try { ready(id, bytes); id } catch (e: Throwable) {
            setPending(id) { it.copy(state = PState.ERROR, error = "El archivo .torrent no es válido") }; id
        }
    }

    private fun ready(id: Int, bytes: ByteArray) {
        val ti = TorrentInfo.bdecode(bytes)
        val fs = ti.files()
        val raw = (0 until fs.numFiles()).filter { !fs.padFileAt(it) }.map { Triple(it, fs.filePath(it), fs.fileSize(it)) }
        val hasVideo = raw.any { Fmt.isVideo(it.second) }
        val files = raw.map { (i, p, s) -> TFile(i, p, s, Fmt.defaultSelected(p, s, hasVideo)) }
        val hash = ti.infoHash().toHex()
        setPending(id) { it.copy(state = PState.READY, name = ti.name(), files = files, bytes = bytes, hash = hash, error = null) }
    }

    private fun setPending(id: Int, f: (Pending) -> Pending) = ui {
        val i = pending.indexOfFirst { it.id == id }
        if (i >= 0) pending[i] = f(pending[i])
    }

    fun cancelPending(id: Int) = ui { pending.removeAll { it.id == id } }

    /** Pendientes ya confirmados (pulsar «Descargar» dos veces no la añade dos veces). */
    private val confirmed = java.util.Collections.synchronizedSet(HashSet<Int>())

    /**
     * Empieza la descarga. Si [direct] es false, se baja en la memoria interna y al terminar se pasa a la
     * carpeta de la biblioteca (el disco solo trabaja al final). Si no cabe dentro, se baja directa al disco.
     */
    @Synchronized
    fun confirm(id: Int, selected: Set<Int>, autoPlay: Boolean, direct: Boolean): String? {
        val p = pending.toList().firstOrNull { it.id == id } ?: return "Ya no está pendiente"
        if (id in confirmed) return "Ya se ha añadido"
        val bytes = p.bytes ?: return "Aún no hay lista de archivos"
        if (selected.isEmpty()) return "Elige al menos un archivo"
        if (items.toList().any { it.hash == p.hash }) { cancelPending(id); return "Esta descarga ya está en la lista" }
        val files = p.files.map { it.copy(selected = it.index in selected) }
        val wanted = files.filter { it.selected }.sumOf { it.size }
        val finalDir = Storage.libraryDir(ctx)
        val staging = Storage.stagingDir(ctx)
        var useStaging = !direct && !Storage.isInternal(finalDir)
        if (useStaging && Storage.free(staging) < wanted + 1024L * 1024 * 1024) {
            useStaging = false
            com.superflix.app.ui.Toast.show("No cabe en la memoria interna: se descarga directamente en el disco")
        }
        val target = if (useStaging) staging else finalDir
        val free = Storage.free(target)
        if (free in 1 until wanted) {
            Diag.step("No cabe: hacen falta ${Fmt.size(wanted)} y quedan ${Fmt.size(free)} en ${target.path}")
            return "No cabe: hacen falta ${Fmt.size(wanted)} y solo quedan ${Fmt.size(free)} libres. Borra algo en la Biblioteca o conecta el disco."
        }
        val d = Download(
            hash = p.hash, name = p.name.ifBlank { p.label }, saveDir = (if (useStaging) staging else finalDir).absolutePath,
            files = files, autoPlay = autoPlay, done = false, paused = false, addedAt = System.currentTimeMillis(),
            finalDir = if (useStaging) finalDir.absolutePath else "",
        )
        Diag.step("Nueva descarga «${d.name}»: ${if (useStaging) "memoria interna → ${d.finalDir}" else "directa a ${d.saveDir}"}")
        val saveDir = d.saveDir
        try { File(saveDir).mkdirs(); torrentFile(d.hash).writeBytes(bytes) } catch (e: Exception) { return "No se pudo guardar: ${e.message}" }
        persist(d)
        confirmed += id
        ui {
            if (items.none { it.hash == d.hash }) items.add(0, d)
            pending.removeAll { it.id == id }
            TorrentService.ensure(ctx)
        }
        addToSession(d)
        return null
    }

    private fun addToSession(d: Download) {
        exec.execute {
            val s = sm
            if (s == null) { ui { live[d.hash] = Live(state = "Error", error = "El motor torrent no ha arrancado. Cierra y vuelve a abrir superFLIX.") }; return@execute }
            try {
                Diag.step("Añadir a libtorrent: «${d.name}» → ${d.saveDir} (pausada=${d.paused || vpnBlocked})")
                val ti = TorrentInfo(torrentFile(d.hash))
                known[d.hash] = d.paused
                val prios = Array(ti.numFiles()) { Priority.IGNORE }
                d.files.forEach { if (it.selected && it.index < prios.size) prios[it.index] = Priority.DEFAULT }
                val rf = resumeFile(d.hash).takeIf { it.exists() && it.length() > 0 }
                File(d.saveDir).mkdirs()
                val flags = if (d.paused || vpnBlocked) TorrentFlags.PAUSED else torrent_flags_t()
                Diag.step("Añadir: ${ti.numFiles()} archivos, ${d.files.count { it.selected }} elegidos, reanudación=${rf != null}")
                s.download(ti, File(d.saveDir), rf, prios, null, flags)
                Diag.step("Añadir: libtorrent la ha aceptado")
            } catch (e: Throwable) {
                Log.e(TAG, "No se pudo añadir ${d.name}", e)
                ui { live[d.hash] = Live(state = "Error", error = "No se pudo añadir: ${e.message}") }
            }
        }
    }

    // ---------------------------------------------------------------- acciones

    fun pause(hash: String) {
        update(hash) { it.copy(paused = true) }
        known[hash] = true
        exec.execute {
            handles[hash]?.let { h ->
                h.unsetFlags(TorrentFlags.AUTO_MANAGED); h.pause(); h.saveResumeData()
            }
        }
    }

    fun resume(hash: String) {
        Diag.step("Reanudar ${find(hash)?.name}")
        update(hash) { it.copy(paused = false) }
        known[hash] = false
        exec.execute {
            val h = handles[hash]
            if (h == null) { find(hash)?.let { addToSession(it) }; return@execute }
            try { h.swig().clear_error() } catch (_: Throwable) { }
            h.unsetFlags(TorrentFlags.AUTO_MANAGED)
            if (!vpnBlocked) h.resume()
        }
        ui { live[hash] = (live[hash] ?: Live()).copy(error = null, state = "Reanudando…") }
        TorrentService.ensure(ctx)
    }

    fun setAutoPlay(hash: String, v: Boolean) { update(hash) { it.copy(autoPlay = v) } }

    /** Quitar de la lista; si [deleteFiles], borra también lo descargado. */
    fun remove(hash: String, deleteFiles: Boolean) {
        val d = find(hash) ?: return
        ui { items.removeAll { it.hash == hash }; live.remove(hash) }
        exec.execute {
            known.remove(hash)
            val h = handles.remove(hash)
            if (h != null && h.isValid) {
                try { sm?.remove(h, if (deleteFiles) SessionHandle.DELETE_FILES else org.libtorrent4j.swig.remove_flags_t()) } catch (_: Throwable) { }
            } else if (deleteFiles) deleteFilesOf(d)
            jsonFile(hash).delete(); torrentFile(hash).delete(); resumeFile(hash).delete()
        }
    }

    private fun deleteFilesOf(d: Download) {
        val root = File(d.saveDir).canonicalFile
        d.files.forEach { f ->
            val file = d.fileOf(f)
            if (file.exists()) file.delete()
            // Borrar también las carpetas que se queden vacías (sin salir de la carpeta de descargas)
            var p = file.parentFile
            while (p != null && p.canonicalFile != root && p.canonicalPath.startsWith(root.path) && (p.list()?.isEmpty() == true)) {
                p.delete(); p = p.parentFile
            }
        }
    }

    /** Guarda el punto de reanudación de todo (al cerrar el servicio). Espera como mucho 3 s. */
    fun saveAll() {
        val hs = handles.values.toList()
        hs.forEach { try { if (it.isValid) it.saveResumeData() } catch (_: Throwable) { } }
        if (hs.isNotEmpty()) Thread.sleep(minOf(3000L, 400L * hs.size + 500))
    }

    fun hasActive(): Boolean = items.any { (!it.done && !it.paused) || it.moving }

    // ---------------------------------------------------------------- avisos de libtorrent

    private val listener = object : AlertListener {
        override fun types(): IntArray? = null

        override fun alert(alert: Alert<*>) {
            try {
                when (alert.type()) {
                    AlertType.ADD_TORRENT -> {
                        Diag.step("Aviso de libtorrent: torrent añadido")
                        val ah = (alert as TorrentAlert<*>).handle()
                        val ih = ah.infoHash()
                        val hash = ih.toHex()
                        val paused = known[hash] ?: return
                        // OJO: el "handle" de un aviso apunta a la memoria del propio aviso, que libtorrent
                        // borra enseguida. Hay que pedir al motor una referencia propia para guardarla.
                        val h = sm?.find(ih) ?: return
                        handles[hash] = h
                        h.unsetFlags(TorrentFlags.AUTO_MANAGED)
                        if (paused || vpnBlocked) h.pause() else h.resume()
                    }
                    AlertType.TORRENT_FINISHED -> {
                        val h = (alert as TorrentAlert<*>).handle()
                        val hash = h.infoHash().toHex()
                        if (handles.containsKey(hash)) exec.execute { finished(hash) }
                    }
                    AlertType.SAVE_RESUME_DATA -> {
                        val a = alert as SaveResumeDataAlert
                        val hash = a.handle().infoHash().toHex()
                        if (handles.containsKey(hash)) {
                            val buf = AddTorrentParams.writeResumeDataBuf(a.params())
                            val f = resumeFile(hash); val t = File(f.path + ".tmp")
                            t.writeBytes(buf); t.renameTo(f)
                        }
                    }
                    AlertType.FILE_ERROR -> {
                        val a = alert as FileErrorAlert
                        Diag.step("Aviso: error de archivo ${a.error().message} ${a.filename()}")
                        val hash = a.handle().infoHash().toHex()
                        if (handles.containsKey(hash)) ui { live[hash] = (live[hash] ?: Live()).copy(error = explain(a.error().message, a.filename())) }
                    }
                    AlertType.TORRENT_ERROR -> {
                        val a = alert as TorrentErrorAlert
                        Diag.step("Aviso: error del torrent ${a.error().message}")
                        val hash = a.handle().infoHash().toHex()
                        if (handles.containsKey(hash)) ui { live[hash] = (live[hash] ?: Live()).copy(error = explain(a.error().message, a.filename())) }
                    }
                    else -> {}
                }
            } catch (e: Throwable) { Log.w(TAG, "alerta", e) }
        }
    }

    private fun explain(msg: String?, file: String?): String {
        val m = (msg ?: "").lowercase()
        return when {
            "too large" in m || "file size limit" in m || "efbig" in m ->
                "El archivo pasa de 4 GB y el disco parece FAT32. Usa un disco en NTFS o exFAT."
            "no space" in m -> "No queda espacio en el disco"
            "permission" in m || "access" in m || "read-only" in m || "read only" in m ->
                "No se puede escribir en la carpeta. Revisa el permiso «Acceso a todos los archivos» o el disco."
            "no such file" in m -> "No se encuentra la carpeta (¿se ha desconectado el USB?)"
            else -> "Error: ${msg ?: "desconocido"}${if (!file.isNullOrBlank()) " (${file.substringAfterLast('/')})" else ""}"
        }
    }

    private fun finished(hash: String) {
        val d0 = find(hash) ?: return
        if (d0.done) return
        known.remove(hash)
        val h = handles.remove(hash)
        // Dejar de compartir: se quita de la sesión, los archivos se quedan.
        try { if (h != null && h.isValid) sm?.remove(h) } catch (_: Throwable) { }
        resumeFile(hash).delete()
        if (d0.finalDir.isNotBlank() && d0.finalDir != d0.saveDir) { main.post { moveToDisk(hash) }; return }
        main.post {
            val d = update(hash) { it.copy(done = true, doneAt = System.currentTimeMillis()) } ?: return@post
            live[hash] = Live(progress = 1f, doneBytes = d.wanted, wantedBytes = d.wanted, state = "Terminada")
            App.onFinished(d)
        }
    }

    // ---------------------------------------------------------------- pasar al disco

    /** Copia lo descargado de la memoria interna a la carpeta de la biblioteca, con su progreso. */
    private fun moveToDisk(hash: String) {
        val d = update(hash) { it.copy(moving = true) } ?: return
        live[hash] = Live(progress = 0f, wantedBytes = d.wanted, state = "Pasando al disco…")
        TorrentService.ensure(ctx)
        thread(name = "superflix-mover", isDaemon = true) {
            val src = File(d.saveDir); val dst = File(d.finalDir)
            val list = d.files.filter { it.selected }
            val total = list.sumOf { it.size }.coerceAtLeast(1)
            var copied = 0L
            var error: String? = null
            Diag.step("Pasando «${d.name}» al disco: ${dst.path}")
            val buf = ByteArray(1 shl 20)
            var lastUi = 0L
            for (f in list) {
                val a = File(src, f.path); val b = File(dst, f.path)
                if (!a.exists()) { if (b.exists()) { copied += f.size; continue }; error = "Falta ${f.name}"; break }
                try {
                    b.parentFile?.mkdirs()
                    if (!a.renameTo(b)) {
                        val tmp = File(b.path + ".superflix-tmp")
                        a.inputStream().use { i -> tmp.outputStream().use { o ->
                            while (true) {
                                val n = i.read(buf); if (n < 0) break
                                o.write(buf, 0, n); copied += n
                                val now = System.currentTimeMillis()
                                if (now - lastUi > 700) {
                                    lastUi = now
                                    val pr = copied.toFloat() / total
                                    ui { live[hash] = Live(progress = pr, doneBytes = copied, wantedBytes = total, state = "Pasando al disco… ${(pr * 100).toInt()} %") }
                                }
                            }
                            o.fd.sync()
                        } }
                        if (b.exists()) b.delete()
                        if (!tmp.renameTo(b)) throw java.io.IOException("no se pudo renombrar")
                        a.delete()
                    } else copied += f.size
                } catch (e: Exception) { error = e.message ?: "error"; break }
            }
            // Borrar lo que quede de esta descarga en la memoria interna (solo dentro de la carpeta de descargas)
            if (error == null) {
                val tops = d.files.map { it.path.substringBefore('/') }.toSet()
                tops.forEach { t -> val x = File(src, t); if (x.canonicalPath.startsWith(src.canonicalPath + "/")) x.deleteRecursively() }
            }
            main.post {
                val fin = if (error == null) update(hash) { it.copy(saveDir = d.finalDir, finalDir = "", moving = false, done = true, doneAt = System.currentTimeMillis()) }
                else update(hash) { it.copy(finalDir = "", moving = false, done = true, doneAt = System.currentTimeMillis()) }
                Diag.step(if (error == null) "Pasada al disco «${d.name}»" else "No se pudo pasar al disco «${d.name}»: $error")
                if (fin != null) {
                    live[hash] = Live(progress = 1f, doneBytes = fin.wanted, wantedBytes = fin.wanted, state = "Terminada",
                        error = error?.let { "No se pudo pasar al disco ($it): sigue en la memoria interna" })
                    App.onFinished(fin)
                }
            }
        }
    }

    fun hasMoving(): Boolean = items.any { it.moving }

    // ---------------------------------------------------------------- bucle de estado

    private val lastState = HashMap<String, String>()

    private fun pollLoop() {
        var tick = 0L
        while (true) {
            try {
                Thread.sleep(1000); tick++
                val s = sm ?: continue

                // "Solo con VPN": pausar/reanudar todo
                if (tick % 3 == 0L) {
                    val block = App.prefs.vpnOnly && !Vpn.active(ctx)
                    if (block != vpnBlocked) {
                        exec.execute {
                            if (block) s.pause() else s.resume()
                        }
                        ui { vpnBlocked = block }
                    }
                }

                var down = 0; var up = 0
                val snapshot = HashMap<String, Live>()
                for ((hash, h) in handles) {
                    if (!h.isValid) continue
                    val st: TorrentStatus = try { h.status(true) } catch (_: Throwable) { continue }
                    val d = find(hash)
                    val wanted = st.totalWanted(); val doneB = st.totalWantedDone()
                    val prog = if (wanted > 0) doneB.toFloat() / wanted else 0f
                    val dr = st.downloadPayloadRate(); val ur = st.uploadPayloadRate()
                    down += dr; up += ur
                    val err = st.errorCode()?.let { if (it.isError) explain(it.message, null) else null }
                    val state = when {
                        err != null -> "Error"
                        vpnBlocked -> "En pausa: no hay VPN"
                        d?.paused == true -> "En pausa"
                        else -> when (st.state()) {
                            TorrentStatus.State.CHECKING_FILES, TorrentStatus.State.CHECKING_RESUME_DATA -> "Comprobando lo ya descargado…"
                            TorrentStatus.State.DOWNLOADING_METADATA -> "Buscando información…"
                            TorrentStatus.State.FINISHED, TorrentStatus.State.SEEDING -> "Terminando…"
                            else -> if (dr == 0 && st.numPeers() == 0) "Buscando fuentes…" else "Descargando"
                        }
                    }
                    val eta = if (dr > 0) (wanted - doneB) / dr else -1
                    if (lastState[hash] != state) { lastState[hash] = state; Diag.step("Estado «${d?.name}»: $state · ${(prog * 100).toInt()} %") }
                    snapshot[hash] = Live(prog, doneB, wanted, dr, ur, st.numPeers(), st.numSeeds(), state, err ?: live[hash]?.error?.takeIf { d?.paused == true }, eta)

                    // Punto de reanudación cada minuto (por si se va la luz)
                    if (tick % 60 == 0L && h.needSaveResumeData()) try { h.saveResumeData() } catch (_: Throwable) { }
                }
                ui {
                    snapshot.forEach { (k, v) -> live[k] = v }
                    totalDown = down; totalUp = up
                }
                if (tick % 2 == 0L) TorrentService.refresh(ctx)
            } catch (e: Throwable) { Log.w(TAG, "poll", e) }
        }
    }

    private fun dec(s: String) = try { URLDecoder.decode(s, "UTF-8") } catch (_: Exception) { s }
}
