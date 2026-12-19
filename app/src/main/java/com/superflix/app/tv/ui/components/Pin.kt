@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.superflix.app.tv.ui.components

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.superflix.app.tv.App
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.delay
import java.security.MessageDigest

/** Control parental: PIN de 4 cifras. El desbloqueo dura hasta que superFLIX pasa a segundo plano. */
object Parental {
    class Request(val title: String, val text: String, val setNew: Boolean, val onOk: (String) -> Unit)

    var request by mutableStateOf<Request?>(null)
    var unlocked by mutableStateOf(false)

    fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest("supertv:$pin".toByteArray()).joinToString("") { "%02x".format(it) }

    val hasPin: Boolean get() = App.prefs.pinHash != null

    /** Pide el PIN (si existe) y ejecuta la acción si es correcto. Sin PIN configurado, la ejecuta directamente. */
    fun verify(title: String = "Introduce el PIN", action: () -> Unit) {
        if (!hasPin) { action(); return }
        request = Request(title, "Contenido protegido por el control parental", false) { pin ->
            if (hash(pin) == App.prefs.pinHash) { unlocked = true; request = null; action() }
            else Toast.show("PIN incorrecto")
        }
    }

    fun unlock(then: () -> Unit = {}) = verify("Desbloquear contenido") { unlocked = true; then() }

    /** Crea o cambia el PIN (pide el actual antes, si existe). */
    fun setNewPin(done: () -> Unit = {}) {
        val ask = {
            request = Request("Nuevo PIN", "Elige 4 cifras que recuerdes", true) { first ->
                request = Request("Repite el PIN", "Para comprobar que no hay error", true) { second ->
                    request = null
                    if (first == second) { App.prefs.changePin(hash(first)); unlocked = true; Toast.show("PIN guardado"); done() }
                    else Toast.show("Los PIN no coinciden, inténtalo de nuevo")
                }
            }
        }
        if (hasPin) verify("PIN actual") { ask() } else ask()
    }
}

@Composable
fun PinDialog() {
    val r = Parental.request ?: return
    var pin by remember(r) { mutableStateOf("") }
    val first = remember { FocusRequester() }
    LaunchedEffect(r) { delay(80); try { first.requestFocus() } catch (_: Exception) { } }
    LaunchedEffect(pin) {
        if (pin.length == 4) { delay(150); val p = pin; pin = ""; r.onOk(p) }
    }
    BackHandler { Parental.request = null }
    // Al cerrarse el diálogo, la pantalla de debajo recupera el foco.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.superflix.app.tv.ui.Nav.returnFocus++ } }
    fun press(d: String) { if (pin.length < 4) pin += d }

    Box(
        // El foco no puede salir del teclado del PIN hacia las tarjetas de detrás.
        Modifier.fillMaxSize().background(C.scrim)
            .focusProperties { exit = { androidx.compose.ui.focus.FocusRequester.Cancel } }
            .focusGroup()
            .onPreviewKeyEvent { e ->
            val c = e.nativeKeyEvent.keyCode
            if (e.type == KeyEventType.KeyDown) {
                when (c) {
                    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> { press("${c - KeyEvent.KEYCODE_0}"); true }
                    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> { press("${c - KeyEvent.KEYCODE_NUMPAD_0}"); true }
                    KeyEvent.KEYCODE_DEL -> { pin = pin.dropLast(1); true }
                    else -> false
                }
            } else false
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.clip(RoundedCornerShape(24.dp)).background(C.panel).padding(28.dp).width(330.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Rounded.Lock, null, tint = C.accent, modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(8.dp))
            Text(r.title, style = T.h2)
            Text(r.text, style = T.small, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(4) { i ->
                    Box(Modifier.size(18.dp).clip(CircleShape).background(if (i < pin.length) C.accent else C.raised).border(1.dp, C.border, CircleShape))
                }
            }
            Spacer(Modifier.height(18.dp))
            val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✕")
            keys.chunked(3).forEachIndexed { row, line ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    line.forEachIndexed { col, k ->
                        TvCard(
                            onClick = {
                                when (k) { "⌫" -> pin = pin.dropLast(1); "✕" -> Parental.request = null; else -> press(k) }
                            },
                            focusRequester = if (row == 0 && col == 0) first else null,
                            shape = RoundedCornerShape(14.dp), glow = false, focusScale = 1.08f, focusedBg = C.accent,
                            modifier = Modifier.size(width = 78.dp, height = 52.dp),
                        ) { f -> Text(k, style = T.h2.copy(fontSize = 22.sp, color = if (f) C.bg else C.text), modifier = Modifier.align(Alignment.Center)) }
                    }
                }
            }
            Text("También puedes usar los números del mando", style = T.small.copy(color = C.dim, fontSize = 11.sp))
        }
    }
}
