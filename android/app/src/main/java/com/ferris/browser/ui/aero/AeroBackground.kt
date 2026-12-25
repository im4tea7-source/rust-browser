package com.ferris.browser.ui.aero

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * Theme-driven atmosphere, painted for the whole app.
 *
 * Performance rules (this canvas sits behind the entire UI):
 *  - animation is throttled to ~16 fps instead of display refresh rate;
 *  - every backdrop is built from flat/gradient fills and a handful of paths,
 *    never per-element shaders or blurs;
 *  - [animate] is switched off while sheets / the tab switcher are open, which
 *    removes the canvas from invalidations entirely.
 */
@Composable
fun AeroBackground(
    modifier: Modifier = Modifier,
    bubbles: Boolean = true,
    animate: Boolean = true,
) {
    val p = aero()
    val spec = LocalAeroSpec.current
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(animate, spec.id) {
        if (!animate) return@LaunchedEffect
        while (true) {
            delay(62L)                       // ~16 updates/second
            tick = (tick + 1) % 2048
        }
    }

    // NOTE: the phase is always derived from `tick`, so pausing freezes the
    // atmosphere exactly where it is. (Using a fixed constant here made the
    // blobs teleport whenever a menu opened — that was the "weird fps" feel.)
    val t = tick / 2048f
    val angle = t * 2f * Math.PI.toFloat()
    val angle2 = (t * 1.6f) * 2f * Math.PI.toFloat()

    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val showBubbles = bubbles && spec.bubbles

        // ---- shared: sky base ----
        if (spec.backdrop != AeroBackdrop.CONCRETE && spec.backdrop != AeroBackdrop.SCANLINES) {
            drawRect(Brush.verticalGradient(listOf(p.skyTop, p.skyBottom)))
        } else {
            drawRect(Brush.verticalGradient(listOf(p.skyTop, p.skyBottom)))
        }

        when (spec.backdrop) {
            AeroBackdrop.AURORA -> {
                drawBlobs(p, w, h, angle, angle2)
            }

            AeroBackdrop.HILLS -> {
                // XP-style sun haze
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(w * 0.78f, h * 0.16f),
                        radius = w * 0.55f,
                    ),
                    radius = w * 0.55f,
                    center = Offset(w * 0.78f, h * 0.16f),
                )
                // two rolling hills
                val back = Path().apply {
                    moveTo(0f, h * 0.74f)
                    cubicTo(w * 0.22f, h * 0.60f, w * 0.42f, h * 0.80f, w * 0.62f, h * 0.72f)
                    cubicTo(w * 0.80f, h * 0.65f, w * 0.92f, h * 0.74f, w, h * 0.70f)
                    lineTo(w, h); lineTo(0f, h); close()
                }
                drawPath(
                    back,
                    Brush.verticalGradient(
                        listOf(Color(0xFF8FD65A), Color(0xFF3F9B0B)),
                        startY = h * 0.6f, endY = h,
                    ),
                )
                val front = Path().apply {
                    moveTo(0f, h * 0.86f)
                    cubicTo(w * 0.30f, h * 0.78f, w * 0.55f, h * 0.94f, w * 0.75f, h * 0.86f)
                    cubicTo(w * 0.88f, h * 0.81f, w * 0.95f, h * 0.88f, w, h * 0.85f)
                    lineTo(w, h); lineTo(0f, h); close()
                }
                drawPath(
                    front,
                    Brush.verticalGradient(
                        listOf(Color(0xFF6CC23F), Color(0xFF2C7A05)),
                        startY = h * 0.78f, endY = h,
                    ),
                )
            }

            AeroBackdrop.VISTA -> {
                drawBlobs(p, w, h, angle, angle2)
                // light streaks
                repeat(3) { i ->
                    val y = h * (0.18f + i * 0.22f)
                    val path = Path().apply {
                        moveTo(-w * 0.1f, y + h * 0.10f)
                        lineTo(w * 1.1f, y - h * 0.04f)
                        lineTo(w * 1.1f, y + h * 0.02f)
                        lineTo(-w * 0.1f, y + h * 0.16f)
                        close()
                    }
                    drawPath(
                        path,
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent)
                        ),
                    )
                }
            }

            AeroBackdrop.CONCRETE -> {
                // concrete block seams
                val seam = Color.White.copy(alpha = 0.05f)
                var y = 0f
                while (y < h) {
                    drawLine(seam, Offset(0f, y), Offset(w, y), strokeWidth = 1.6f)
                    y += h / 9f
                }
                var x = 0f
                while (x < w) {
                    drawLine(seam, Offset(x, 0f), Offset(x, h), strokeWidth = 1.6f)
                    x += w / 6f
                }
                // vivid spray blobs
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(p.blobA.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(w * 0.24f, h * 0.22f), radius = w * 0.55f,
                    ),
                    radius = w * 0.55f, center = Offset(w * 0.24f, h * 0.22f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(p.blobB.copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(w * 0.82f, h * 0.62f), radius = w * 0.48f,
                    ),
                    radius = w * 0.48f, center = Offset(w * 0.82f, h * 0.62f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(p.blobC.copy(alpha = 0.40f), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.95f), radius = w * 0.6f,
                    ),
                    radius = w * 0.6f, center = Offset(w * 0.5f, h * 0.95f),
                )
                // spray speckles
                repeat(40) { i ->
                    val sx = ((i * 73) % 100) / 100f * w
                    val sy = ((i * 37) % 100) / 100f * h
                    val r = 1.2f + ((i * 11) % 5)
                    drawCircle(
                        color = if (i % 3 == 0) p.blobB.copy(alpha = 0.30f) else p.blobA.copy(alpha = 0.18f),
                        radius = r, center = Offset(sx, sy),
                    )
                }
            }

            AeroBackdrop.SCANLINES -> {
                // phosphor glow
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(p.aqua.copy(alpha = if (p.isDark) 0.20f else 0.14f), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.30f), radius = w * 0.9f,
                    ),
                    radius = w * 0.9f, center = Offset(w * 0.5f, h * 0.30f),
                )
                val line = p.aqua.copy(alpha = if (p.isDark) 0.07f else 0.05f)
                var y = 0f
                while (y < h) {
                    drawLine(line, Offset(0f, y), Offset(w, y), strokeWidth = 1.2f)
                    y += 6f
                }
                // slow scan sweep
                val sweepY = ((t * 3f) % 1f) * h
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.Transparent, p.aqua.copy(alpha = 0.10f), Color.Transparent),
                        startY = sweepY - h * 0.12f, endY = sweepY + h * 0.12f,
                    ),
                    topLeft = Offset(0f, sweepY - h * 0.12f),
                    size = Size(w, h * 0.24f),
                )
            }

            AeroBackdrop.CONSOLE -> {
                // radial glow + concentric rings
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(p.aqua.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.34f), radius = w * 0.9f,
                    ),
                    radius = w * 0.9f, center = Offset(w * 0.5f, h * 0.34f),
                )
                repeat(4) { i ->
                    val r = w * (0.22f + i * 0.16f) * (1f + 0.02f * sin(angle + i))
                    drawCircle(
                        color = p.aqua.copy(alpha = 0.10f - i * 0.015f),
                        radius = r,
                        center = Offset(w * 0.5f, h * 0.34f),
                        style = Stroke(width = 2.2f),
                    )
                }
                // floor gradient
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.Transparent, p.deep.copy(alpha = 0.55f)),
                        startY = h * 0.62f, endY = h,
                    ),
                    topLeft = Offset(0f, h * 0.62f),
                    size = Size(w, h * 0.38f),
                )
            }

            AeroBackdrop.CLEAN -> {
                // soft horizontal bands
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.35f), Color.Transparent),
                        startY = 0f, endY = h * 0.45f,
                    ),
                    size = Size(w, h * 0.45f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(p.blobA.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(w * 0.85f, h * 0.10f), radius = w * 0.7f,
                    ),
                    radius = w * 0.7f, center = Offset(w * 0.85f, h * 0.10f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(p.blobB.copy(alpha = 0.26f), Color.Transparent),
                        center = Offset(w * 0.1f, h * 0.85f), radius = w * 0.6f,
                    ),
                    radius = w * 0.6f, center = Offset(w * 0.1f, h * 0.85f),
                )
            }
        }

        if (showBubbles) drawBubbles(p, w, h, t, angle)
    }
}

