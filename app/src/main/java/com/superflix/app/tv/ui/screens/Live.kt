package com.superflix.app.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TvOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.superflix.app.tv.App
import com.superflix.app.tv.data.Cat
import com.superflix.app.tv.data.Channel
import com.superflix.app.tv.ui.Nav
import com.superflix.app.tv.ui.components.EmptyState
import com.superflix.app.tv.ui.components.LiveDot
import com.superflix.app.tv.ui.components.Logo
import com.superflix.app.tv.ui.components.Pill
import com.superflix.app.tv.ui.components.ProgressLine
import com.superflix.app.tv.ui.components.Ticker
import com.superflix.app.tv.ui.components.Toast
import com.superflix.app.tv.ui.components.TvCard
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.delay
import java.util.Date

fun liveCategories(): List<Pair<String, String>> {
    val v = App.channels.visible()
    val present = v.map { it.category }.toSet()
    val out = ArrayList<Pair<String, String>>()
    out += Cat.FAVS to Cat.FAVS
    out += Cat.FAVS_MUSIC to Cat.FAVS_MUSIC
    out += Cat.RECENT to Cat.RECENT
    out += Cat.ALL to Cat.ALL
    Cat.ORDER.filter { it in present }.forEach { out += it to it }
    val locked = App.channels.lockedPresent()
    locked.filter { it !in present }.forEach {
        out += it to (if (App.prefs.isLocked(it, com.superflix.app.tv.ui.components.Parental.unlocked)) "\uD83D\uDD12 $it" else it)
    }
    App.channels.sources.filter { s -> v.any { s.id in it.sources } }.forEach { out += "src:${it.id}" to "Fuente · ${it.name}" }
    return out
}

