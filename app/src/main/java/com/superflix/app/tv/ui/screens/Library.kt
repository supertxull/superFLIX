package com.superflix.app.tv.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.superflix.app.tv.App
import com.superflix.app.tv.data.MediaFile
import com.superflix.app.tv.ui.Nav
import com.superflix.app.tv.ui.Overlay
import com.superflix.app.tv.ui.components.AlbumCard
import com.superflix.app.tv.ui.components.EmptyState
import com.superflix.app.tv.ui.components.IconButtonTv
import com.superflix.app.tv.ui.components.Logo
import com.superflix.app.tv.ui.components.Pill
import com.superflix.app.tv.ui.components.PosterCard
import com.superflix.app.tv.ui.components.ProgressLine
import com.superflix.app.tv.ui.components.Toast
import com.superflix.app.tv.ui.components.TvCard
import com.superflix.app.tv.ui.components.fmtSize
import com.superflix.app.tv.ui.components.fmtTime
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** [fixedTab]: 2 = solo música, 3 = solo fotos (dentro de la Biblioteca de superFLIX). */
@Composable
fun LibraryScreen(fixedTab: Int = -1) {
    if (fixedTab >= 0 && Nav.libraryTab != fixedTab) Nav.libraryTab = fixedTab
    val lib = App.library
    var granted by remember { androidx.compose.runtime.mutableStateOf(lib.hasPermission()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = lib.hasPermission()
        if (granted) App.scope.launch { lib.scan() }
    }
    if (!granted) {
        EmptyState(
            Icons.Rounded.Usb, "Conecta tu disco duro",
            "superFLIX necesita permiso para leer tus vídeos, música y fotos. Después ordenará automáticamente películas, series por temporadas, álbumes y fotos.",
        ) { IconButtonTv(Icons.Rounded.FolderOpen, "Dar permiso", onClick = { launcher.launch(lib.permissions()) }, accent = true) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            while (!granted) { kotlinx.coroutines.delay(1500); if (lib.hasPermission()) { granted = true; lib.scan() } }
        }
        return
    }
    val tabs = listOf(
        "Películas" to lib.movies.size, "Series" to lib.shows.size, "Música" to lib.albums.size,
        "Fotos" to lib.photos.values.sumOf { it.size }, "Otros vídeos" to lib.videos.size,
    )
    Column(Modifier.fillMaxSize().padding(start = if (fixedTab >= 0) 0.dp else 36.dp, end = if (fixedTab >= 0) 0.dp else 36.dp, top = 6.dp)) {
        if (fixedTab < 0) Row(verticalAlignment = Alignment.CenterVertically) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) {
                itemsIndexed(tabs) { i, (label, n) ->
                    val sel = Nav.libraryTab == i
                    TvCard(onClick = { Nav.libraryTab = i }, onFocus = { Nav.libraryTab = i }, shape = RoundedCornerShape(20.dp), modifier = Modifier.height(38.dp), glow = false, focusScale = 1.04f,
                        bg = if (sel) C.accentDeep else C.panel, focusedBg = C.text) { f ->
                        Row(Modifier.fillMaxHeight().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, style = T.title.copy(fontSize = 13.sp, color = if (f) C.bg else C.text))
                            Spacer(Modifier.width(6.dp))
                            Text("$n", style = T.small.copy(color = if (f) C.bg else C.accent))
                        }
                    }
                }
            }
            lib.drives.filter { it.removable }.take(2).forEach { d ->
                Row(Modifier.padding(start = 10.dp).clip(RoundedCornerShape(20.dp)).background(C.panel).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Usb, null, tint = C.ok, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                    Text(d.name + if (d.total > 0) " · ${fmtSize(d.free)} libres" else "", style = T.small, maxLines = 1)
                }
            }
            Spacer(Modifier.width(10.dp))
            val ctx = LocalContext.current
            if (needsAllFiles()) { IconButtonTv(Icons.Rounded.Usb, "Acceso completo", onClick = { requestAllFiles(ctx) }); Spacer(Modifier.width(8.dp)) }
            IconButtonTv(Icons.Rounded.Refresh, if (lib.scanning) "Leyendo…" else "Releer disco", onClick = {
                Toast.show("Buscando contenido nuevo…")
                lib.rescanDisks { App.scope.launch { delay(3000); lib.scan() } }
            })
        }
        Spacer(Modifier.height(10.dp))
        if (lib.scanning && lib.movies.isEmpty() && lib.shows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = C.accent) }
            return@Column
        }
        when (Nav.libraryTab) {
            0 -> if (lib.movies.isEmpty()) NoContent("películas") else MediaGrid(lib.movies) { Nav.openLocal(listOf(it), 0) }
            1 -> if (lib.shows.isEmpty()) NoContent("series") else LetterGrid(lib.shows, key = { it.name }, title = { it.name }, header = { ResumeRow(episodes = true) }) { s, fr ->
                PosterCard(s.name, "${s.seasons.size} temp. · ${s.episodes.size} episodios", s.poster, s.episodes.first().uri, onClick = { Nav.openShow(s) }, focusRequester = fr)
            }
            2 -> if (lib.albums.isEmpty()) NoContent("música") else Column {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    IconButtonTv(Icons.Rounded.Shuffle, "Todo aleatorio (${lib.songs.size})", onClick = { App.player.playSongs(lib.songs, 0, shuffle = true) }, accent = true)
                }
                LazyVerticalGrid(GridCells.Adaptive(140.dp), contentPadding = gridPad, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(lib.albums, key = { it.name + "|" + it.artist }) { a -> AlbumCard(a.name, "${a.artist} · ${a.tracks.size}", a.art, onClick = { Nav.push(Overlay.AlbumDetail(a)) }) }
                }
            }
            3 -> if (lib.photos.isEmpty()) NoContent("fotos") else LazyVerticalGrid(GridCells.Adaptive(170.dp), contentPadding = gridPad, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(lib.photos.entries.toList(), key = { it.key }) { (folder, list) ->
                    TvCard(onClick = { Nav.push(Overlay.Photos(folder, list, 0)) }, modifier = Modifier.width(170.dp).height(150.dp)) { f ->
                        AsyncImage(list.first().uri, folder, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(C.scrim).padding(8.dp)) {
                            Text(folder, style = T.title.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${list.size} fotos", style = T.small.copy(fontSize = 11.sp, color = if (f) C.accent else C.dim))
                        }
                    }
                }
            }
            else -> if (lib.videos.isEmpty()) NoContent("vídeos") else MediaGrid(lib.videos) { f -> Nav.openLocal(lib.videos, lib.videos.indexOf(f)) }
        }
    }
}

