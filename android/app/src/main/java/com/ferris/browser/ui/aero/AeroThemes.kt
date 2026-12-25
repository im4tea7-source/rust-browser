package com.ferris.browser.ui.aero

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Which atmosphere the background canvas paints. */
enum class AeroBackdrop {
    AURORA,     // aero blobs + bubbles
    HILLS,      // XP-style sky + green hills
    VISTA,      // deep glass + light streaks
    CONCRETE,   // graffiti concrete + spray
    SCANLINES,  // CRT scanlines (terminal / retro)
    CONSOLE,    // console rings (Xbox / PlayStation)
    CLEAN,      // soft bands (Wii / 360)
}

/**
 * A complete Ferris skin: palette + atmosphere + gloss amount.
 * [night] lets a theme adapt to the system dark-mode setting; for fixed
 * palettes (XP, CMD, …) leave it null and the theme always looks the same.
 */
@Immutable
data class FerrisThemeSpec(
    val id: String,
    val label: String,
    val subtitle: String,
    val backdrop: AeroBackdrop,
    val day: AeroPalette,
    val night: AeroPalette? = null,
    val bubbles: Boolean = true,
    val gloss: Float = 1f,
)

private fun palette(
    dark: Boolean,
    skyTop: Long, skyBottom: Long,
    blobA: Long, blobB: Long, blobC: Long,
    glassTop: Long, glassBottom: Long, glassBorder: Long, glassShadow: Long,
    text: Long, text2: Long,
    aqua: Long, lime: Long, deep: Long, danger: Long,
) = AeroPalette(
    isDark = dark,
    skyTop = Color(skyTop), skyBottom = Color(skyBottom),
    blobA = Color(blobA), blobB = Color(blobB), blobC = Color(blobC),
    glassTop = Color(glassTop), glassBottom = Color(glassBottom),
    glassBorder = Color(glassBorder), glassShadow = Color(glassShadow),
    textPrimary = Color(text), textSecondary = Color(text2),
    aqua = Color(aqua), lime = Color(lime), deep = Color(deep), danger = Color(danger),
)

// ---------------------------------------------------------------------------
// 1. Aero Glass (default) — adapts to light/dark
// ---------------------------------------------------------------------------
private val AeroGlassDay = palette(
    false, 0xFFDCF3FF, 0xFFF3FFFA, 0xFF67E0F2, 0xFFA9EC74, 0xFF8E7CFF,
    0xD9FFFFFF, 0x66FFFFFF, 0xF2FFFFFF, 0x33002B3D,
    0xFF062B39, 0xFF3D6B7C, 0xFF10B0D6, 0xFF79D957, 0xFF0A3A55, 0xFFDD425B,
)
private val AeroGlassNight = palette(
    true, 0xFF030F18, 0xFF06222C, 0xFF1A8AA8, 0xFF2E8F5C, 0xFF4A3AAA,
    0x2BFFFFFF, 0x0AFFFFFF, 0x52FFFFFF, 0x66000000,
    0xFFEAFBFF, 0xFF9CC3CE, 0xFF3ED8F5, 0xFFA5F076, 0xFF073146, 0xFFFF6E87,
)

// ---------------------------------------------------------------------------
// 2. Dark Frutiger Aero — saturated deep-water glass
// ---------------------------------------------------------------------------
private val DarkAero = palette(
    true, 0xFF01121A, 0xFF083642, 0xFF12C2D6, 0xFF26C281, 0xFF7B5CFF,
    0x33FFFFFF, 0x0DFFFFFF, 0x66FFFFFF, 0x77000000,
    0xFFF0FEFF, 0xFF8FC7D4, 0xFF35E3F5, 0xFF9DF76A, 0xFF04222E, 0xFFFF6E87,
)

// ---------------------------------------------------------------------------
// 3. Windows XP — Luna blue, bliss hills, olive-green accents
// ---------------------------------------------------------------------------
private val WindowsXp = palette(
    false, 0xFF4A9BE8, 0xFFBFE6FF, 0xFF7FC4FF, 0xFF9BD84A, 0xFF3E7BB8,
    0xE8F4FAFF, 0x8CE3EFFB, 0xFFFBFEFF, 0x3A0B3D6B,
    0xFF10314F, 0xFF3C6387, 0xFF245EDB, 0xFF3F9B0B, 0xFF0B3D6B, 0xFFC4231B,
)

