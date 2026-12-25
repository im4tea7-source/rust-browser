package com.ferris.browser.ui.aero

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Which atmosphere the background canvas paints. */
enum class AeroBackdrop {
    AURORA, HILLS, VISTA, CONCRETE, SCANLINES, CONSOLE, CLEAN, DESKTOP,
}

/** How the browser chrome (address bar, sheets, buttons) is drawn. */
enum class SurfaceStyle {
    GLASS,     // frosted aero glass (default)
    LUNA,      // XP: silver panels + blue accent strip, 8dp corners
    VISTA,     // Vista: heavy glossy glass, tight corners
    BEVEL,     // Windows 98: flat gray + 3D bevel edges, square corners
    TERMINAL,  // CRT / CMD: flat dark, thin accent border, sharp corners
    CONSOLE,   // Xbox / PS: near-black with accent rim
}

/**
 * A complete Ferris skin.
 * [day] is the light variant and [night] the dark one — EVERY theme has both,
 * so the Light/Dark switch in Settings always does something.
 */
@Immutable
data class FerrisThemeSpec(
    val id: String,
    val label: String,
    val subtitle: String,
    val backdrop: AeroBackdrop,
    val day: AeroPalette,
    val night: AeroPalette,
    val surface: SurfaceStyle = SurfaceStyle.GLASS,
    val corner: Dp = 26.dp,
    val bubbles: Boolean = true,
    val gloss: Float = 1f,
)

