package com.superflix.app.tv.ui.screens

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TvOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C as MC
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import coil.compose.AsyncImage
import com.superflix.app.tv.App
import com.superflix.app.tv.data.Kind
import com.superflix.app.tv.ui.Nav
import com.superflix.app.tv.ui.Overlay
import com.superflix.app.tv.ui.components.LiveDot
import com.superflix.app.tv.ui.components.Logo
import com.superflix.app.tv.ui.components.Pill
import com.superflix.app.tv.ui.components.ProgressLine
import com.superflix.app.tv.ui.components.Ticker
import com.superflix.app.tv.ui.components.Toast
import com.superflix.app.tv.ui.components.TvCard
import com.superflix.app.tv.ui.components.fmtTime
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.Display
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.delay
import java.util.Date

private fun digitOf(code: Int): Int? = if (code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) code - KeyEvent.KEYCODE_0
else if (code in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9) code - KeyEvent.KEYCODE_NUMPAD_0 else null

// ======================= TV EN DIRECTO =======================
@Composable
fun LivePlayerScreen(o: Overlay.Live) {
    val pm = App.player
    var list by remember { mutableStateOf(o.list) }
    var idx by remember { mutableIntStateOf(list.indexOfFirst { it.id == o.startId }.coerceAtLeast(0)) }
    var infoStamp by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var info by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf(false) }
    var digits by remember { mutableStateOf("") }
    val root = remember { FocusRequester() }
    val current = list.getOrNull(idx)

    var okDown by remember { mutableStateOf(false) }
    var okLong by remember { mutableStateOf(false) }

    fun showInfo() { info = true; infoStamp = System.currentTimeMillis() }
    fun go(i: Int) {
        if (list.isEmpty()) return
        // Sin dar la vuelta: al llegar al principio o al final de la lista, se avisa.
        if (i < 0) { Toast.show("Es el primer canal de la lista"); return }
        if (i >= list.size) { Toast.show("Es el último canal de la lista"); return }
        idx = i
        Nav.liveFocusId = list[idx].id
        pm.playChannel(list[idx]); showInfo()
    }
    /** Vuelve al canal que se estaba viendo antes (mantener OK). */
    fun previous() {
        val id = App.prefs.recents.getOrNull(1) ?: run { Toast.show("Aún no hay canal anterior"); return }
        val j = list.indexOfFirst { it.id == id }
        if (j >= 0) { go(j); return }
        val all = App.channels.visible()
        val k = all.indexOfFirst { it.id == id }
        if (k >= 0) { list = all; go(k) } else Toast.show("El canal anterior ya no está disponible")
    }

    LaunchedEffect(infoStamp) { delay(5500); info = false }
    LaunchedEffect(digits) {
        if (digits.isEmpty()) return@LaunchedEffect
        delay(1500)
        val n = digits.toIntOrNull() ?: 0
        val target = list.indexOfFirst { it.number == n }
        if (target >= 0) go(target) else {
            val all = App.channels.visible()
            val j = all.indexOfFirst { it.number == n }
            if (j >= 0) { list = all; go(j) } else Toast.show("No existe el canal $n")
        }
        digits = ""
    }
    LaunchedEffect(panel) { if (!panel) { delay(60); try { root.requestFocus() } catch (_: Exception) { } } }
    BackHandler(panel) { panel = false }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(root)
            .onKeyEvent { e ->
                if (panel) return@onKeyEvent false
                val k = e.nativeKeyEvent
                // OK: pulsación corta = información / lista de canales (o reintentar si hay error); mantener = canal anterior.
                if (k.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || k.keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (e.type == KeyEventType.KeyDown) {
                        if (k.repeatCount == 0) { okDown = true; okLong = false }
                        else if (okDown && !okLong && (k.isLongPress || k.repeatCount >= 6)) { okLong = true; previous() }
                    } else if (e.type == KeyEventType.KeyUp) {
                        if (okDown && !okLong) { if (pm.error != null) pm.retry() else if (info) panel = true else showInfo() }
                        okDown = false; okLong = false
                    }
                    return@onKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (k.repeatCount > 0 && k.keyCode != KeyEvent.KEYCODE_DPAD_UP && k.keyCode != KeyEvent.KEYCODE_DPAD_DOWN) return@onKeyEvent true
                digitOf(k.keyCode)?.let { d -> digits = (digits + d).takeLast(4); return@onKeyEvent true }
                when (k.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_DOWN -> { if (k.repeatCount % 4 == 0) go(idx - 1); true }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_UP -> { if (k.repeatCount % 4 == 0) go(idx + 1); true }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_TV_INPUT -> { panel = true; true }
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_INFO -> { showInfo(); true }
                    KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BOOKMARK -> {
                        current?.let { App.prefs.toggleFavorite(it.id); Toast.show(com.superflix.app.tv.ui.components.favMsg(it)) }; true
                    }
                    KeyEvent.KEYCODE_LAST_CHANNEL -> { previous(); true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        VideoSurface(Modifier.fillMaxSize())
        if ((pm.buffering || pm.status.isNotEmpty()) && pm.error == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = C.accent, modifier = Modifier.size(44.dp))
                if (pm.status.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Text(pm.status, style = T.title) }
            }
        }
        pm.error?.let { err ->
            Column(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(18.dp)).background(C.scrim).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Rounded.TvOff, null, tint = C.warn, modifier = Modifier.size(42.dp))
                Spacer(Modifier.height(10.dp))
                Text(err, style = T.h2)
                Text("Pulsa OK para reintentar o usa ↑ ↓ para cambiar de canal.", style = T.body)
            }
        }
        if (digits.isNotEmpty()) {
            Text(digits, style = T.hero.copy(fontSize = 64.sp, color = C.accent), modifier = Modifier.align(Alignment.TopEnd).padding(40.dp))
        }
        AnimatedVisibility(info && !panel && current != null, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }, modifier = Modifier.align(Alignment.BottomCenter)) {
            current?.let { LiveInfoBar(it) }
        }
        AnimatedVisibility(panel, enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut(), modifier = Modifier.align(Alignment.CenterStart)) {
            ChannelPanel(list, idx) { i -> go(i); panel = false }
        }
    }
}