// ---------------------------------------------------------------------------
// 4. Windows Vista — Aero glass, dark blue, strong specular
// ---------------------------------------------------------------------------
private val WindowsVista = palette(
    true, 0xFF06283F, 0xFF0B4F7A, 0xFF1FA8E0, 0xFF39D0C6, 0xFF2C6BC4,
    0x3DFFFFFF, 0x12FFFFFF, 0x80FFFFFF, 0x8C000000,
    0xFFEAF9FF, 0xFF9CC6DA, 0xFF4FC3F7, 0xFF8FE3B0, 0xFF04202F, 0xFFFF7186,
)

// ---------------------------------------------------------------------------
// 5. Olderbrother Core — retro CRT beige/amber
// ---------------------------------------------------------------------------
private val OlderbrotherCore = palette(
    true, 0xFF221F17, 0xFF100F0A, 0xFFB98B3A, 0xFF8FA85A, 0xFF6E5A2E,
    0x2EFFFFFF, 0x0AFFFFFF, 0x4DFFFFFF, 0x88000000,
    0xFFF3E4C2, 0xFFB6A382, 0xFFE0A83C, 0xFF9CC26A, 0xFF1A1710, 0xFFFF7B5C,
)

// ---------------------------------------------------------------------------
// 6. Graffiti — spray paint on concrete
// ---------------------------------------------------------------------------
private val Graffiti = palette(
    true, 0xFF2E2E33, 0xFF151518, 0xFFFF2E93, 0xFFFFD400, 0xFF00E5FF,
    0x29FFFFFF, 0x0AFFFFFF, 0x47FFFFFF, 0x99000000,
    0xFFFFFFFF, 0xFFC9C9D1, 0xFFFF3D9E, 0xFFFFD400, 0xFF1B1B1F, 0xFFFF5252,
)

// ---------------------------------------------------------------------------
// 7. Wii — clean white, soft blue, rounded
// ---------------------------------------------------------------------------
private val Wii = palette(
    false, 0xFFF7FBFF, 0xFFDCEEFF, 0xFFA8D8F5, 0xFFC9E7C0, 0xFF7FB8E8,
    0xF2FFFFFF, 0x99FFFFFF, 0xFFFFFFFF, 0x2E0C3550,
    0xFF1A2E3B, 0xFF5B7C8C, 0xFF00A0E9, 0xFF63C46A, 0xFF123A52, 0xFFD63A4C,
)

// ---------------------------------------------------------------------------
// 8. Xbox 360 — silver blades, lime green
// ---------------------------------------------------------------------------
private val Xbox360 = palette(
    false, 0xFFF2F5F7, 0xFFCFDDE3, 0xFFB7D9A0, 0xFF7DB700, 0xFF9FC4CF,
    0xEBFFFFFF, 0x8CFFFFFF, 0xFFFFFFFF, 0x33102018,
    0xFF16232B, 0xFF4E6570, 0xFF5E9E00, 0xFF7DB700, 0xFF12292B, 0xFFC0392B,
)

// ---------------------------------------------------------------------------
// 9. Original Xbox — dark, neon green
// ---------------------------------------------------------------------------
private val XboxOriginal = palette(
    true, 0xFF16211C, 0xFF090F0B, 0xFF3FA34D, 0xFFA8E05F, 0xFF1F7A3A,
    0x2BFFFFFF, 0x0AFFFFFF, 0x4AFFFFFF, 0x88000000,
    0xFFEFFBEF, 0xFF9DBBA4, 0xFFA8E05F, 0xFF3FA34D, 0xFF0C1A12, 0xFFFF6B6B,
)

// ---------------------------------------------------------------------------
// 10. PlayStation 2 — deep navy + PS blue
// ---------------------------------------------------------------------------
private val Ps2 = palette(
    true, 0xFF0A1440, 0xFF02040E, 0xFF2E5BFF, 0xFF00C2FF, 0xFF1B2B7A,
    0x2EFFFFFF, 0x0AFFFFFF, 0x4FFFFFFF, 0x99000000,
    0xFFE9EFFF, 0xFF9AA8D6, 0xFF2E5BFF, 0xFF00C2FF, 0xFF060B22, 0xFFFF6B84,
)

