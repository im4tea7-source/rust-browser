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
internal fun MainActivity.SettingsPanel() {
    if (!showSettings) return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val p = com.ferris.browser.ui.aero.LocalAero.current

            com.ferris.browser.ui.aero.AeroSheet(
                title = "Settings",
                subtitle = "Engine, privacy and appearance",
                onDismiss = { showSettings = false },
                content = {
                    Column(Modifier.heightIn(max = 520.dp)) {
                        androidx.compose.foundation.lazy.LazyColumn {
                            item {
                                com.ferris.browser.ui.aero.AeroSectionTitle("Search")
                                var tpl by remember { mutableStateOf(settingsState.searchTemplate) }
                                BasicTextField(
                                    value = tpl,
                                    onValueChange = { tpl = it },
                                    singleLine = true,
                                    textStyle = androidx.compose.ui.text.TextStyle(color = p.textPrimary, fontSize = 13.sp),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(p.aqua),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = if (p.isDark) 0.10f else 0.55f))
                                        .padding(12.dp),
                                )
                                Spacer(Modifier.height(8.dp))
                                var home by remember { mutableStateOf(settingsState.homepage) }
                                BasicTextField(
                                    value = home,
                                    onValueChange = { home = it },
                                    singleLine = true,
                                    textStyle = androidx.compose.ui.text.TextStyle(color = p.textPrimary, fontSize = 13.sp),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(p.aqua),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = if (p.isDark) 0.10f else 0.55f))
                                        .padding(12.dp),
                                )
                                Spacer(Modifier.height(8.dp))
                                com.ferris.browser.ui.aero.AeroPill("Save", filled = true, onClick = {
                                    scope.launch {
                                        app.settings.setSearchTemplate(tpl)
                                        app.settings.setHomepage(home)
                                    }
                                })
                                Spacer(Modifier.height(14.dp))
                                com.ferris.browser.ui.aero.AeroSectionTitle("Privacy & engine")
                            }
                            item {
                                SettingSwitch("JavaScript", settingsState.jsEnabled) { scope.launch { app.settings.setJsEnabled(it) } }
                                SettingSwitch("Desktop user-agent", settingsState.desktopUa) { scope.launch { app.settings.setDesktopUa(it) } }
                                SettingSwitch("Ad & tracker blocker (Rust)", settingsState.blockerEnabled) { scope.launch { app.settings.setBlocker(it) } }
                                SettingSwitch("Cosmetic ad hiding", settingsState.cosmeticHiding) { scope.launch { app.settings.setCosmetic(it) } }
                                SettingSwitch("HTTPS-First upgrade", settingsState.httpsFirst) { scope.launch { app.settings.setHttpsFirst(it) } }
                                SettingSwitch("Extension injection", settingsState.extensionInjection) { scope.launch { app.settings.setExtensionInjection(it) } }
                                SettingSwitch("Clear history on exit", settingsState.clearHistoryOnExit) { scope.launch { app.settings.setClearOnExit(it) } }
                            }
                            item {
                                Spacer(Modifier.height(16.dp))
                                // Themes now have their own section (menu -> Themes).
                                com.ferris.browser.ui.aero.AeroRow(
                                    Icons.Filled.Palette,
                                    "Themes",
                                    subtitle = themeDisplayName(settingsState.themeId) + " · 13 skins",
                                    onClick = { showSettings = false; showThemes = true },
                                )
                                Spacer(Modifier.height(8.dp))
                                SettingSwitch("Restore tabs on startup", settingsState.restoreTabs) {
                                    scope.launch { app.settings.setRestoreTabs(it) }
                                }
                                SettingSwitch("Match icon to theme", settingsState.iconFollowsTheme) {
                                    scope.launch { app.settings.setIconFollowsTheme(it) }
                                }
                                SettingSwitch("Reduce motion", settingsState.reduceMotion) {
                                    scope.launch { app.settings.setReduceMotion(it) }
                                }
                                SettingSwitch("EasyList ad blocking", settingsState.easylistEnabled) {
                                    scope.launch { app.settings.setEasylist(it) }
                                    applyFilterListSetting(it)
                                    activeWebView()?.reload()
                                }
                                com.ferris.browser.ui.aero.AeroRow(
                                    icon = if (filterBusy) Icons.Filled.HourglassEmpty else Icons.Filled.Sync,
                                    title = if (filterBusy) "Updating filter lists…" else "Update filter lists",
                                    subtitle = buildString {
                                        append(filterStatus.networkRules)
                                        append(" network · ")
                                        append(filterStatus.cosmeticRules)
                                        append(" cosmetic · ")
                                        append(
                                            if (filterStatus.source == com.ferris.browser.engine.FilterSource.DOWNLOADED) {
                                                "downloaded"
                                            } else {
                                                "built-in"
                                            },
                                        )
                                        if (filterStatus.updatedAt > 0) {
                                            append(" · ")
                                            append(
                                                android.text.format.DateFormat.format(
                                                    "MMM d",
                                                    filterStatus.updatedAt,
                                                ),
                                            )
                                        }
                                    },
                                    onClick = { updateFilterLists() },
                                )
                                SettingSwitch("Desktop mode", settingsState.desktopUa) { setDesktopMode(it) }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    "Rust core: v" + (try { FerrisNative.nativeVersion() } catch (_: Exception) { "dev (no .so)" }),
                                    color = p.textSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                },
            )
}