@Composable
private fun LiveInfoBar(c: com.superflix.app.tv.data.Channel) {
    val (now, next) = App.epg.nowNext(c, Ticker.now)
    val h = App.player.video.videoFormat?.height ?: 0
    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, C.bg.copy(alpha = 0.96f))))) {
        Row(Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 60.dp, bottom = 34.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${c.number}", style = T.hero.copy(fontSize = 46.sp, color = C.accent))
            Spacer(Modifier.width(20.dp))
            Box(Modifier.size(width = 150.dp, height = 88.dp).clip(RoundedCornerShape(14.dp)).background(C.panel), contentAlignment = Alignment.Center) {
                Logo(c.logo, c.name, Modifier.fillMaxSize().padding(12.dp), textSize = 22)
            }
            Spacer(Modifier.width(22.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiveDot(); Spacer(Modifier.width(8.dp))
                    Text(c.name, style = T.h1, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                    Spacer(Modifier.width(12.dp))
                    if (h > 0) { Pill(if (h >= 2000) "4K" else if (h >= 1000) "FULL HD" else if (h >= 700) "HD" else "SD", C.ok); Spacer(Modifier.width(6.dp)) }
                    Pill(App.channels.sourceName(c.sources.firstOrNull() ?: c.sourceId))
                    if (c.id in App.prefs.favorites) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Star, null, tint = C.warn, modifier = Modifier.size(18.dp)) }
                }
                Spacer(Modifier.height(6.dp))
                if (now != null) {
                    Text("${hm.format(Date(now.start))} – ${hm.format(Date(now.stop))}   ${now.title}", style = T.title.copy(fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    ProgressLine((Ticker.now - now.start).toFloat() / (now.stop - now.start).coerceAtLeast(1), Modifier.fillMaxWidth(0.7f))
                    if (next != null) { Spacer(Modifier.height(6.dp)); Text("Después · ${hm.format(Date(next.start))}  ${next.title}", style = T.small, maxLines = 1) }
                } else Text(c.category, style = T.body)
                Spacer(Modifier.height(8.dp))
                Text("↑↓ cambiar canal · ← lista · mantén OK: canal anterior · números: ir directo · MENÚ: favorito", style = T.small.copy(color = C.dim, fontSize = 11.sp))
            }
            Text(hm.format(Date(Ticker.now)), style = T.h1.copy(fontFamily = Display))
        }
    }
}

