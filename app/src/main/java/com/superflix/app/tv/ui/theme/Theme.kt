package com.superflix.app.tv.ui.theme

import com.superflix.app.R

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.superflix.app.R

object C {
    val bg = Color(0xFF07090F)
    val bg2 = Color(0xFF0C1120)
    val panel = Color(0xFF121826)
    val raised = Color(0xFF1B2335)
    val border = Color(0xFF2A3447)
    val text = Color(0xFFF2F6FC)
    val muted = Color(0xFFA9B3C4)
    val dim = Color(0xFF6B7586)
    val accent = Color(0xFFFF4D6A)
    val accentDeep = Color(0xFF4A0E1C)
    val live = Color(0xFFFF4D8D)
    val ok = Color(0xFF3DDC97)
    val warn = Color(0xFFFFB020)
    val scrim = Color(0xCC05070C)

    val backdrop = Brush.linearGradient(listOf(Color(0xFF0B1230), Color(0xFF07090F), Color(0xFF120A1E)))
    val heroFade = Brush.horizontalGradient(listOf(Color(0xFF07090F), Color(0xE607090F), Color(0x0007090F)))
    val bottomFade = Brush.verticalGradient(listOf(Color(0x0007090F), Color(0xFF07090F)))
    val cardShine = Brush.linearGradient(listOf(Color(0xFF1E2A44), Color(0xFF121826)))
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)
val Display = FontFamily(Font(R.font.interdisplay_extrabold, FontWeight.ExtraBold))

object T {
    val hero = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 38.sp, color = C.text, letterSpacing = (-0.5).sp)
    val h1 = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, color = C.text)
    val h2 = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = C.text)
    val title = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = C.text)
    val body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, color = C.muted, lineHeight = 20.sp)
    val small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = C.muted)
    val tiny = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = C.dim, letterSpacing = 0.8.sp)
    val number = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = C.dim)
}

@Composable
fun SuperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.accent, onPrimary = C.bg, background = C.bg, surface = C.panel,
            onSurface = C.text, onBackground = C.text, secondary = C.live,
        ),
        content = content,
    )
}
