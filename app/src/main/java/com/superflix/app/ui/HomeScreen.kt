package com.superflix.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.superflix.app.App
import com.superflix.app.data.Download
import com.superflix.app.data.Fmt
import com.superflix.app.data.PState
import com.superflix.app.data.Pending
import com.superflix.app.data.Storage
import com.superflix.app.engine.PhoneServer
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun Logo(size: Int = 30) {
    Text(buildAnnotatedString {
        withStyle(SpanStyle(color = C.text)) { append("super") }
        withStyle(SpanStyle(color = C.accent)) { append("FLIX") }
    }, style = T.h1.copy(fontSize = size.sp))
}

@Composable
fun TorrentsScreen() {
    val e = App.engine
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val first = remember { FocusRequester() }
    var toDelete by remember { mutableStateOf<Download?>(null) }
    var chooseVideo by remember { mutableStateOf<Download?>(null) }
    val dir = File(App.prefs.saveDir)
    // Comprobaciones de la carpeta (se repiten al volver a esta pantalla)
    var fat by remember { mutableStateOf(false) }
    var writable by remember { mutableStateOf(true) }
    LaunchedEffect(App.prefs.saveDir) {
        fat = Storage.isFat32(ctx, dir)
        writable = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Storage.canWrite(dir) }
    }
    LaunchedEffect(Unit) { try { first.requestFocus() } catch (_: Exception) { } }

    Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 24.dp)) {
        // Cabecera
        TopBar(Tab.TORRENTS, first) {
            Btn(Icons.Rounded.Add, "Añadir magnet", { Nav.go(Screen.Add) }, accent = true)
            App.updater.available?.let { av ->
                Spacer(Modifier.width(10.dp))
                Btn(Icons.Rounded.SystemUpdate, "Actualizar a 1.0.${av.first}", { App.scope.launch { App.updater.downloadAndInstall() } }, accent = true)
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text("↓ ${Fmt.speed(e.totalDown)}   ↑ ${Fmt.speed(e.totalUp)}", style = T.title)
                Text("Libre: ${Fmt.size(Storage.freeLive(dir))}", style = T.small)
            }
        }
        Spacer(Modifier.height(14.dp))

        // Avisos
        if (!Storage.hasAllFiles() && !App.prefs.saveDir.contains("/Android/data/")) {
            Banner("Falta el permiso «Acceso a todos los archivos»: sin él no se puede guardar en el USB.") {
                Btn(null, "Conceder", { if (!Storage.requestAllFiles(ctx)) Nav.go(Screen.Settings) })
            }
            Spacer(Modifier.height(8.dp))
        }
        if (com.superflix.app.data.Diag.safeMode && e.items.any { !it.done && it.paused }) {
            Banner("Como superFLIX se cerró de golpe, he dejado las descargas en pausa. Pulsa «Reanudar» en la que quieras.", C.warn)
            Spacer(Modifier.height(8.dp))
        }
        if (!writable) {
            Banner("No se puede escribir en la carpeta de descargas (${App.prefs.saveDir}). Elige otra en Ajustes.", C.live)
            Spacer(Modifier.height(8.dp))
        }
        if (fat) {
            Banner("Tu disco está en FAT32: no admite archivos de más de 4 GB (muchas películas en HD/4K). Mejor NTFS o exFAT.")
            Spacer(Modifier.height(8.dp))
        }
        if (e.vpnBlocked) {
            Banner("Descargas en pausa: tienes marcado «Solo con VPN» y no hay ninguna VPN activa.", C.live)
            Spacer(Modifier.height(8.dp))
        }

        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f)) {
            if (!e.started) {
                Text("Iniciando el motor torrent…", style = T.body)
            } else if (e.items.isEmpty() && e.pending.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 560.dp)) {
                        Text("Aún no hay descargas", style = T.h2)
                        Spacer(Modifier.height(8.dp))
                        Text("Escanea el QR con el móvil para pegar un enlace sin usar el mando, o pulsa «Añadir magnet».", style = T.body)
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(e.pending.toList(), key = { "p" + it.id }) { p -> PendingRow(p) }
                    items(e.items.toList(), key = { it.hash }) { d ->
                        DownloadRow(d, onDelete = { toDelete = d }, onPlay = {
                            if (d.videos.size > 1) chooseVideo = d else App.play(d)
                        })
                    }
                }
            }
    
            }
            Spacer(Modifier.width(24.dp))
            PhonePanel()
        }
    }

    toDelete?.let { d -> DeleteDialog(d) { toDelete = null } }
    if (PhoneServer.showManual && PhoneServer.running) ManualDialog()
    chooseVideo?.let { d -> VideoChooser(d) { chooseVideo = null } }
}

