package com.ferris.browser.ui.panels

import com.ferris.browser.MainActivity
import com.ferris.browser.PageContextMenu
import com.ferris.browser.BrowserTab
import com.ferris.browser.TabGroup
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.ferris.browser.data.BookmarkEntity
import com.ferris.browser.data.ExtensionEntity
import com.ferris.browser.engine.WebViewPool
import com.ferris.browser.data.HistoryEntity
import com.ferris.browser.engine.DownloadHandler
import com.ferris.browser.engine.ReaderMode
import com.ferris.browser.rust.FerrisNative
import com.ferris.browser.ui.theme.FerrisTheme
import kotlinx.coroutines.launch
import java.io.File

@androidx.compose.runtime.Composable
internal fun MainActivity.ThemesPanel() {
    if (!showThemes) return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val p = com.ferris.browser.ui.aero.LocalAero.current

            com.ferris.browser.ui.aero.AeroSheet(
                title = "Themes",
                subtitle = "13 skins \u00b7 each with its own light + dark variant",
                onDismiss = { showThemes = false },
                content = {
                    com.ferris.browser.ui.aero.AeroThemePicker(
                        currentId = settingsState.themeId,
                        onPick = { id -> scope.launch { app.settings.setTheme(id) } },
                    )
                    Spacer(Modifier.height(14.dp))
                    com.ferris.browser.ui.aero.AeroSectionTitle("Accent colour")
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        com.ferris.browser.ui.theme.accentPresets.forEach { (name, color) ->
                            val selected = settingsState.accentSeed == name
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) p.textPrimary else Color.White.copy(alpha = 0.5f),
                                        shape = androidx.compose.foundation.shape.CircleShape,
                                    )
                                    .clickable {
                                        scope.launch { app.settings.setAccent(name) }
                                    },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (settingsState.accentSeed == "ferris") {
                            "Using the theme's own accents"
                        } else {
                            "Custom accent: ${settingsState.accentSeed}"
                        },
                        color = p.textSecondary,
                        fontSize = 11.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    com.ferris.browser.ui.aero.AeroSectionTitle("Appearance")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system", "light", "dark").forEach { mode ->
                            com.ferris.browser.ui.aero.AeroPill(
                                text = mode,
                                filled = mode == settingsState.darkMode,
                                onClick = { scope.launch { app.settings.setDarkMode(mode) } },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Applying a theme re-skins the whole app instantly - backdrop, glass, chrome and accents.",
                        color = p.textSecondary,
                        fontSize = 11.sp,
                    )
                },
            )
}
