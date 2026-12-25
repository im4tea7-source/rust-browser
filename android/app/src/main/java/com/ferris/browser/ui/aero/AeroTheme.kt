package com.ferris.browser.ui.aero

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Ferris "Aero Glass" palette — a 2026 interpretation of Frutiger Aero:
 * sky/water gradients, glossy glass, lime-green + aqua accents, specular highlights.
 */
@Immutable
data class AeroPalette(
    val isDark: Boolean,
    // atmosphere
    val skyTop: Color,
    val skyBottom: Color,
    val blobA: Color,
    val blobB: Color,
    val blobC: Color,
    // glass
    val glassTop: Color,
    val glassBottom: Color,
    val glassBorder: Color,
    val glassShadow: Color,
    // type
    val textPrimary: Color,
    val textSecondary: Color,
    // accents
    val aqua: Color,
    val lime: Color,
    val deep: Color,
    val danger: Color,
)

val LocalAero = staticCompositionLocalOf { FerrisThemes.first().day }

@Composable
fun aero(): AeroPalette = LocalAero.current