private val gridPad = PaddingValues(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 60.dp)

@Composable
private fun NoContent(what: String) {
    val ctx = LocalContext.current
    EmptyState(
        Icons.Rounded.FolderOpen, "No encuentro $what",
        "Conecta el disco por USB y pulsa «Releer disco». Si sigue sin aparecer, pulsa «Acceso completo al disco» y activa el permiso para superFLIX.",
    ) { if (needsAllFiles()) IconButtonTv(Icons.Rounded.Usb, "Acceso completo al disco", onClick = { requestAllFiles(ctx) }, accent = true) }
}

fun needsAllFiles(): Boolean = android.os.Build.VERSION.SDK_INT >= 30 && !App.library.hasAllFiles()

/** Abre el ajuste de Android "Acceso a todos los archivos" (si la TV Box lo tiene). */
fun requestAllFiles(ctx: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT < 30) return
    val pkg = android.net.Uri.parse("package:${ctx.packageName}")
    val tries = listOf(
        android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg),
        android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg),
    )
    for (i in tries) {
        try { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); Toast.show("Activa el permiso para superFLIX y vuelve con ATRÁS"); return } catch (_: Exception) { }
    }
    Toast.show("Esta TV Box no permite dar acceso completo; usaré el índice de Android")
}

@Composable
private fun MediaGrid(list: List<MediaFile>, onClick: (MediaFile) -> Unit) {
    LetterGrid(list, key = { it.key }, title = { it.title }, header = { ResumeRow(episodes = false) }) { f, fr ->
        val r = App.prefs.resume.firstOrNull { it.uri == f.key }
        PosterCard(
            f.title, listOfNotNull(f.year?.toString(), if (f.duration > 0) fmtTime(f.duration) else null).joinToString(" · ").ifBlank { null },
            f.poster, f.uri, onClick = { onClick(f) }, progress = r?.let { it.position.toFloat() / it.duration.coerceAtLeast(1) },
            focusRequester = fr,
        )
    }
}

