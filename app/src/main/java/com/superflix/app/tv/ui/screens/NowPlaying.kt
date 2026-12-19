package com.superflix.app.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.superflix.app.tv.App
import com.superflix.app.tv.ui.Nav
import com.superflix.app.tv.ui.components.EqBars
import com.superflix.app.tv.ui.components.IconButtonTv
import com.superflix.app.tv.ui.components.LiveDot
import com.superflix.app.tv.ui.components.Logo
import com.superflix.app.tv.ui.components.Toast
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.delay

/** Pantalla "Sonando ahora" para radio y música, ideal para dejar puesta en la tele. */
@Composable
fun NowPlayingScreen() {
    val pm = App.player
    val r = pm.radio
    val s = pm.currentSong
    if (r == null && s == null) { LaunchedEffect(Unit) { Nav.pop() }; return }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); try { fr.requestFocus() } catch (_: Exception) { } }
    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(C.accentDeep, C.bg), radius = 1400f))) {
        Row(Modifier.align(Alignment.Center).padding(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(300.dp).clip(RoundedCornerShape(28.dp)).background(C.panel), contentAlignment = Alignment.Center) {
                if (r != null) Logo(r.logo, r.name, Modifier.fillMaxSize().padding(40.dp), textSize = 56)
                else { Logo(null, s?.album ?: "♪", Modifier.fillMaxSize(), textSize = 56); AsyncImage(s?.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
            Spacer(Modifier.width(48.dp))
            Column(Modifier.width(520.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (r != null) { LiveDot(); Spacer(Modifier.width(8.dp)); Text("RADIO EN DIRECTO", style = T.tiny.copy(color = C.live)) }
                    else Text("TU MÚSICA · ${pm.songIndex + 1} de ${pm.songs.size}", style = T.tiny.copy(color = C.accent))
                    Spacer(Modifier.width(12.dp)); EqBars(pm.audioPlaying, height = 14.dp)
                }
                Spacer(Modifier.height(10.dp))
                Text(r?.name ?: s?.title ?: "", style = T.hero, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Text(if (r != null) (pm.radioTitle ?: r.category) else listOfNotNull(s?.artist, s?.album).joinToString(" · "), style = T.h2.copy(color = C.muted), maxLines = 2, textAlign = TextAlign.Start)
                Spacer(Modifier.height(30.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (r == null) IconButtonTv(Icons.Rounded.SkipPrevious, "", onClick = { pm.audio.seekToPreviousMediaItem() })
                    IconButtonTv(if (pm.audioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (pm.audioPlaying) "Pausa" else "Reproducir", onClick = { pm.toggleAudio() }, accent = true, focusRequester = fr)
                    if (r == null) IconButtonTv(Icons.Rounded.SkipNext, "", onClick = { pm.audio.seekToNextMediaItem() })
                    if (r != null) IconButtonTv(Icons.Rounded.Star, if (r.id in App.prefs.radioFavorites) "Favorita" else "Guardar", onClick = {
                        App.prefs.toggleRadioFavorite(r.id); Toast.show(if (r.id in App.prefs.radioFavorites) "Guardada en favoritas" else "Quitada de favoritas")
                    })
                    IconButtonTv(Icons.Rounded.Stop, "Parar", onClick = { pm.stopAudio(); Nav.pop() })
                }
            }
        }
    }
}
