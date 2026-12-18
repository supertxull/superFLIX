package com.superflix.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 4, EncodeHintType.CHARACTER_SET to "UTF-8"),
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

/** Ventana con el QR: lo escaneas con el móvil y se abre la página para pegar el magnet. */
@Composable
fun QrDialog() {
    val f = remember { FocusRequester() }
    val close = { PhoneServer.showQr = false }
    DialogBox("Añadir desde el móvil", close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QrImage(PhoneServer.link, 232.dp)
            Spacer(Modifier.width(26.dp))
            Column(Modifier.width(360.dp)) {
                Text("Escanea el código con la cámara del móvil (conectado a la misma wifi). Se abre la página de superFLIX ya desbloqueada: pega el enlace magnet y pulsa Añadir.", style = T.body)
                Spacer(Modifier.height(12.dp))
                Text(buildAnnotatedString {
                    append("¿Sin cámara? Abre ")
                    withStyle(SpanStyle(color = C.text, fontWeight = FontWeight.Bold)) { append(PhoneServer.address) }
                    append(" y escribe el código ")
                    withStyle(SpanStyle(color = C.text, fontWeight = FontWeight.Bold)) { append(PhoneServer.code) }
                    append(".\nSe apaga solo a los 15 minutos sin uso.")
                }, style = T.small)
                Spacer(Modifier.height(16.dp))
                Row {
                    Btn(null, "Hecho", close, accent = true, focusRequester = f)
                    Spacer(Modifier.width(8.dp))
                    Btn(null, "Apagar el acceso", { PhoneServer.stop() })
                }
            }
        }
    }
    LaunchedEffect(Unit) { try { f.requestFocus() } catch (_: Exception) { } }
}
