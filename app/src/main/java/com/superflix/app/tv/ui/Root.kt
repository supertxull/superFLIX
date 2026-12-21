package com.superflix.app.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.superflix.app.tv.App
import com.superflix.app.tv.ui.components.EqBars
import com.superflix.app.tv.ui.components.Logo
import com.superflix.app.tv.ui.components.Ticker
import com.superflix.app.tv.ui.components.Toast
import com.superflix.app.tv.ui.components.ToastHost
import com.superflix.app.tv.ui.components.TvCard
import com.superflix.app.tv.ui.screens.AlbumDetailScreen
import com.superflix.app.tv.ui.screens.HomeScreen
import com.superflix.app.tv.ui.screens.LibraryScreen
import com.superflix.app.tv.ui.screens.LivePlayerScreen
import com.superflix.app.tv.ui.screens.LiveScreen
import com.superflix.app.tv.ui.screens.LocalPlayerScreen
import com.superflix.app.tv.ui.screens.MusicScreen
import com.superflix.app.tv.ui.screens.NowPlayingScreen
import com.superflix.app.tv.ui.screens.PhotoViewerScreen
import com.superflix.app.tv.ui.screens.PlatformsScreen
import com.superflix.app.tv.ui.screens.RadioScreen
import com.superflix.app.tv.ui.screens.SearchScreen
import com.superflix.app.tv.ui.screens.SettingsScreen
import com.superflix.app.tv.ui.screens.ShowDetailScreen
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.Display
import com.superflix.app.tv.ui.theme.Inter
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val tabFocus = Tab.entries.associateWith { FocusRequester() }

fun focusTab(tab: Tab = Nav.tab) { try { tabFocus[tab]?.requestFocus() } catch (_: Exception) { } }

/** Arranque de la parte de TV: listas, radio, guía, música y fotos, y que el vídeo pare al salir. */
@Composable
fun TvBoot() {
    LaunchedEffect(Unit) {
        // Arranque: listas (primero caché, luego red), radio, guía, comprobación de canales y actualizaciones.
        // "Abrir el último canal": en cuanto están los canales guardados (sin esperar a internet), y respetando el PIN.
        if (App.prefs.startLast) App.prefs.lastChannel?.let { id ->
            App.scope.launch {
                kotlinx.coroutines.withTimeoutOrNull(25_000) {
                    androidx.compose.runtime.snapshotFlow { App.channels.visible().isNotEmpty() }.first { it }
                }
                App.channels.visible().firstOrNull { it.id == id }?.let { c -> if (Nav.top == null) Nav.openChannelInCategory(c) }
            }
        }
        App.scope.launch {
            App.channels.load()
            launch { delay(5_000); App.radio.load() }
            launch { App.epg.load(App.channels.epgUrls, App.channels.channels) }
            if (System.currentTimeMillis() - App.prefs.lastHealthCheck > 48 * 3600_000L) {
                // Espera unos minutos para no cargar la red justo al encender.
                delay(180_000); App.health.checkAll(App.channels.channels)
            }
        }
        // Arranque escalonado: primero la portada; música y fotos unos segundos después
        App.scope.launch { delay(6_000); App.library.scan() }
        while (true) { Ticker.now = System.currentTimeMillis(); delay(20_000) }
    }

    val top = Nav.top
    // La imagen solo se reproduce cuando hay una pantalla de vídeo a la vista.
    LaunchedEffect(top, Nav.tab) {
        if (top !is Overlay.Live && top !is Overlay.Local && Nav.tab != Tab.LIVE) App.player.stopVideo()
    }
    LaunchedEffect(Nav.returnFocus) {
        if (Nav.returnFocus > 0 && Nav.top == null && com.superflix.app.tv.ui.components.Parental.request == null) {
            delay(150)
            if (Nav.tab != Tab.LIVE) { Nav.liveHandledReturn = Nav.returnFocus; focusTab() }
        }
    }
}

@Composable
fun NowPlayingBar() {
    val pm = App.player
    val r = pm.radio
    val song = pm.currentSong
    val title = r?.name ?: song?.title ?: ""
    val sub = if (r != null) (pm.radioTitle ?: "Radio en directo") else listOfNotNull(song?.artist, song?.album).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().background(C.panel).padding(horizontal = 36.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(C.raised), contentAlignment = Alignment.Center) {
            if (r != null) Logo(r.logo, r.name, Modifier.fillMaxSize().padding(4.dp), textSize = 12)
            else coil.compose.AsyncImage(song?.art, null, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(14.dp))
        EqBars(pm.audioPlaying)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = T.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = T.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TvCard(onClick = { Nav.push(Overlay.NowPlaying) }, shape = RoundedCornerShape(20.dp), modifier = Modifier.height(38.dp), glow = false, focusedBg = C.accent) { f ->
            Text("Abrir", style = T.title.copy(color = if (f) C.bg else C.text), modifier = Modifier.padding(horizontal = 16.dp).align(Alignment.Center))
        }
        Spacer(Modifier.width(8.dp))
        TvCard(onClick = { pm.toggleAudio() }, shape = CircleShape, modifier = Modifier.size(38.dp), glow = false, focusedBg = C.accent) { f ->
            Icon(if (pm.audioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Pausa", tint = if (f) C.bg else C.text, modifier = Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(8.dp))
        TvCard(onClick = { pm.stopAudio() }, shape = CircleShape, modifier = Modifier.size(38.dp), glow = false, focusedBg = C.live) { f ->
            Icon(Icons.Rounded.Stop, "Parar", tint = if (f) C.bg else C.text, modifier = Modifier.align(Alignment.Center))
        }
    }
}
