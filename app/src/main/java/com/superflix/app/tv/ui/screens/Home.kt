package com.superflix.app.tv.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.superflix.app.tv.App
import com.superflix.app.tv.data.Cat
import com.superflix.app.tv.data.Channel
import com.superflix.app.tv.data.Kind
import com.superflix.app.tv.data.MediaFile
import com.superflix.app.tv.ui.Nav
import com.superflix.app.tv.ui.Overlay
import com.superflix.app.tv.ui.components.ChannelCard
import com.superflix.app.tv.ui.components.LiveDot
import com.superflix.app.tv.ui.components.Logo
import com.superflix.app.tv.ui.components.Pill
import com.superflix.app.tv.ui.components.PosterCard
import com.superflix.app.tv.ui.components.RadioCard
import com.superflix.app.tv.ui.components.SectionTitle
import com.superflix.app.tv.ui.components.Ticker
import com.superflix.app.tv.ui.components.fmtTime
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Hero(val title: String, val kicker: String, val text: String, val image: Any?, val isLogo: Boolean, val live: Boolean = false)

val hm = SimpleDateFormat("HH:mm", Locale("es", "ES"))

fun heroFor(c: Channel): Hero {
    val (now, next) = App.epg.nowNext(c, System.currentTimeMillis())
    val text = buildString {
        if (now != null) append("Ahora: ${now.title} (hasta ${hm.format(Date(now.stop))})")
        if (next != null) append("\nDespués: ${next.title} a las ${hm.format(Date(next.start))}")
        if (now?.desc != null) append("\n\n").append(now.desc)
        if (isEmpty()) append("Canal ${c.number} · ${c.category}. Pulsa OK para verlo a pantalla completa; mantén OK para añadirlo a favoritos.")
    }
    val srcs = c.sources.joinToString(" + ") { App.channels.sourceName(it) }
    return Hero(c.name, "EN DIRECTO · $srcs", text, c.logo, true, live = true)
}

@Composable
fun HomeScreen() {
    // El estado de la portada se lee solo dentro de HeroSlot: al mover el foco no se redibujan las filas.
    val heroState = remember { mutableStateOf<Hero?>(null) }
    @Suppress("UNUSED_VALUE", "ASSIGNED_BUT_NEVER_ACCESSED_VARIABLE")
    var hero by heroState // solo se escribe aquí; se lee dentro de HeroSlot
    val ch = App.channels.visible()
    val p = App.prefs
    val lib = App.library

    Column(Modifier.fillMaxSize()) {
        // Sin mensaje de bienvenida: si no hay nada enfocado, se muestra el último canal visto (o el primero de la TDT).
        val featured = p.recents.firstNotNullOfOrNull { id -> ch.firstOrNull { it.id == id } } ?: ch.firstOrNull()
        HeroSlot(heroState, featured)
        if (ch.isEmpty() && App.channels.loading) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = C.accent) }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 6.dp, bottom = 60.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            val recents = p.recents.mapNotNull { id -> ch.firstOrNull { it.id == id } }.take(12)
            val resume = p.resume.take(12)
            // Lo que dejaste a medias en la Biblioteca de superFLIX (películas y series)
            @Suppress("UNUSED_VARIABLE") val wt = com.superflix.app.App.prefs.watchTick
            val flix = com.superflix.app.data.Library.continueWatching()
            if (recents.isNotEmpty() || resume.isNotEmpty() || flix.isNotEmpty()) item("cont") {
                Column {
                    SectionTitle("Seguir viendo")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                        // Primero el último canal visto, luego lo que dejaste a medias del disco y después el resto.
                        items(flix, key = { "f" + it.second.path }) { (li, v) ->
                            val m = com.superflix.app.data.Tmdb.of(li)
                            val poster = (m?.poster?.takeIf { it.isNotEmpty() }?.let { java.io.File(it) } ?: li.localPoster)?.let { android.net.Uri.fromFile(it) }
                            val pos = com.superflix.app.App.prefs.position(v.path)
                            PosterCard(
                                if (li.kind == com.superflix.app.data.Kind.SHOW) "${li.title} · T${v.season} E${v.episode}" else li.title,
                                "Visto hasta ${com.superflix.app.ui.fmtMs(pos)}", poster, null, width = 112,
                                progress = com.superflix.app.App.prefs.progress(v.path),
                                onFocus = { hero = Hero(li.title, "BIBLIOTECA · SEGUIR VIENDO", m?.overview?.ifBlank { null } ?: "Continúa donde lo dejaste (${com.superflix.app.ui.fmtMs(pos)}).", poster, false) },
                                onClick = { com.superflix.app.App.playFile(v.path, li.title) },
                            )
                        }
                        items(recents.take(1), key = { "c" + it.id }) { c -> ChannelCard(c, onClick = { Nav.openChannelInCategory(c) }, onFocus = { hero = heroFor(c) }) }
                        items(resume, key = { "r" + it.uri }) { r ->
                            val f = findLocal(r.uri)
                            PosterCard(
                                r.title, "${fmtTime(r.position)} de ${fmtTime(r.duration)}", f?.poster, f?.uri, width = 112,
                                progress = r.position.toFloat() / r.duration.coerceAtLeast(1),
                                onFocus = { hero = Hero(r.title, "TU DISCO · SEGUIR VIENDO", "Continúa donde lo dejaste (${fmtTime(r.position)}).", f?.poster ?: f?.uri, false) },
                                onClick = { f?.let { openLocalFile(it) } },
                            )
                        }
                        items(recents.drop(1), key = { "c" + it.id }) { c -> ChannelCard(c, onClick = { Nav.openChannelInCategory(c) }, onFocus = { hero = heroFor(c) }) }
                    }
                }
            }
            channelRow("Tus favoritos", ch.filter { it.id in p.favorites && it.category != Cat.MUSIC }) { hero = it }
            channelRow("Imprescindibles de la TDT", ch.filter { it.category == Cat.GENERAL }.take(30)) { hero = it }
            channelRow("Noticias 24 horas", ch.filter { it.category == Cat.NEWS }.take(30)) { hero = it }
            channelRow("Videoclips y música en directo", ch.filter { it.category == Cat.MUSIC && !App.channels.isWorldOnly(it) }.take(40)) { hero = it }

            val radios = (p.radioFavorites.mapNotNull { App.radio.find(it) } + App.radio.musicStations.take(20)).distinctBy { it.id }
            if (radios.isNotEmpty()) item("radio") {
                Column {
                    SectionTitle("Radio", "mantén OK para guardar en favoritas")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                        items(radios, key = { it.id }) { r ->
                            RadioCard(r, size = 112, onClick = { App.player.playRadio(r) },
                                onFocus = { hero = Hero(r.name, "RADIO EN DIRECTO · ${r.category}", "Pulsa OK para escucharla mientras navegas por superFLIX.", r.logo, true, true) })
                        }
                    }
                }
            }
            val recent = lib.recent
            if (recent.isNotEmpty()) item("disk") {
                Column {
                    SectionTitle("Recién llegado a tu disco")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                        items(recent, key = { it.key }) { f ->
                            PosterCard(
                                if (f.kind == Kind.EPISODE) f.show ?: f.title else f.title,
                                if (f.kind == Kind.EPISODE) "T${f.season} · E${f.episode}" else f.year?.toString(), f.poster, f.uri, width = 112,
                                onFocus = { hero = Hero(f.title, if (f.kind == Kind.EPISODE) "SERIE · ${f.show}" else "PELÍCULA", "${f.folder} · ${fmtTime(f.duration)}", f.poster ?: f.uri, false) },
                                onClick = { openLocalFile(f) },
                            )
                        }
                    }
                }
            }
            channelRow("Cine gratis", ch.filter { it.category == Cat.MOVIES }.take(30)) { hero = it }
            channelRow("Series sin parar", ch.filter { it.category == Cat.SERIES }.take(30)) { hero = it }
            channelRow("Deportes", ch.filter { it.category == Cat.SPORTS }.take(30)) { hero = it }
            channelRow("Para los peques", ch.filter { it.category == Cat.KIDS }.take(30)) { hero = it }
            channelRow("Documentales", ch.filter { it.category == Cat.DOCS }.take(30)) { hero = it }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.channelRow(title: String, list: List<Channel>, onHero: (Hero) -> Unit) {
    if (list.isEmpty()) return
    item(title) {
        Column {
            SectionTitle(title, "${list.size}")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                items(list, key = { it.id }) { c -> ChannelCard(c, onClick = {
                    if (title == "Tus favoritos") Nav.openChannel(App.channels.inCategory(Cat.FAVS), c) else Nav.openChannelInCategory(c)
                }, onFocus = { onHero(heroFor(c)) }) }
            }
        }
    }
}

