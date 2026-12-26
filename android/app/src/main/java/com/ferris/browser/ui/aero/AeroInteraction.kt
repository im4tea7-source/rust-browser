package com.ferris.browser.ui.aero

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext

/**
 * Live interaction state for the atmosphere:
 *  - [tilt] comes from the accelerometer, so the 3D scene parallaxes when you
 *    move the phone (real depth, not just animation);
 *  - [ripples] are spawned by taps and burst into expanding glass rings.
 */
class AeroInteraction {
    var tilt by mutableStateOf(Offset.Zero)
    val ripples = mutableStateListOf<AeroRipple>()

    fun spawnRipple(x: Float, y: Float) {
        val now = System.currentTimeMillis()
        while (ripples.isNotEmpty() && now - ripples.first().startMs > 1100L) {
            ripples.removeAt(0)
        }
        ripples.add(AeroRipple(x, y, now))
    }
}

@Immutable
data class AeroRipple(val x: Float, val y: Float, val startMs: Long)

val LocalAeroInteraction = staticCompositionLocalOf { AeroInteraction() }

/** Accelerometer-driven tilt in the range -1..1 per axis (0 when unsupported). */
@Composable
fun rememberTilt(enabled: Boolean = true): AeroInteraction {
    val context = LocalContext.current
    val interaction = remember { AeroInteraction() }

    DisposableEffect(enabled) {
        if (!enabled) {
            // reduce-motion: flat, no sensors registered at all
            interaction.tiltX = 0f
            interaction.tiltY = 0f
            return@DisposableEffect onDispose { }
        }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (manager == null || sensor == null) {
            return@DisposableEffect onDispose { }
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // Low-pass filter so the parallax glides instead of jittering.
                val targetX = (-event.values[0] / 9.81f).coerceIn(-1f, 1f)
                val targetY = (event.values[1] / 9.81f).coerceIn(-1f, 1f)
                val cur = interaction.tilt
                interaction.tilt = Offset(
                    cur.x + (targetX - cur.x) * 0.12f,
                    cur.y + (targetY - cur.y) * 0.12f,
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { manager.unregisterListener(listener) }
    }
    return interaction
}