/** Primera letra para el índice: sin tildes, en mayúscula; números y símbolos van a «#». */
private fun initialOf(t: String): Char {
    val c = com.superflix.app.tv.data.Cat.norm(t.trim().removePrefix("el ").removePrefix("El ")).firstOrNull()?.uppercaseChar() ?: '#'
    return if (c in 'A'..'Z') c else '#'
}

/**
 * Cuadrícula con barra de letras encima: al pulsar una letra salta a lo que empieza por ella.
 * En la cabecera (que se desplaza con la cuadrícula) va "Seguir viendo".
 */
@Composable
private fun <T> LetterGrid(
    list: List<T>, key: (T) -> String, title: (T) -> String,
    header: @Composable () -> Unit,
    card: @Composable (T, androidx.compose.ui.focus.FocusRequester?) -> Unit,
) {
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var target by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
    val initials = remember(list) { list.map { initialOf(title(it)) } }
    val letters = remember(initials) { initials.distinct().sortedBy { if (it == '#') ' ' else it } }
    LaunchedEffect(target) {
        if (target >= 0) { delay(120); try { fr.requestFocus() } catch (_: Exception) { } }
    }
    Column {
        if (list.size > 20 && letters.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
                items(letters) { l ->
                    TvCard(
                        onClick = {
                            val idx = initials.indexOf(l)
                            if (idx >= 0) scope.launch { gridState.scrollToItem(idx + 1); target = -1; target = idx }
                        },
                        shape = RoundedCornerShape(10.dp), glow = false, focusScale = 1.12f, focusedBg = C.accent,
                        modifier = Modifier.size(width = 34.dp, height = 34.dp),
                    ) { f -> Text("$l", style = T.title.copy(color = if (f) C.bg else C.text), modifier = Modifier.align(Alignment.Center)) }
                }
            }
        }
        LazyVerticalGrid(
            GridCells.Adaptive(128.dp), state = gridState, contentPadding = gridPad,
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "header", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { header() }
            itemsIndexed(list, key = { _, it -> key(it) }) { i, it -> card(it, if (i == target) fr else null) }
        }
    }
}

/** "Seguir viendo" de Mi disco: lo que dejaste a medias (películas o capítulos). */
@Composable
private fun ResumeRow(episodes: Boolean) {
    val entries = App.prefs.resume.mapNotNull { r -> findLocal(r.uri)?.let { it to r } }
        .filter { (f, _) -> (f.kind == com.superflix.app.tv.data.Kind.EPISODE) == episodes }
        .take(15)
    if (entries.isEmpty()) return
    Column(Modifier.padding(bottom = 8.dp)) {
        Text("Seguir viendo", style = T.h2, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
            items(entries, key = { it.second.uri }) { (f, r) ->
                PosterCard(
                    if (episodes) f.show ?: f.title else f.title,
                    if (episodes) "T${f.season} · E${f.episode} · quedan ${fmtTime(r.duration - r.position)}" else "Quedan ${fmtTime(r.duration - r.position)}",
                    f.poster, f.uri, width = 112, progress = r.position.toFloat() / r.duration.coerceAtLeast(1),
                    onClick = { openLocalFile(f) },
                )
            }
        }
    }
}

