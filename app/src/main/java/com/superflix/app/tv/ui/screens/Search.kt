package com.superflix.app.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.superflix.app.tv.App
import com.superflix.app.tv.data.Cat
import com.superflix.app.tv.data.Channel
import com.superflix.app.tv.ui.Nav
import com.superflix.app.tv.ui.Overlay
import com.superflix.app.tv.ui.components.AlbumCard
import com.superflix.app.tv.ui.components.ChannelCard
import com.superflix.app.tv.ui.components.IconButtonTv
import com.superflix.app.tv.ui.components.PosterCard
import com.superflix.app.tv.ui.components.RadioCard
import com.superflix.app.tv.ui.components.SectionTitle
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.launch

@Composable
fun SearchScreen() {
    var q by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var world by remember { mutableStateOf<List<Channel>>(emptyList()) }
    val n = Cat.norm(q.trim())
    val ok = n.length >= 2
    LaunchedEffect(q) { world = emptyList() }

    val channels = if (ok) App.channels.visible().filter { Cat.norm(it.name).contains(n) }.take(40) else emptyList()
    val radios = if (ok) App.radio.stations.filter { Cat.norm(it.name).contains(n) }.take(40) else emptyList()
    val movies = if (ok) App.library.movies.filter { Cat.norm(it.title).contains(n) }.take(30) else emptyList()
    val shows = if (ok) App.library.shows.filter { Cat.norm(it.name).contains(n) }.take(30) else emptyList()
    val albums = if (ok) App.library.albums.filter { Cat.norm(it.name + " " + it.artist).contains(n) }.take(30) else emptyList()

    LazyColumn(contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 10.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        item("box") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.width(620.dp).height(56.dp).clip(RoundedCornerShape(28.dp)).background(C.panel)
                        .border(2.dp, if (focused) C.accent else C.border, RoundedCornerShape(28.dp)).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = C.accent)
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text("Busca un canal, una emisora, una película, un artista…", style = T.body.copy(color = C.dim))
                        BasicTextField(
                            q, { q = it }, singleLine = true, textStyle = T.h2, cursorBrush = SolidColor(C.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { }),
                            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.then(com.superflix.app.tv.ui.components.dpadEscape()),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                if (ok) IconButtonTv(Icons.Rounded.Public, "Buscar radios en todo el mundo", onClick = {
                    App.scope.launch { world = App.radio.browse(name = q.trim()) }
                })
            }
        }
        if (!ok) item("hint") { Text("Pulsa OK sobre el cuadro para abrir el teclado. También puedes usar el micrófono del teclado si tu mando lo tiene.", style = T.body) }
        if (ok && channels.isEmpty() && radios.isEmpty() && movies.isEmpty() && shows.isEmpty() && albums.isEmpty() && world.isEmpty())
            item("none") { Text("Sin resultados para «$q».", style = T.body) }
        if (channels.isNotEmpty()) item("c") {
            Column { SectionTitle("Canales", "${channels.size}")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(8.dp)) { items(channels, key = { it.id }) { c -> ChannelCard(c, onClick = { Nav.openChannelInCategory(c) }) } } }
        }
        if (radios.isNotEmpty() || world.isNotEmpty()) item("r") {
            Column { SectionTitle("Emisoras", "${radios.size + world.size}")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(8.dp)) { items(radios + world, key = { it.id }) { r -> RadioCard(r, onClick = { App.player.playRadio(r) }, size = 112) } } }
        }
        if (movies.isNotEmpty() || shows.isNotEmpty()) item("m") {
            Column { SectionTitle("En tu disco")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(8.dp)) {
                    items(shows, key = { "s" + it.name }) { s -> PosterCard(s.name, "Serie", s.poster, s.episodes.first().uri, onClick = { Nav.openShow(s) }, width = 112) }
                    items(movies, key = { it.key }) { f -> PosterCard(f.title, f.year?.toString(), f.poster, f.uri, onClick = { Nav.openLocal(listOf(f), 0) }, width = 112) }
                } }
        }
        if (albums.isNotEmpty()) item("a") {
            Column { SectionTitle("Música")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(8.dp)) { items(albums, key = { "${it.name}|${it.artist}" }) { a -> AlbumCard(a.name, a.artist, a.art, onClick = { Nav.push(Overlay.AlbumDetail(a)) }, size = 120) } } }
        }
    }
}