@Composable
private fun PendingRow(p: Pending) {
    val e = App.engine
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.panel).border(1.dp, C.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(p.name.ifBlank { p.label }, style = T.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(when (p.state) {
                PState.RESOLVING -> "Obteniendo la lista de archivos…"
                PState.READY -> "Lista para elegir qué descargar"
                PState.ERROR -> p.error ?: "Error"
            }, style = T.small.copy(color = if (p.state == PState.ERROR) C.live else C.muted))
        }
        if (p.state == PState.READY) Btn(null, "Elegir archivos", { Nav.go(Screen.Pick(p.id)) }, accent = true)
        if (p.state == PState.ERROR && p.source.isNotEmpty()) { Spacer(Modifier.width(8.dp)); Btn(Icons.Rounded.Refresh, "Reintentar", { e.retry(p.id) }) }
        Spacer(Modifier.width(8.dp))
        Btn(Icons.Rounded.Close, "Quitar", { e.cancelPending(p.id) })
    }
}

@Composable
private fun DownloadRow(d: Download, onDelete: () -> Unit, onPlay: () -> Unit) {
    val e = App.engine
    val l = e.live[d.hash]
    val prog = if (d.done) 1f else l?.progress ?: 0f
    val color = when {
        d.moving -> Color(0xFF3DDCFF)
        d.done -> C.ok
        l?.error != null -> C.live
        d.paused || e.vpnBlocked -> C.warn
        else -> C.accent
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.panel).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(d.name, style = T.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Pill(if (d.moving) "PASANDO AL DISCO" else if (d.done) "TERMINADA" else Fmt.pct(prog), color)
        }
        Spacer(Modifier.height(8.dp))
        ProgressBar(prog, Modifier.fillMaxWidth(), color)
        Spacer(Modifier.height(6.dp))
        val info = when {
            d.moving -> "Copiando al disco duro · ${Fmt.size(l?.doneBytes ?: 0)} de ${Fmt.size(d.wanted)}" + (if (d.autoPlay) " · se reproducirá al terminar" else "")
            d.done -> "Descargada · ${Fmt.size(d.wanted)} · ${d.videos.size} vídeo(s)" + (l?.error?.let { " · $it" } ?: "")
            l?.error != null -> l.error
            else -> "${l?.state ?: "En cola"} · ${Fmt.size(l?.doneBytes ?: 0)} de ${Fmt.size(d.wanted)} · ↓ ${Fmt.speed(l?.down ?: 0)} · " +
                "${l?.peers ?: 0} conexiones · queda ${Fmt.eta(l?.etaSec ?: -1)}" +
                (if (d.finalDir.isNotBlank()) " · en la memoria interna, luego al disco" else " · directo al disco")
        }
        Text(info, style = T.small.copy(color = if (l?.error != null && !d.done) C.live else C.muted), maxLines = 2)
        Spacer(Modifier.height(10.dp))
        if (!d.moving) Row(verticalAlignment = Alignment.CenterVertically) {
            if (d.done) {
                Btn(Icons.Rounded.PlayArrow, "Reproducir", onPlay, accent = true, enabled = d.videos.isNotEmpty())
                Spacer(Modifier.width(8.dp))
                OpenWithButton(d)
            } else {
                if (d.paused || l?.error != null) Btn(Icons.Rounded.PlayArrow, if (l?.error != null) "Reintentar" else "Reanudar", { e.resume(d.hash) }, accent = true)
                else Btn(Icons.Rounded.Pause, "Pausar", { e.pause(d.hash) })
                Spacer(Modifier.width(8.dp))
                Check(d.autoPlay, "Reproducir al terminar", { e.setAutoPlay(d.hash, it) }, Modifier.width(250.dp))
            }
            Spacer(Modifier.width(8.dp))
            Btn(Icons.Rounded.Delete, "Borrar", onDelete)
        }
    }
}

