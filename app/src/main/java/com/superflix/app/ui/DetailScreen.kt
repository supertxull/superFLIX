package com.superflix.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.superflix.app.App
import com.superflix.app.data.Fmt
import com.superflix.app.data.Kind
import com.superflix.app.data.LibItem
import com.superflix.app.data.Library
import com.superflix.app.data.Source
import com.superflix.app.data.Tmdb
import com.superflix.app.data.VFile
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** Ficha de una película o serie: sinopsis, reproducir, abrir con… y borrar. */
@Composable
fun DetailScreen(id: String) {
    val item = Library.find(id)
    if (item == null) { LaunchedEffect(Unit) { Nav.back() }; return }
    val ctx = LocalContext.current
    val m = Tmdb.of(item)
    val first = remember { FocusRequester() }
    var deleting by remember { mutableStateOf(false) }
    @Suppress("UNUSED_VARIABLE") val tick = App.prefs.watchTick
    // Película: su archivo. Serie: el último episodio empezado, o el primero.
    val main: VFile = item.files.filter { App.prefs.position(it.path) > 0 }.maxByOrNull { App.prefs.watchedAt(it.path) } ?: item.files.first()
    val pos = App.prefs.position(main.path)

    Box(Modifier.fillMaxSize()) {
        val back = m?.backdrop?.takeIf { it.isNotEmpty() }?.let { File(it) }
        if (back != null) AsyncImage(model = back, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(C.bg, C.bg.copy(alpha = 0.92f), C.bg.copy(alpha = 0.55f)))))
        Column(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 26.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Btn(Icons.Rounded.ArrowBack, "", { Nav.back() })
                Spacer(Modifier.width(14.dp))
                Text("Biblioteca › ${if (item.kind == Kind.SHOW) "Series" else "Películas"}", style = T.body)
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxSize()) {
                Poster(item, Modifier.width(250.dp).height(375.dp).clip(RoundedCornerShape(14.dp)), 26)
                Spacer(Modifier.width(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(m?.title?.ifBlank { null } ?: item.title, style = T.hero, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val bits = listOfNotNull(
                            (m?.year?.ifBlank { null } ?: item.year?.toString()),
                            if (item.kind == Kind.SHOW) "${item.files.size} episodios" else null,
                            Fmt.size(item.size),
                            m?.rating?.takeIf { it > 0 }?.let { "★ " + String.format(Locale("es"), "%.1f", it) },
                        )
                        Text(bits.joinToString("  ·  "), style = T.body)
                        item.tags.forEach { Spacer(Modifier.width(8.dp)); Pill(it, C.text) }
                        Spacer(Modifier.width(8.dp))
                        Pill(if (item.source == Source.DOWNLOADED) "DESCARGADO" else "MI DISCO", if (item.source == Source.DOWNLOADED) C.ok else Color(0xFF3DDCFF))
                    }
                    Spacer(Modifier.height(12.dp))
                    val ov = m?.overview?.ifBlank { null }
                    Text(ov ?: if (App.prefs.tmdbKey.isBlank()) "Añade tu clave de TMDB en Ajustes para ver aquí la sinopsis y la carátula." else "Sin sinopsis en TMDB.",
                        style = T.body.copy(fontSize = 15.sp, lineHeight = 22.sp, color = if (ov != null) Color(0xFFD6DCE6) else C.muted), maxLines = 5, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(16.dp))
                    Row {
                        val label = when {
                            pos > 0 && item.kind == Kind.SHOW -> "Continuar T${main.season} E${main.episode} (${fmtMs(pos)})"
                            pos > 0 -> "Continuar (desde ${fmtMs(pos)})"
                            item.kind == Kind.SHOW -> "Ver T${main.season} E${main.episode}"
                            else -> "Reproducir"
                        }
                        Btn(Icons.Rounded.PlayArrow, label, { App.playFile(main.path, item.title) }, accent = true, focusRequester = first)
                        if (pos > 0) {
                            Spacer(Modifier.width(8.dp))
                            Btn(Icons.Rounded.Replay, "Desde el principio", { App.prefs.setPosition(main.path, 0); App.playFile(main.path, item.title) })
                        }
                        Spacer(Modifier.width(8.dp))
                        Btn(Icons.Rounded.OpenInNew, "Abrir con…", {
                            try {
                                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", main.file)
                                val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                ctx.startActivity(Intent.createChooser(i, "Abrir con…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            com.superflix.app.MainActivity.externalPlayer = true
                            } catch (_: Exception) { Toast.show("No hay ninguna otra app de vídeo instalada (prueba VLC)") }
                        })
                        Spacer(Modifier.width(8.dp))
                        Btn(Icons.Rounded.Delete, "Borrar", { deleting = true })
                    }
                    Spacer(Modifier.height(14.dp))
                    if (item.kind == Kind.SHOW) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(4.dp), modifier = Modifier.weight(1f)) {
                            items(item.files, key = { it.path }) { v -> EpisodeRow(item, v) }
                        }
                    } else {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.panel.copy(alpha = 0.85f)).padding(14.dp)) {
                            Column {
                                Text("Archivo: ${main.file.name} · ${Fmt.size(main.size)}", style = T.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Carpeta: ${main.file.parent}", style = T.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (m != null) Text("Datos e imágenes de TMDB. Esta app usa la API de TMDB, pero TMDB no la avala ni la certifica.", style = T.tiny.copy(letterSpacing = 0.sp))
                }
            }
        }
    }
    if (deleting) DeleteFilesDialog(item) { deleting = false }
    LaunchedEffect(id) { try { first.requestFocus() } catch (_: Exception) { } }
}

