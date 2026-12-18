package com.superflix.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.superflix.app.engine.PhoneServer

/** Calcula el QR (sin internet). Devuelve null si el texto no cabe. */
fun qrMatrix(text: String): BitMatrix? = try {
    QRCodeWriter().encode(
        text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 4, EncodeHintType.CHARACTER_SET to "UTF-8"),
    )
} catch (_: Exception) { null }

/** Dibuja un QR en negro sobre blanco (el contraste que mejor leen las cámaras). */
@Composable
fun QrImage(text: String, size: Dp) {
    val m = remember(text) { qrMatrix(text) } ?: return
    Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(Color.White)) {
        Canvas(Modifier.size(size)) {
            val cell = this.size.width / m.width
            for (y in 0 until m.height) for (x in 0 until m.width) {
                if (m.get(x, y)) drawRect(Color(0xFF07090F), Offset(x * cell, y * cell), Size(cell + 0.6f, cell + 0.6f))
            }
        }
    }
}

/**
 * Panel fijo de la pantalla de inicio con el QR. Ocupa ~26 % del ancho de la tele para poder
 * leerlo a unos 2 m (regla práctica: distancia de lectura ≈ 10 veces el lado del QR).
 */
@Composable
fun PhonePanel() {
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val qr = minOf(cfg.screenWidthDp * 0.26f, cfg.screenHeightDp * 0.50f).dp
    Column(
        Modifier.width(qr + 48.dp).clip(RoundedCornerShape(18.dp)).background(C.bg2)
            .border(1.dp, C.border, RoundedCornerShape(18.dp)).padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Añadir desde el móvil", style = T.h2, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        if (PhoneServer.running) {
            QrImage(PhoneServer.link, qr)
            Spacer(Modifier.height(14.dp))
            Text("Escanéalo con la cámara del móvil, en la misma wifi, y pega el enlace magnet.", style = T.body, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Btn(null, "Manual", { PhoneServer.showManual = true })
        } else {
            Text("La TV Box no está conectada a la red, así que no hay QR.", style = T.body, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Btn(null, "Reintentar", { PhoneServer.start() })
        }
    }
}

/** "Manual": la dirección y el código, para cuando no se puede escanear el QR. */
@Composable
fun ManualDialog() {
    val f = remember { FocusRequester() }
    val close = { PhoneServer.showManual = false }
    DialogBox("Conexión manual", close) {
        Text("Si no puedes escanear el QR, abre el navegador del móvil (en la misma wifi) y escribe:", style = T.body)
        Spacer(Modifier.height(12.dp))
        Text(PhoneServer.address.removePrefix("http://"), style = T.h1)
        Spacer(Modifier.height(8.dp))
        Text(buildAnnotatedString {
            append("Código: ")
            withStyle(SpanStyle(color = C.text, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = 2.sp)) { append(PhoneServer.code) }
        }, style = T.body)
        Spacer(Modifier.height(16.dp))
        Btn(null, "Hecho", close, accent = true, focusRequester = f)
    }
    LaunchedEffect(Unit) { try { f.requestFocus() } catch (_: Exception) { } }
}
