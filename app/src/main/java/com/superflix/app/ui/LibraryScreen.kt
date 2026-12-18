package com.superflix.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.superflix.app.App
import com.superflix.app.data.Kind
import com.superflix.app.data.LibItem
import com.superflix.app.data.Library
import com.superflix.app.data.Source
import com.superflix.app.data.Storage
import com.superflix.app.data.Tmdb
import com.superflix.app.data.VFile
import java.io.File
import kotlin.math.abs

enum class Tab { LIBRARY, TORRENTS, SETTINGS }

/** Cabecera común: logo y pestañas Biblioteca · Torrents · Ajustes. */
@Composable
fun TopBar(current: Tab, focus: FocusRequester? = null, trailing: @Composable () -> Unit = {}) {
    val active = App.engine.items.count { !it.done && !it.paused } + App.engine.pending.size
    Row(verticalAlignment = Alignment.CenterVertically) {
        Logo()
        Spacer(Modifier.width(22.dp))
        TabBtn("Biblioteca", current == Tab.LIBRARY, if (current == Tab.LIBRARY) focus else null) { Nav.tab(Screen.Home) }
        Spacer(Modifier.width(6.dp))
        TabBtn(if (active > 0) "Torrents  ·  $active" else "Torrents", current == Tab.TORRENTS, if (current == Tab.TORRENTS) focus else null) { Nav.tab(Screen.Torrents) }
        Spacer(Modifier.width(6.dp))
        TabBtn("Ajustes", current == Tab.SETTINGS, if (current == Tab.SETTINGS) focus else null) { Nav.tab(Screen.Settings) }
        Spacer(Modifier.width(14.dp))
        trailing()
    }
}

@Composable
private fun TabBtn(label: String, selected: Boolean, focus: FocusRequester?, onClick: () -> Unit) {
    TvCard(
        onClick = onClick, modifier = Modifier.height(42.dp), shape = RoundedCornerShape(21.dp), focusScale = 1.05f, glow = false,
        bg = if (selected) C.accent.copy(alpha = 0.22f) else Color.Transparent, focusedBg = C.accent, focusRequester = focus,
    ) { f ->
        Box(Modifier.fillMaxHeight().padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
            Text(label, style = T.title.copy(color = if (f) C.bg else if (selected) C.text else C.muted, fontSize = 15.sp))
        }
    }
}

private enum class Filter(val label: String) { ALL("Todo"), MOVIES("Películas"), SHOWS("Series"), DISK("Mi disco"), DOWNLOADED("Descargado") }

@Composable
fun LibraryScreen() {
    val ctx = LocalContext.current
    val first = remember { FocusRequester() }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val cfg = LocalConfiguration.current
    val perRow = 7
    val posterW = ((cfg.screenWidthDp - 80 - (perRow - 1) * 16) / perRow).coerceIn(90, 200).dp
    @Suppress("UNUSED_VARIABLE") val tick = App.prefs.watchTick
    val all = Library.items.toList()
    val cont = remember(all, App.prefs.watchTick) { Library.continueWatching() }

    Column(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 24.dp)) {
        TopBar(Tab.LIBRARY, first) {
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    Library.scanning -> "Buscando vídeos…"
                    Tmdb.status.isNotEmpty() -> Tmdb.status
                    else -> "${all.size} títulos"
                }, style = T.small,
            )
        }
        Spacer(Modifier.height(12.dp))
        if (com.superflix.app.data.Diag.crashed) {
            Banner("superFLIX se cerró de golpe la última vez. Para que pueda arreglarlo: en Torrents escanea el QR con el móvil, abre «Informe del último cierre», cópialo y pégamelo en el chat.", C.live) {
                Btn(null, "Entendido", { com.superflix.app.data.Diag.crashed = false })
            }
            Spacer(Modifier.height(8.dp))
        }
        if (Library.needsPermission) {
            Banner("Falta el permiso «Acceso a todos los archivos»: sin él no se puede ver tu disco duro.") {
                Btn(null, "Conceder", { if (!Storage.requestAllFiles(ctx)) Nav.tab(Screen.Settings) })
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Filter.values().forEach { f ->
                Chip(f.label, f == filter) { filter = f }
                Spacer(Modifier.width(8.dp))
            }
            Spacer(Modifier.width(8.dp))
            Btn(Icons.Rounded.Refresh, "Actualizar", { Library.scan(ctx) })
        }
        Spacer(Modifier.height(6.dp))

        val shown = when (filter) {
            Filter.ALL -> all
            Filter.MOVIES -> all.filter { it.kind == Kind.MOVIE }
            Filter.SHOWS -> all.filter { it.kind == Kind.SHOW }
            Filter.DISK -> all.filter { it.source == Source.DISK }
            Filter.DOWNLOADED -> all.filter { it.source == Source.DOWNLOADED }
        }
        if (all.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 560.dp)) {
                    Text(if (Library.scanning) "Buscando vídeos en tus discos…" else "No hay vídeos todavía", style = T.h2)
                    Spacer(Modifier.height(8.dp))
                    Text("Aquí aparecerán las películas y series de tu disco USB y lo que descargues en Torrents.", style = T.body)
                }
            }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(top = 10.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (filter == Filter.ALL && cont.isNotEmpty()) {
                item("contT") { Text("Seguir viendo", style = T.h2) }
                item("cont") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(6.dp)) {
                        items(cont, key = { it.second.path }) { (li, v) -> ContinueCard(li, v, posterW * 1.6f) }
                    }
                }
            }
            if (filter == Filter.ALL) {
                val movies = shown.filter { it.kind == Kind.MOVIE }
                val shows = shown.filter { it.kind == Kind.SHOW }
                if (movies.isNotEmpty()) grid("Películas", movies, perRow, posterW)
                if (shows.isNotEmpty()) grid("Series", shows, perRow, posterW)
            } else grid(filter.label, shown, perRow, posterW)
        }
    }
    LaunchedEffect(Unit) { try { first.requestFocus() } catch (_: Exception) { } }
}