@Composable
private fun ChannelPanel(list: List<com.superflix.app.tv.data.Channel>, current: Int, onPick: (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (current - 4).coerceAtLeast(0))
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); try { fr.requestFocus() } catch (_: Exception) { } }
    Box(Modifier.fillMaxHeight().width(440.dp).background(Brush.horizontalGradient(listOf(C.bg.copy(alpha = 0.97f), C.bg.copy(alpha = 0.85f), Color.Transparent)))) {
        LazyColumn(state = state, contentPadding = PaddingValues(start = 24.dp, end = 40.dp, top = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            itemsIndexed(list, key = { _, c -> c.id }) { i, c ->
                ChannelRow(c, onClick = { onPick(i) }, onFocus = {}, focusRequester = if (i == current) fr else null, playing = i == current)
            }
        }
    }
}

// ======================= DISCO: PELÍCULAS Y SERIES =======================
@Composable
fun LocalPlayerScreen(o: Overlay.Local) {
    val pm = App.player
    val v = pm.video
    val f = pm.local
    var controls by remember { mutableStateOf(true) }
    var stamp by remember { mutableLongStateOf(0L) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var tracks by remember { mutableStateOf(false) }
    val root = remember { FocusRequester() }

    fun show() { controls = true; stamp = System.currentTimeMillis() }
    fun seek(d: Long) { v.seekTo((v.currentPosition + d).coerceIn(0, v.duration.coerceAtLeast(0))); pos = v.currentPosition; show() }

    LaunchedEffect(stamp) { delay(4500); if (v.isPlaying) controls = false }
    LaunchedEffect(Unit) {
        var n = 0
        while (true) {
            pos = v.currentPosition; dur = v.duration.coerceAtLeast(0)
            if (++n % 20 == 0) pm.saveLocalPosition()
            delay(500)
        }
    }
    LaunchedEffect(tracks) { if (!tracks) { delay(60); try { root.requestFocus() } catch (_: Exception) { } } }
    DisposableEffect(Unit) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) { if (!pm.nextLocal()) { App.prefs.saveResume(f?.key ?: "", "", 0, 1); Nav.pop() } }
            }
        }
        v.addListener(l)
        onDispose { v.removeListener(l) }
    }
    BackHandler(tracks) { tracks = false }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(root)
            .onKeyEvent { e ->
                if (tracks || e.type != KeyEventType.KeyDown) return@onKeyEvent false
                val k = e.nativeKeyEvent
                val step = if (k.repeatCount > 3) 30_000L else 10_000L
                when (k.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                        if (k.repeatCount == 0) { if (v.isPlaying) v.pause() else v.play(); show() }; true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY -> { v.play(); show(); true }
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> { v.pause(); show(); true }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { seek(-step); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seek(step); true }
                    KeyEvent.KEYCODE_DPAD_UP -> { show(); true }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_CAPTIONS -> { if (k.repeatCount == 0) tracks = true; true }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> { pm.nextLocal(); show(); true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        VideoSurface(Modifier.fillMaxSize())
        if (pm.buffering) CircularProgressIndicator(color = C.accent, modifier = Modifier.align(Alignment.Center).size(44.dp))
        pm.error?.let { Text(it, style = T.h2.copy(color = C.warn), modifier = Modifier.align(Alignment.Center)) }
        AnimatedVisibility(controls && !tracks, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(140.dp).background(Brush.verticalGradient(listOf(C.bg.copy(alpha = 0.9f), Color.Transparent))))
                Column(Modifier.padding(start = 48.dp, top = 30.dp)) {
                    Text(if (f?.kind == Kind.EPISODE) (f.show ?: "") else (f?.title ?: ""), style = T.h1)
                    if (f?.kind == Kind.EPISODE) Text("Temporada ${f.season} · Episodio ${f.episode} · ${f.title}", style = T.title.copy(color = C.accent))
                    else f?.year?.let { Text("$it", style = T.title.copy(color = C.accent)) }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, C.bg.copy(alpha = 0.95f)))).padding(horizontal = 48.dp, vertical = 30.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (pm.videoPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = C.text, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(fmtTime(pos), style = T.title)
                        Spacer(Modifier.width(14.dp))
                        ProgressLine(if (dur > 0) pos.toFloat() / dur else 0f, Modifier.weight(1f).height(5.dp))
                        Spacer(Modifier.width(14.dp))
                        Text("-" + fmtTime((dur - pos).coerceAtLeast(0)), style = T.title)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("OK pausa · ←→ retroceder/avanzar (mantén para ir más rápido) · ↓ audio y subtítulos", style = T.small.copy(color = C.dim))
                }
            }
        }
        if (tracks) TrackMenu { tracks = false }
    }
}

