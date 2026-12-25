package com.ferris.browser.ui.aero

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.cos
import kotlin.math.sin

/**
 * Living Frutiger-Aero atmosphere: a sky gradient, three drifting aurora blobs
 * (aqua / lime / violet) and translucent bubbles floating upward.
 * Drawn with a Canvas so it costs no extra views and never blocks the WebView.
 */
@Composable
fun AeroBackground(modifier: Modifier = Modifier, bubbles: Boolean = true) {
    val p = aero()
    val transition = rememberInfiniteTransition(label = "aero-atmosphere")
    val slow by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(28000, easing = LinearEasing), RepeatMode.Restart),
        label = "slow",
    )
    val fast by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(17000, easing = LinearEasing), RepeatMode.Restart),
        label = "fast",
    )

    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // Sky base
        drawRect(Brush.verticalGradient(listOf(p.skyTop, p.skyBottom)))

        // Aurora blobs
        fun blob(cx: Float, cy: Float, radius: Float, color: Color) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = if (p.isDark) 0.42f else 0.38f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = radius,
                ),
                radius = radius,
                center = Offset(cx, cy),
            )
        }
        val a = slow * 2f * Math.PI.toFloat()
        val b = fast * 2f * Math.PI.toFloat()
        blob(w * (0.22f + 0.14f * sin(a)), h * (0.16f + 0.07f * cos(a)), w * 0.9f, p.blobA)
        blob(w * (0.86f - 0.12f * sin(b)), h * (0.44f + 0.12f * cos(b)), w * 0.8f, p.blobC)
        blob(w * (0.5f + 0.22f * cos(a)), h * (0.88f - 0.1f * sin(b)), w * 1.0f, p.blobB)

        // Floating bubbles
        if (bubbles) {
            val count = 18
            for (i in 0 until count) {
                val seed = ((i * 37) % 100) / 100f
                val seed2 = ((i * 61) % 100) / 100f
                val r = w * (0.012f + seed2 * 0.055f)
                val speed = 0.35f + seed * 0.9f
                val progress = (fast * speed + seed2) % 1f
                val y = h - progress * (h + r * 2f) + r
                val x = w * (((seed + 0.06f * sin(a + i)) % 1f + 1f) % 1f)
                val alpha = 0.05f + 0.10f * seed
                // body
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = alpha * 1.4f),
                            p.glassBorder.copy(alpha = alpha * 0.5f),
                            Color.Transparent,
                        ),
                        center = Offset(x - r * 0.3f, y - r * 0.3f),
                        radius = r * 1.6f,
                    ),
                    radius = r,
                    center = Offset(x, y),
                )
                // rim
                drawCircle(
                    color = p.glassBorder.copy(alpha = alpha),
                    radius = r,
                    center = Offset(x, y),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = maxOf(1f, r * 0.06f)),
                )
            }
        }
    }
}