@Composable
private fun OpenWithButton(d: Download) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Btn(Icons.Rounded.OpenInNew, "Abrir con…", {
        val v = d.videos.firstOrNull() ?: return@Btn
        try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", d.fileOf(v))
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(i, "Abrir con…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            com.superflix.app.MainActivity.externalPlayer = true
        } catch (_: Exception) { Toast.show("No hay ninguna otra app de vídeo instalada (prueba VLC)") }
    }, enabled = d.videos.isNotEmpty())
}

@Composable
fun DialogBox(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(min = 420.dp, max = 760.dp).clip(RoundedCornerShape(18.dp)).background(C.bg2)
                .border(1.dp, C.border, RoundedCornerShape(18.dp)).padding(22.dp),
        ) {
            Text(title, style = T.h2)
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun DeleteDialog(d: Download, close: () -> Unit) {
    val f = remember { FocusRequester() }
    DialogBox("Borrar «${d.name.take(60)}»", close) {
        Text("¿Quieres borrar también los archivos descargados del disco?", style = T.body)
        Spacer(Modifier.height(16.dp))
        Row {
            Btn(null, "Cancelar", close, focusRequester = f)
            Spacer(Modifier.width(8.dp))
            Btn(null, "Solo quitar de la lista", { App.engine.remove(d.hash, false); close() })
            Spacer(Modifier.width(8.dp))
            Btn(Icons.Rounded.Delete, "Borrar archivos", { App.engine.remove(d.hash, true); close() }, accent = true)
        }
    }
    LaunchedEffect(Unit) { try { f.requestFocus() } catch (_: Exception) { } }
}

@Composable
private fun VideoChooser(d: Download, close: () -> Unit) {
    val f = remember { FocusRequester() }
    DialogBox("¿Qué vídeo quieres ver?", close) {
        LazyColumn(Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(6.dp)) {
            items(d.videos.sortedBy { it.path }) { v ->
                TvCard(onClick = { App.play(d, d.fileOf(v).absolutePath); close() }, modifier = Modifier.fillMaxWidth().height(48.dp),
                    focusRequester = if (v == d.videos.minByOrNull { it.path }) f else null, focusScale = 1.02f, glow = false) { _ ->
                    Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(v.name, style = T.title.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(Fmt.size(v.size), style = T.small)
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { try { f.requestFocus() } catch (_: Exception) { } }
}

@Composable
fun FinishedDialog(d: Download) {
    val f = remember { FocusRequester() }
    val close = { App.finishedNotice = null }
    DialogBox("✓ Descarga terminada", close) {
        Text(d.name, style = T.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        Row {
            if (d.videos.isNotEmpty()) {
                Btn(Icons.Rounded.PlayArrow, "Reproducir", { close(); App.play(d) }, accent = true, focusRequester = f)
                Spacer(Modifier.width(8.dp))
                Btn(null, "Más tarde", close)
            } else Btn(null, "Vale", close, focusRequester = f)
        }
    }
    LaunchedEffect(d.hash) { try { f.requestFocus() } catch (_: Exception) { } }
}
