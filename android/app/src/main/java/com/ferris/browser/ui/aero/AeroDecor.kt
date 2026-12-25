package com.ferris.browser.ui.aero

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Per-theme 3D decoration for the atmosphere canvas.
 *
 * Everything here is *fake 3D* built from radial gradients, specular ellipses and
 * simple perspective projection — a handful of draw calls per element, no blur,
 * no shaders, so it stays cheap even though it animates.
 */

/** Shaded 3D sphere with a specular highlight and rim light. */
internal fun DrawScope.sphere(
    cx: Float,
    cy: Float,
    radius: Float,
    base: Color,
    deep: Color,
    highlight: Color = Color.White,
    rim: Float = 0.06f,
) {
    // cast shadow
    drawOval(
        color = deep.copy(alpha = 0.18f),
        topLeft = Offset(cx - radius * 0.9f, cy + radius * 0.72f),
        size = Size(radius * 1.8f, radius * 0.55f),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(highlight.copy(alpha = 0.55f), base, deep),
            center = Offset(cx - radius * 0.38f, cy - radius * 0.42f),
            radius = radius * 1.75f,
        ),
        radius = radius,
        center = Offset(cx, cy),
    )
    // specular blob
    drawOval(
        color = highlight.copy(alpha = 0.6f),
        topLeft = Offset(cx - radius * 0.46f, cy - radius * 0.66f),
        size = Size(radius * 0.6f, radius * 0.36f),
    )
    // rim light
    drawCircle(
        color = highlight.copy(alpha = 0.28f),
        radius = radius,
        center = Offset(cx, cy),
        style = Stroke(width = radius * rim),
    )
}

/** Rotating wireframe cube (real 3D projection, 8 verts / 12 edges). */
internal fun DrawScope.rotatingCube(
    cx: Float,
    cy: Float,
    size: Float,
    angle: Float,
    color: Color,
    glow: Color? = null,
) {
    val half = size / 2f
    val ca = cos(angle); val sa = sin(angle)
    val cb = cos(angle * 0.62f); val sb = sin(angle * 0.62f)
    val xs = FloatArray(8); val ys = FloatArray(8)
    var i = 0
    for (xi in 0..1) for (yi in 0..1) for (zi in 0..1) {
        val x = if (xi == 0) -1f else 1f
        val y = if (yi == 0) -1f else 1f
        val z = if (zi == 0) -1f else 1f
        val x1 = x * ca + z * sa
        val z1 = -x * sa + z * ca
        val y1 = y * cb - z1 * sb
        val z2 = y * sb + z1 * cb
        val persp = 3.2f / (3.2f + z2)
        xs[i] = cx + x1 * half * persp
        ys[i] = cy + y1 * half * persp
        i++
    }
    if (glow != null) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glow.copy(alpha = 0.22f), Color.Transparent),
                center = Offset(cx, cy),
                radius = size * 1.2f,
            ),
            radius = size * 1.2f,
            center = Offset(cx, cy),
        )
    }
    // indices that differ by exactly one bit are edges
    for (a in 0 until 8) {
        for (b in a + 1 until 8) {
            val diff = Integer.bitCount(a xor b)
            if (diff == 1) {
                drawLine(
                    color = color,
                    start = Offset(xs[a], ys[a]),
                    end = Offset(xs[b], ys[b]),
                    strokeWidth = 1.8f,
                )
            }
        }
    }
}

/** Spinning torus / ring — an ellipse whose minor axis follows the rotation. */
internal fun DrawScope.spinningRing(
    cx: Float,
    cy: Float,
    radius: Float,
    angle: Float,
    color: Color,
    thickness: Float = 5f,
) {
    val squash = 0.16f + 0.84f * abs(sin(angle))
    drawOval(
        color = color.copy(alpha = 0.22f),
        topLeft = Offset(cx - radius * 1.12f, cy - radius * squash * 1.12f),
        size = Size(radius * 2.24f, radius * squash * 2.24f),
        style = Stroke(width = thickness * 2.4f),
    )
    drawOval(
        color = color,
        topLeft = Offset(cx - radius, cy - radius * squash),
        size = Size(radius * 2f, radius * squash * 2f),
        style = Stroke(width = thickness),
    )
}

/** Soft 3D cloud made of overlapping ellipses (XP / Wii). */
internal fun DrawScope.cloud(cx: Float, cy: Float, w: Float, alpha: Float) {
    val puffs = listOf(
        Offset(-0.34f, 0.06f) to 0.34f,
        Offset(0f, -0.06f) to 0.44f,
        Offset(0.34f, 0.06f) to 0.32f,
        Offset(0.12f, 0.14f) to 0.30f,
    )
    // shadow
    drawOval(
        color = Color(0xFF2B4C63).copy(alpha = alpha * 0.42f),
        topLeft = Offset(cx - w * 0.52f, cy + w * 0.12f),
        size = Size(w * 1.04f, w * 0.34f),
    )
    puffs.forEach { (o, r) ->
        drawOval(
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = alpha), Color.White.copy(alpha = alpha * 0.55f)),
                startY = cy - w * 0.4f,
                endY = cy + w * 0.4f,
            ),
            topLeft = Offset(cx + o.x * w - w * r, cy + o.y * w - w * r * 0.72f),
            size = Size(w * r * 2f, w * r * 1.44f),
        )
    }
}

