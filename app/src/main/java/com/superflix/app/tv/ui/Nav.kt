package com.superflix.app.tv.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.MusicVideo
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.superflix.app.tv.App
import com.superflix.app.tv.data.Album
import com.superflix.app.tv.data.Cat
import com.superflix.app.tv.data.Channel
import com.superflix.app.tv.data.MediaFile
import com.superflix.app.tv.data.Show

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Inicio", Icons.Rounded.Home),
    LIVE("TV en directo", Icons.Rounded.LiveTv),
    PLATFORMS("Plataformas", Icons.Rounded.Apps),
    MUSIC("Videoclips", Icons.Rounded.MusicVideo),
    RADIO("Radio", Icons.Rounded.Radio),
    LIBRARY("Biblioteca", Icons.Rounded.VideoLibrary),
    TORRENTS("Torrents", Icons.Rounded.Download),
    SEARCH("Buscar", Icons.Rounded.Search),
    SETTINGS("Ajustes", Icons.Rounded.Settings),
}

sealed class Overlay {
    data class Live(val list: List<Channel>, val startId: String) : Overlay()
    data class Local(val list: List<MediaFile>, val index: Int) : Overlay()
    data class Photos(val title: String, val list: List<MediaFile>, val index: Int) : Overlay()
    data class ShowDetail(val showName: String) : Overlay()
    data class AlbumDetail(val album: Album) : Overlay()
    data object NowPlaying : Overlay()
}

object Nav {
    var tab by mutableStateOf(Tab.HOME)
    val stack = mutableStateListOf<Overlay>()
    var liveCategory by mutableStateOf(Cat.ALL)
    var liveFocusId by mutableStateOf<String?>(null)
    var libraryTab by mutableStateOf(0)
    var radioCategory by mutableStateOf<String?>(null)
    /** Se activa al cerrar una capa para que la pantalla de debajo recupere el foco. */
    var returnFocus by mutableStateOf(0)
    /** Último returnFocus que ya atendió TV en directo (para no robar el foco al entrar desde el menú). */
    var liveHandledReturn = 0

    val top: Overlay? get() = stack.lastOrNull()

    fun push(o: Overlay) { stack.add(o) }

    fun pop(): Boolean {
        if (stack.isEmpty()) return false
        val o = stack.removeAt(stack.lastIndex)
        if (o is Overlay.Local) App.player.saveLocalPosition()
        returnFocus++
        return true
    }

    fun openChannel(list: List<Channel>, c: Channel) {
        App.player.playChannel(c)
        liveFocusId = c.id
        push(Overlay.Live(list.ifEmpty { listOf(c) }, c.id))
    }

    /** Abre el canal y, en pantalla completa, ↑↓ recorre toda su categoría (no solo la fila desde la que se abrió). */
    fun openChannelInCategory(c: Channel) = openChannel(App.channels.inCategory(c.category), c)

    fun openLocal(list: List<MediaFile>, index: Int) {
        App.player.playLocal(list, index)
        push(Overlay.Local(list, index))
    }

    fun openShow(s: Show) = push(Overlay.ShowDetail(s.name))

    fun showLive(category: String) {
        liveCategory = category
        tab = Tab.LIVE
    }
}
