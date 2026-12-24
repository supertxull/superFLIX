package com.superflix.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.superflix.app.App
import com.superflix.app.data.Fmt
import com.superflix.app.engine.PhoneServer
import com.superflix.app.tv.ui.Overlay
import com.superflix.app.tv.ui.Tab as TvTab
import com.superflix.app.tv.ui.Nav as TvNav
import com.superflix.app.tv.App as Tv

sealed class Screen {
    /** Base (las secciones del menú lateral). */
    data object Home : Screen()
    data object Torrents : Screen()
    data object Add : Screen()
    data class Pick(val id: Int) : Screen()
    data class Detail(val id: String) : Screen()
    data object Settings : Screen()
    /** Elegir carpeta: "save" (películas y series) o "music" (música y fotos). */
    data class Folder(val target: String = "save") : Screen()
}

/** Pantallas a pantalla completa de superFLIX (ficha, elegir archivos, carpeta…) encima del menú. */
object Nav {
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val top: Screen get() = stack.last()
    fun go(s: Screen) {
        when (s) {
            Screen.Torrents -> { tab(s); return }
            Screen.Settings -> { tab(s); return }
            Screen.Home -> { stack.clear(); stack.add(Screen.Home); return }
            else -> if (top != s) stack.add(s)
        }
    }
    fun back(): Boolean { if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }; return false }
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
    /** Cambiar de sección del menú lateral. */
    fun tab(s: Screen) {
        stack.clear(); stack.add(Screen.Home)
        TvNav.tab = when (s) {
            Screen.Torrents -> TvTab.TORRENTS
            Screen.Settings -> TvTab.SETTINGS
            else -> TvTab.LIBRARY
        }
    }
}

@Composable
fun Root(finish: () -> Unit) {
    com.superflix.app.tv.ui.TvBoot()
    var lastBack by remember { mutableLongStateOf(0L) }
    val tvTop = TvNav.top
    val flixTop = Nav.top
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); com.superflix.app.tv.ui.focusTab() }

    BackHandler {
        when {
            Nav.back() -> Unit
            TvNav.pop() -> Unit
            TvNav.tab != TvTab.HOME -> { TvNav.tab = TvTab.HOME; com.superflix.app.tv.ui.focusTab(TvTab.HOME) }
            Tv.prefs.asHome -> com.superflix.app.tv.ui.focusTab()
            System.currentTimeMillis() - lastBack < 2500 -> finish()
            else -> { lastBack = System.currentTimeMillis(); Toast.show("Pulsa ATRÁS otra vez para salir") }
        }
    }

    Box(Modifier.fillMaxSize().background(C.bg)) {
        when {
            tvTop != null -> when (tvTop) {
                is Overlay.Live -> com.superflix.app.tv.ui.screens.LivePlayerScreen(tvTop)
                is Overlay.Local -> com.superflix.app.tv.ui.screens.LocalPlayerScreen(tvTop)
                is Overlay.Photos -> com.superflix.app.tv.ui.screens.PhotoViewerScreen(tvTop)
                is Overlay.ShowDetail -> com.superflix.app.tv.ui.screens.ShowDetailScreen(tvTop)
                is Overlay.AlbumDetail -> com.superflix.app.tv.ui.screens.AlbumDetailScreen(tvTop)
                Overlay.NowPlaying -> com.superflix.app.tv.ui.screens.NowPlayingScreen()
            }
            flixTop != Screen.Home -> Box(Modifier.fillMaxSize().background(C.backdrop)) {
                when (flixTop) {
                    Screen.Add -> AddScreen()
                    is Screen.Pick -> PickScreen(flixTop.id)
                    is Screen.Detail -> DetailScreen(flixTop.id)
                    is Screen.Folder -> FolderScreen(flixTop.target)
                    else -> Unit
                }
            }
            else -> Row(Modifier.fillMaxSize()) {
                SideMenu()
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        com.superflix.app.tv.ui.theme.SuperTheme {
                            when (TvNav.tab) {
                                TvTab.HOME -> com.superflix.app.tv.ui.screens.HomeScreen()
                                TvTab.LIVE -> com.superflix.app.tv.ui.screens.LiveScreen()
                                TvTab.PLATFORMS -> com.superflix.app.tv.ui.screens.PlatformsScreen()
                                TvTab.MUSIC -> com.superflix.app.tv.ui.screens.MusicScreen()
                                TvTab.RADIO -> com.superflix.app.tv.ui.screens.RadioScreen()
                                TvTab.LIBRARY -> LibraryScreen()
                                TvTab.TORRENTS -> TorrentsScreen()
                                TvTab.SEARCH -> com.superflix.app.tv.ui.screens.SearchScreen()
                                TvTab.SETTINGS -> SettingsHost()
                            }
                        }
                    }
                    if (Tv.player.audioActive) com.superflix.app.tv.ui.NowPlayingBar()
                }
            }
        }
        App.finishedNotice?.let { d -> FinishedDialog(d) }
        if (PhoneServer.showManual && PhoneServer.running) ManualDialog()
        com.superflix.app.tv.ui.components.PinDialog()
        com.superflix.app.tv.ui.components.ToastHost(Modifier.fillMaxWidth())
        ToastHost(Modifier.fillMaxSize())
    }
}

