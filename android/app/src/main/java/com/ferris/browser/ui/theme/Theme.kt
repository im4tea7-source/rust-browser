package com.ferris.browser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ferris.browser.ui.aero.AeroPalette
import com.ferris.browser.ui.aero.FerrisThemeSpec
import com.ferris.browser.ui.aero.LocalAero
import com.ferris.browser.ui.aero.LocalAeroSpec
import com.ferris.browser.ui.aero.themeById

// Ferris accent seeds (kept for API compatibility)
val FerrisSeed = Color(0xFF10B0D6)
val RustOrange = Color(0xFFDEA584)
val DeepSea = Color(0xFF0A3A55)
val Forest = Color(0xFF79D957)
val Sunset = Color(0xFFFF8A4C)

private fun dayScheme(p: AeroPalette) = lightColorScheme(
    primary = p.aqua,
    onPrimary = Color.White,
    primaryContainer = p.aqua.copy(alpha = 0.18f),
    onPrimaryContainer = p.textPrimary,
    secondary = p.lime,
    onSecondary = Color(0xFF0B2A00),
    tertiary = p.blobC,
    background = p.skyBottom,
    onBackground = p.textPrimary,
    surface = Color(0xFFF7FEFF),
    onSurface = p.textPrimary,
    surfaceVariant = Color(0xFFE4F4FA),
    onSurfaceVariant = p.textSecondary,
    outline = Color(0xFF9CC2D1),
    error = p.danger,
    onError = Color.White,
)

private fun nightScheme(p: AeroPalette) = darkColorScheme(
    primary = p.aqua,
    onPrimary = Color(0xFF00202B),
    primaryContainer = p.aqua.copy(alpha = 0.24f),
    onPrimaryContainer = p.textPrimary,
    secondary = p.lime,
    onSecondary = Color(0xFF062A00),
    tertiary = p.blobC,
    background = p.skyTop,
    onBackground = p.textPrimary,
    surface = Color(0xFF0B2C3A),
    onSurface = p.textPrimary,
    surfaceVariant = Color(0xFF10323F),
    onSurfaceVariant = p.textSecondary,
    outline = Color(0xFF2E5A6B),
    error = p.danger,
    onError = Color(0xFF2A000A),
)

/** Rounded, glass-friendly shape scale used by every Ferris surface. */
private val AeroShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** Accent presets offered in Themes; "ferris" keeps the theme's own colours. */
val accentPresets: List<Pair<String, androidx.compose.ui.graphics.Color>> = listOf(
    "ferris" to androidx.compose.ui.graphics.Color(0xFF35C7F0),
    "lagoon" to androidx.compose.ui.graphics.Color(0xFF17BCA8),
    "violet" to androidx.compose.ui.graphics.Color(0xFF9B7BFF),
    "rose" to androidx.compose.ui.graphics.Color(0xFFFF6F9C),
    "amber" to androidx.compose.ui.graphics.Color(0xFFFFB547),
    "lime" to androidx.compose.ui.graphics.Color(0xFF7CD86A),
    "ice" to androidx.compose.ui.graphics.Color(0xFF7FB8FF),
    "graphite" to androidx.compose.ui.graphics.Color(0xFF8DA2B4),
)

/** Resolve a preset name (or `#RRGGBB`) to a colour; null = use the theme's own. */
fun accentFor(seed: String): androidx.compose.ui.graphics.Color? {
    if (seed.isBlank() || seed == "ferris") return null
    accentPresets.firstOrNull { it.first == seed }?.let { return it.second }
    if (seed.startsWith("#") && seed.length == 7) {
        val v = seed.substring(1).toLongOrNull(16) ?: return null
        return androidx.compose.ui.graphics.Color(0xFF000000L or v)
    }
    return null
}

@Composable
fun FerrisTheme(
    darkMode: String = "system",
    accentSeed: String = "ferris",
    themeId: String = "aero-glass",
    content: @Composable () -> Unit,
) {
    val systemDark = when (darkMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val spec: FerrisThemeSpec = themeById(themeId)
    // Fixed themes ignore the system setting; adaptive ones follow it.
    val base = spec.night?.let { if (systemDark) it else spec.day } ?: spec.day
    // Custom accent (v2.5.0): recolour the two accent slots, keep the theme's glass.
    val palette = accentFor(accentSeed)?.let { accent ->
        base.copy(
            aqua = accent,
            lime = androidx.compose.ui.graphics.lerp(accent, androidx.compose.ui.graphics.Color.White, 0.38f),
        )
    } ?: base
    CompositionLocalProvider(
        LocalAero provides palette,
        LocalAeroSpec provides spec,
    ) {
        MaterialTheme(
            colorScheme = if (palette.isDark) nightScheme(palette) else dayScheme(palette),
            shapes = AeroShapes,
            content = content,
        )
    }
}
