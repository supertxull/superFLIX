package com.superflix.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import com.superflix.app.App

sealed class Screen {
    /** Biblioteca: pantalla principal. */
    data object Home : Screen()
    data object Torrents : Screen()
    data class Detail(val id: String) : Screen()
    data object Add : Screen()
    data class Pick(val id: Int) : Screen()
    data object Settings : Screen()
    /** Elegir carpeta de descargas. */
    data object Folder : Screen()
}

object Nav {
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val top: Screen get() = stack.last()
    fun go(s: Screen) { if (top != s) stack.add(s) }
    fun back(): Boolean { if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }; return false }
    /** Cambiar de pestaña: ATRÁS desde Torrents o Ajustes vuelve a la Biblioteca. */
    fun tab(s: Screen) { stack.clear(); stack.add(Screen.Home); if (s != Screen.Home) stack.add(s) }
    /** Sustituye la pantalla actual (p. ej. Añadir → Elegir archivos). */
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
}

@Composable
fun Root() {
    BackHandler(enabled = Nav.stack.size > 1) { Nav.back() }
    Box(Modifier.fillMaxSize().background(C.backdrop)) {
        when (val s = Nav.top) {
            Screen.Home -> LibraryScreen()
            Screen.Torrents -> TorrentsScreen()
            is Screen.Detail -> DetailScreen(s.id)
            Screen.Add -> AddScreen()
            is Screen.Pick -> PickScreen(s.id)
            Screen.Settings -> SettingsScreen()
            Screen.Folder -> FolderScreen()
        }
        App.finishedNotice?.let { d -> FinishedDialog(d) }
        ToastHost(Modifier.fillMaxSize())
    }
}