/** Menú lateral común: TV, contenido, descargas y ajustes. */
@Composable
private fun SideMenu() {
    val active = App.engine.items.count { (!it.done && !it.paused) || it.moving } + App.engine.pending.size
    Column(
        Modifier.width(220.dp).fillMaxHeight().background(Color(0xFF0A0D16)).padding(start = 14.dp, end = 14.dp, top = 24.dp, bottom = 18.dp),
    ) {
        Box(Modifier.padding(start = 12.dp, bottom = 16.dp)) { Logo(26) }
        TvTab.entries.forEach { t ->
            val sel = TvNav.tab == t
            TvCard(
                onClick = { TvNav.tab = t; Nav.stack.clear(); Nav.stack.add(Screen.Home) },
                focusRequester = com.superflix.app.tv.ui.tabFocus[t],
                modifier = Modifier.fillMaxWidth().height(44.dp).padding(vertical = 2.dp), shape = RoundedCornerShape(12.dp),
                focusScale = 1.03f, glow = false, bg = if (sel) C.accent.copy(alpha = 0.22f) else Color.Transparent, focusedBg = C.accent,
            ) { f ->
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(t.icon, null, tint = if (f) C.bg else if (sel) C.accent else C.muted, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(t.label, style = T.title.copy(fontSize = 15.sp, color = if (f) C.bg else if (sel) C.text else Color(0xFFC9D1DE)), modifier = Modifier.weight(1f), maxLines = 1)
                    if (t == TvTab.TORRENTS && active > 0) Text("$active", style = T.tiny.copy(color = if (f) C.bg else Color(0xFFFF8197)))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.panel).padding(10.dp)) {
            Text(
                (if (App.engine.totalDown > 0) "↓ ${Fmt.speed(App.engine.totalDown)}\n" else "") +
                    "Libre: ${Fmt.size(com.superflix.app.data.Storage.freeLive(java.io.File(App.prefs.saveDir)))}",
                style = T.small,
            )
        }
    }
}

/** Ajustes: General (superFLIX) y Canales (la parte de TV). */
@Composable
private fun SettingsHost() {
    var sub by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    Row(Modifier.fillMaxSize().padding(top = 24.dp, start = 28.dp)) {
        Column(Modifier.width(150.dp)) {
            Text("Ajustes", style = T.h1)
            Spacer(Modifier.height(14.dp))
            Choice(sub == 0, "General", null, { sub = 0 })
            Spacer(Modifier.height(6.dp))
            Choice(sub == 1, "Canales", null, { sub = 1 })
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (sub == 0) SettingsScreen()
            else com.superflix.app.tv.ui.screens.SettingsScreen()
        }
    }
}
