package com.ferris.browser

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
import com.ferris.browser.data.HistoryEntity
import com.ferris.browser.engine.DownloadHandler
import com.ferris.browser.engine.ReaderMode
import com.ferris.browser.rust.FerrisNative
import com.ferris.browser.ui.theme.FerrisTheme
import kotlinx.coroutines.launch
import java.io.File

data class BrowserTab(
    val id: Long,
    var url: String,
    var title: String = "",
    var favicon: Bitmap? = null,
    var isPrivate: Boolean = false,
    var isPinned: Boolean = false,
    var isMuted: Boolean = false,
    var isLoading: Boolean = false,
    var progress: Int = 0,
    var canGoBack: Boolean = false,
    var canGoForward: Boolean = false,
)

class MainActivity : ComponentActivity() {
    private var nextTabId = 1L
    private val tabs = mutableStateListOf<BrowserTab>()
    private var activeTabId by mutableStateOf<Long?>(null)
    private val closedStack = mutableListOf<BrowserTab>()
    private var showTabSwitcher by mutableStateOf(false)
    private var showMenu by mutableStateOf(false)
    private var showFind by mutableStateOf(false)
    private var findQuery by mutableStateOf("")
    private var showExtensions by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)
    private var showHistory by mutableStateOf(false)
    private var showBookmarks by mutableStateOf(false)
    private var popupExtension by mutableStateOf<ExtensionEntity?>(null)
    private var securityWarning by mutableStateOf("")
    private var omniboxText by mutableStateOf("")
    private var omniboxFocused by mutableStateOf(false)
    private var suggestions by mutableStateOf<List<HistoryEntity>>(emptyList())
    private var settingsState by mutableStateOf(com.ferris.browser.data.BrowserSettings())
    private var extensionsState by mutableStateOf<List<ExtensionEntity>>(emptyList())
    private var historyState by mutableStateOf<List<HistoryEntity>>(emptyList())
    private var bookmarksState by mutableStateOf<List<BookmarkEntity>>(emptyList())
    private var fullscreenView by mutableStateOf<View?>(null)
    private var customViewCallback by mutableStateOf<WebChromeClient.CustomViewCallback?>(null)

    private val app get() = application as FerrisApplication
    private val activeTab: BrowserTab? get() = tabs.firstOrNull { it.id == activeTabId }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Collect settings + extensions
        // (collectAsState in compose would be cleaner; here we launch coroutines)
        // Initial tab
        val first = BrowserTab(id = nextTabId++, url = "https://duckduckgo.com", title = "Ferris Start")
        tabs.add(first); activeTabId = first.id; omniboxText = first.url

        setContent {
            FerrisTheme(darkMode = settingsState.darkMode, accentSeed = settingsState.accentSeed) {
                BrowserScreen()
            }
        }
        // Load persisted state
        lifecycleScope.launch {
            app.settings.settings.collect { settingsState = it }
        }
        lifecycleScope.launch {
            app.db.extensionDao().all().let { extensionsState = it }
        }
        lifecycleScope.launch {
            app.db.historyDao().recent(100).let { historyState = it }
        }
        lifecycleScope.launch {
            app.db.bookmarkDao().all().let { bookmarksState = it }
        }
    }

    // ------------------------------------------------------------------
    // Navigation helpers
    // ------------------------------------------------------------------
    private fun activeWebView(): WebView? = activeTabId?.let { app.webViewPool.webViewFor(it) }

    private fun navigate(url: String) {
        val tab = activeTab ?: return
        val resolved = try {
            FerrisNative.nativeResolveUrl(url, settingsState.searchTemplate)
        } catch (_: UnsatisfiedLinkError) {
            if (url.startsWith("http")) url else "https://duckduckgo.com/?q=${url.replace(" ", "+")}"
        }
        tab.url = resolved; omniboxText = resolved
        activeWebView()?.loadUrl(resolved)
        // Security check
        securityWarning = try {
            val reason = FerrisNative.nativeSuspiciousReason(resolved)
            val cleartext = try { FerrisNative.nativeIsCleartextPublic(resolved) } catch (_: Exception) { false }
            when {
                reason.isNotEmpty() -> reason
                cleartext -> "This site uses unencrypted HTTP. Data may be visible to the network."
                else -> ""
            }
        } catch (_: Exception) { "" }
    }

    private fun newTab(url: String = settingsState.homepage, isPrivate: Boolean = false) {
        val tab = BrowserTab(id = nextTabId++, url = url, isPrivate = isPrivate)
        tabs.add(tab); activeTabId = tab.id; omniboxText = url
        val wv = app.webViewPool.obtain(tab.id, settingsState, app.chromeBridge)
        attachClients(wv, tab)
        wv.loadUrl(url)
        showTabSwitcher = false
    }

    private fun closeTab(id: Long) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        closedStack.add(tab)
        app.webViewPool.release(id)
        tabs.remove(tab)
        if (activeTabId == id) {
            val next = tabs.lastOrNull()
            activeTabId = next?.id
            if (next != null) omniboxText = next.url
        }
        if (tabs.isEmpty()) newTab()
    }

    private fun switchTab(id: Long) {
        activeTabId = id
        val tab = tabs.firstOrNull { it.id == id } ?: return
        omniboxText = tab.url
        // Ensure WebView exists (hibernated tabs recreate)
        val wv = app.webViewPool.obtain(id, settingsState, app.chromeBridge)
        attachClients(wv, tab)
        showTabSwitcher = false
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun attachClients(wv: WebView, tab: BrowserTab) {
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                // ferris-extension:// scheme -> serve from extension files
                if (url.startsWith("ferris-extension://")) {
                    val rest = url.removePrefix("ferris-extension://")
                    val parts = rest.split("/", limit = 2)
                    if (parts.size == 2) {
                        val content = app.extensionEngine.readResource(parts[0], parts[1], extensionsState)
                        if (content != null) {
                            view.loadDataWithBaseURL(url, content, "text/html", "utf-8", null)
                            return true
                        }
                    }
                }
                return false
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (!settingsState.blockerEnabled) return null
                if (request.isForMainFrame) return null
                val url = request.url.toString()
                val blocked = try { FerrisNative.nativeShouldBlockRequest(url) } catch (_: UnsatisfiedLinkError) {
                    url.contains("doubleclick.net") || url.contains("google-analytics.com")
                }
                return if (blocked) WebResourceResponse(null, null, 204, "No Content", null, null) else null
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                tab.url = url; tab.isLoading = true; tab.progress = 0
                if (activeTabId == tab.id) omniboxText = url
            }

            override fun onPageFinished(view: WebView, url: String) {
                tab.isLoading = false; tab.progress = 100
                tab.canGoBack = view.canGoBack(); tab.canGoForward = view.canGoForward()
                view.title?.let { tab.title = it }
                // History (skip private)
                if (!tab.isPrivate) {
                    lifecycleScope.launch {
                        val existing = app.db.historyDao().search(url, 1).firstOrNull { it.url == url }
                        app.db.historyDao().upsert(
                            HistoryEntity(url = url, title = tab.title, visitCount = (existing?.visitCount ?: 0) + 1, lastVisitMs = System.currentTimeMillis())
                        )
                        historyState = app.db.historyDao().recent(100)
                    }
                }
                // Extension injection (Rust decides, engine injects)
                if (settingsState.extensionInjection) {
                    app.extensionEngine.injectForUrl(view, url, extensionsState)
                }
                // Cosmetic ad hiding
                if (settingsState.blockerEnabled && settingsState.cosmeticHiding) {
                    // Rust blocker generates the cosmetic filter list; inject it as a <style>.
                    val css = com.ferris.browser.rust.FerrisNative.cosmeticCssSafe()
                    val esc = org.json.JSONObject.quote(css)
                    view.evaluateJavascript(
                        "var s=document.createElement('style');s.textContent=$esc;(document.head||document.documentElement).appendChild(s);", null
                    )
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame) {
                    view.loadDataWithBaseURL(null,
                        "<html><body style='font-family:system-ui;padding:32px'><h2>Couldn't load page</h2><p>${error.description}</p><p>${request.url}</p></body></html>",
                        "text/html", "utf-8", null)
                }
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                tab.progress = newProgress
                tab.canGoBack = view.canGoBack(); tab.canGoForward = view.canGoForward()
            }
            override fun onReceivedTitle(view: WebView, title: String) {
                tab.title = title
            }
            override fun onReceivedIcon(view: WebView, icon: Bitmap) {
                tab.favicon = icon
            }
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                fullscreenView = view; customViewCallback = callback
            }
            override fun onHideCustomView() {
                fullscreenView = null; customViewCallback = null
            }
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                android.widget.Toast.makeText(this@MainActivity, message ?: "", android.widget.Toast.LENGTH_LONG).show()
                result?.confirm(); return true
            }
            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                result?.confirm(); return true
            }
        }
        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            DownloadHandler(this@MainActivity).handleDownload(url, userAgent, contentDisposition, mimeType)
        }
    }

    // Keyboard shortcuts (hardware keyboard)
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isCtrlPressed || event.isMetaPressed) {
            when (keyCode) {
                KeyEvent.KEYCODE_T -> { newTab(); return true }
                KeyEvent.KEYCODE_W -> { activeTabId?.let { closeTab(it) }; return true }
                KeyEvent.KEYCODE_L -> { omniboxFocused = true; return true }
                KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_F5 -> { activeWebView()?.reload(); return true }
                KeyEvent.KEYCODE_D -> { bookmarkCurrent(); return true }
                KeyEvent.KEYCODE_F -> { showFind = true; return true }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (fullscreenView != null) { customViewCallback?.onCustomViewHidden(); return true }
            if (showTabSwitcher || showMenu || showExtensions || showSettings || showHistory || showBookmarks) {
                showTabSwitcher = false; showMenu = false; showExtensions = false; showSettings = false; showHistory = false; showBookmarks = false; return true
            }
            val wv = activeWebView()
            if (wv?.canGoBack() == true) { wv.goBack(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun bookmarkCurrent() {
        val tab = activeTab ?: return
        lifecycleScope.launch {
            app.db.bookmarkDao().insert(BookmarkEntity(url = tab.url, title = tab.title.ifBlank { tab.url }, createdMs = System.currentTimeMillis()))
            bookmarksState = app.db.bookmarkDao().all()
            android.widget.Toast.makeText(this@MainActivity, "Bookmarked", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // ------------------------------------------------------------------
    // Compose UI
    // ------------------------------------------------------------------
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun BrowserScreen() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val extPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                scope.launch {
                    try {
                        val input = context.contentResolver.openInputStream(uri) as? java.io.FileInputStream
                            ?: throw IllegalArgumentException("Cannot open file")
                        val entity = app.extensionEngine.importZip(input, uri.lastPathSegment ?: "extension.zip")
                        app.db.extensionDao().upsert(entity)
                        extensionsState = app.db.extensionDao().all()
                        android.widget.Toast.makeText(context, "Installed ${entity.name}", android.widget.Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(context, "Import failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                // Omnibox
                Surface(tonalElevation = 4.dp) {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { activeWebView()?.goBack() }, enabled = activeTab?.canGoBack == true) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                            IconButton(onClick = { activeWebView()?.goForward() }, enabled = activeTab?.canGoForward == true) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, "Forward")
                            }
                            OutlinedTextField(
                                value = omniboxText,
                                onValueChange = { v ->
                                    omniboxText = v
                                    scope.launch {
                                        suggestions = if (v.isNotBlank()) app.db.historyDao().search(v, 8) else emptyList()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                placeholder = { Text("Search or enter URL") },
                                leadingIcon = {
                                    Icon(
                                        if (activeTab?.isPrivate == true) Icons.Filled.VisibilityOff else Icons.Filled.Lock,
                                        null,
                                        tint = if (omniboxText.startsWith("https")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                },
                                trailingIcon = {
                                    if (omniboxText.isNotEmpty()) IconButton(onClick = { omniboxText = "" }) {
                                        Icon(Icons.Filled.Clear, "Clear")
                                    }
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { navigate(omniboxText); omniboxFocused = false }),
                                shape = RoundedCornerShape(24.dp),
                            )
                            IconButton(onClick = { if (activeTab?.isLoading == true) activeWebView()?.stopLoading() else activeWebView()?.reload() }) {
                                Icon(if (activeTab?.isLoading == true) Icons.Filled.Close else Icons.Filled.Refresh, "Reload")
                            }
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Filled.MoreVert, "Menu")
                            }
                        }
                        if (activeTab?.isLoading == true) {
                            LinearProgressIndicator(progress = { (activeTab?.progress ?: 0) / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
                        }
                        if (securityWarning.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                Spacer(Modifier.width(8.dp))
                                Text(securityWarning, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                                TextButton(onClick = { securityWarning = "" }) { Text("Dismiss") }
                            }
                        }
                        // Autocomplete suggestions
                        if (omniboxFocused && suggestions.isNotEmpty()) {
                            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                                items(suggestions) { s ->
                                    ListItem(
                                        headlineContent = { Text(s.title.ifBlank { s.url }) },
                                        supportingContent = { Text(s.url) },
                                        leadingContent = { Icon(Icons.Filled.History, null) },
                                        modifier = Modifier.clickable { navigate(s.url); omniboxFocused = false }
                                    )
                                }
                            }
                        }
                    }
                }

                // WebView area
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val tab = activeTab
                    if (tab != null) {
                        AndroidView(
                            factory = { ctx ->
                                val wv = app.webViewPool.obtain(tab.id, settingsState, app.chromeBridge)
                                attachClients(wv, tab)
                                FrameLayout(ctx).apply {
                                    addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                }
                            },
                            update = { /* WebView persists per tab; no re-attach needed */ },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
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

                // Find in page bar
                if (showFind) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(findQuery, { findQuery = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Find in page") })
                        IconButton(onClick = { activeWebView()?.findAllAsync(findQuery) }) { Icon(Icons.Filled.Search, "Find") }
                        IconButton(onClick = { showFind = false; activeWebView()?.clearMatches() }) { Icon(Icons.Filled.Close, "Close") }
                    }
                }

                // Bottom bar
                Surface(tonalElevation = 4.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { activeWebView()?.goBack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
                        IconButton(onClick = { activeWebView()?.reload() }) { Icon(Icons.Filled.Refresh, "Reload") }
                        IconButton(onClick = { navigate(settingsState.homepage) }) { Icon(Icons.Filled.Home, "Home") }
                        IconButton(onClick = { showTabSwitcher = true }) {
                            BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.primary) { Text("${tabs.size}") } }) {
                                Icon(Icons.Filled.Layers, "Tabs")
                            }
                        }
                        IconButton(onClick = { showMenu = true }) { Icon(Icons.Filled.Menu, "Menu") }
                    }
                }
            }

            // Tab switcher dialog
            if (showTabSwitcher) {
                AlertDialog(
                    onDismissRequest = { showTabSwitcher = false },
                    title = { Text("Tabs (${tabs.size})${if (tabs.any { it.isPrivate }) " • Private" else ""}") },
                    text = {
                        LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                            items(tabs) { t ->
                                Card(Modifier.padding(4.dp).clickable { switchTab(t.id) }) {
                                    Column(Modifier.padding(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            t.favicon?.let { bmp -> Image(bmp.asImageBitmap(), null, Modifier.size(20.dp)) }
                                            Spacer(Modifier.width(6.dp))
                                            Text(t.title.ifBlank { t.url }, maxLines = 1, modifier = Modifier.weight(1f))
                                            IconButton(onClick = { closeTab(t.id) }) { Icon(Icons.Filled.Close, "Close", Modifier.size(18.dp)) }
                                        }
                                        Text(t.url, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                                        if (t.isPrivate) Text("Private", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Row {
                            TextButton(onClick = { newTab() }) { Text("+ Tab") }
                            TextButton(onClick = { newTab(isPrivate = true) }) { Text("+ Private") }
                            if (closedStack.isNotEmpty()) TextButton(onClick = {
                                val restored = closedStack.removeLastOrNull()
                                if (restored != null) { tabs.add(restored); switchTab(restored.id) }
                            }) { Text("Undo close") }
                            TextButton(onClick = { showTabSwitcher = false }) { Text("Done") }
                        }
                    }
                )
            }

            // Main menu
            if (showMenu) {
                AlertDialog(
                    onDismissRequest = { showMenu = false },
                    title = { Text("Ferris Browser") },
                    text = {
                        LazyColumn {
                            val items = listOf(
                                "New tab" to { newTab() },
                                "New private tab" to { newTab(isPrivate = true) },
                                "Bookmark this page" to { bookmarkCurrent() },
                                "History" to { showHistory = true },
                                "Bookmarks" to { showBookmarks = true },
                                "Extensions (Chrome MV3)" to { showExtensions = true },
                                "Reader mode" to {
                                    activeWebView()?.let { wv -> ReaderMode.enable(wv) { html -> if (html != null) wv.loadDataWithBaseURL(null, html, "text/html", "utf-8", null) } }
                                },
                                "Find in page" to { showFind = true },
                                "Share" to {
                                    val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, activeTab?.url ?: "") }
                                    context.startActivity(Intent.createChooser(i, "Share"))
                                },
                                "Settings" to { showSettings = true },
                            )
                            items(items) { (label, action) ->
                                ListItem(headlineContent = { Text(label) }, modifier = Modifier.clickable { showMenu = false; action() })
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showMenu = false }) { Text("Close") } }
                )
            }

            // Extensions manager
            if (showExtensions) {
                AlertDialog(
                    onDismissRequest = { showExtensions = false },
                    title = { Text("Extensions") },
                    text = {
                        Column {
                            Text("Import a Chrome MV3 .zip extension. Content scripts, popups and chrome.* APIs are supported via the Rust MV3 engine.", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { extPicker.launch(arrayOf("application/zip", "application/x-zip-compressed")) }) {
                                Text("Import .zip extension")
                            }
                            Spacer(Modifier.height(8.dp))
                            LazyColumn(Modifier.heightIn(max = 300.dp)) {
                                items(extensionsState) { ext ->
                                    ListItem(
                                        headlineContent = { Text(ext.name) },
                                        supportingContent = { Text("v${ext.version} • ${ext.description}\nPermissions: ${ext.permissionsJson}") },
                                        trailingContent = {
                                            Row {
                                                IconButton(onClick = {
                                                    popupExtension = ext
                                                }) { Icon(Icons.Filled.OpenInNew, "Popup") }
                                                Switch(ext.enabled, onCheckedChange = { enabled ->
                                                    scope.launch {
                                                        app.db.extensionDao().setEnabled(ext.id, enabled)
                                                        extensionsState = app.db.extensionDao().all()
                                                    }
                                                })
                                                IconButton(onClick = {
                                                    scope.launch {
                                                        app.db.extensionDao().delete(ext.id)
                                                        try { File(ext.installDir).deleteRecursively() } catch (_: Exception) {}
                                                        extensionsState = app.db.extensionDao().all()
                                                    }
                                                }) { Icon(Icons.Filled.Delete, "Remove") }
                                            }
                                        }
                                    )
                                }
                                if (extensionsState.isEmpty()) item { Text("No extensions installed. Try the bundled samples in /extensions.") }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showExtensions = false }) { Text("Done") } }
                )
            }

            // Extension popup bottom sheet
            popupExtension?.let { ext ->
                ModalBottomSheet(onDismissRequest = { popupExtension = null }) {
                    if (ext.popupPath.isNotEmpty()) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    addJavascriptInterface(app.chromeBridge, "FerrisBridge")
                                    val html = app.extensionEngine.readResource(ext.id, ext.popupPath, extensionsState) ?: "<p>Popup not found</p>"
                                    loadDataWithBaseURL("ferris-extension://${ext.id}/${ext.popupPath}", html, "text/html", "utf-8", null)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(320.dp)
                        )
                    } else {
                        Text("This extension has no popup (action.default_popup).", Modifier.padding(16.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            // History
            if (showHistory) {
                AlertDialog(
                    onDismissRequest = { showHistory = false },
                    title = { Text("History") },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 400.dp)) {
                            items(historyState) { h ->
                                ListItem(
                                    headlineContent = { Text(h.title.ifBlank { h.url }) },
                                    supportingContent = { Text(h.url) },
                                    trailingContent = {
                                        IconButton(onClick = {
                                            scope.launch { app.db.historyDao().delete(h.url); historyState = app.db.historyDao().recent(100) }
                                        }) { Icon(Icons.Filled.Delete, "Delete") }
                                    },
                                    modifier = Modifier.clickable { navigate(h.url); showHistory = false }
                                )
                            }
                        }
                    },
                    confirmButton = {
                        Row {
                            TextButton(onClick = {
                                scope.launch { app.db.historyDao().clearAll(); historyState = emptyList() }
                            }) { Text("Clear all") }
                            TextButton(onClick = { showHistory = false }) { Text("Close") }
                        }
                    }
                )
            }

            // Bookmarks
            if (showBookmarks) {
                AlertDialog(
                    onDismissRequest = { showBookmarks = false },
                    title = { Text("Bookmarks") },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 400.dp)) {
                            items(bookmarksState) { b ->
                                ListItem(
                                    headlineContent = { Text(b.title) },
                                    supportingContent = { Text(b.url) },
                                    trailingContent = {
                                        IconButton(onClick = {
                                            scope.launch { app.db.bookmarkDao().delete(b.id); bookmarksState = app.db.bookmarkDao().all() }
                                        }) { Icon(Icons.Filled.Delete, "Delete") }
                                    },
                                    modifier = Modifier.clickable { navigate(b.url); showBookmarks = false }
                                )
                            }
                            if (bookmarksState.isEmpty()) item { Text("No bookmarks yet. Use Ctrl+D or the menu.") }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showBookmarks = false }) { Text("Close") } }
                )
            }

            // Settings
            if (showSettings) {
                AlertDialog(
                    onDismissRequest = { showSettings = false },
                    title = { Text("Settings") },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 480.dp)) {
                            item {
                                Text("Search engine template (%s = query)", style = MaterialTheme.typography.labelMedium)
                                var tpl by remember { mutableStateOf(settingsState.searchTemplate) }
                                OutlinedTextField(tpl, { tpl = it }, Modifier.fillMaxWidth(), singleLine = true)
                                Button(onClick = { scope.launch { app.settings.setSearchTemplate(tpl) } }) { Text("Save") }
                                Spacer(Modifier.height(8.dp))
                                Text("Homepage", style = MaterialTheme.typography.labelMedium)
                                var home by remember { mutableStateOf(settingsState.homepage) }
                                OutlinedTextField(home, { home = it }, Modifier.fillMaxWidth(), singleLine = true)
                                Button(onClick = { scope.launch { app.settings.setHomepage(home) } }) { Text("Save") }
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
                                Text("Theme", style = MaterialTheme.typography.labelMedium)
                                Row {
                                    listOf("system", "light", "dark").forEach { mode ->
                                        FilterChip(mode == settingsState.darkMode, { scope.launch { app.settings.setDarkMode(mode) } }, { Text(mode) })
                                        Spacer(Modifier.width(4.dp))
                                    }
                                }
                                Text("Rust core: v${try { FerrisNative.nativeVersion() } catch (_: Exception) { "dev (no .so)" }}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Done") } }
                )
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun SettingSwitch(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Switch(value, onCheckedChange = onChange)
        }
    }

    override fun onDestroy() {
        if (settingsState.clearHistoryOnExit) {
            lifecycleScope.launch {
                app.db.historyDao().clearAll()
            }
        }
        super.onDestroy()
    }
}
