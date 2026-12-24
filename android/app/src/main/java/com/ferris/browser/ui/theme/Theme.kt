package com.ferris.browser.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Ferris accent seeds (Material You dynamic color overrides on Android 12+)
val FerrisSeed = Color(0xFF6750A4)
val RustOrange = Color(0xFFDEA584)
val DeepSea = Color(0xFF00696D)
val Forest = Color(0xFF006E1C)
val Sunset = Color(0xFF8D4A00)

private val LightScheme = lightColorScheme(primary = FerrisSeed)
private val DarkScheme = darkColorScheme(primary = Color(0xFFD0BCFF))

@Composable
fun FerrisTheme(
    darkMode: String = "system",
    accentSeed: String = "ferris",
    content: @Composable () -> Unit,
) {
    val darkTheme = when (darkMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
