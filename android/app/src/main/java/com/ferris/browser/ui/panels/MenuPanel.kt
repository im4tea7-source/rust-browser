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
internal fun MainActivity.MenuPanel(setStartPage: (Boolean) -> Unit) {
    if (!showMenu) return
    val context = androidx.compose.ui.platform.LocalContext.current

            com.ferris.browser.ui.aero.AeroSheet(
                title = "RRF Browser",
                subtitle = "A rust-powered browser · Chrome MV3 extensions",
                onDismiss = { showMenu = false },
                content = {
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.Add, "New tab", onClick = { showMenu = false; newTab() })
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.VisibilityOff, "New private tab", onClick = { showMenu = false; newTab(isPrivate = true) })
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.Star, "Bookmark this page", onClick = { showMenu = false; bookmarkCurrent() })
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.History, "History", onClick = { showMenu = false; showHistory = true })
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.Bookmark, "Bookmarks", onClick = { showMenu = false; showBookmarks = true })
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.Extension, "Extensions", subtitle = "Chrome MV3 engine", onClick = { showMenu = false; showExtensions = true })
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.Menu, "Reader mode", onClick = {
                        showMenu = false
                        setStartPage(false)
                        activeWebView()?.let { wv ->
                            ReaderMode.enable(wv) { html ->
                                if (html != null) wv.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                            }
                        }
                    })
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.Search, "Find in page", onClick = { showMenu = false; showFind = true })
                    com.ferris.browser.ui.aero.AeroRow(
                        icon = Icons.Filled.Download,
                        title = "Downloads",
                        subtitle = if (downloadsState.isEmpty()) "Nothing downloaded yet" else "${downloadsState.size} files",
                        onClick = { showMenu = false; refreshDownloads(); showDownloads = true },
                    )
                    com.ferris.browser.ui.aero.AeroRow(
                        icon = Icons.Filled.Bolt,
                        title = "Command palette",
                        subtitle = "Ctrl+K · tabs, actions, search",
                        onClick = { showMenu = false; paletteQuery = ""; showPalette = true },
                    )
                    com.ferris.browser.ui.aero.AeroRow(
                        icon = Icons.Filled.Tune,
                        title = "Site settings",
                        subtitle = currentHost().ifBlank { "no site" } +
                            if (sitePrefs().isEmpty) "" else " · customised",
                        onClick = { showMenu = false; showSiteSettings = true },
                    )
                    com.ferris.browser.ui.aero.AeroRow(
                        icon = Icons.Filled.TouchApp,
                        title = "Page actions",
                        subtitle = "Open link, copy link, image actions",
                        onClick = {
                            showMenu = false
                            val (link, image) = (activeWebView() as? com.ferris.browser.engine.RRFWebView)
                                ?.hitLinks() ?: (null to null)
                            pageMenu = PageContextMenu(
                                activeTab?.url ?: "",
                                link,
                                image,
                                null,
                                activeTabId ?: 0L,
                            )
                        },
                    )
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.Share, "Share", onClick = {
                        showMenu = false
                        val i = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, activeTab?.url ?: "")
                        }
                        context.startActivity(Intent.createChooser(i, "Share"))
                    })
                    // Phone / desktop rendering switch
                    com.ferris.browser.ui.aero.AeroRow(
                        icon = if (settingsState.desktopUa) Icons.Filled.DesktopWindows else Icons.Filled.PhoneAndroid,
                        title = if (settingsState.desktopUa) "Desktop mode" else "Phone mode",
                        subtitle = if (settingsState.desktopUa)
                            "Desktop user agent + full-width layout"
                        else
                            "Mobile layout, pages fit the screen",
                        onClick = { setDesktopMode(!settingsState.desktopUa) },
                        trailing = {
                            Switch(
                                checked = settingsState.desktopUa,
                                onCheckedChange = { setDesktopMode(it) },
                            )
                        },
                    )
                    com.ferris.browser.ui.aero.AeroRow(
                        Icons.Filled.Palette,
                        "Themes",
                        subtitle = themeDisplayName(settingsState.themeId),
                        onClick = { showMenu = false; showThemes = true },
                    )
                    com.ferris.browser.ui.aero.AeroRow(Icons.Filled.Settings, "Settings", onClick = { showMenu = false; showSettings = true })
                },
            )
}