// ---------------------------------------------------------------------------
// 11. Xbox Series X — black + velocity green, minimal
// ---------------------------------------------------------------------------
private val XboxSeriesX = palette(
    true, 0xFF0C0C0D, 0xFF000000, 0xFF1F2A20, 0xFF9BF00B, 0xFF2E3A31,
    0x1FFFFFFF, 0x08FFFFFF, 0x40FFFFFF, 0xAA000000,
    0xFFF4FFF4, 0xFFA6B3A8, 0xFF9BF00B, 0xFF9BF00B, 0xFF070A07, 0xFFFF5A5A,
)

// ---------------------------------------------------------------------------
// 12. CMD terminal — black, green phosphor, scanlines
// ---------------------------------------------------------------------------
private val CmdTerminal = palette(
    true, 0xFF000000, 0xFF040A05, 0xFF0F3D1C, 0xFF33FF66, 0xFF0A2A12,
    0x2400FF66, 0x0A001A0A, 0x4D33FF66, 0xCC000000,
    0xFFC8FFD0, 0xFF7FBF8C, 0xFF33FF66, 0xFF9BFFB5, 0xFF020602, 0xFFFF5C5C,
)

val FerrisThemes: List<FerrisThemeSpec> = listOf(
    FerrisThemeSpec(
        id = "aero-glass", label = "Aero Glass", subtitle = "Adaptive · current",
        backdrop = AeroBackdrop.AURORA, day = AeroGlassDay, night = AeroGlassNight,
    ),
    FerrisThemeSpec(
        id = "dark-aero", label = "Dark Frutiger Aero", subtitle = "Deep water glass",
        backdrop = AeroBackdrop.AURORA, day = DarkAero, gloss = 1.1f,
    ),
    FerrisThemeSpec(
        id = "windows-xp", label = "Windows XP", subtitle = "Luna blue · bliss hills",
        backdrop = AeroBackdrop.HILLS, day = WindowsXp, bubbles = false, gloss = 0.9f,
    ),
    FerrisThemeSpec(
        id = "windows-vista", label = "Windows Vista", subtitle = "Aero glass · streaks",
        backdrop = AeroBackdrop.VISTA, day = WindowsVista, gloss = 1.35f,
    ),
    FerrisThemeSpec(
        id = "olderbrother-core", label = "Olderbrother Core", subtitle = "Retro CRT amber",
        backdrop = AeroBackdrop.SCANLINES, day = OlderbrotherCore, bubbles = false, gloss = 0.6f,
    ),
    FerrisThemeSpec(
        id = "graffiti", label = "Graffiti", subtitle = "Spray on concrete",
        backdrop = AeroBackdrop.CONCRETE, day = Graffiti, bubbles = false, gloss = 0.5f,
    ),
    FerrisThemeSpec(
        id = "wii", label = "Wii Console", subtitle = "Clean white glass",
        backdrop = AeroBackdrop.CLEAN, day = Wii, bubbles = false, gloss = 1.2f,
    ),
    FerrisThemeSpec(
        id = "xbox-360", label = "Xbox 360", subtitle = "Silver blades · lime",
        backdrop = AeroBackdrop.CLEAN, day = Xbox360, bubbles = false, gloss = 1.15f,
    ),
    FerrisThemeSpec(
        id = "xbox-original", label = "Original Xbox", subtitle = "Dark · neon green",
        backdrop = AeroBackdrop.CONSOLE, day = XboxOriginal, bubbles = false, gloss = 0.8f,
    ),
    FerrisThemeSpec(
        id = "ps2", label = "PlayStation 2", subtitle = "Deep navy · PS blue",
        backdrop = AeroBackdrop.CONSOLE, day = Ps2, bubbles = false, gloss = 0.85f,
    ),
    FerrisThemeSpec(
        id = "xbox-series-x", label = "Xbox Series X", subtitle = "Black · velocity green",
        backdrop = AeroBackdrop.CONSOLE, day = XboxSeriesX, bubbles = false, gloss = 0.45f,
    ),
    FerrisThemeSpec(
        id = "cmd", label = "CMD Terminal", subtitle = "Green phosphor",
        backdrop = AeroBackdrop.SCANLINES, day = CmdTerminal, bubbles = false, gloss = 0.25f,
    ),
)

fun themeById(id: String?): FerrisThemeSpec =
    FerrisThemes.firstOrNull { it.id == id } ?: FerrisThemes.first()

/** The palette + atmosphere currently in use. */
val LocalAeroSpec = staticCompositionLocalOf { FerrisThemes.first() }
