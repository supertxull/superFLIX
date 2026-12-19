package com.superflix.app.tv.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radio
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.superflix.app.tv.App
import com.superflix.app.tv.data.Channel
import com.superflix.app.tv.ui.Nav
import com.superflix.app.tv.ui.components.EmptyState
import com.superflix.app.tv.ui.components.RadioCard
import com.superflix.app.tv.ui.components.TvCard
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.T

private const val R_FAV = "★ Favoritas"
private const val R_RECENT = "Escuchadas hace poco"
private const val R_ALL = "Todas las de España"
private const val R_WORLD = "Mundo hispano (top)"

@Composable
fun RadioScreen() {
    val groups = App.radio.groups
    val genres = App.channels.radioGenres
    val cats = buildList {
        add(R_FAV to R_FAV); add(R_RECENT to R_RECENT); add(R_ALL to R_ALL)
        groups.forEach { add(it to it) }
        add(R_WORLD to R_WORLD)
        genres.forEach { add("g:$it" to "Estilo · " + (genreNames[it] ?: it)) }
    }
    val cat = Nav.radioCategory ?: R_ALL
    var remote by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(cat) {
        remote = emptyList()
        if (cat == R_WORLD || cat.startsWith("g:")) {
            loading = true
            remote = if (cat == R_WORLD) App.radio.browse(spanishWorld = true) else App.radio.browse(tag = cat.removePrefix("g:"))
            loading = false
        }
    }
    val p = App.prefs
    val list: List<Channel> = when {
        cat == R_FAV -> p.radioFavorites.mapNotNull { App.radio.find(it) }
        cat == R_RECENT -> p.radioRecents.mapNotNull { App.radio.find(it) }
        cat == R_ALL -> App.radio.stations
        cat == R_WORLD || cat.startsWith("g:") -> remote
        else -> App.radio.stations.filter { it.category == cat }
    }

    Row(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 6.dp)) {
        LazyColumn(Modifier.width(230.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(6.dp)) {
            items(cats, key = { it.first }) { (id, label) ->
                val sel = id == cat
                TvCard(
                    onClick = { Nav.radioCategory = id }, onFocus = { Nav.radioCategory = id },
                    modifier = Modifier.fillMaxWidth().height(40.dp), shape = RoundedCornerShape(10.dp), focusScale = 1.03f, glow = false,
                    bg = if (sel) C.accentDeep else C.bg.copy(alpha = 0f), focusedBg = C.raised,
                ) { f ->
                    Text(label, style = T.title.copy(fontSize = 13.sp, color = if (f || sel) C.text else C.muted), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = 12.dp))
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when {
                loading || (App.radio.loading && list.isEmpty()) -> CircularProgressIndicator(color = C.accent, modifier = Modifier.align(Alignment.Center))
                list.isEmpty() -> EmptyState(
                    Icons.Rounded.Radio, if (cat == R_FAV) "Sin emisoras favoritas" else "Sin emisoras",
                    if (cat == R_FAV) "Mantén pulsado OK sobre una emisora para guardarla aquí." else "Comprueba la conexión a internet.",
                )
                else -> Column {
                    Text("${list.size} emisoras · OK para escuchar · mantén OK para favorita", style = T.small.copy(color = C.dim), modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
                    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                    var focusedIdx by remember { mutableStateOf(-1) }
                    LazyVerticalGrid(
                        GridCells.Adaptive(132.dp), state = gridState,
                        modifier = Modifier.onPreviewKeyEvent { e ->
                            e.type == KeyEventType.KeyDown && e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP &&
                                gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == focusedIdx }?.row == 0
                        },
                        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 40.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(list, key = { _, r -> r.id }) { i, r -> RadioCard(r, onClick = { App.player.playRadio(r) }, onFocus = { focusedIdx = i }) }
                    }
                }
            }
        }
    }
}
