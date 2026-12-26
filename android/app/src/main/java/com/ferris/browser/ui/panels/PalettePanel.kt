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
internal fun MainActivity.PalettePanel(setStartPage: (Boolean) -> Unit) {
    if (!showPalette) return
    val scope = androidx.compose.runtime.rememberCoroutineScope()

            val cmds = buildList {
                // actions
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "new-tab", "New tab", "Open the start page", Icons.Filled.Add, "open create",
                ) { setStartPage(true); newTab() })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "new-private", "New private tab", "No saved history", Icons.Filled.VisibilityOff, "incognito",
                ) { newTab(isPrivate = true) })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "new-group", "New tab group", "Named, coloured group", Icons.Filled.CreateNewFolder, "group tabs",
                ) {
                    val g = createGroup()
                    newTabInGroup(g.id)
                })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "toggle-desktop", if (settingsState.desktopUa) "Switch to phone mode" else "Switch to desktop mode",
                    "Rendering mode for all tabs", Icons.Filled.DesktopWindows, "ua user agent",
                ) { setDesktopMode(!settingsState.desktopUa) })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "toggle-motion", if (settingsState.reduceMotion) "Enable motion" else "Reduce motion",
                    "Page flip + parallax", Icons.Filled.Animation, "accessibility animation",
                ) { scope.launch { app.settings.setReduceMotion(!settingsState.reduceMotion) } })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "reader", "Reader mode", "Strip the page to text", Icons.Filled.Menu, "article reading",
                ) {
                    setStartPage(false)
                    activeWebView()?.let { wv ->
                        ReaderMode.enable(wv) { html ->
                            if (html != null) wv.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                        }
                    }
                })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "find", "Find in page", "Search the current text", Icons.Filled.Search, "ctrl+f",
                ) { showFind = true })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "reload", "Reload page", activeTab?.url ?: "", Icons.Filled.Refresh, "refresh",
                ) { activeWebView()?.reload() })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "bookmark", "Bookmark this page", activeTab?.title ?: "", Icons.Filled.Star, "save favorite",
                ) { bookmarkCurrent() })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "share", "Share page", activeTab?.url ?: "", Icons.Filled.Share, "send link",
                ) { activeTab?.url?.let { shareText(it) } })
                // panels
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "open-tabs", "Tabs & groups", "${tabs.size} open", Icons.Filled.Tab, "switcher",
                ) { showTabSwitcher = true })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "open-history", "History", "Recent pages", Icons.Filled.History, "past",
                ) { showHistory = true })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "open-bookmarks", "Bookmarks", "${bookmarksState.size} saved", Icons.Filled.Bookmark, "favorites",
                ) { showBookmarks = true })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "open-downloads", "Downloads", "${downloadsState.size} files", Icons.Filled.Download, "files",
                ) { refreshDownloads(); showDownloads = true })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "open-extensions", "Extensions", "MV3 manager", Icons.Filled.Extension, "addons chrome",
                ) { showExtensions = true })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "open-themes", "Themes", themeDisplayName(settingsState.themeId), Icons.Filled.Palette, "appearance skins",
                ) { showThemes = true })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "open-site", "Site settings", currentHost(), Icons.Filled.Tune, "per site permissions",
                ) { showSiteSettings = true })
                add(com.ferris.browser.ui.aero.AeroCommand(
                    "open-settings", "Settings", "All preferences", Icons.Filled.Settings, "preferences options",
                ) { showSettings = true })
                // open tabs
                tabs.forEach { tab ->
                    val grouped = groups.firstOrNull { it.id == tab.groupId }?.name
                    add(com.ferris.browser.ui.aero.AeroCommand(
                        id = "tab-" + tab.id,
                        title = tab.title.ifBlank { tab.url },
                        subtitle = buildString {
                            if (grouped != null) append(grouped).append(" · ")
                            append(tab.url.removePrefix("https://").removePrefix("http://"))
                        },
                        icon = if (tab.isPrivate) Icons.Filled.VisibilityOff else Icons.Filled.Tab,
                        keywords = "switch tab",
                        tint = groups.firstOrNull { it.id == tab.groupId }
                            ?.let { com.ferris.browser.ui.aero.groupColor(it.colorIndex) },
                    ) { switchTab(tab.id) })
                }
            }
            com.ferris.browser.ui.aero.AeroCommandPalette(
                commands = cmds,
                initialQuery = paletteQuery,
                onDismiss = { showPalette = false },
                onSearchWeb = { q -> navigate(q) },
            )
}
