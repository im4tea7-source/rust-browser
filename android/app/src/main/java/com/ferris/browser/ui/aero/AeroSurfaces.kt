package com.ferris.browser.ui.aero

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Resolved look of a chrome surface for the active theme: fill, rim, corner
 * radius and gloss. Glancing at [SurfaceStyle], every theme gets chrome that
 * matches its own OS instead of a generic glass card.
 */
@Immutable
data class AeroSurface(
    val fill: Brush,
    val border: Brush?,
    val borderWidth: Dp,
    val corner: Dp,
    val bevel: Boolean,
    val bevelLight: Color,
    val bevelDark: Color,
    val sheen: Brush?,
    val accentStrip: Color?,
    val shadowed: Boolean,
)

@Composable
fun rememberAeroSurface(
    spec: FerrisThemeSpec,
    p: AeroPalette,
    tint: Color? = null,
    corner: Dp? = null,
): AeroSurface {
    val radius = when (spec.surface) {
        SurfaceStyle.BEVEL -> spec.corner
        SurfaceStyle.TERMINAL -> spec.corner
        SurfaceStyle.CONSOLE -> spec.corner
        SurfaceStyle.LUNA -> corner ?: spec.corner
        SurfaceStyle.VISTA -> (corner ?: spec.corner) - 4.dp
        SurfaceStyle.GLASS -> corner ?: spec.corner
    }.coerceAtLeast(0.dp)

    return remember(spec.id, p.isDark, tint, radius) {
        when (spec.surface) {
            SurfaceStyle.BEVEL -> AeroSurface(
                fill = Brush.verticalGradient(listOf(p.glassTop, p.glassBottom)),
                border = null,
                borderWidth = 2.dp,
                corner = radius,
                bevel = true,
                bevelLight = Color.White,
                bevelDark = p.glassShadow,
                sheen = null,
                accentStrip = null,
                shadowed = false,
            )

            SurfaceStyle.TERMINAL -> AeroSurface(
                fill = Brush.verticalGradient(
                    listOf(
                        p.skyBottom.copy(alpha = if (p.isDark) 0.94f else 0.90f),
                        p.skyTop.copy(alpha = if (p.isDark) 0.90f else 0.86f),
                    )
                ),
                border = Brush.verticalGradient(listOf(p.aqua.copy(alpha = 0.75f), p.aqua.copy(alpha = 0.35f))),
                borderWidth = 1.dp,
                corner = radius,
                bevel = false,
                bevelLight = Color.Transparent,
                bevelDark = Color.Transparent,
                sheen = null,
                accentStrip = null,
                shadowed = false,
            )

            SurfaceStyle.CONSOLE -> AeroSurface(
                fill = Brush.verticalGradient(
                    listOf(
                        p.deep.copy(alpha = if (p.isDark) 0.92f else 0.88f),
                        p.skyTop.copy(alpha = if (p.isDark) 0.85f else 0.80f),
                    )
                ),
                border = Brush.verticalGradient(listOf(p.aqua.copy(alpha = 0.85f), p.aqua.copy(alpha = 0.20f))),
                borderWidth = 1.5.dp,
                corner = radius,
                bevel = false,
                bevelLight = Color.Transparent,
                bevelDark = Color.Transparent,
                sheen = rememberedSheen(p, 0.20f),
                accentStrip = null,
                shadowed = false,
            )

            SurfaceStyle.LUNA -> AeroSurface(
                fill = Brush.verticalGradient(
                    listOf(
                        tint ?: p.glassTop,
                        (tint?.copy(alpha = 0.70f)) ?: p.glassBottom,
                    )
                ),
                border = Brush.verticalGradient(listOf(Color.White, p.aqua.copy(alpha = 0.45f))),
                borderWidth = 1.dp,
                corner = radius,
                bevel = false,
                bevelLight = Color.Transparent,
                bevelDark = Color.Transparent,
                sheen = rememberedSheen(p, if (p.isDark) 0.12f else 0.55f),
                // XP: the Luna blue title strip on top of every panel
                accentStrip = p.aqua,
                shadowed = true,
            )

            SurfaceStyle.VISTA, SurfaceStyle.GLASS -> AeroSurface(
                fill = Brush.verticalGradient(
                    listOf(
                        tint ?: p.glassTop,
                        (tint?.copy(alpha = 0.55f)) ?: p.glassBottom,
                    )
                ),
                border = Brush.verticalGradient(listOf(p.glassBorder, p.glassBorder.copy(alpha = 0.22f))),
                borderWidth = 1.dp,
                corner = radius,
                bevel = false,
                bevelLight = Color.Transparent,
                bevelDark = Color.Transparent,
                sheen = rememberedSheen(p, if (p.isDark) 0.10f else 0.40f),
                accentStrip = null,
                shadowed = true,
            )
        }
    }
}

