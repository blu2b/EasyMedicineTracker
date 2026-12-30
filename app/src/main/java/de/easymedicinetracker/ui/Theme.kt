package de.easymedicinetracker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class MedColors(
    val bg: Color, val card: Color, val fg: Color, val muted: Color, val line: Color, val soft: Color,
    val accent: Color, val onAccent: Color, val tint: Color, val okBg: Color, val okFg: Color, val warnBg: Color, val warnFg: Color, val danger: Color,
)

internal val Light = MedColors(
    bg = Color(0xFFF7F7F5), card = Color.White, fg = Color(0xFF18181B), muted = Color(0xFF52525B), line = Color(0xFFE4E4E7), soft = Color(0xFFEFEFED),
    accent = Color(0xFF0F5C63), onAccent = Color.White, tint = Color(0xFFDDECEC), okBg = Color(0xFFD1FAE5), okFg = Color(0xFF065F46),
    warnBg = Color(0xFFFEF3C7), warnFg = Color(0xFF78350F), danger = Color(0xFFB91C1C),
)

internal val Dark = MedColors(
    bg = Color(0xFF111214), card = Color(0xFF1C1D21), fg = Color(0xFFF4F4F5), muted = Color(0xFFA1A1AA), line = Color(0xFF2C2D32), soft = Color(0xFF27282C),
    accent = Color(0xFF8FD0D4), onAccent = Color(0xFF06282B), tint = Color(0xFF173A3D), okBg = Color(0xFF0F2E22), okFg = Color(0xFF6EE7A8),
    warnBg = Color(0xFF3A2A0C), warnFg = Color(0xFFFCD34D), danger = Color(0xFFFCA5A5),
)

private val LocalColors = staticCompositionLocalOf { Light }

object Med { val c: MedColors @Composable get() = LocalColors.current }

@Composable
fun MedTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) Dark else Light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.accent, onPrimary = c.onAccent, secondary = c.accent, onSecondary = c.onAccent, tertiary = c.accent, onTertiary = c.onAccent, primaryContainer = c.tint, onPrimaryContainer = c.fg,
        secondaryContainer = c.tint, onSecondaryContainer = c.fg, tertiaryContainer = c.tint, onTertiaryContainer = c.fg,
        background = c.bg, onBackground = c.fg, surface = c.bg, onSurface = c.fg, surfaceVariant = c.soft, onSurfaceVariant = c.muted,
        outline = c.muted, outlineVariant = c.line, error = c.danger,
        surfaceContainer = c.card, surfaceContainerHigh = c.card, surfaceContainerHighest = c.soft, surfaceContainerLow = c.bg,
    )
    CompositionLocalProvider(LocalColors provides c) {
        MaterialTheme(colorScheme = scheme) { CompositionLocalProvider(LocalContentColor provides c.fg, content = content) }
    }
}
