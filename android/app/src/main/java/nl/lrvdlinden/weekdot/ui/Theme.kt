package nl.lrvdlinden.weekdot.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import nl.lrvdlinden.weekdot.core.AppSettings
import nl.lrvdlinden.weekdot.core.Appearance
import nl.lrvdlinden.weekdot.core.ColorX

val WeekdotRed = Color(0xFFE8352F)

/** Colours the views use besides the Material scheme. */
data class WeekdotColors(
    val dark: Boolean,
    val accent: Color,
    val background: Color,
    val card: Color,
    val cardAlt: Color,
    val text: Color,
    val secondary: Color,
    val tertiary: Color,
    val separator: Color,
    val weekend: Color,
    val bar: Color,
)

val LocalWeekdot = staticCompositionLocalOf { colors(false, WeekdotRed) }

fun colors(dark: Boolean, accent: Color) = if (dark) WeekdotColors(
    dark = true, accent = accent, background = Color(0xFF000000), card = Color(0xFF1C1C1E), cardAlt = Color(0xFF2C2C2E),
    text = Color(0xFFF4F4F6), secondary = Color(0xFFA3A3AD), tertiary = Color(0xFF6C6C74), separator = Color(0xFF38383A),
    weekend = Color(0xFF111114), bar = Color(0xF22C2C2E),
) else WeekdotColors(
    dark = false, accent = accent, background = Color(0xFFF2F2F7), card = Color.White, cardAlt = Color(0xFFF2F2F7),
    text = Color(0xFF141418), secondary = Color(0xFF6E6E78), tertiary = Color(0xFFAEAEB2), separator = Color(0xFFE2E2E6),
    weekend = Color(0xFFF7F7FA), bar = Color(0xF2FFFFFF),
)

@Composable
fun WeekdotTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    val accent = Color(ColorX.parse(settings.accentHex))
    val c = colors(dark, accent)
    val scheme = if (dark) darkColorScheme(
        primary = accent, onPrimary = Color.White, background = c.background, surface = c.card, onSurface = c.text,
        onBackground = c.text, surfaceVariant = c.cardAlt, onSurfaceVariant = c.secondary, outline = c.separator,
        surfaceContainer = c.card, surfaceContainerHigh = c.cardAlt, surfaceContainerHighest = c.cardAlt, surfaceContainerLow = c.card,
        secondaryContainer = c.cardAlt, onSecondaryContainer = c.text,
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, background = c.background, surface = c.card, onSurface = c.text,
        onBackground = c.text, surfaceVariant = c.cardAlt, onSurfaceVariant = c.secondary, outline = c.separator,
        surfaceContainer = c.card, surfaceContainerHigh = Color.White, surfaceContainerHighest = c.cardAlt, surfaceContainerLow = c.card,
        secondaryContainer = Color(0xFFEDEDF2), onSecondaryContainer = c.text,
    )
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalWeekdot provides c,
        LocalDensity provides Density(density.density, density.fontScale * settings.textScale),
    ) {
        MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
    }
}