private fun androidx.compose.foundation.lazy.LazyListScope.grid(title: String, list: List<LibItem>, perRow: Int, w: Dp) {
    item("t:$title") { Text("$title  ·  ${list.size}", style = T.h2) }
    list.chunked(perRow).forEachIndexed { i, row ->
        item("$title:$i") {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(6.dp)) {
                row.forEach { PosterCard(it, w) }
            }
        }
    }
    if (list.isEmpty()) item("e:$title") { Text("Nada por aquí.", style = T.body) }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    TvCard(
        onClick = onClick, modifier = Modifier.height(34.dp), shape = RoundedCornerShape(17.dp), focusScale = 1.05f, glow = false,
        bg = if (selected) C.accent.copy(alpha = 0.22f) else C.panel, focusedBg = C.accent,
    ) { f ->
        Box(Modifier.fillMaxHeight().padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(label, style = T.title.copy(fontSize = 13.sp, color = if (f) C.bg else C.text))
        }
    }
}

/** Colores para la carátula dibujada cuando no hay imagen. */
private fun tint(s: String): Pair<Color, Color> {
    val pal = listOf(0xFF1B6CA8 to 0xFF08243A, 0xFF3A4A5C to 0xFF0D1218, 0xFFC0563B to 0xFF2A0F0A, 0xFF9C6B2F to 0xFF22150A,
        0xFF3F7A4B to 0xFF0C1A10, 0xFF2B8A8A to 0xFF071C1C, 0xFF7D8EA8 to 0xFF141A24, 0xFF8A2B4F to 0xFF1C0811, 0xFF5B3A8A to 0xFF140C22)
    val p = pal[abs(s.hashCode()) % pal.size]
    return Color(p.first) to Color(p.second)
}

/** Carátula: la de TMDB, la de tu carpeta (poster.jpg) o una dibujada con el título. */
@Composable
fun Poster(item: LibItem, modifier: Modifier, titleSize: Int = 16) {
    val m = Tmdb.of(item)
    val img: File? = m?.poster?.takeIf { it.isNotEmpty() }?.let { File(it) } ?: item.localPoster
    val (c1, c2) = tint(item.title)
    Box(modifier.background(Brush.linearGradient(listOf(c1, c2)))) {
        if (img == null) {
            Text(item.title, style = T.h2.copy(fontSize = titleSize.sp, fontWeight = FontWeight.ExtraBold, lineHeight = (titleSize + 3).sp),
                maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
        } else AsyncImage(model = img, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun PosterCard(item: LibItem, w: Dp) {
    val h = w * 1.5f
    Column(Modifier.width(w)) {
        TvCard(onClick = { Nav.go(Screen.Detail(item.id)) }, modifier = Modifier.width(w).height(h), shape = RoundedCornerShape(10.dp), focusScale = 1.07f) { _ ->
            Poster(item, Modifier.fillMaxSize())
            val dl = item.source == Source.DOWNLOADED
            Box(Modifier.align(Alignment.TopStart).padding(7.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xCC07090F)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                Text(if (item.kind == Kind.SHOW) "${item.files.size} EP." else if (dl) "DESCARGADO" else "MI DISCO",
                    style = T.tiny.copy(fontSize = 9.sp, color = if (dl) C.ok else Color(0xFF3DDCFF)))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(listOfNotNull(item.year?.toString(), item.tags.firstOrNull()).joinToString(" · ").ifEmpty { item.title },
            style = T.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ContinueCard(item: LibItem, v: VFile, w: Dp) {
    val pos = App.prefs.position(v.path)
    Column(Modifier.width(w)) {
        TvCard(onClick = { App.playFile(v.path, item.title) }, modifier = Modifier.width(w).height(w * 0.56f), shape = RoundedCornerShape(12.dp), focusScale = 1.05f) { _ ->
            val m = Tmdb.of(item)
            val back = m?.backdrop?.takeIf { it.isNotEmpty() }?.let { File(it) }
            if (back != null) AsyncImage(model = back, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Poster(item, Modifier.fillMaxSize(), 15)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
            Text(if (item.kind == Kind.SHOW) "${item.title} · T${v.season} E${v.episode}" else item.title,
                style = T.title.copy(fontWeight = FontWeight.ExtraBold), maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 14.dp))
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color(0x88000000))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(App.prefs.progress(v.path)).background(C.accent))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Visto hasta ${fmtMs(pos)}", style = T.small)
    }
}

fun fmtMs(ms: Long): String {
    val s = ms / 1000; val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
