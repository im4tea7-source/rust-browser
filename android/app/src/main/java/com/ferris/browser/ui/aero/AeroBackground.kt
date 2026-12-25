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
    interaction: AeroInteraction? = null,
) {
    val p = aero()
    val spec = LocalAeroSpec.current
    val live = interaction ?: LocalAeroInteraction.current
    val tilt = live.tilt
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

            AeroBackdrop.DESKTOP -> {
                // Windows 98 style desktop: teal wallpaper + isometric windows
                val tile = Color.White.copy(alpha = 0.05f)
                var gy = 0f
                while (gy < h) {
                    drawLine(tile, Offset(0f, gy), Offset(w, gy), 1.2f)
                    gy += h / 14f
                }
                var gx = 0f
                while (gx < w) {
                    drawLine(tile, Offset(gx, 0f), Offset(gx, h), 1.2f)
                    gx += w / 9f
                }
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

        // parallax: the whole 3D layer shifts with the phone's tilt
        val px = tilt.x * w * 0.035f
        val py = tilt.y * h * 0.022f
        // shift the whole 3D layer with the phone's tilt (canvas transform, no extra layer)
        val canvas = drawContext.canvas
        canvas.save()
        canvas.translate(px, py)
        drawThemeDecor(spec, p, w, h, t, angle)
        canvas.restore()

        if (showBubbles) drawBubbles(p, w, h, t, angle)
    }
}

/**
 * Unique 3D element set per theme — spheres, rotating cubes, glass ribbons,
 * spinning rings, clouds, wet paint drips, matrix rain…
 */