@Composable
fun LiveScreen() {
    // Precalculado: no se rehace con cada pulsación, solo cuando cambian los canales o la categoría.
    val cats by remember { androidx.compose.runtime.derivedStateOf { liveCategories() } }
    val cat = Nav.liveCategory
    val list by remember(cat) { androidx.compose.runtime.derivedStateOf { App.channels.inCategory(cat) } }
    var focusedId by remember { mutableStateOf(Nav.liveFocusId) }
    val focused = list.firstOrNull { it.id == focusedId }
    val restore = remember { FocusRequester() }
    val restoreIndex = list.indexOfFirst { it.id == Nav.liveFocusId }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (restoreIndex - 3).coerceAtLeast(0))

    // Vista previa: tras detenerse en un canal un momento, empieza a sonar (como TiviMate).
    LaunchedEffect(focusedId) {
        val c = focused ?: return@LaunchedEffect
        delay(900)
        App.player.playChannel(c, preview = true)
    }
    // Al volver de pantalla completa: al canal que se veía o, si ya no está en la lista, al primero.
    LaunchedEffect(Nav.returnFocus, list.size) {
        if (Nav.returnFocus > Nav.liveHandledReturn && list.isNotEmpty()) {
            Nav.liveHandledReturn = Nav.returnFocus
            delay(120); try { restore.requestFocus() } catch (_: Exception) { }
        }
    }

    Row(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 6.dp, bottom = 10.dp)) {
        // Categorías
        LazyColumn(Modifier.width(206.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(6.dp)) {
            items(cats, key = { it.first }) { (id, label) ->
                val sel = id == cat
                val n = if (id == Cat.FAVS || id == Cat.FAVS_MUSIC || id == Cat.RECENT || id == Cat.ALL || id.startsWith("src:")) null else App.channels.countIn(id)
                TvCard(
                    onClick = {
                        Nav.liveCategory = id
                        if (App.channels.inCategory(id).isEmpty() && id in App.channels.lockedPresent()) {
                            if (id == Cat.ADULT && !com.superflix.app.tv.ui.components.Parental.hasPin) com.superflix.app.tv.ui.components.Toast.show("Primero crea un PIN en Ajustes")
                            else com.superflix.app.tv.ui.components.Parental.unlock()
                        }
                    }, onFocus = { Nav.liveCategory = id },
                    modifier = Modifier.fillMaxWidth().height(40.dp), shape = RoundedCornerShape(10.dp), focusScale = 1.03f, glow = false,
                    bg = if (sel) C.accentDeep else C.bg.copy(alpha = 0f), focusedBg = C.raised,
                ) { f ->
                    Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = T.title.copy(fontSize = 13.sp, color = if (f || sel) C.text else C.muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (n != null) Text("$n", style = T.small.copy(fontSize = 11.sp, color = C.dim))
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        // Canales
        Box(Modifier.width(380.dp).fillMaxHeight()) {
            if (list.isEmpty()) {
                EmptyState(
                    Icons.Rounded.TvOff,
                    when {
                        cat in App.channels.lockedPresent() && list.isEmpty() -> "Categoría bloqueada"
                        cat == Cat.FAVS || cat == Cat.FAVS_MUSIC -> "Aún no tienes favoritos aquí"
                        App.channels.loading -> "Cargando canales…"
                        else -> "Nada por aquí"
                    },
                    when {
                        cat in App.channels.lockedPresent() && list.isEmpty() -> "Pulsa OK sobre la categoría e introduce el PIN para verla."
                        cat == Cat.FAVS || cat == Cat.FAVS_MUSIC -> "En cualquier canal, mantén pulsado OK (o la tecla MENÚ) para añadirlo a favoritos."
                        else -> "Prueba con otra categoría."
                    },
                )
            } else LazyColumn(
                state = listState, verticalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(6.dp),
                // En el primer canal, ↑ no sale al menú superior: para subir hay que pasar por las categorías.
                modifier = Modifier.onPreviewKeyEvent { e ->
                    e.type == KeyEventType.KeyDown && e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP &&
                        list.indexOfFirst { it.id == focusedId } == 0
                },
            ) {
                itemsIndexed(list, key = { _, c -> c.id }) { i, c ->
                    ChannelRow(
                        c, focusRequester = if (i == (if (restoreIndex >= 0) restoreIndex else 0)) restore else null,
                        onFocus = { focusedId = c.id; Nav.liveFocusId = c.id },
                        onClick = { Nav.openChannel(list, c) },
                    )
                }
            }
        }
        Spacer(Modifier.width(18.dp))
        // Vista previa + guía
        Column(Modifier.weight(1f).fillMaxHeight().padding(top = 6.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(C.panel)) {
                if (App.player.channel != null) VideoSurface(Modifier.fillMaxSize())
                if (focused != null && App.player.channel?.id != focused.id) {
                    Logo(focused.logo, focused.name, Modifier.fillMaxSize().padding(60.dp), textSize = 40)
                }
                if (App.player.buffering && App.player.channel != null) CircularProgressIndicator(color = C.accent, modifier = Modifier.align(Alignment.Center).size(36.dp))
                App.player.error?.let { e ->
                    Text(e, style = T.title.copy(color = C.warn), modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            if (focused != null) GuideInfo(focused)
            Spacer(Modifier.weight(1f))
            Text("OK: pantalla completa · Mantener OK: favorito · ↑↓ en pantalla completa: cambiar canal", style = T.small.copy(color = C.dim, fontSize = 11.sp))
        }
    }
}

@Composable
fun GuideInfo(c: Channel) {
    val (now, next) = App.epg.nowNext(c, Ticker.now)
    Row(verticalAlignment = Alignment.CenterVertically) {
        LiveDot(); Spacer(Modifier.width(8.dp))
        Text("${c.number}  ${c.name}", style = T.h2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
        Spacer(Modifier.width(10.dp))
        c.sources.forEach { Pill(App.channels.sourceName(it)); Spacer(Modifier.width(4.dp)) }
    }
    Spacer(Modifier.height(8.dp))
    if (now != null) {
        Text("${hm.format(Date(now.start))} – ${hm.format(Date(now.stop))}  ·  ${now.title}", style = T.title.copy(color = C.accent), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        ProgressLine((Ticker.now - now.start).toFloat() / (now.stop - now.start).coerceAtLeast(1), Modifier.fillMaxWidth())
        now.desc?.let { Spacer(Modifier.height(6.dp)); Text(it, style = T.body, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        if (next != null) { Spacer(Modifier.height(6.dp)); Text("A continuación (${hm.format(Date(next.start))}): ${next.title}", style = T.small, maxLines = 1) }
    } else {
        Text("${c.category} · ${c.streams.size} ${if (c.streams.size == 1) "fuente" else "fuentes de reserva"}", style = T.body)
    }
}

@Composable
fun ChannelRow(c: Channel, onClick: () -> Unit, onFocus: () -> Unit, focusRequester: FocusRequester? = null, playing: Boolean = false) {
    val (now, _) = App.epg.nowNext(c, Ticker.now)
    val fav = c.id in App.prefs.favorites
    TvCard(
        onClick = onClick, onFocus = onFocus, focusRequester = focusRequester,
        onLongClick = { App.prefs.toggleFavorite(c.id); Toast.show(com.superflix.app.tv.ui.components.favMsg(c)) },
        modifier = Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(12.dp), focusScale = 1.03f, glow = false,
        bg = if (playing) C.accentDeep else C.panel,
    ) { f ->
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${c.number}", style = T.number.copy(color = if (f) C.accent else C.dim), modifier = Modifier.width(38.dp))
            Box(Modifier.size(width = 62.dp, height = 40.dp).clip(RoundedCornerShape(8.dp)).background(C.bg2), contentAlignment = Alignment.Center) {
                Logo(c.logo, c.name, Modifier.fillMaxSize().padding(5.dp), textSize = 12)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.name, style = T.title.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                    if (fav) { Spacer(Modifier.width(4.dp)); Icon(Icons.Rounded.Star, null, tint = C.warn, modifier = Modifier.size(14.dp)) }
                    if (App.prefs.isDead(c.id)) { Spacer(Modifier.width(6.dp)); Pill("SIN SEÑAL", C.warn) }
                }
                if (now != null) {
                    Text(now.title, style = T.small.copy(fontSize = 11.sp, color = if (f) C.accent else C.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    ProgressLine((Ticker.now - now.start).toFloat() / (now.stop - now.start).coerceAtLeast(1), Modifier.fillMaxWidth(0.9f))
                } else Text(c.category, style = T.small.copy(fontSize = 11.sp, color = C.dim), maxLines = 1)
            }
        }
    }
}