fun findLocal(uri: String): MediaFile? {
    val l = App.library
    return l.movies.firstOrNull { it.key == uri } ?: l.shows.firstNotNullOfOrNull { s -> s.episodes.firstOrNull { it.key == uri } } ?: l.videos.firstOrNull { it.key == uri }
}

fun openLocalFile(f: MediaFile) {
    val l = App.library
    if (f.kind == Kind.EPISODE) {
        val eps = l.shows.firstOrNull { it.name == f.show }?.episodes ?: listOf(f)
        Nav.openLocal(eps, eps.indexOfFirst { it.key == f.key }.coerceAtLeast(0))
    } else Nav.openLocal(listOf(f), 0)
}

/** Portada con un pequeño retardo: si pasas rápido por varias tarjetas, solo cambia cuando te detienes. */
@Composable
private fun HeroSlot(state: androidx.compose.runtime.State<Hero?>, featured: Channel?) {
    var shown by remember { mutableStateOf<Hero?>(null) }
    val target = state.value
    androidx.compose.runtime.LaunchedEffect(target, featured?.id) {
        if (target != null && shown != null) delay(280)
        shown = target ?: featured?.let { heroFor(it) }
    }
    val h = shown
    if (h != null) HeroArea(h) else Box(Modifier.fillMaxWidth().height(196.dp))
}

@Composable
fun HeroArea(h: Hero, height: Int = 196) {
    Box(Modifier.fillMaxWidth().height(height.dp)) {
        AnimatedContent(h, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "hero") { hero ->
            Box(Modifier.fillMaxSize()) {
                // Imagen a la derecha
                if (hero.image != null) {
                    Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(470.dp).padding(end = 36.dp, top = 8.dp, bottom = 8.dp)) {
                        if (hero.isLogo) {
                            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(C.cardShine), contentAlignment = Alignment.Center) {
                                Logo(hero.image as? String, hero.title, Modifier.fillMaxSize().padding(horizontal = 90.dp, vertical = 34.dp), textSize = 44)
                            }
                        } else {
                            AsyncImage(hero.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)))
                        }
                        Box(Modifier.fillMaxSize().background(C.heroFade))
                    }
                }
                Column(Modifier.padding(start = 40.dp, end = 400.dp, top = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (hero.live) { LiveDot(); Spacer(Modifier.width(8.dp)) }
                        Text(hero.kicker, style = T.tiny.copy(color = C.accent, fontSize = 11.sp), maxLines = 1)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(hero.title, style = T.hero, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    Text(hero.text, style = T.body, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun SmallBadge(text: String) = Pill(text, C.muted)

@Composable
fun Dot() = Box(Modifier.size(4.dp).clip(RoundedCornerShape(2.dp)).background(C.dim))