private fun DrawScope.drawThemeDecor(
    spec: FerrisThemeSpec,
    p: AeroPalette,
    w: Float,
    h: Float,
    t: Float,
    angle: Float,
) {
    when (spec.id) {
        // ---- default aero: floating glossy spheres + bubbles ----
        "aero-glass", "dark-aero" -> {
            sphere(w * 0.20f + sin(angle) * w * 0.05f, h * 0.24f + cos(angle) * h * 0.04f, w * 0.085f, p.aqua, p.deep)
            sphere(w * 0.86f - cos(angle) * w * 0.04f, h * 0.58f + sin(angle) * h * 0.05f, w * 0.055f, p.lime, p.deep)
            sphere(w * 0.68f, h * 0.88f, w * 0.035f, p.blobC, p.deep)
        }
        // ---- XP: 3D clouds + glossy hills ----
        "windows-xp" -> {
            cloud(w * (0.22f + 0.03f * sin(angle)), h * 0.20f, w * 0.26f, 0.92f)
            cloud(w * (0.74f - 0.03f * cos(angle)), h * 0.33f, w * 0.19f, 0.80f)
            cloud(w * 0.48f, h * 0.11f, w * 0.14f, 0.62f)
            // sun
            sphere(w * 0.84f, h * 0.10f, w * 0.05f, Color(0xFFFFF3B0), Color(0xFFFFC24A))
        }
        // ---- Vista: glass ribbons + orbs ----
        "windows-vista" -> {
            ribbon(w, h, 0.30f, angle, p.aqua)
            ribbon(w, h, 0.52f, angle * 1.3f, p.blobC)
            ribbon(w, h, 0.74f, angle * 0.8f, p.lime)
            sphere(w * 0.78f, h * 0.18f, w * 0.06f, p.aqua, p.deep)
            sphere(w * 0.16f, h * 0.62f, w * 0.04f, p.lime, p.deep)
        }
        // ---- Olderbrother Core: rotating amber wireframe cubes ----
        "olderbrother-core" -> {
            rotatingCube(w * 0.26f, h * 0.26f, w * 0.30f, angle, p.aqua.copy(alpha = 0.75f), p.aqua)
            rotatingCube(w * 0.78f, h * 0.62f, w * 0.19f, angle * 1.7f, p.lime.copy(alpha = 0.55f), p.lime)
            sphere(w * 0.60f, h * 0.86f, w * 0.045f, p.aqua, p.deep)
        }
        // ---- Graffiti: wet 3D paint drips ----
        "graffiti" -> {
            drip(w * 0.14f, -10f, h * 0.16f + sin(angle) * h * 0.02f, w * 0.045f, p.blobA)
            drip(w * 0.32f, -10f, h * 0.09f, w * 0.03f, p.blobB)
            drip(w * 0.86f, -10f, h * 0.22f + cos(angle) * h * 0.02f, w * 0.05f, p.blobC)
            drip(w * 0.66f, -10f, h * 0.07f, w * 0.024f, p.blobB)
            sphere(w * 0.50f, h * 0.90f, w * 0.05f, p.blobA, p.deep)
        }
        // ---- Wii: floating rounded 3D tiles ----
        "wii" -> {
            tile3d(w * 0.20f, h * 0.28f, w * 0.22f, -12f + sin(angle) * 6f, Color.White, p.blobA.copy(alpha = 0.85f), p.deep)
            tile3d(w * 0.82f, h * 0.20f, w * 0.15f, 14f + cos(angle) * 6f, Color.White, p.lime.copy(alpha = 0.8f), p.deep)
            tile3d(w * 0.70f, h * 0.82f, w * 0.17f, 6f, Color.White, p.blobC.copy(alpha = 0.7f), p.deep)
            sphere(w * 0.34f, h * 0.80f, w * 0.04f, p.aqua, p.deep)
        }
        // ---- Xbox 360: sweeping 3D blades ----
        "xbox-360" -> {
            tile3d(w * 0.24f, h * 0.24f, w * 0.26f, -16f + sin(angle) * 5f, Color.White, p.lime.copy(alpha = 0.75f), p.deep)
            tile3d(w * 0.78f, h * 0.44f, w * 0.19f, 18f + cos(angle) * 5f, Color.White, p.aqua.copy(alpha = 0.65f), p.deep)
            ribbon(w, h, 0.74f, angle, p.lime)
            sphere(w * 0.52f, h * 0.88f, w * 0.045f, p.lime, p.deep)
        }
        // ---- Original Xbox: glowing 3D rings ----
        "xbox-original" -> {
            spinningRing(w * 0.5f, h * 0.26f, w * 0.30f, angle, p.lime)
            spinningRing(w * 0.5f, h * 0.26f, w * 0.19f, angle * 1.4f, p.aqua.copy(alpha = 0.7f), 3f)
            sphere(w * 0.5f, h * 0.26f, w * 0.06f, p.lime, p.deep)
            sphere(w * 0.18f, h * 0.72f, w * 0.04f, p.lime, p.deep)
        }
        // ---- PS2: perspective grid + glowing columns ----
        "ps2" -> {
            perspectiveFloor(w, h, p.aqua, horizon = 0.52f)
            glowColumns(w, h, t, p.aqua, columns = 5)
            spinningRing(w * 0.5f, h * 0.20f, w * 0.26f, angle * 0.9f, p.aqua.copy(alpha = 0.8f), 4f)
            sphere(w * 0.5f, h * 0.20f, w * 0.05f, p.lime, p.deep)
        }
        // ---- Xbox Series X: monolith + velocity grid ----
        "xbox-series-x" -> {
            perspectiveFloor(w, h, p.lime, horizon = 0.60f)
            // 3D monolith
            val mw = w * 0.16f
            val mh = h * 0.30f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(Color(0xFF14171A), Color(0xFF262B29), Color(0xFF0B0D0C)),
                    startX = w * 0.5f - mw / 2f, endX = w * 0.5f + mw / 2f,
                ),
                topLeft = Offset(w * 0.5f - mw / 2f, h * 0.16f),
                size = Size(mw, mh),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(mw * 0.18f),
            )
            drawRoundRect(
                color = p.lime.copy(alpha = 0.55f),
                topLeft = Offset(w * 0.5f - mw / 2f + 2f, h * 0.16f + 2f),
                size = Size(2.5f, mh - 4f),
            )
            sphere(w * 0.5f, h * 0.12f, w * 0.035f, p.lime, p.deep)
        }
        // ---- Windows 98: floating 3D beveled windows ----
        "windows-98" -> {
            beveledWindow(
                w * (0.18f + 0.02f * sin(angle)), h * (0.20f + 0.02f * cos(angle)),
                w * 0.42f, h * 0.16f, p, titleBar = true,
            )
            beveledWindow(
                w * (0.66f - 0.02f * cos(angle)), h * (0.52f + 0.03f * sin(angle)),
                w * 0.34f, h * 0.12f, p, titleBar = true,
            )
            beveledWindow(
                w * (0.30f), h * (0.80f + 0.02f * sin(angle * 1.4f)),
                w * 0.26f, h * 0.09f, p, titleBar = false,
            )
        }
        // ---- CMD: matrix rain ----
        "cmd" -> {
            matrixRain(w, h, t, p.aqua, Color(0xFF9BFFB5))
            rotatingCube(w * 0.82f, h * 0.20f, w * 0.16f, angle * 0.8f, p.aqua.copy(alpha = 0.35f))
        }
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
    val count = 14
    for (i in 0 until count) {
        val seed = ((i * 37) % 100) / 100f
        val seed2 = ((i * 61) % 100) / 100f
        val r = w * (0.014f + seed2 * 0.058f)
        val speed = 0.35f + seed * 0.85f
        val progress = (t * speed * 3f + seed2) % 1f
        val y = h - progress * (h + r * 2f) + r
        val x = w * (((seed + 0.05f * sin(angle + i)) % 1f + 1f) % 1f)
        // Visible on both light and dark themes (this used to be multiplied by the
        // glass alpha, which made bubbles nearly invisible in dark mode).
        val alpha = if (p.isDark) 0.12f + 0.16f * seed else 0.18f + 0.20f * seed

        // body: radial glass falloff
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = alpha * 0.85f),
                    p.aqua.copy(alpha = alpha * 0.35f),
                    Color.Transparent,
                ),
                center = Offset(x - r * 0.34f, y - r * 0.34f),
                radius = r * 1.5f,
            ),
            radius = r,
            center = Offset(x, y),
        )
        // rim
        drawCircle(
            color = p.glassBorder.copy(alpha = (alpha * 1.7f).coerceAtMost(0.55f)),
            radius = r,
            center = Offset(x, y),
            style = Stroke(width = maxOf(1f, r * 0.08f)),
        )
        // specular dot -> reads as a 3D sphere
        if (r > w * 0.022f) {
            drawCircle(
                color = Color.White.copy(alpha = (alpha * 2.2f).coerceAtMost(0.75f)),
                radius = r * 0.17f,
                center = Offset(x - r * 0.36f, y - r * 0.40f),
            )
        }
    }
}