private fun rememberedSheen(p: AeroPalette, top: Float): Brush =
    Brush.verticalGradient(
        0f to Color.White.copy(alpha = top),
        0.45f to Color.White.copy(alpha = top * 0.25f),
        1f to Color.Transparent,
    )

/**
 * The core surface. Honours the active theme's [SurfaceStyle]:
 * Win98 draws real 3D bevel edges, XP gets a Luna blue accent strip,
 * terminals get a flat dark panel with a thin glowing rim.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp? = null,
    tint: Color? = null,
    elevated: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val p = aero()
    val spec = LocalAeroSpec.current
    val surface = rememberAeroSurface(spec, p, tint, corner)
    val shape = remember(surface.corner) { RoundedCornerShape(surface.corner) }

    val raised = if (elevated && surface.shadowed) {
        Modifier.shadow(
            elevation = if (p.isDark) 12.dp else 10.dp,
            shape = shape,
            ambientColor = p.glassShadow,
            spotColor = p.glassShadow,
        )
    } else {
        Modifier
    }

    Box(
        modifier
            .then(raised)
            .clip(shape)
            .background(surface.fill)
            .then(
                if (surface.bevel) {
                    Modifier.drawBehind {
                        val w = 2.dp.toPx()
                        val sw = this.size.width
                        val sh = this.size.height
                        // raised 3D bevel: light top/left, dark bottom/right
                        drawLine(surface.bevelLight, Offset(0f, 0f), Offset(sw, 0f), w)
                        drawLine(surface.bevelLight, Offset(0f, 0f), Offset(0f, sh), w)
                        drawLine(surface.bevelDark, Offset(sw, sh), Offset(0f, sh), w)
                        drawLine(surface.bevelDark, Offset(sw, sh), Offset(sw, 0f), w)
                    }
                } else if (surface.border != null) {
                    Modifier.border(surface.borderWidth, surface.border, shape)
                } else {
                    Modifier
                }
            )
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        surface.sheen?.let { sheen ->
            Box(Modifier.matchParentSize().background(sheen))
        }
        surface.accentStrip?.let { accent ->
            // XP-style title strip
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(accent, accent.copy(alpha = 0.55f), Color.White.copy(alpha = 0.65f))
                        )
                    )
            )
        }
        content()
    }
}

/** Round (or square, for bevel themes) glossy button. */
@Composable
fun AeroIconButton(
    onClick: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    active: Boolean = false,
    content: @Composable () -> Unit,
) {
    val p = aero()
    val spec = LocalAeroSpec.current
    val bevel = spec.surface == SurfaceStyle.BEVEL
    val square = bevel || spec.surface == SurfaceStyle.TERMINAL || spec.surface == SurfaceStyle.CONSOLE
    val shape = if (square) RoundedCornerShape(if (bevel) 0.dp else 4.dp) else CircleShape

    val base = if (active) p.aqua else Color.White
    val topAlpha = when {
        !enabled -> if (p.isDark) 0.03f else 0.12f
        active -> 0.92f
        bevel -> 1f
        else -> if (p.isDark) 0.14f else 0.62f
    }
    val bottomAlpha = when {
        !enabled -> if (p.isDark) 0.01f else 0.05f
        active -> 0.55f
        bevel -> 1f
        else -> if (p.isDark) 0.04f else 0.24f
    }
    val fillBase = if (bevel) p.glassTop else base
    val fill = remember(fillBase, topAlpha, bottomAlpha) {
        Brush.verticalGradient(listOf(fillBase.copy(alpha = topAlpha), fillBase.copy(alpha = bottomAlpha)))
    }
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(fill)
            .then(
                if (bevel) {
                    Modifier.drawBehind {
                        // `this.size` = DrawScope size (the composable also has a `size: Dp` param)
                        val w = 1.6.dp.toPx()
                        val sw = this.size.width
                        val sh = this.size.height
                        drawLine(Color.White, Offset(0f, 0f), Offset(sw, 0f), w)
                        drawLine(Color.White, Offset(0f, 0f), Offset(0f, sh), w)
                        drawLine(p.glassShadow, Offset(sw, sh), Offset(0f, sh), w)
                        drawLine(p.glassShadow, Offset(sw, sh), Offset(sw, 0f), w)
                    }
                } else {
                    Modifier.border(1.dp, Color.White.copy(alpha = if (p.isDark) 0.22f else 0.70f), shape)
                }
            )
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/** Pill button with icon + label. */
@Composable
fun AeroPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    val p = aero()
    val spec = LocalAeroSpec.current
    val square = spec.surface == SurfaceStyle.BEVEL || spec.surface == SurfaceStyle.TERMINAL
    val shape = if (square) RoundedCornerShape(if (spec.surface == SurfaceStyle.BEVEL) 0.dp else 4.dp) else CircleShape
    val topColor = when {
        filled -> p.aqua.copy(alpha = 0.95f)
        spec.surface == SurfaceStyle.BEVEL -> p.glassTop
        spec.surface == SurfaceStyle.TERMINAL -> p.skyTop.copy(alpha = 0.85f)
        else -> Color.White.copy(alpha = if (p.isDark) 0.16f else 0.66f)
    }
    val bottomColor = when {
        filled -> p.aqua.copy(alpha = 0.55f)
        spec.surface == SurfaceStyle.BEVEL -> p.glassBottom
        spec.surface == SurfaceStyle.TERMINAL -> p.skyBottom.copy(alpha = 0.85f)
        else -> Color.White.copy(alpha = if (p.isDark) 0.05f else 0.26f)
    }
    val textColor = if (filled) Color.White else p.textPrimary
    val fill = remember(filled, p.isDark, p.aqua, spec.id, topColor, bottomColor) {
        Brush.verticalGradient(listOf(topColor, bottomColor))
    }
    Row(
        modifier
            .clip(shape)
            .background(fill)
            .then(
                if (spec.surface == SurfaceStyle.BEVEL) {
                    Modifier.drawBehind {
                        // `this.size` = DrawScope size (the composable also has a `size: Dp` param)
                        val w = 1.6.dp.toPx()
                        val sw = this.size.width
                        val sh = this.size.height
                        drawLine(Color.White, Offset(0f, 0f), Offset(sw, 0f), w)
                        drawLine(Color.White, Offset(0f, 0f), Offset(0f, sh), w)
                        drawLine(p.glassShadow, Offset(sw, sh), Offset(0f, sh), w)
                        drawLine(p.glassShadow, Offset(sw, sh), Offset(sw, 0f), w)
                    }
                } else {
                    Modifier.border(
                        1.dp,
                        if (filled) Color.White.copy(alpha = 0.55f) else p.glassBorder.copy(alpha = if (p.isDark) 0.35f else 0.8f),
                        shape,
                    )
                }
            )
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = textColor, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Small translucent info chip. */
@Composable
fun AeroChip(text: String, modifier: Modifier = Modifier) {
    val p = aero()
    val spec = LocalAeroSpec.current
    val square = spec.surface == SurfaceStyle.BEVEL
    val shape = if (square) RoundedCornerShape(0.dp) else CircleShape
    Box(
        modifier
            .clip(shape)
            .background(
                if (square) p.glassTop
                else Color.White.copy(alpha = if (p.isDark) 0.10f else 0.50f)
            )
            .border(
                1.dp,
                if (square) p.glassShadow else Color.White.copy(alpha = if (p.isDark) 0.18f else 0.60f),
                shape,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(text, color = p.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

/** Glossy loading bar tinted by the active theme. */
@Composable
fun AeroProgress(progress: Float, modifier: Modifier = Modifier) {
    val p = aero()
    val spec = LocalAeroSpec.current
    val clamped = progress.coerceIn(0f, 1f)
    val barFill = remember(spec.id, p.aqua, p.lime) {
        when (spec.surface) {
            SurfaceStyle.BEVEL -> Brush.horizontalGradient(listOf(p.accentOr(p.aqua), p.accentOr(p.aqua).copy(alpha = 0.7f)))
            else -> Brush.horizontalGradient(listOf(p.aqua, p.lime))
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(if (spec.surface == SurfaceStyle.BEVEL) 10.dp else 3.dp)
            .background(
                (if (spec.surface == SurfaceStyle.BEVEL) p.glassShadow else p.textPrimary).copy(alpha = 0.12f)
            )
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(clamped)
                .background(barFill)
        )
        // Win98 / XP style segment lines
        if (spec.surface == SurfaceStyle.BEVEL) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.25f to Color.White.copy(alpha = 0.35f),
                            0.5f to Color.Transparent,
                            0.75f to Color.White.copy(alpha = 0.35f),
                            1f to Color.Transparent,
                        )
                    )
            )
        }
    }
}

private fun AeroPalette.accentOr(fallback: Color): Color =
    if (this.aqua == Color.Transparent) fallback else this.aqua

/** Aero section title used inside sheets. */
@Composable
fun AeroSectionTitle(text: String, modifier: Modifier = Modifier) {
    val p = aero()
    val spec = LocalAeroSpec.current
    Column(modifier) {
        Text(
            text.uppercase(),
            color = if (spec.surface == SurfaceStyle.TERMINAL) p.aqua else p.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
        )
        Spacer(Modifier.height(6.dp))
    }
}

/** Full-bleed translucent scrim used behind overlays. */
@Composable
fun AeroScrim(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val p = aero()
    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        p.deep.copy(alpha = if (p.isDark) 0.78f else 0.42f),
                        p.deep.copy(alpha = if (p.isDark) 0.92f else 0.62f),
                    )
                )
            )
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    )
}
