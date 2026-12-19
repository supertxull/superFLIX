@file:OptIn(ExperimentalFoundationApi::class)

package com.superflix.app.tv.ui.components

import android.view.KeyEvent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.Display
import com.superflix.app.tv.ui.theme.T

/**
 * Tarjeta pensada para mando: crece y se ilumina al recibir el foco.
 * OK = pulsar; mantener OK o tecla MENÚ = acción secundaria (p. ej. favorito).
 */
@Composable
fun TvCard(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(14.dp),
    focusScale: Float = 1.06f,
    bg: Color = C.panel,
    focusedBg: Color = C.raised,
    glow: Boolean = true,
    focusRequester: FocusRequester? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var down by remember { mutableStateOf(false) }
    var longFired by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusScale else 1f, tween(170), label = "scale")
    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocus?.invoke()
                if (!it.isFocused) { down = false; longFired = false }
                focused = it.isFocused
            }
            .onPreviewKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                when (code) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                        when (e.type) {
                            KeyEventType.KeyDown -> {
                                val n = e.nativeKeyEvent
                                if (n.repeatCount == 0) { down = true; longFired = false }
                                else if (!longFired && onLongClick != null && (n.isLongPress || n.repeatCount >= 6)) { longFired = true; onLongClick() }
                            }
                            KeyEventType.KeyUp -> {
                                if (down && !longFired) onClick()
                                down = false; longFired = false
                            }
                        }
                        true
                    }
                    KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BOOKMARK -> {
                        if (onLongClick != null && e.type == KeyEventType.KeyUp) onLongClick()
                        onLongClick != null
                    }
                    else -> false
                }
            }
            .focusable()
            .pointerInput(onClick, onLongClick) { detectTapGestures(onTap = { onClick() }, onLongPress = { onLongClick?.invoke() }) }
            // Marca de selección: un halo luminoso alrededor (sin sombra difuminada, que es lenta en la TV Box).
            .then(if (focused && glow) Modifier.drawBehind {
                val e = 5.dp.toPx()
                val outline = shape.createOutline(androidx.compose.ui.geometry.Size(size.width + 2 * e, size.height + 2 * e), layoutDirection, this)
                translate(-e, -e) {
                    drawOutline(outline, C.accent.copy(alpha = 0.30f))
                }
            } else Modifier)
            .clip(shape)
            .background(if (focused) focusedBg else bg)
            .border(if (focused) 3.dp else 1.dp, if (focused) C.accent else C.border.copy(alpha = 0.45f), shape),
    ) { content(focused) }
}

/** Logotipo remoto con iniciales de respaldo si no carga. */
@Composable
fun Logo(url: String?, name: String, modifier: Modifier = Modifier, textSize: Int = 18, contentScale: ContentScale = ContentScale.Fit) {
    var failed by remember(url) { mutableStateOf(url == null) }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (failed) {
            Text(initials(name), style = T.h2.copy(fontSize = textSize.sp, fontFamily = Display, color = C.accent), textAlign = TextAlign.Center)
        }
        if (url != null) {
            AsyncImage(
                model = url, contentDescription = name, contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onState = { s -> failed = s is AsyncImagePainter.State.Error },
            )
        }
    }
}

fun initials(name: String): String {
    val w = name.split(' ', '-', '_').filter { it.isNotBlank() && it.first().isLetterOrDigit() }
    return when {
        w.isEmpty() -> "TV"
        w.size == 1 -> w[0].take(3).uppercase()
        else -> (w[0].take(1) + w[1].take(1) + (w.getOrNull(2)?.take(1) ?: "")).uppercase()
    }
}

@Composable
fun SectionTitle(text: String, trailing: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.padding(start = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text(text, style = T.h2)
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            Text(trailing, style = T.small.copy(color = C.dim))
        }
    }
}

@Composable
fun Pill(text: String, color: Color = C.accent, modifier: Modifier = Modifier, filled: Boolean = false) {
    Box(
        modifier.clip(RoundedCornerShape(50))
            .background(if (filled) color else color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, style = T.tiny.copy(color = if (filled) C.bg else color, fontWeight = FontWeight.Bold))
    }
}

@Composable
fun LiveDot() {
    val t = rememberInfiniteTransition(label = "live")
    val a by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(8.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(C.live))
}

/** Barras de ecualizador animadas para lo que está sonando. */
@Composable
fun EqBars(active: Boolean, color: Color = C.accent, height: Dp = 16.dp) {
    val t = rememberInfiniteTransition(label = "eq")
    val v1 by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "1")
    val v2 by t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(560), RepeatMode.Reverse), label = "2")
    val v3 by t.animateFloat(0.5f, 0.9f, infiniteRepeatable(tween(340), RepeatMode.Reverse), label = "3")
    Row(Modifier.height(height), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        listOf(v1, v2, v3, v2 * 0.8f).forEach { v ->
            Box(Modifier.width(3.dp).fillMaxHeight(if (active) v else 0.2f).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color = C.accent) {
    Box(modifier.height(3.dp).clip(RoundedCornerShape(2.dp)).background(C.border)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

@Composable
fun IconButtonTv(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Boolean = false, focusRequester: FocusRequester? = null) {
    TvCard(
        onClick = onClick, modifier = modifier.height(44.dp), shape = RoundedCornerShape(22.dp), focusScale = 1.05f,
        bg = if (accent) C.accent.copy(alpha = 0.18f) else C.panel, focusedBg = C.accent, glow = false, focusRequester = focusRequester,
    ) { f ->
        Row(Modifier.fillMaxHeight().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (f) C.bg else if (accent) C.accent else C.text, modifier = Modifier.size(20.dp))
            if (label.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(label, style = T.title.copy(color = if (f) C.bg else C.text, fontSize = 14.sp), maxLines = 1)
            }
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(460.dp)) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(C.accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = C.accent, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(title, style = T.h2, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(text, style = T.body, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (action != null) { Spacer(Modifier.height(18.dp)); action() }
        }
    }
}

fun fmtTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

fun fmtSize(b: Long): String = when {
    b >= 1L shl 40 -> "%.1f TB".format(b / (1L shl 40).toDouble())
    b >= 1L shl 30 -> "%.0f GB".format(b / (1L shl 30).toDouble())
    else -> "%.0f MB".format(b / (1L shl 20).toDouble())
}
