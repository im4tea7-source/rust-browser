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
internal fun MainActivity.SiteSettingsPanel() {
    if (!showSiteSettings) return
    val p = com.ferris.browser.ui.aero.LocalAero.current

            val host = currentHost()
            // read the version so the sheet recomposes after every toggle
            @Suppress("UNUSED_EXPRESSION") sitePrefsVersion
            val prefs = siteSettings.forHost(host)
            com.ferris.browser.ui.aero.AeroSheet(
                title = host.ifBlank { "No site" },
                subtitle = if (prefs.isEmpty) "Using the global defaults" else "Custom settings for this site",
                onDismiss = { showSiteSettings = false },
                content = {
                    if (host.isBlank()) {
                        Text(
                            "Open a website first — per-site settings only apply to real hosts.",
                            color = p.textSecondary,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(8.dp),
                        )
                    } else {
                        SiteToggle(
                            "JavaScript",
                            prefs.jsEnabled ?: settingsState.jsEnabled,
                            overridden = prefs.jsEnabled != null,
                            onChange = { on -> updateSitePrefs { it.copy(jsEnabled = on) } },
                        )
                        SiteToggle(
                            "Desktop mode",
                            prefs.desktopUa ?: settingsState.desktopUa,
                            overridden = prefs.desktopUa != null,
                            onChange = { on -> updateSitePrefs { it.copy(desktopUa = on) } },
                        )
                        SiteToggle(
                            "Block ads & trackers",
                            prefs.blockerOff != true,
                            overridden = prefs.blockerOff != null,
                            onChange = { on -> updateSitePrefs { it.copy(blockerOff = if (on) null else true) } },
                        )
                        SiteToggle(
                            "HTTPS only",
                            prefs.httpsOnly ?: settingsState.httpsFirst,
                            overridden = prefs.httpsOnly != null,
                            onChange = { on -> updateSitePrefs { it.copy(httpsOnly = on) } },
                        )
                        Spacer(Modifier.height(8.dp))
                        com.ferris.browser.ui.aero.AeroRow(
                            icon = Icons.Filled.Cookie,
                            title = "Clear cookies for this site",
                            subtitle = "Expires every cookie $host stored",
                            onClick = { clearSiteData() },
                        )
                        com.ferris.browser.ui.aero.AeroRow(
                            icon = Icons.Filled.RestartAlt,
                            title = "Reset to global defaults",
                            subtitle = "Removes all overrides for $host",
                            onClick = {
                                siteSettings.clear(host)
                                sitePrefsVersion++
                                activeWebView()?.let { wv -> applySiteSettings(wv, activeTab?.url ?: "") }
                                activeWebView()?.reload()
                            },
                        )
                        if (siteSettings.hosts().size > 1) {
                            Text(
                                "${siteSettings.hosts().size} sites have custom settings",
                                color = p.textSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                            )
                        }
                    }
                },
            )
}