// ---------------- Ficha de serie ----------------
@Composable
fun ShowDetailScreen(o: Overlay.ShowDetail) {
    val show = App.library.shows.firstOrNull { it.name == o.showName } ?: run {
        LaunchedEffect(Unit) { Nav.pop() }
        return
    }
    var season by remember { mutableIntStateOf(show.seasons.first()) }
    val eps = show.episodes.filter { it.season == season }
    val ctx = LocalContext.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); try { first.requestFocus() } catch (_: Exception) { } }
    Row(Modifier.fillMaxSize().padding(40.dp)) {
        Column(Modifier.width(240.dp)) {
            Box(Modifier.width(220.dp).height(330.dp).clip(RoundedCornerShape(16.dp)).background(C.panel)) {
                AsyncImage(show.poster ?: com.superflix.app.tv.ui.components.rememberThumb(show.episodes.first().uri), show.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(14.dp))
            Text(show.name, style = T.h1, maxLines = 3)
            Text("${show.seasons.size} temporadas · ${show.episodes.size} episodios", style = T.body)
        }
        Spacer(Modifier.width(30.dp))
        Column(Modifier.weight(1f)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
                items(show.seasons) { s ->
                    TvCard(onClick = { season = s }, onFocus = { season = s }, shape = RoundedCornerShape(20.dp), modifier = Modifier.height(38.dp), glow = false,
                        bg = if (s == season) C.accentDeep else C.panel, focusedBg = C.text) { f ->
                        Text("Temporada $s", style = T.title.copy(color = if (f) C.bg else C.text), modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
                itemsIndexed(eps, key = { _, e -> e.key }) { i, e ->
                    val r = App.prefs.resume.firstOrNull { it.uri == e.key }
                    TvCard(onClick = { Nav.openLocal(eps, i) }, focusRequester = if (i == 0) first else null, modifier = Modifier.fillMaxWidth().height(84.dp), focusScale = 1.02f, glow = false) { f ->
                        Row(Modifier.fillMaxSize().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(8.dp)).background(C.bg2)) {
                                AsyncImage(com.superflix.app.tv.ui.components.rememberThumb(e.uri), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                if (f) Icon(Icons.Rounded.PlayArrow, null, tint = C.text, modifier = Modifier.align(Alignment.Center).size(32.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${e.episode}. ${e.title}", style = T.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (e.duration > 0) fmtTime(e.duration) else e.fileName, style = T.small, maxLines = 1)
                                if (r != null) { Spacer(Modifier.height(4.dp)); ProgressLine(r.position.toFloat() / r.duration.coerceAtLeast(1), Modifier.fillMaxWidth(0.6f)) }
                            }
                            if (r != null) Pill("A MEDIAS")
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Ficha de álbum ----------------
@Composable
fun AlbumDetailScreen(o: Overlay.AlbumDetail) {
    val a = o.album
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); try { first.requestFocus() } catch (_: Exception) { } }
    Row(Modifier.fillMaxSize().padding(40.dp)) {
        Column(Modifier.width(260.dp)) {
            Box(Modifier.size(240.dp).clip(RoundedCornerShape(16.dp)).background(C.panel)) {
                Logo(null, a.name, Modifier.fillMaxSize(), textSize = 40)
                if (a.art != null) AsyncImage(a.art, a.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(14.dp))
            Text(a.name, style = T.h1, maxLines = 3)
            Text(a.artist, style = T.title.copy(color = C.accent))
            Spacer(Modifier.height(16.dp))
            IconButtonTv(Icons.Rounded.PlayArrow, "Reproducir", onClick = { App.player.playSongs(a.tracks, 0) }, accent = true, focusRequester = first)
            Spacer(Modifier.height(8.dp))
            IconButtonTv(Icons.Rounded.Shuffle, "Aleatorio", onClick = { App.player.playSongs(a.tracks, 0, shuffle = true) })
        }
        Spacer(Modifier.width(30.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(4.dp)) {
            itemsIndexed(a.tracks, key = { _, t -> t.key }) { i, t ->
                val playing = App.player.currentSong?.key == t.key
                TvCard(onClick = { App.player.playSongs(a.tracks, i) }, modifier = Modifier.fillMaxWidth().height(52.dp), focusScale = 1.02f, glow = false, bg = if (playing) C.accentDeep else C.panel) { f ->
                    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${if (t.track > 0) t.track else i + 1}", style = T.number, modifier = Modifier.width(34.dp))
                        Text(t.title, style = T.title.copy(color = if (playing) C.accent else C.text), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(fmtTime(t.duration), style = T.small)
                    }
                }
            }
        }
    }
}