@Composable
private fun TrackMenu(close: () -> Unit) {
    val v = App.player.video
    data class Opt(val label: String, val selected: Boolean, val apply: () -> Unit)
    val opts = ArrayList<Pair<String, List<Opt>>>()
    val groups = v.currentTracks.groups
    fun lang(code: String?): String = if (code == null || code == "und") "" else java.util.Locale(code).getDisplayLanguage(java.util.Locale("es", "ES")).replaceFirstChar { it.uppercase() }
    for (type in listOf(MC.TRACK_TYPE_AUDIO, MC.TRACK_TYPE_TEXT)) {
        val l = ArrayList<Opt>()
        if (type == MC.TRACK_TYPE_TEXT) {
            val off = v.trackSelectionParameters.disabledTrackTypes.contains(MC.TRACK_TYPE_TEXT)
            l += Opt("Sin subtítulos", off) { v.trackSelectionParameters = v.trackSelectionParameters.buildUpon().setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, true).build() }
        }
        groups.filter { it.type == type }.forEach { g ->
            for (i in 0 until g.length) {
                val fmt = g.getTrackFormat(i)
                val name = listOfNotNull(fmt.label, lang(fmt.language).ifBlank { null }, fmt.channelCount.takeIf { it > 2 }?.let { "$it canales" }).distinct().joinToString(" · ").ifBlank { "Pista ${i + 1}" }
                l += Opt(name, g.isTrackSelected(i)) {
                    v.trackSelectionParameters = v.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(type, false)
                        .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                }
            }
        }
        opts += (if (type == MC.TRACK_TYPE_AUDIO) "Audio" else "Subtítulos") to l
    }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); try { fr.requestFocus() } catch (_: Exception) { } }
    Box(Modifier.fillMaxSize().background(C.scrim), contentAlignment = Alignment.CenterEnd) {
        LazyColumn(
            Modifier.fillMaxHeight().width(420.dp).background(C.panel),
            contentPadding = PaddingValues(26.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            var first = true
            opts.forEach { (title, list) ->
                item(title) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) {
                        Icon(Icons.Rounded.Subtitles, null, tint = C.accent, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(title, style = T.h2)
                    }
                }
                if (list.isEmpty()) item(title + "e") { Text("No hay opciones", style = T.body) }
                list.forEachIndexed { i, opt ->
                    val req = if (first) fr else null
                    first = false
                    item(title + i) {
                        TvCard(onClick = { opt.apply(); close() }, focusRequester = req, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(10.dp), focusScale = 1.02f, glow = false) { f ->
                            Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(opt.label, style = T.title.copy(color = if (opt.selected) C.accent else C.text), modifier = Modifier.weight(1f), maxLines = 1)
                                if (opt.selected) Pill("ACTIVO")
                            }
                        }
                    }
                }
            }
        }
    }
}

// ======================= FOTOS =======================
@Composable
fun PhotoViewerScreen(o: Overlay.Photos) {
    var i by remember { mutableIntStateOf(o.index) }
    var slideshow by remember { mutableStateOf(false) }
    val root = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); try { root.requestFocus() } catch (_: Exception) { } }
    LaunchedEffect(slideshow, i) { if (slideshow) { delay(5000); i = (i + 1) % o.list.size } }
    val f = o.list.getOrNull(i)
    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(root).onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (e.nativeKeyEvent.keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> { i = (i + 1) % o.list.size; true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { i = (i - 1 + o.list.size) % o.list.size; true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { slideshow = !slideshow; Toast.show(if (slideshow) "Presentación activada" else "Presentación detenida"); true }
                else -> false
            }
        }.focusable(),
    ) {
        if (f != null) AsyncImage(f.uri, f.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        Text("${o.title} · ${i + 1}/${o.list.size}   ←→ pasar · OK presentación", style = T.small, modifier = Modifier.align(Alignment.BottomCenter).padding(18.dp).clip(RoundedCornerShape(20.dp)).background(C.scrim).padding(horizontal = 16.dp, vertical = 8.dp))
    }
}