/** A tiny classic Windows window: raised gray frame, navy title bar, light client area. */
private fun DrawScope.beveledWindow(
    cx: Float,
    cy: Float,
    width: Float,
    height: Float,
    p: AeroPalette,
    titleBar: Boolean,
) {
    val left = cx - width / 2f
    val top = cy - height / 2f
    // drop shadow
    drawRect(
        color = Color.Black.copy(alpha = 0.18f),
        topLeft = Offset(left + 4f, top + 4f),
        size = Size(width, height),
    )
    // frame
    drawRect(color = p.glassTop.copy(alpha = 0.92f), topLeft = Offset(left, top), size = Size(width, height))
    val w2 = 2.4f
    drawLine(Color.White, Offset(left, top), Offset(left + width, top), w2)
    drawLine(Color.White, Offset(left, top), Offset(left, top + height), w2)
    drawLine(p.glassShadow, Offset(left + width, top + height), Offset(left, top + height), w2)
    drawLine(p.glassShadow, Offset(left + width, top + height), Offset(left + width, top), w2)
    if (titleBar) {
        val tb = height * 0.30f
        drawRect(
            brush = Brush.horizontalGradient(
                listOf(p.aqua.copy(alpha = 0.95f), p.aqua.copy(alpha = 0.62f))
            ),
            topLeft = Offset(left + 3f, top + 3f),
            size = Size(width - 6f, tb),
        )
        // the three classic buttons
        var i = 0
        while (i < 3) {
            val bx = left + width - 12f - i * 15f
            drawRect(
                color = p.glassTop.copy(alpha = 0.9f),
                topLeft = Offset(bx, top + 5f),
                size = Size(11f, 9f),
            )
            i++
        }
        // fake text lines in the client area
        drawRect(
            color = p.textSecondary.copy(alpha = 0.35f),
            topLeft = Offset(left + 7f, top + tb + 8f),
            size = Size(width * 0.62f, 4f),
        )
        drawRect(
            color = p.textSecondary.copy(alpha = 0.25f),
            topLeft = Offset(left + 7f, top + tb + 18f),
            size = Size(width * 0.44f, 4f),
        )
    }
}

/**
 * Tap ripples — drawn in a thin overlay *above* the page, so they are visible
 * everywhere without swallowing touches (no pointerInput here).
 */
@Composable
fun AeroRippleOverlay(modifier: Modifier = Modifier, interaction: AeroInteraction? = null) {
    val p = aero()
    val ripples = (interaction ?: LocalAeroInteraction.current).ripples
    if (ripples.isEmpty()) return
    val now = System.currentTimeMillis()
    Canvas(modifier.fillMaxSize()) {
        ripples.forEach { r ->
            val age = ((now - r.startMs) / 900f).coerceIn(0f, 1f)
            val radius = 24f + age * size.minDimension * 0.28f
            val fade = (1f - age)
            drawCircle(
                color = p.aqua.copy(alpha = 0.35f * fade),
                radius = radius,
                center = Offset(r.x, r.y),
                style = Stroke(width = 2.5f + 3f * fade),
            )
            drawCircle(
                color = p.glassBorder.copy(alpha = 0.25f * fade),
                radius = radius * 0.62f,
                center = Offset(r.x, r.y),
                style = Stroke(width = 1.5f),
            )
            // a few spray droplets
            var i = 0
            while (i < 6) {
                val a = (i / 6f) * 2f * Math.PI.toFloat()
                val d = radius * (0.7f + 0.3f * ((i * 37) % 10) / 10f)
                drawCircle(
                    color = p.aqua.copy(alpha = 0.30f * fade),
                    radius = 2.2f + 2f * fade,
                    center = Offset(r.x + kotlin.math.cos(a) * d, r.y + kotlin.math.sin(a) * d),
                )
                i++
            }
        }
    }
}
