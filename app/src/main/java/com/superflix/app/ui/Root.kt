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
    data object Home : Screen()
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
    /** Sustituye la pantalla actual (p. ej. Añadir → Elegir archivos). */
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
}

@Composable
fun Root() {
    BackHandler(enabled = Nav.stack.size > 1) { Nav.back() }
    Box(Modifier.fillMaxSize().background(C.backdrop)) {
        when (val s = Nav.top) {
            Screen.Home -> HomeScreen()
            Screen.Add -> AddScreen()
            is Screen.Pick -> PickScreen(s.id)
            Screen.Settings -> SettingsScreen()
            Screen.Folder -> FolderScreen()
        }
        App.finishedNotice?.let { d -> FinishedDialog(d) }
        ToastHost(Modifier.fillMaxSize())
    }
}