private fun DrawScope.drawBlobs(p: AeroPalette, w: Float, h: Float, a: Float, b: Float) {
    val blobAlpha = if (p.isDark) 0.40f else 0.36f
    fun blob(cx: Float, cy: Float, radius: Float, color: Color) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = blobAlpha), Color.Transparent),
                center = Offset(cx, cy), radius = radius,
            ),
            radius = radius, center = Offset(cx, cy),
        )
    }
    blob(w * (0.24f + 0.13f * sin(a)), h * (0.16f + 0.06f * cos(a)), w * 0.68f, p.blobA)
    blob(w * (0.84f - 0.11f * sin(b)), h * (0.46f + 0.11f * cos(b)), w * 0.60f, p.blobC)
    blob(w * (0.50f + 0.18f * cos(a)), h * (0.86f - 0.08f * sin(b)), w * 0.72f, p.blobB)
}

private fun DrawScope.drawBubbles(p: AeroPalette, w: Float, h: Float, t: Float, angle: Float) {
    val count = 11
    for (i in 0 until count) {
        val seed = ((i * 37) % 100) / 100f
        val seed2 = ((i * 61) % 100) / 100f
        val r = w * (0.012f + seed2 * 0.05f)
        val speed = 0.35f + seed * 0.85f
        val progress = (t * speed * 3f + seed2) % 1f
        val y = h - progress * (h + r * 2f) + r
        val x = w * (((seed + 0.05f * sin(angle + i)) % 1f + 1f) % 1f)
        val alpha = (0.05f + 0.09f * seed) * p.glassTop.alpha.coerceAtLeast(0.3f)
        drawCircle(color = Color.White.copy(alpha = alpha), radius = r, center = Offset(x, y))
        drawCircle(
            color = p.glassBorder.copy(alpha = alpha * 1.8f),
            radius = r, center = Offset(x, y),
            style = Stroke(width = maxOf(1f, r * 0.07f)),
        )
    }
}
