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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * Living Frutiger-Aero atmosphere: sky gradient, three drifting aurora blobs and
 * translucent bubbles.
 *
 * Performance notes (this canvas sits behind the whole UI):
 *  - animation is *throttled* to ~16 fps instead of the display refresh rate, so it
 *    never competes with the WebView / list scrolling for frame time;
 *  - bubbles are drawn with flat fills + a rim stroke (no per-bubble radial shaders);
 *  - [animate] can be switched off while sheets or the tab switcher are open, which
 *    removes the canvas from the invalidations completely.
 */
@Composable
fun AeroBackground(
    modifier: Modifier = Modifier,
    bubbles: Boolean = true,
    animate: Boolean = true,
) {
    val p = aero()
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        while (true) {
            delay(62L)                       // ~16 updates/second
            tick = (tick + 1) % 2048
        }
    }

    val t = if (animate) tick / 2048f else 0.28f
    val angle = t * 2f * Math.PI.toFloat()
    val angle2 = (t * 1.6f) * 2f * Math.PI.toFloat()

    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        drawRect(Brush.verticalGradient(listOf(p.skyTop, p.skyBottom)))

        // --- aurora blobs (3 large radial fills, kept modest in radius) ---
        val blobAlpha = if (p.isDark) 0.40f else 0.36f
        fun blob(cx: Float, cy: Float, radius: Float, color: Color) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = blobAlpha), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = radius,
                ),
                radius = radius,
                center = Offset(cx, cy),
            )
        }
        blob(w * (0.24f + 0.13f * sin(angle)), h * (0.16f + 0.06f * cos(angle)), w * 0.68f, p.blobA)
        blob(w * (0.84f - 0.11f * sin(angle2)), h * (0.46f + 0.11f * cos(angle2)), w * 0.60f, p.blobC)
        blob(w * (0.50f + 0.18f * cos(angle)), h * (0.86f - 0.08f * sin(angle2)), w * 0.72f, p.blobB)

        // --- bubbles (flat fill + rim, no shaders) ---
        if (bubbles) {
            val count = 11
            for (i in 0 until count) {
                val seed = ((i * 37) % 100) / 100f
                val seed2 = ((i * 61) % 100) / 100f
                val r = w * (0.012f + seed2 * 0.05f)
                val speed = 0.35f + seed * 0.85f
                val progress = (t * speed * 3f + seed2) % 1f
                val y = h - progress * (h + r * 2f) + r
                val x = w * (((seed + 0.05f * sin(angle + i)) % 1f + 1f) % 1f)
                val alpha = 0.05f + 0.09f * seed
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = r,
                    center = Offset(x, y),
                )
                drawCircle(
                    color = p.glassBorder.copy(alpha = alpha * 1.8f),
                    radius = r,
                    center = Offset(x, y),
                    style = Stroke(width = maxOf(1f, r * 0.07f)),
                )
            }
        }
    }
}
