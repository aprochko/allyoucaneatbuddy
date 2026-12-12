package eu.psapps.nyam.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The web app's tokens (web/src/index.css), theme «Мята». */
@Immutable
data class Palette(
    val bg: Color, val surface: Color, val surface2: Color, val surface3: Color,
    val ink: Color, val ink2: Color, val ink3: Color, val line: Color,
    val accent: Color, val accentInk: Color,
    val energy: Color, val protein: Color, val fat: Color, val carbs: Color, val fiber: Color, val water: Color,
    val danger: Color,
) {
    val accentSoft get() = accent.copy(alpha = 0.12f)
}

val Light = Palette(
    bg = Color(0xFFF3F5F2), surface = Color.White, surface2 = Color(0xFFF1F4F0), surface3 = Color(0xFFE6EAE5),
    ink = Color(0xFF0D1411), ink2 = Color(0xFF55615B), ink3 = Color(0xFF8A948F), line = Color(0x140D1411),
    accent = Color(0xFF0F9F6E), accentInk = Color.White,
    energy = Color(0xFFFF6A3D), protein = Color(0xFF7B61FF), fat = Color(0xFFFFB020), carbs = Color(0xFF2D9CFF),
    fiber = Color(0xFF5DB83C), water = Color(0xFF2BB5E8), danger = Color(0xFFE5484D),
)

val Dark = Palette(
    bg = Color(0xFF0A0C0B), surface = Color(0xFF151917), surface2 = Color(0xFF1D221F), surface3 = Color(0xFF272D29),
    ink = Color(0xFFF1F5F2), ink2 = Color(0xFFA3AEA8), ink3 = Color(0xFF6B7570), line = Color(0x14FFFFFF),
    accent = Color(0xFF34D399), accentInk = Color(0xFF04120C),
    energy = Color(0xFFFF7A50), protein = Color(0xFF9B87FF), fat = Color(0xFFFFC043), carbs = Color(0xFF4DAEFF),
    fiber = Color(0xFF7ED35A), water = Color(0xFF4CC9F0), danger = Color(0xFFFF6B6F),
)

val LocalPalette = staticCompositionLocalOf { Light }

object Nyam {
    val c: Palette @Composable get() = LocalPalette.current
}

private val Type = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun NyamTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    val scheme = if (dark) {
        darkColorScheme(primary = p.accent, onPrimary = p.accentInk, background = p.bg, onBackground = p.ink,
            surface = p.surface, onSurface = p.ink, surfaceVariant = p.surface2, onSurfaceVariant = p.ink2,
            outline = p.line, error = p.danger)
    } else {
        lightColorScheme(primary = p.accent, onPrimary = p.accentInk, background = p.bg, onBackground = p.ink,
            surface = p.surface, onSurface = p.ink, surfaceVariant = p.surface2, onSurfaceVariant = p.ink2,
            outline = p.line, error = p.danger)
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = Type, content = content)
    }
}
