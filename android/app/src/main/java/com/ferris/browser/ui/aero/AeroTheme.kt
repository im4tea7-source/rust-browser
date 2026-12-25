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

val AeroDay = AeroPalette(
    isDark = false,
    skyTop = Color(0xFFDCF3FF),
    skyBottom = Color(0xFFF3FFFA),
    blobA = Color(0xFF67E0F2),
    blobB = Color(0xFFA9EC74),
    blobC = Color(0xFF8E7CFF),
    glassTop = Color(0xD9FFFFFF),
    glassBottom = Color(0x66FFFFFF),
    glassBorder = Color(0xF2FFFFFF),
    glassShadow = Color(0x33002B3D),
    textPrimary = Color(0xFF062B39),
    textSecondary = Color(0xFF3D6B7C),
    aqua = Color(0xFF10B0D6),
    lime = Color(0xFF79D957),
    deep = Color(0xFF0A3A55),
    danger = Color(0xFFDD425B),
)

val AeroNight = AeroPalette(
    isDark = true,
    skyTop = Color(0xFF030F18),
    skyBottom = Color(0xFF06222C),
    blobA = Color(0xFF1A8AA8),
    blobB = Color(0xFF2E8F5C),
    blobC = Color(0xFF4A3AAA),
    glassTop = Color(0x2BFFFFFF),
    glassBottom = Color(0x0AFFFFFF),
    glassBorder = Color(0x52FFFFFF),
    glassShadow = Color(0x66000000),
    textPrimary = Color(0xFFEAFBFF),
    textSecondary = Color(0xFF9CC3CE),
    aqua = Color(0xFF3ED8F5),
    lime = Color(0xFFA5F076),
    deep = Color(0xFF073146),
    danger = Color(0xFFFF6E87),
)

val LocalAero = staticCompositionLocalOf { AeroDay }

@Composable
fun aero(): AeroPalette = LocalAero.current