private fun p15(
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

// ===========================================================================
// Aero Glass (default) — adaptive day/night
// ===========================================================================
private val AeroDay = p15(
    false, 0xFFDCF3FF, 0xFFF3FFFA, 0xFF67E0F2, 0xFFA9EC74, 0xFF8E7CFF,
    0xD9FFFFFF, 0x66FFFFFF, 0xF2FFFFFF, 0x33002B3D,
    0xFF062B39, 0xFF3D6B7C, 0xFF10B0D6, 0xFF79D957, 0xFF0A3A55, 0xFFDD425B,
)
private val AeroNight = p15(
    true, 0xFF030F18, 0xFF06222C, 0xFF1A8AA8, 0xFF2E8F5C, 0xFF4A3AAA,
    0x2BFFFFFF, 0x0AFFFFFF, 0x52FFFFFF, 0x66000000,
    0xFFEAFBFF, 0xFF9CC3CE, 0xFF3ED8F5, 0xFFA5F076, 0xFF073146, 0xFFFF6E87,
)

// ===========================================================================
// Dark Frutiger Aero
// ===========================================================================
private val DarkAeroDay = p15(
    false, 0xFFB8F0F7, 0xFFDDFBF2, 0xFF22C8D6, 0xFF3FD08A, 0xFF8F79FF,
    0xBFFFFFFF, 0x55FFFFFF, 0xE6FFFFFF, 0x33002B3D,
    0xFF04303A, 0xFF2C6673, 0xFF0FB6C9, 0xFF48B96F, 0xFF062A33, 0xFFCC3348,
)
private val DarkAeroNight = p15(
    true, 0xFF01121A, 0xFF083642, 0xFF12C2D6, 0xFF26C281, 0xFF7B5CFF,
    0x33FFFFFF, 0x0DFFFFFF, 0x66FFFFFF, 0x77000000,
    0xFFF0FEFF, 0xFF8FC7D4, 0xFF35E3F5, 0xFF9DF76A, 0xFF04222E, 0xFFFF6E87,
)

// ===========================================================================
// Windows XP — Luna blue / silver
// ===========================================================================
private val XpDay = p15(
    false, 0xFF4A9BE8, 0xFFBFE6FF, 0xFF7FC4FF, 0xFF9BD84A, 0xFFFFC94A,
    0xE8F4FAFF, 0x8CE3EFFB, 0xFFFBFEFF, 0x3A0B3D6B,
    0xFF10314F, 0xFF3C6387, 0xFF245EDB, 0xFF3F9B0B, 0xFF0B3D6B, 0xFFC4231B,
)
private val XpNight = p15(
    true, 0xFF071C33, 0xFF0B2E4D, 0xFF1F5FA8, 0xFF3F9B0B, 0xFF6E7BB5,
    0x33FFFFFF, 0x0FFFFFFF, 0x59FFFFFF, 0x88000000,
    0xFFEAF2FF, 0xFF9FB8D4, 0xFF6AA8FF, 0xFF8FD65A, 0xFF04121F, 0xFFFF6B6B,
)

// ===========================================================================
// Windows Vista — Aero glass
// ===========================================================================
private val VistaDay = p15(
    false, 0xFFD6E9F5, 0xFFF2FAFF, 0xFF6FC8F0, 0xFF8FE3B0, 0xFF8FA6E8,
    0xF0FFFFFF, 0x8CFFFFFF, 0xFFFFFFFF, 0x3305263B,
    0xFF06283F, 0xFF3F6C87, 0xFF1E88C7, 0xFF3FAE7A, 0xFF0B4F7A, 0xFFC0392B,
)
private val VistaNight = p15(
    true, 0xFF06283F, 0xFF0B4F7A, 0xFF1FA8E0, 0xFF39D0C6, 0xFF2C6BC4,
    0x3DFFFFFF, 0x12FFFFFF, 0x80FFFFFF, 0x8C000000,
    0xFFEAF9FF, 0xFF9CC6DA, 0xFF4FC3F7, 0xFF8FE3B0, 0xFF04202F, 0xFFFF7186,
)

// ===========================================================================
// Windows 98 — teal desktop, gray beveled panels
// ===========================================================================
private val Win98Day = p15(
    false, 0xFF008080, 0xFF006666, 0xFF00A0A0, 0xFF008000, 0xFF000080,
    0xFFC0C0C0, 0xFFA8A8A8, 0xFFFFFFFF, 0xFF808080,
    0xFF000000, 0xFF000080, 0xFF000080, 0xFF008000, 0xFF000000, 0xFF800000,
)
private val Win98Night = p15(
    true, 0xFF0B1A1A, 0xFF041010, 0xFF00605F, 0xFF22551F, 0xFF1C2A6B,
    0xFF3A3A3A, 0xFF2A2A2A, 0xFF6E6E6E, 0xFF101010,
    0xFFEDEDED, 0xFFA9C0C0, 0xFF3B5BDB, 0xFF4CAF50, 0xFF000000, 0xFFE05A5A,
)

// ===========================================================================
// Olderbrother Core — retro CRT
// ===========================================================================
private val ObDay = p15(
    false, 0xFFEDE3C8, 0xFFF7F0DC, 0xFFC9A24A, 0xFF8FA85A, 0xFFB98B3A,
    0xF2FFFBF0, 0xA6F5EEDB, 0xFFFFFFFF, 0x33231E12,
    0xFF2B2416, 0xFF6B5C3C, 0xFFB07E1E, 0xFF5F7A32, 0xFF221C10, 0xFFA33A2A,
)
private val ObNight = p15(
    true, 0xFF221F17, 0xFF100F0A, 0xFFB98B3A, 0xFF8FA85A, 0xFF6E5A2E,
    0x2EFFFFFF, 0x0AFFFFFF, 0x4DFFFFFF, 0x88000000,
    0xFFF3E4C2, 0xFFB6A382, 0xFFE0A83C, 0xFF9CC26A, 0xFF1A1710, 0xFFFF7B5C,
)

// ===========================================================================
// Graffiti
// ===========================================================================
private val GraffitiDay = p15(
    false, 0xFFD9D7D2, 0xFFF0EEEA, 0xFFFF2E93, 0xFFFFB800, 0xFF00B8D4,
    0xF2FFFFFF, 0xA6EFEFEA, 0xFFFFFFFF, 0x33212024,
    0xFF1A1A1E, 0xFF5A5A66, 0xFFE0118A, 0xFFB07A00, 0xFF1B1B1F, 0xFFD22B2B,
)
private val GraffitiNight = p15(
    true, 0xFF2E2E33, 0xFF151518, 0xFFFF2E93, 0xFFFFD400, 0xFF00E5FF,
    0x29FFFFFF, 0x0AFFFFFF, 0x47FFFFFF, 0x99000000,
    0xFFFFFFFF, 0xFFC9C9D1, 0xFFFF3D9E, 0xFFFFD400, 0xFF1B1B1F, 0xFFFF5252,
)

// ===========================================================================
// Wii
// ===========================================================================
private val WiiDay = p15(
    false, 0xFFF7FBFF, 0xFFDCEEFF, 0xFFA8D8F5, 0xFFC9E7C0, 0xFF7FB8E8,
    0xF2FFFFFF, 0x99FFFFFF, 0xFFFFFFFF, 0x2E0C3550,
    0xFF1A2E3B, 0xFF5B7C8C, 0xFF00A0E9, 0xFF63C46A, 0xFF123A52, 0xFFD63A4C,
)
private val WiiNight = p15(
    true, 0xFF101C28, 0xFF17293A, 0xFF2F6F9E, 0xFF3E7A63, 0xFF4A6FA5,
    0x33FFFFFF, 0x0FFFFFFF, 0x5CFFFFFF, 0x77000000,
    0xFFF2FAFF, 0xFFA6C4D6, 0xFF54C8F5, 0xFF8CE39A, 0xFF0A1824, 0xFFFF6E87,
)

// ===========================================================================
// Xbox 360
// ===========================================================================
private val Xbox360Day = p15(
    false, 0xFFF2F5F7, 0xFFCFDDE3, 0xFFB7D9A0, 0xFF7DB700, 0xFF9FC4CF,
    0xEBFFFFFF, 0x8CFFFFFF, 0xFFFFFFFF, 0x33102018,
    0xFF16232B, 0xFF4E6570, 0xFF5E9E00, 0xFF7DB700, 0xFF12292B, 0xFFC0392B,
)
private val Xbox360Night = p15(
    true, 0xFF12181A, 0xFF080E10, 0xFF2F5C22, 0xFF7DB700, 0xFF2E4A55,
    0x2BFFFFFF, 0x0AFFFFFF, 0x4AFFFFFF, 0x88000000,
    0xFFF1FBF1, 0xFFA2B8B0, 0xFF9BD826, 0xFF7DB700, 0xFF0A1210, 0xFFFF6B6B,
)

// ===========================================================================
// Original Xbox
// ===========================================================================
private val XboxDay = p15(
    false, 0xFFDCE8DC, 0xFFF3F8F3, 0xFF3FA34D, 0xFFA8E05F, 0xFF6FA57A,
    0xF2FFFFFF, 0xA0FFFFFF, 0xFFFFFFFF, 0x33112418,
    0xFF12251A, 0xFF4A6B54, 0xFF2F8A3E, 0xFF6FAE2C, 0xFF0C1A12, 0xFFC0392B,
)
private val XboxNight = p15(
    true, 0xFF16211C, 0xFF090F0B, 0xFF3FA34D, 0xFFA8E05F, 0xFF1F7A3A,
    0x2BFFFFFF, 0x0AFFFFFF, 0x4AFFFFFF, 0x88000000,
    0xFFEFFBEF, 0xFF9DBBA4, 0xFFA8E05F, 0xFF3FA34D, 0xFF0C1A12, 0xFFFF6B6B,
)

// ===========================================================================
// PlayStation 2
// ===========================================================================
private val Ps2Day = p15(
    false, 0xFFC9D2E8, 0xFFE9EEF9, 0xFF2E5BFF, 0xFF00A8E0, 0xFF8E9BD0,
    0xF0FFFFFF, 0x94FFFFFF, 0xFFFFFFFF, 0x330A1440,
    0xFF0A1440, 0xFF44538A, 0xFF2E5BFF, 0xFF0088B8, 0xFF06102E, 0xFFC0392B,
)
private val Ps2Night = p15(
    true, 0xFF0A1440, 0xFF02040E, 0xFF2E5BFF, 0xFF00C2FF, 0xFF1B2B7A,
    0x2EFFFFFF, 0x0AFFFFFF, 0x4FFFFFFF, 0x99000000,
    0xFFE9EFFF, 0xFF9AA8D6, 0xFF2E5BFF, 0xFF00C2FF, 0xFF060B22, 0xFFFF6B84,
)

// ===========================================================================
// Xbox Series X
// ===========================================================================
private val SeriesXDay = p15(
    false, 0xFFF4F7F2, 0xFFE2E8E0, 0xFFB4C6B4, 0xFF9BF00B, 0xFFC9D6C9,
    0xF2FFFFFF, 0x9EFFFFFF, 0xFFFFFFFF, 0x33101510,
    0xFF101510, 0xFF4A554A, 0xFF7BBC00, 0xFF9BF00B, 0xFF070A07, 0xFFC0392B,
)
private val SeriesXNight = p15(
    true, 0xFF0C0C0D, 0xFF000000, 0xFF1F2A20, 0xFF9BF00B, 0xFF2E3A31,
    0x1FFFFFFF, 0x08FFFFFF, 0x40FFFFFF, 0xAA000000,
    0xFFF4FFF4, 0xFFA6B3A8, 0xFF9BF00B, 0xFF9BF00B, 0xFF070A07, 0xFFFF5A5A,
)

// ===========================================================================
// CMD terminal
// ===========================================================================
private val CmdDay = p15(
    false, 0xFFF4FAF5, 0xFFE6F2E8, 0xFF8FD9A0, 0xFF2F7A45, 0xFFBFE6C8,
    0xF2FFFFFF, 0xA0FFFFFF, 0xFFFFFFFF, 0x33102A18,
    0xFF10241A, 0xFF3F6B4E, 0xFF1F9E4A, 0xFF2F7A45, 0xFF08150D, 0xFFB02A2A,
)
private val CmdNight = p15(
    true, 0xFF000000, 0xFF040A05, 0xFF0F3D1C, 0xFF33FF66, 0xFF0A2A12,
    0x2400FF66, 0x0A001A0A, 0x4D33FF66, 0xCC000000,
    0xFFC8FFD0, 0xFF7FBF8C, 0xFF33FF66, 0xFF9BFFB5, 0xFF020602, 0xFFFF5C5C,
)

val FerrisThemes: List<FerrisThemeSpec> = listOf(
    FerrisThemeSpec(
        "aero-glass", "Aero Glass", "Aurora · glass spheres + bubbles",
        AeroBackdrop.AURORA, AeroDay, AeroNight, SurfaceStyle.GLASS, 26.dp,
    ),
    FerrisThemeSpec(
        "dark-aero", "Dark Frutiger Aero", "Deep water glass · glowing orbs",
        AeroBackdrop.AURORA, DarkAeroDay, DarkAeroNight, SurfaceStyle.GLASS, 24.dp, gloss = 1.1f,
    ),
    FerrisThemeSpec(
        "windows-xp", "Windows XP", "Luna blue · 3D clouds + bliss hills",
        AeroBackdrop.HILLS, XpDay, XpNight, SurfaceStyle.LUNA, 10.dp, bubbles = false, gloss = 0.9f,
    ),
    FerrisThemeSpec(
        "windows-vista", "Windows Vista", "Aero glass · ribbons + orbs",
        AeroBackdrop.VISTA, VistaDay, VistaNight, SurfaceStyle.VISTA, 20.dp, gloss = 1.35f,
    ),
    FerrisThemeSpec(
        "windows-98", "Windows 98", "Teal desktop · beveled chrome",
        AeroBackdrop.DESKTOP, Win98Day, Win98Night, SurfaceStyle.BEVEL, 2.dp, bubbles = false, gloss = 0.3f,
    ),
    FerrisThemeSpec(
        "olderbrother-core", "Olderbrother Core", "CRT amber · rotating cubes",
        AeroBackdrop.SCANLINES, ObDay, ObNight, SurfaceStyle.TERMINAL, 6.dp, bubbles = false, gloss = 0.6f,
    ),
    FerrisThemeSpec(
        "graffiti", "Graffiti", "Spray on concrete · wet paint drips",
        AeroBackdrop.CONCRETE, GraffitiDay, GraffitiNight, SurfaceStyle.GLASS, 8.dp, bubbles = false, gloss = 0.5f,
    ),
    FerrisThemeSpec(
        "wii", "Wii Console", "Clean white · floating 3D tiles",
        AeroBackdrop.CLEAN, WiiDay, WiiNight, SurfaceStyle.GLASS, 30.dp, bubbles = false, gloss = 1.2f,
    ),
    FerrisThemeSpec(
        "xbox-360", "Xbox 360", "Silver blades · lime",
        AeroBackdrop.CLEAN, Xbox360Day, Xbox360Night, SurfaceStyle.GLASS, 16.dp, bubbles = false, gloss = 1.15f,
    ),
    FerrisThemeSpec(
        "xbox-original", "Original Xbox", "Glowing 3D rings",
        AeroBackdrop.CONSOLE, XboxDay, XboxNight, SurfaceStyle.CONSOLE, 10.dp, bubbles = false, gloss = 0.8f,
    ),
    FerrisThemeSpec(
        "ps2", "PlayStation 2", "Perspective grid · PS blue",
        AeroBackdrop.CONSOLE, Ps2Day, Ps2Night, SurfaceStyle.CONSOLE, 6.dp, bubbles = false, gloss = 0.85f,
    ),
    FerrisThemeSpec(
        "xbox-series-x", "Xbox Series X", "Monolith · velocity grid",
        AeroBackdrop.CONSOLE, SeriesXDay, SeriesXNight, SurfaceStyle.CONSOLE, 4.dp, bubbles = false, gloss = 0.45f,
    ),
    FerrisThemeSpec(
        "cmd", "CMD Terminal", "Green phosphor · matrix rain",
        AeroBackdrop.SCANLINES, CmdDay, CmdNight, SurfaceStyle.TERMINAL, 4.dp, bubbles = false, gloss = 0.25f,
    ),
)

fun themeById(id: String?): FerrisThemeSpec =
    FerrisThemes.firstOrNull { it.id == id } ?: FerrisThemes.first()

/** The palette + atmosphere + chrome style currently in use. */
val LocalAeroSpec = staticCompositionLocalOf { FerrisThemes.first() }