/** Glossy 3D ribbon (Vista aero glass). */
internal fun DrawScope.ribbon(
    w: Float,
    h: Float,
    yFactor: Float,
    angle: Float,
    color: Color,
) {
    val y = h * yFactor + sin(angle) * h * 0.03f
    val path = Path().apply {
        moveTo(-w * 0.1f, y)
        cubicTo(w * 0.3f, y - h * 0.09f, w * 0.7f, y + h * 0.09f, w * 1.1f, y - h * 0.02f)
        lineTo(w * 1.1f, y + h * 0.055f)
        cubicTo(w * 0.7f, y + h * 0.15f, w * 0.3f, y - h * 0.02f, -w * 0.1f, y + h * 0.06f)
        close()
    }
    drawPath(
        path,
        Brush.horizontalGradient(
            listOf(Color.Transparent, color.copy(alpha = 0.42f), Color.White.copy(alpha = 0.20f), Color.Transparent)
        ),
    )
    drawPath(
        path,
        Color.White.copy(alpha = 0.30f),
        style = Stroke(width = 1.2f),
    )
}

/** Rotating 3D rounded tile (Wii / Xbox 360 blades). */
internal fun DrawScope.tile3d(
    cx: Float,
    cy: Float,
    size: Float,
    degrees: Float,
    top: Color,
    bottom: Color,
    shadow: Color,
) {
    drawOval(
        color = shadow.copy(alpha = 0.20f),
        topLeft = Offset(cx - size * 0.55f, cy + size * 0.34f),
        size = Size(size * 1.1f, size * 0.34f),
    )
    rotate(degrees, pivot = Offset(cx, cy)) {
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(top, bottom),
                startY = cy - size / 2f,
                endY = cy + size / 2f,
            ),
            topLeft = Offset(cx - size / 2f, cy - size / 2f),
            size = Size(size, size),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size * 0.22f),
        )
        // top sheen
        drawRoundRect(
            color = Color.White.copy(alpha = 0.42f),
            topLeft = Offset(cx - size * 0.42f, cy - size * 0.42f),
            size = Size(size * 0.84f, size * 0.30f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size * 0.16f),
        )
    }
}

/** Falling glyph columns (CMD terminal). */
internal fun DrawScope.matrixRain(
    w: Float,
    h: Float,
    t: Float,
    color: Color,
    head: Color,
    columns: Int = 18,
) {
    for (i in 0 until columns) {
        val seed = ((i * 41) % 100) / 100f
        val x = w * (i + 0.5f) / columns
        val speed = 0.5f + seed * 1.4f
        val offset = ((t * speed * 3f + seed) % 1f)
        var k = 0
        while (k < 6) {
            val y = (offset * (h + 120f)) - k * 26f
            if (y > -30f && y < h) {
                val fade = (1f - k / 6f)
                drawRect(
                    color = if (k == 0) head.copy(alpha = 0.85f) else color.copy(alpha = 0.30f * fade),
                    topLeft = Offset(x - 2f, y),
                    size = Size(4f, 12f),
                )
            }
            k++
        }
    }
}

/** Paint drip (graffiti). */
internal fun DrawScope.drip(cx: Float, topY: Float, length: Float, width: Float, color: Color) {
    drawRoundRect(
        color = color.copy(alpha = 0.75f),
        topLeft = Offset(cx - width / 2f, topY),
        size = Size(width, length),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(width / 2f),
    )
    drawCircle(
        color = color.copy(alpha = 0.85f),
        radius = width * 0.62f,
        center = Offset(cx, topY + length),
    )
    // highlight so it reads as a wet 3D blob
    drawCircle(
        color = Color.White.copy(alpha = 0.35f),
        radius = width * 0.20f,
        center = Offset(cx - width * 0.16f, topY + length - width * 0.18f),
    )
}

/** Perspective grid floor (Xbox Series X / PS2). */
internal fun DrawScope.perspectiveFloor(w: Float, h: Float, color: Color, horizon: Float = 0.58f) {
    val hy = h * horizon
    var i = 0
    while (i <= 10) {
        val x = w * i / 10f
        drawLine(
            color = color.copy(alpha = 0.18f),
            start = Offset(w * 0.5f + (x - w * 0.5f) * 0.18f, hy),
            end = Offset(x, h),
            strokeWidth = 1.4f,
        )
        i++
    }
    var j = 1
    while (j <= 6) {
        val f = j / 6f
        val y = hy + (h - hy) * (f * f)
        drawLine(color = color.copy(alpha = 0.14f), start = Offset(0f, y), end = Offset(w, y), strokeWidth = 1.2f)
        j++
    }
}

/** Vertical glowing columns (PS2 tower / Series X velocity bars). */
internal fun DrawScope.glowColumns(w: Float, h: Float, t: Float, color: Color, columns: Int = 5) {
    for (i in 0 until columns) {
        val cx = w * (i + 0.5f) / columns
        val hgt = h * (0.35f + 0.35f * abs(sin(t * 2.4f + i * 0.7f)))
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(color.copy(alpha = 0.30f), Color.Transparent),
                startY = h - hgt,
                endY = h,
            ),
            topLeft = Offset(cx - 7f, h - hgt),
            size = Size(14f, hgt),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(7f),
        )
    }
}
