package com.superflix.app.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.superflix.app.tv.App
import com.superflix.app.tv.data.Cat
import com.superflix.app.tv.data.Channel
import com.superflix.app.tv.ui.Nav
import com.superflix.app.tv.ui.Overlay
import com.superflix.app.tv.ui.components.AlbumCard
import com.superflix.app.tv.ui.components.ChannelCard
import com.superflix.app.tv.ui.components.RadioCard
import com.superflix.app.tv.ui.components.SectionTitle
import com.superflix.app.tv.ui.components.TvCard
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.Display
import com.superflix.app.tv.ui.theme.T

val genreNames = mapOf(
    "pop" to "Pop", "rock" to "Rock", "dance" to "Dance", "80s" to "Años 80", "90s" to "Años 90", "jazz" to "Jazz",
    "classical" to "Clásica", "flamenco" to "Flamenco", "latin" to "Latina", "reggaeton" to "Reguetón", "chill" to "Chill", "news" to "Noticias",
)
private val genreColors = listOf(
    Color(0xFFFF4D8D), Color(0xFF7C5CFF), Color(0xFF3DDCFF), Color(0xFFFFB020), Color(0xFF3DDC97), Color(0xFFFF6A3D),
)

@Composable
fun MusicScreen() {
    val v = App.channels.visible()
    val allClips = v.filter { it.category == Cat.MUSIC }
    val favClips = allClips.filter { it.id in App.prefs.favorites }
    val clips = allClips.filter { !App.channels.isWorldOnly(it) }
    val world = allClips.filter { App.channels.isWorldOnly(it) }
    var genre by remember { mutableStateOf<String?>(null) }
    var genreList by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(genre) {
        val g = genre ?: return@LaunchedEffect
        loading = true; genreList = App.radio.browse(tag = g); loading = false
    }

    LazyColumn(contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 10.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        item("t") {
            Column {
                Text("Música", style = T.h1)
                Text("Canales de videoclips en directo, radios musicales de toda España y tu propia colección.", style = T.body)
            }
        }
        if (favClips.isNotEmpty()) item("favclips") {
            Column {
                SectionTitle("Tus favoritos de música", "mantén OK para quitar")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                    items(favClips, key = { it.id }) { c -> ChannelCard(c, onClick = { Nav.openChannel(App.channels.inCategory(Cat.FAVS_MUSIC), c) }) }
                }
            }
        }
        if (clips.isNotEmpty()) item("clips") {
            Column {
                SectionTitle("Videoclips en castellano", "${clips.size} canales")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                    items(clips, key = { it.id }) { c -> ChannelCard(c, onClick = { Nav.openChannelInCategory(c) }) }
                }
            }
        }
        if (world.isNotEmpty()) item("world") {
            Column {
                SectionTitle("Videoclips de todo el mundo", "${world.size} canales")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                    items(world, key = { it.id }) { c -> ChannelCard(c, onClick = { Nav.openChannelInCategory(c) }) }
                }
            }
        }
        item("genres") {
            Column {
                SectionTitle("Radio por estilos", "emisoras de España")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                    val gs = App.channels.radioGenres.ifEmpty { genreNames.keys.toList() }
                    items(gs.size) { i ->
                        val g = gs[i]
                        val col = genreColors[i % genreColors.size]
                        TvCard(onClick = { genre = g }, onFocus = { genre = g }, modifier = Modifier.width(150.dp).height(84.dp), shape = RoundedCornerShape(16.dp)) { f ->
                            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(col.copy(alpha = if (f) 0.95f else 0.55f), C.panel))))
                            Text(genreNames[g] ?: g.replaceFirstChar { it.uppercase() }, style = T.h2.copy(fontFamily = Display, fontSize = 20.sp), modifier = Modifier.align(Alignment.BottomStart).padding(14.dp))
                        }
                    }
                }
                if (genre != null) {
                    Spacer(Modifier.height(10.dp))
                    if (loading) CircularProgressIndicator(color = C.accent, modifier = Modifier.padding(10.dp))
                    else if (genreList.isEmpty()) Text("No he encontrado emisoras de este estilo ahora mismo.", style = T.body)
                    else LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                        items(genreList, key = { it.id }) { r -> RadioCard(r, onClick = { App.player.playRadio(r) }, size = 112) }
                    }
                }
            }
        }
        val musicRadios = App.radio.musicStations
        if (musicRadios.isNotEmpty()) item("mr") {
            Column {
                SectionTitle("Radios musicales", "${musicRadios.size}")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                    items(musicRadios, key = { it.id }) { r -> RadioCard(r, onClick = { App.player.playRadio(r) }, size = 112) }
                }
            }
        }
        val albums = App.library.albums
        if (albums.isNotEmpty()) item("albums") {
            Column {
                SectionTitle("Tu música", "${albums.size} álbumes · ${App.library.songs.size} canciones")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                    items(albums.take(60), key = { "${it.name}|${it.artist}" }) { a ->
                        AlbumCard(a.name, a.artist, a.art, onClick = { Nav.push(Overlay.AlbumDetail(a)) }, size = 128)
                    }
                }
            }
        }
        item("pad") { Spacer(Modifier.width(1.dp)) }
    }
}
