package com.superflix.app.ui

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay

object Toast {
    var message by mutableStateOf<String?>(null)
    var stamp by mutableLongStateOf(0L)
    fun show(m: String) { message = m; stamp = System.currentTimeMillis() }
}

@Composable
fun ToastHost(modifier: Modifier = Modifier) {
    val msg = Toast.message
    LaunchedEffect(Toast.stamp) { if (msg != null) { delay(3500); Toast.message = null } }
    Box(modifier) {
        AnimatedVisibility(msg != null, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }, modifier = Modifier.align(Alignment.TopCenter)) {
            Box(Modifier.padding(top = 18.dp).clip(RoundedCornerShape(24.dp)).background(C.raised).border(1.dp, C.border, RoundedCornerShape(24.dp)).padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(msg ?: "", style = T.title)
            }
        }
    }
}

/**
 * Elemento pensado para el mando: crece y se ilumina al recibir el foco. OK = pulsar.
 */
@Composable
fun TvCard(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    shape: Shape = RoundedCornerShape(14.dp),
    focusScale: Float = 1.04f,
    bg: Color = C.panel,
    focusedBg: Color = C.raised,
    glow: Boolean = true,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var down by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusScale else 1f, tween(160), label = "scale")
    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { if (!it.isFocused) down = false; focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                when (e.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                        when (e.type) {
                            KeyEventType.KeyDown -> if (e.nativeKeyEvent.repeatCount == 0) down = true
                            KeyEventType.KeyUp -> { if (down && enabled) onClick(); down = false }
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .pointerInput(onClick, enabled) { detectTapGestures(onTap = { if (enabled) onClick() }) }
            .then(if (focused && glow) Modifier.drawBehind {
                val e = 5.dp.toPx()
                val outline = shape.createOutline(androidx.compose.ui.geometry.Size(size.width + 2 * e, size.height + 2 * e), layoutDirection, this)
                translate(-e, -e) { drawOutline(outline, C.accent.copy(alpha = 0.28f)) }
            } else Modifier)
            .clip(shape)
            .background(if (focused) focusedBg else bg)
            .border(if (focused) 3.dp else 1.dp, if (focused) C.accent else C.border.copy(alpha = 0.45f), shape),
    ) { content(focused) }
}

@Composable
fun Btn(
    icon: ImageVector?, label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    accent: Boolean = false, enabled: Boolean = true, focusRequester: FocusRequester? = null,
) {
    TvCard(
        onClick = onClick, modifier = modifier.height(42.dp), shape = RoundedCornerShape(21.dp), focusScale = 1.05f,
        bg = if (accent) C.accent.copy(alpha = 0.20f) else C.panel, focusedBg = C.accent, glow = false,
        enabled = enabled, focusRequester = focusRequester,
    ) { f ->
        Row(Modifier.fillMaxHeight().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, tint = if (f) C.bg else if (accent) C.accent else C.text, modifier = Modifier.size(20.dp))
            if (label.isNotEmpty()) {
                if (icon != null) Spacer(Modifier.width(8.dp))
                Text(label, style = T.title.copy(color = if (f) C.bg else C.text, fontSize = 14.sp), maxLines = 1)
            }
        }
    }
}

/** Casilla de verificación manejable con el mando. */
@Composable
fun Check(checked: Boolean, label: String, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, sub: String? = null) {
    TvCard(
        onClick = { onChange(!checked) }, modifier = modifier.height(if (sub != null) 54.dp else 42.dp),
        shape = RoundedCornerShape(12.dp), focusScale = 1.02f, glow = false, bg = C.panel, focusedBg = C.raised,
    ) { _ ->
        Row(Modifier.fillMaxHeight().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, null,
                tint = if (checked) C.accent else C.muted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            androidx.compose.foundation.layout.Column {
                Text(label, style = T.title.copy(fontSize = 14.sp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (sub != null) Text(sub, style = T.small, maxLines = 1)
            }
        }
    }
}

@Composable
fun Pill(text: String, color: Color = C.accent, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(text, style = T.tiny.copy(color = color, fontWeight = FontWeight.Bold))
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = C.accent) {
    Box(modifier.height(8.dp).clip(RoundedCornerShape(4.dp)).background(C.border)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color))
    }
}

/** Aviso destacado (permiso que falta, FAT32, sin VPN…). */
@Composable
fun Banner(text: String, color: Color = C.warn, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = T.body.copy(color = C.text), modifier = Modifier.weight(1f))
        if (action != null) { Spacer(Modifier.width(12.dp)); action() }
    }
}

/** Permite salir de un cuadro de texto con las flechas ↑↓ del mando. */
@Composable
fun dpadEscape(): Modifier {
    val fm = LocalFocusManager.current
    return Modifier.onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (e.nativeKeyEvent.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> { fm.moveFocus(FocusDirection.Down); true }
            KeyEvent.KEYCODE_DPAD_UP -> { fm.moveFocus(FocusDirection.Up); true }
            else -> false
        }
    }
}

/** Opción excluyente (botón de radio) manejable con el mando. */
@Composable
fun Choice(selected: Boolean, label: String, sub: String?, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true) {
    TvCard(
        onClick = onClick, modifier = modifier.height(if (sub != null) 54.dp else 42.dp), enabled = enabled,
        shape = RoundedCornerShape(12.dp), focusScale = 1.02f, glow = false, bg = if (selected) C.accent.copy(alpha = 0.14f) else C.panel, focusedBg = C.raised,
    ) { _ ->
        Row(Modifier.fillMaxHeight().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, null,
                tint = if (selected) C.accent else C.muted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            androidx.compose.foundation.layout.Column {
                Text(label, style = T.title.copy(fontSize = 14.sp), maxLines = 1)
                if (sub != null) Text(sub, style = T.small, maxLines = 1)
            }
        }
    }
}
