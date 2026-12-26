package com.ferris.browser.ui.screens

import com.ferris.browser.MainActivity
import com.ferris.browser.web.*
import com.ferris.browser.*
import com.ferris.browser.ui.panels.*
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
internal fun MainActivity.BrowserScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = com.ferris.browser.ui.aero.LocalAero.current
    val omniboxFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    // Real interaction: accelerometer parallax + tap ripples
    val interaction = com.ferris.browser.ui.aero.rememberTilt(enabled = !settingsState.reduceMotion)

    // 3D "page flip-in" whenever the active tab changes.
    val pageAnim = remember { Animatable(0f) }
    // Theme-matched launcher icon: switching the theme re-points the icon.
    LaunchedEffect(settingsState.themeId, settingsState.iconFollowsTheme) {
        com.ferris.browser.engine.LauncherIcon.apply(
            this@BrowserScreen,
            settingsState.themeId,
            settingsState.iconFollowsTheme,
        )
    }

    LaunchedEffect(activeTabId, settingsState.reduceMotion) {
        pageAnim.snapTo(0f)
        if (settingsState.reduceMotion) {
            // reduce-motion: no 3D flip, just appear
            pageAnim.snapTo(1f)
        } else {
            pageAnim.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        }
        activeTabId?.let { workerHost?.notifyTabActivated(it, activeTab?.url ?: "") }
    }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // Dismiss the IME and drop focus so the page is fully visible again.
    val hideKeyboard = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        omniboxFocused = false
    }
    // Per-tab, so switching tabs shows the right surface immediately
    // (a global flag left the WebView at alpha 0 until you re-navigated).
    val startPageVisible = activeTab?.startPage ?: true
    val setStartPage: (Boolean) -> Unit = { v -> activeTab?.startPage = v }

    // Any full-screen overlay pauses the animated atmosphere (saves fill-rate).
    val overlayOpen = showTabSwitcher || showMenu || showSettings || showHistory ||
        showBookmarks || showExtensions || popupExtension != null || showFind

    // Bookmarks are rebuilt only when the list changes, keeping the start page skippable.
    val quickLinks = remember(bookmarksState) {
        bookmarksState.take(8).map {
            com.ferris.browser.ui.aero.AeroQuickLink(it.title.ifBlank { it.url }, it.url)
        }
    }

    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val extPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalArgumentException("Cannot open file")
                    val name = uri.lastPathSegment ?: "extension.zip"
                    // A CRX is a signed container: verify, then take its zip payload.
                    val entity = if (bytes.size > 4 &&
                        String(bytes, 0, 4, Charsets.US_ASCII) == "Cr24"
                    ) {
                        com.ferris.browser.engine.WebStoreInstaller(context, app.extensionEngine)
                            .installCrx(bytes).entity
                    } else {
                        val tmp = java.io.File.createTempFile("import-", ".zip", context.cacheDir)
                        try {
                            tmp.writeBytes(bytes)
                            app.extensionEngine.importZip(java.io.FileInputStream(tmp), name)
                        } finally {
                            tmp.delete()
                        }
                    }
                    app.db.extensionDao().upsert(entity)
                    extensionsState = app.db.extensionDao().all()
                    app.extensionEngine.cacheExtensions(extensionsState)
                    workerHost?.sync(extensionsState)
                    refreshContentScripts(extensionsState)
                    android.widget.Toast.makeText(context, "Installed ${entity.name}", android.widget.Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    android.widget.Toast.makeText(context, "Import failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            // Observes taps in the Initial pass without consuming them, so the
            // page still gets every touch — we just spark a ripple.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                    if (up != null) interaction.spawnRipple(down.position.x, down.position.y)
                }
            }
    ) {
        // Living aero atmosphere behind everything
        com.ferris.browser.ui.aero.AeroBackground(
            Modifier.fillMaxSize(),
            animate = !overlayOpen,
            interaction = interaction,
        )

        Column(Modifier.fillMaxSize().statusBarsPadding()) {

            // ---- Security notice (floating glass card) ----
            if (securityWarning.isNotEmpty()) {
                com.ferris.browser.ui.aero.GlassCard(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    corner = 20.dp,
                    tint = p.danger.copy(alpha = if (p.isDark) 0.30f else 0.20f),
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, null, tint = p.danger, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(securityWarning, Modifier.weight(1f), color = p.textPrimary, fontSize = 12.sp)
                        com.ferris.browser.ui.aero.AeroPill("Dismiss", onClick = { securityWarning = "" })
                    }
                }
            }

            // ---- Page viewport ----
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(26.dp))
                    .border(
                        1.dp,
                        Color.White.copy(alpha = if (p.isDark) 0.18f else 0.65f),
                        androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
                    )
            ) {
                val tab = activeTab
                if (tab != null) {
                    // key(tab.id): rebind the AndroidView to the tab's own pooled
                    // WebView when the active tab changes (previously the view kept
                    // showing whichever tab happened to be first attached).
                    key(tab.id) {
                        AndroidView(
                            factory = { ctx ->
                                val wv = app.webViewPool.obtain(tab.id, settingsState, app.chromeBridge)
                                attachClients(wv, tab)
                                // pooled WebViews may still be parented by a disposed container
                                (wv.parent as? ViewGroup)?.removeView(wv)
                                FrameLayout(ctx).apply {
                                    addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                }
                            },
                            update = { /* WebView persists per tab; no re-attach needed */ },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // read inside the layer block: animates without recomposing
                                    val a = pageAnim.value
                                    alpha = if (startPageVisible) 0f else (0.18f + 0.82f * a)
                                    scaleX = 0.93f + 0.07f * a
                                    scaleY = 0.93f + 0.07f * a
                                    rotationX = 8f * (1f - a)
                                    cameraDistance = 22f * density
                                    transformOrigin = TransformOrigin(0.5f, 0.42f)
                                }
                        )
                    }
                }

                // Aero start page (home) over the WebView
                if (startPageVisible) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val a = pageAnim.value
                                alpha = a
                                scaleX = 0.96f + 0.04f * a
                                scaleY = 0.96f + 0.04f * a
                                translationY = (1f - a) * 24f
                            }
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        p.skyTop.copy(alpha = 0.48f),
                                        p.skyBottom.copy(alpha = 0.66f),
                                    )
                                )
                            )
                    ) {
                        com.ferris.browser.ui.aero.AeroStartPage(
                            isPrivate = tab?.isPrivate == true,
                            quickLinks = quickLinks,
                            onFocusSearch = {
                                setStartPage(false)
                                omniboxFocus.requestFocus()
                            },
                            onOpenLink = { url ->
                                setStartPage(false)
                                navigate(url)
                            },
                            rustVersion = try { FerrisNative.nativeVersion() } catch (_: Exception) { "dev" },
                            extensionCount = extensionsState.count { it.enabled },
                        )
                    }
                }

                // Find-in-page floating bar
                if (showFind) {
                    com.ferris.browser.ui.aero.GlassCard(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(10.dp),
                        corner = 22.dp,
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicTextField(
                                value = findQuery,
                                onValueChange = {
                                    findQuery = it
                                    activeWebView()?.findAllAsync(it)
                                },
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(color = p.textPrimary, fontSize = 14.sp),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(p.aqua),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (findQuery.isEmpty()) {
                                        Text("Find in page", color = p.textSecondary, fontSize = 14.sp)
                                    }
                                    inner()
                                },
                            )
                            IconButton(onClick = { activeWebView()?.findNext(true) }) {
                                Icon(Icons.Filled.KeyboardArrowDown, "Next", tint = p.textPrimary)
                            }
                            IconButton(onClick = { activeWebView()?.findNext(false) }) {
                                Icon(Icons.Filled.KeyboardArrowUp, "Previous", tint = p.textPrimary)
                            }
                            IconButton(onClick = {
                                showFind = false
                                activeWebView()?.clearMatches()
                            }) {
                                Icon(Icons.Filled.Close, "Close", tint = p.textPrimary)
                            }
                        }
                    }
                }

                // Tap ripples float above the page (no pointer input -> passes touches through)
                com.ferris.browser.ui.aero.AeroRippleOverlay(Modifier.fillMaxSize(), interaction)

                // Fullscreen video overlay
                fullscreenView?.let { fv ->
                    AndroidView(factory = { ctx ->
                        FrameLayout(ctx).apply {
                            background = android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK)
                            addView(fv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                        }
                    }, modifier = Modifier.fillMaxSize())
                }
            }

            // ---- Suggestions (above the docked omnibox) ----
            var suggestionItems by remember { mutableStateOf<List<com.ferris.browser.ui.aero.AeroSuggestion>>(emptyList()) }
            LaunchedEffect(omniboxText, omniboxFocused) {
                if (!omniboxFocused || omniboxText.isBlank() || omniboxText == activeTab?.url) {
                    suggestionItems = emptyList()
                    return@LaunchedEffect
                }
                // Debounce typing, then query Room off the main thread so the
                // omnibox never stutters while the list is scrolling.
                kotlinx.coroutines.delay(110)
                val q = omniboxText
                suggestionItems = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val hist = app.db.historyDao().search(q, 6).map {
                        com.ferris.browser.ui.aero.AeroSuggestion(it.title.ifBlank { it.url }, it.url, false)
                    }
                    val marks = bookmarksState
                        .filter { it.title.contains(q, true) || it.url.contains(q, true) }
                        .take(3)
                        .map { com.ferris.browser.ui.aero.AeroSuggestion(it.title.ifBlank { it.url }, it.url, true) }
                    (marks + hist).distinctBy { it.url }
                }
            }
            if (omniboxFocused && suggestionItems.isNotEmpty()) {
                com.ferris.browser.ui.aero.AeroSuggestions(
                    suggestions = suggestionItems,
                    onPick = { s ->
                        hideKeyboard()
                        setStartPage(false)
                        navigate(s.url)
                    },
                )
            }

            // ---- Docked Aero address bar ----
            com.ferris.browser.ui.aero.AeroBottomBar(
                urlText = omniboxText,
                onUrlChange = { omniboxText = it },
                onSubmit = {
                    hideKeyboard()
                    setStartPage(false)
                    navigate(omniboxText)
                },
                onClear = { omniboxText = "" },
                isSecure = omniboxText.startsWith("https://"),
                isPrivate = activeTab?.isPrivate == true,
                isLoading = activeTab?.isLoading == true,
                progressProvider = { (activeTab?.progress ?: 0) / 100f },
                canGoBack = activeTab?.canGoBack == true,
                canGoForward = activeTab?.canGoForward == true,
                tabCount = tabs.size,
                focusRequester = omniboxFocus,
                onFocusChanged = { omniboxFocused = it },
                onBack = {
                    setStartPage(false)
                    activeWebView()?.goBack()
                },
                onForward = {
                    setStartPage(false)
                    activeWebView()?.goForward()
                },
                onReload = {
                    if (activeTab?.isLoading == true) activeWebView()?.stopLoading() else activeWebView()?.reload()
                },
                onTabs = { showTabSwitcher = true },
                onMenu = { showMenu = true },
            )
        }

        // ---- Tab switcher overlay ----
        TabSwitcherPanel(setStartPage)

        // ---- Menu (aero sheet) ----
        MenuPanel(setStartPage)


        // ---- Command palette (Ctrl+K) ----
        PalettePanel(setStartPage)

        // ---- Per-site controls ----
        SiteSettingsPanel()

        // ---- Downloads ----
        DownloadsPanel()

        // ---- Page actions (long-press menu + chrome.contextMenus) ----
        pageMenu?.let { menu ->
            val ctxSet = mutableSetOf("page").apply {
                if (menu.linkUrl != null) add("link")
                if (menu.imageUrl != null) add("image")
                if (menu.selectionText != null) add("selection")
            }
            val extItems = workerHost?.menuItemsFor(ctxSet) ?: emptyList()
            com.ferris.browser.ui.aero.AeroSheet(
                title = "Page actions",
                subtitle = menu.linkUrl ?: menu.imageUrl ?: menu.pageUrl,
                onDismiss = { pageMenu = null },
                content = {
                    menu.linkUrl?.let { link ->
                        com.ferris.browser.ui.aero.AeroRow(
                            Icons.Filled.OpenInNew, "Open link in new tab",
                            onClick = { pageMenu = null; setStartPage(false); newTab(link) },
                        )
                        com.ferris.browser.ui.aero.AeroRow(
                            Icons.Filled.TabUnselected, "Open link in background",
                            onClick = { pageMenu = null; newBackgroundTab(link) },
                        )
                        com.ferris.browser.ui.aero.AeroRow(
                            Icons.Filled.VisibilityOff, "Open link in private tab",
                            onClick = { pageMenu = null; newTab(link, isPrivate = true) },
                        )
                        com.ferris.browser.ui.aero.AeroRow(
                            Icons.Filled.CreateNewFolder, "Open in new group",
                            onClick = { pageMenu = null; openInNewGroup(link) },
                        )
                        com.ferris.browser.ui.aero.AeroRow(
                            Icons.Filled.ContentCopy, "Copy link",
                            onClick = { pageMenu = null; copyToClipboard(link) },
                        )
                        com.ferris.browser.ui.aero.AeroRow(
                            Icons.Filled.Share, "Share link",
                            onClick = { pageMenu = null; shareText(link) },
                        )
                    }
                    menu.imageUrl?.let { image ->
                        com.ferris.browser.ui.aero.AeroRow(
                            Icons.Filled.Image, "Open image in new tab",
                            onClick = { pageMenu = null; setStartPage(false); newTab(image) },
                        )
                        com.ferris.browser.ui.aero.AeroRow(
                            Icons.Filled.ContentCopy, "Copy image address",
                            onClick = { pageMenu = null; copyToClipboard(image) },
                        )
                        com.ferris.browser.ui.aero.AeroRow(
                            Icons.Filled.Download, "Download image",
                            onClick = {
                                pageMenu = null
                                DownloadHandler(this@BrowserScreen, downloadStore) { refreshDownloads() }
                                    .handleDownload(image, "", "", "image/*")
                            },
                        )
                    }
                    if (extItems.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        com.ferris.browser.ui.aero.AeroSectionTitle("From extensions")
                        extItems.forEach { item ->
                            val extName = extensionsState.firstOrNull { it.id == item.extId }?.name ?: item.extId
                            com.ferris.browser.ui.aero.AeroRow(
                                icon = Icons.Filled.Extension,
                                title = item.title,
                                subtitle = extName,
                                onClick = {
                                    val info = org.json.JSONObject().apply {
                                        put("pageUrl", menu.pageUrl)
                                        put("frameId", 0)
                                        put("editable", false)
                                        put("menuItemId", item.menuItemId)
                                        menu.linkUrl?.let { put("linkUrl", it) }
                                        menu.imageUrl?.let { put("srcUrl", it) }
                                        menu.selectionText?.let { put("selectionText", it) }
                                        put(
                                            "tab",
                                            org.json.JSONObject().apply {
                                                put("id", menu.tabId)
                                                put("url", menu.pageUrl)
                                                put("active", true)
                                            },
                                        )
                                    }
                                    workerHost?.fireContextMenuClick(item, info)
                                    pageMenu = null
                                },
                            )
                        }
                    }
                },
            )
        }

        // ---- Themes (its own section, not buried in Settings) ----
        ThemesPanel()
        // ---- Extensions ----
        ExtensionsPanel(extPicker)

        // ---- Extension popup ----
        popupExtension?.let { ext ->
            com.ferris.browser.ui.aero.AeroSheet(
                title = ext.name,
                subtitle = "extension popup",
                onDismiss = { popupExtension = null },
                content = {
                    if (ext.popupPath.isNotEmpty()) {
                        // The popup is served from the asset-loader origin so its
                        // relative CSS/JS/images resolve; height follows the content.
                        var popupHeight by remember(ext.id) { mutableStateOf(240.dp) }
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                                    addJavascriptInterface(
                                        com.ferris.browser.engine.PageBridge(app.chromeBridge, this),
                                        "FerrisBridge",
                                    )
                                    val shim = "window.__ferrisExtId = " +
                                        org.json.JSONObject.quote(ext.id) + ";\n" +
                                        app.extensionEngine.asset("mv3/page-shim.js")
                                    // chrome.* must exist before the popup's own scripts.
                                    if (androidx.webkit.WebViewFeature.isFeatureSupported(
                                            androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT
                                        )
                                    ) {
                                        runCatching {
                                            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(
                                                this,
                                                shim,
                                                setOf("https://" + com.ferris.browser.engine.ExtensionWorkerHost.ASSET_DOMAIN),
                                            )
                                        }
                                    }
                                    val loader = app.extensionEngine.assetLoader
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldInterceptRequest(
                                            view: WebView,
                                            request: WebResourceRequest,
                                        ): WebResourceResponse? = loader.shouldInterceptRequest(request.url)

                                        override fun onPageFinished(view: WebView, url: String) {
                                            // fallback for WebViews without doc-start scripts
                                            view.evaluateJavascript(shim, null)
                                            view.evaluateJavascript(
                                                "(function(){try{return Math.max(" +
                                                    "document.documentElement.scrollHeight," +
                                                    "document.body?document.body.scrollHeight:0);}catch(e){return 0;}})()"
                                            ) { value ->
                                                val px = value?.toFloatOrNull()
                                                if (px != null && px > 0f) {
                                                    val dp = with(density) { px.toDp() }
                                                    popupHeight = dp.coerceIn(140.dp, 520.dp)
                                                }
                                            }
                                        }

                                        override fun shouldOverrideUrlLoading(
                                            view: WebView,
                                            request: WebResourceRequest,
                                        ): Boolean {
                                            val u = request.url.toString()
                                            val ownOrigin = "https://" +
                                                com.ferris.browser.engine.ExtensionWorkerHost.ASSET_DOMAIN +
                                                "/ext/"
                                            if (u.startsWith(ownOrigin) || u.startsWith("ferris-extension://")) {
                                                return false
                                            }
                                            // Links in a popup should open as real tabs.
                                            popupExtension = null
                                            setStartPage(false)
                                            newTab(u)
                                            return true
                                        }
                                    }
                                    loadUrl(app.extensionEngine.popupUrl(ext))
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(popupHeight),
                        )
                    } else {
                        Text("This extension has no popup (action.default_popup).", color = p.textSecondary, fontSize = 13.sp)
                    }
                },
            )
        }

        // ---- History ----
        HistoryPanel(setStartPage)

        // ---- Bookmarks ----
        BookmarksPanel(setStartPage)

        // ---- Settings ----
        SettingsPanel()
    }
}