@Composable
private fun EpisodeRow(item: LibItem, v: VFile) {
    val p = App.prefs.progress(v.path)
    TvCard(onClick = { App.playFile(v.path, item.title) }, modifier = Modifier.fillMaxWidth().height(50.dp), focusScale = 1.02f, glow = false) { _ ->
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(v.label, style = T.title.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (p > 0f) { ProgressBar(p, Modifier.width(80.dp)); Spacer(Modifier.width(12.dp)) }
            Text(Fmt.size(v.size), style = T.small)
        }
    }
}

/** Elegir qué borrar del disco (todo, o algunos episodios). */
@Composable
private fun DeleteFilesDialog(item: LibItem, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var sel by remember(item.id) { mutableStateOf(item.files.map { it.path }.toSet()) }
    var folders by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    val f = remember { FocusRequester() }
    val total = item.files.filter { it.path in sel }.sumOf { it.size }
    DialogBox("¿Borrar «${item.title.take(50)}» del disco?", { if (!busy) close() }) {
        Text("Los archivos borrados no se pueden recuperar.", style = T.body)
        Spacer(Modifier.height(12.dp))
        if (item.files.size > 1) {
            Row {
                Btn(null, "Todos", { sel = item.files.map { it.path }.toSet() })
                Spacer(Modifier.width(8.dp))
                Btn(null, "Ninguno", { sel = emptySet() })
            }
            Spacer(Modifier.height(8.dp))
        }
        LazyColumn(Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(4.dp)) {
            items(item.files, key = { it.path }) { v ->
                Check(v.path in sel, v.label, { on -> sel = if (on) sel + v.path else sel - v.path }, Modifier.fillMaxWidth(), sub = Fmt.size(v.size))
            }
        }
        Spacer(Modifier.height(8.dp))
        Check(folders, "Borrar también la carpeta si se queda vacía", { folders = it }, Modifier.fillMaxWidth(),
            sub = "Con sus subtítulos y carátulas; nunca otros archivos tuyos")
        Spacer(Modifier.height(14.dp))
        Row {
            Btn(null, "Cancelar", close, focusRequester = f, enabled = !busy)
            Spacer(Modifier.width(8.dp))
            Btn(Icons.Rounded.Delete, if (busy) "Borrando…" else "Borrar ${Fmt.size(total)}", {
                if (busy || sel.isEmpty()) return@Btn
                busy = true
                scope.launch {
                    val (freed, failed) = Library.delete(item, item.files.filter { it.path in sel }, folders)
                    Toast.show(if (failed == 0) "Liberados ${Fmt.size(freed)}" else "No se pudieron borrar $failed archivo(s): ¿falta permiso o es un disco de solo lectura?")
                    close()
                    Library.scan(App.inst)
                    if (sel.size == item.files.size && failed == 0) Nav.back()
                }
            }, accent = true, enabled = sel.isNotEmpty() && !busy)
        }
    }
    LaunchedEffect(Unit) { try { f.requestFocus() } catch (_: Exception) { } }
}
