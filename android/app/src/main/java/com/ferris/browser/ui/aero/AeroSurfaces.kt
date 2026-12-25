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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The core Frutiger-Aero surface: frosted glass, a vertical sheen across the top
 * half, a bright 1dp rim light and a soft drop shadow for depth.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 26.dp,
    tint: Color? = null,
    // `elevated = false` skips Modifier.shadow (a RenderNode blur): use it for
    // anything that scrolls or animates in, where the shadow costs frames.
    elevated: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val p = aero()
    val shape = remember(corner) { RoundedCornerShape(corner) }
    val bodyBrush = remember(tint, p.isDark, p.glassTop, p.glassBottom) {
        Brush.verticalGradient(
            listOf(
                tint ?: p.glassTop,
                (tint?.copy(alpha = 0.55f)) ?: p.glassBottom,
            )
        )
    }
    val borderBrush = remember(p.glassBorder) {
        Brush.verticalGradient(listOf(p.glassBorder, p.glassBorder.copy(alpha = 0.22f)))
    }
    val sheenBrush = remember(p.isDark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (p.isDark) 0.10f else 0.40f),
            0.45f to Color.White.copy(alpha = if (p.isDark) 0.03f else 0.10f),
            1f to Color.Transparent,
        )
    }
    val raised = if (elevated) {
        Modifier.shadow(
            elevation = if (p.isDark) 12.dp else 10.dp,
            shape = shape,
            ambientColor = p.glassShadow,
            spotColor = p.glassShadow,
        )
    } else {
        // Cheap depth: a hairline dark rim instead of a blurred shadow.
        Modifier.drawBehind {
            drawRoundRect(
                color = p.glassShadow,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx()),
                topLeft = androidx.compose.ui.geometry.Offset(-1.5f, -1.5f),
                size = androidx.compose.ui.geometry.Size(size.width + 3f, size.height + 3f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f),
            )
        }
    }
    Box(
        modifier
            .then(raised)
            .clip(shape)
            .background(bodyBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        // specular sheen on the upper half
        Box(Modifier.matchParentSize().background(sheenBrush))
        content()
    }
}

/** Round glossy button — the aero equivalent of an IconButton. */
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
    val shape = CircleShape
    val base = when {
        active -> p.aqua
        else -> Color.White
    }
    val topAlpha = when {
        !enabled -> if (p.isDark) 0.03f else 0.10f
        active -> 0.92f
        else -> if (p.isDark) 0.14f else 0.62f
    }
    val bottomAlpha = when {
        !enabled -> if (p.isDark) 0.01f else 0.04f
        active -> 0.55f
        else -> if (p.isDark) 0.04f else 0.24f
    }
    val fill = remember(base, topAlpha, bottomAlpha) {
        Brush.verticalGradient(listOf(base.copy(alpha = topAlpha), base.copy(alpha = bottomAlpha)))
    }
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(fill)
            .border(1.dp, Color.White.copy(alpha = if (p.isDark) 0.22f else 0.70f), shape)
            .clickable(enabled = enabled) { onClick() }
            .padding(0.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/** Pill button with icon + label, used across sheets and the tab switcher. */
@Composable
fun AeroPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    val p = aero()
    val shape = CircleShape
    val topColor = if (filled) p.aqua.copy(alpha = 0.95f) else Color.White.copy(alpha = if (p.isDark) 0.16f else 0.66f)
    val bottomColor = if (filled) p.aqua.copy(alpha = 0.55f) else Color.White.copy(alpha = if (p.isDark) 0.05f else 0.26f)
    val textColor = if (filled) Color.White else p.textPrimary
    val fill = remember(filled, p.isDark, p.aqua) { Brush.verticalGradient(listOf(topColor, bottomColor)) }
    Row(
        modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, Color.White.copy(alpha = if (p.isDark) 0.24f else 0.72f), shape)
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
    Box(
        modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (p.isDark) 0.10f else 0.50f))
            .border(1.dp, Color.White.copy(alpha = if (p.isDark) 0.18f else 0.60f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(text, color = p.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

/** Glossy aqua→lime loading bar. */
@Composable
fun AeroProgress(progress: Float, modifier: Modifier = Modifier) {
    val p = aero()
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(p.textPrimary.copy(alpha = 0.07f))
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(clamped)
                .background(Brush.horizontalGradient(listOf(p.aqua, p.lime)))
        )
    }
}

/** Aero section title used inside sheets. */
@Composable
fun AeroSectionTitle(text: String, modifier: Modifier = Modifier) {
    val p = aero()
    Column(modifier) {
        Text(
            text.uppercase(),
            color = p.textSecondary,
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
                        p.deep.copy(alpha = if (p.isDark) 0.72f else 0.42f),
                        p.deep.copy(alpha = if (p.isDark) 0.88f else 0.62f),
                    )
                )
            )
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    )
}
