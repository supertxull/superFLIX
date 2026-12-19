package com.superflix.app.tv.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.superflix.app.tv.App
import com.superflix.app.tv.data.Channel
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.T

@Composable
fun ChannelCard(
    c: Channel,
    onClick: () -> Unit,
    onFocus: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    width: Int = 196,
) {
    val fav = c.id in App.prefs.favorites
    val (now, _) = App.epg.nowNext(c, Ticker.now)
    TvCard(
        onClick = onClick, onLongClick = { App.prefs.toggleFavorite(c.id); Toast.show(favMsg(c)) },
        onFocus = onFocus, modifier = modifier.width(width.dp).height((width * 0.62f).dp), bg = C.panel,
    ) { f ->
        Box(Modifier.fillMaxSize().background(C.cardShine))
        Logo(c.logo, c.name, Modifier.fillMaxWidth().height((width * 0.36f).dp).padding(top = 14.dp, start = 22.dp, end = 22.dp).align(Alignment.TopCenter))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, C.bg.copy(alpha = 0.85f)))).padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(c.name, style = T.title.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (now != null) {
                Text(now.title, style = T.small.copy(fontSize = 11.sp, color = if (f) C.accent else C.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                ProgressLine(((Ticker.now - now.start).toFloat() / (now.stop - now.start).coerceAtLeast(1)), Modifier.fillMaxWidth())
            } else {
                Text(App.channels.sourceName(c.sourceId), style = T.small.copy(fontSize = 11.sp, color = C.dim), maxLines = 1)
            }
        }
        Row(Modifier.align(Alignment.TopStart).padding(7.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (App.prefs.isDead(c.id)) Pill("SIN SEÑAL", C.warn)
        }
        if (fav) Icon(Icons.Rounded.Star, null, tint = C.warn, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(16.dp))
    }
}

@Composable
fun RadioCard(c: Channel, onClick: () -> Unit, modifier: Modifier = Modifier, onFocus: (() -> Unit)? = null, size: Int = 132) {
    val fav = c.id in App.prefs.radioFavorites
    val playing = App.player.radio?.id == c.id
    TvCard(
        onClick = onClick, onFocus = onFocus,
        onLongClick = { App.prefs.toggleRadioFavorite(c.id); Toast.show(if (c.id in App.prefs.radioFavorites) "★ ${c.name} en favoritas" else "${c.name} quitada de favoritas") },
        modifier = modifier.width(size.dp).height((size + 34).dp),
    ) { f ->
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(size.dp).background(C.cardShine), contentAlignment = Alignment.Center) {
                Logo(c.logo, c.name, Modifier.fillMaxSize().padding(18.dp), textSize = 22)
                if (playing) Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) { EqBars(App.player.audioPlaying) }
                if (fav) Icon(Icons.Rounded.Star, null, tint = C.warn, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(16.dp))
            }
            Text(
                c.name, style = T.small.copy(color = if (f) C.text else C.muted), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }
}

/** Carátula vertical para películas y series del disco. */
@Composable
fun PosterCard(
    title: String, subtitle: String?, poster: Uri?, videoFrame: Uri?, onClick: () -> Unit,
    modifier: Modifier = Modifier, onFocus: (() -> Unit)? = null, progress: Float? = null, width: Int = 128,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    val ctx = LocalContext.current
    TvCard(onClick = onClick, onFocus = onFocus, focusRequester = focusRequester, modifier = modifier.width(width.dp).height((width * 1.5f).dp), shape = RoundedCornerShape(12.dp)) { f ->
        Box(Modifier.fillMaxSize().background(C.cardShine))
        Icon(Icons.Rounded.Movie, null, tint = C.border, modifier = Modifier.align(Alignment.Center).size(40.dp))
        val thumb = if (poster == null) rememberThumb(videoFrame) else null
        val model: Any? = poster ?: thumb
        if (model != null) AsyncImage(model, title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, C.bg.copy(alpha = 0.92f)))).padding(8.dp),
        ) {
            Text(title, style = T.title.copy(fontSize = 13.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = T.small.copy(fontSize = 11.sp, color = if (f) C.accent else C.dim), maxLines = 1)
            if (progress != null) { Spacer(Modifier.height(4.dp)); ProgressLine(progress, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
fun AlbumCard(title: String, subtitle: String, art: Uri?, onClick: () -> Unit, modifier: Modifier = Modifier, size: Int = 140) {
    TvCard(onClick = onClick, modifier = modifier.width(size.dp).height((size + 46).dp)) { f ->
        Column {
            Box(Modifier.size(size.dp).clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(C.cardShine), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, null, tint = C.border, modifier = Modifier.size(42.dp))
                if (art != null) AsyncImage(art, title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(title, style = T.title.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = T.small.copy(fontSize = 11.sp, color = if (f) C.accent else C.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
