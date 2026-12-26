package com.ferris.browser

import com.ferris.browser.web.*
import com.ferris.browser.ui.screens.*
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

class MainActivity : ComponentActivity() {
    internal var nextTabId = 1L
    internal val tabs = mutableStateListOf<BrowserTab>()
    internal val groups = mutableStateListOf<TabGroup>()
    internal var nextGroupId = 1L
    internal lateinit var sessionStore: com.ferris.browser.engine.SessionStore
    internal lateinit var downloadStore: com.ferris.browser.engine.DownloadStore
    internal var restoreApplied = false
    internal var downloadsState by mutableStateOf<List<com.ferris.browser.engine.DownloadRecord>>(emptyList())
    internal var showDownloads by mutableStateOf(false)
    internal var filterStatus by mutableStateOf(com.ferris.browser.engine.FilterLists.status)
    internal lateinit var siteSettings: com.ferris.browser.engine.SiteSettings
    internal var showSiteSettings by mutableStateOf(false)
    internal var showPalette by mutableStateOf(false)
    internal var paletteQuery by mutableStateOf("")
    internal var sitePrefsVersion by mutableStateOf(0)
    internal var filterBusy by mutableStateOf(false)
    internal var activeTabId by mutableStateOf<Long?>(null)
    internal val closedStack = mutableListOf<BrowserTab>()
    internal var showTabSwitcher by mutableStateOf(false)
    internal var showMenu by mutableStateOf(false)
    internal var showFind by mutableStateOf(false)
    internal var findQuery by mutableStateOf("")
    internal var showExtensions by mutableStateOf(false)
    internal var showSettings by mutableStateOf(false)
    internal var showThemes by mutableStateOf(false)
    internal var pageMenu by mutableStateOf<PageContextMenu?>(null)

    /** What a long-press hit, so the page menu and extensions can act on it. */
    internal data class PageContextMenu(
        val pageUrl: String,
        val linkUrl: String?,
        val imageUrl: String?,
        val selectionText: String?,
        val tabId: Long,
    )
    internal var showHistory by mutableStateOf(false)
    internal var showBookmarks by mutableStateOf(false)
    internal var popupExtension by mutableStateOf<ExtensionEntity?>(null)
    internal var securityWarning by mutableStateOf("")
    internal var omniboxText by mutableStateOf("")
    internal var omniboxFocused by mutableStateOf(false)
    internal var suggestions by mutableStateOf<List<HistoryEntity>>(emptyList())
    internal var settingsState by mutableStateOf(com.ferris.browser.data.BrowserSettings())
    internal var extensionsState by mutableStateOf<List<ExtensionEntity>>(emptyList())
    internal var historyState by mutableStateOf<List<HistoryEntity>>(emptyList())
    internal var bookmarksState by mutableStateOf<List<BookmarkEntity>>(emptyList())
    internal var fullscreenView by mutableStateOf<View?>(null)
    internal var workerHost: com.ferris.browser.engine.ExtensionWorkerHost? = null
    internal var extBadges by mutableStateOf<Map<String, String>>(emptyMap())
    internal var showStoreInput by mutableStateOf(false)
    internal var storeInput by mutableStateOf("")
    internal var storeBusy by mutableStateOf(false)
    internal val storeInstallsInFlight = mutableSetOf<String>()
    internal val storeScriptDone = java.util.WeakHashMap<WebView, Boolean>()
    internal var extLogs by mutableStateOf<Map<String, String>>(emptyMap())
    internal var customViewCallback by mutableStateOf<WebChromeClient.CustomViewCallback?>(null)

    internal val app get() = application as FerrisApplication
    internal val activeTab: BrowserTab? get() = tabs.firstOrNull { it.id == activeTabId }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Collect settings + extensions
        // (collectAsState in compose would be cleaner; here we launch coroutines)
        // Initial tab
        sessionStore = com.ferris.browser.engine.SessionStore(this)
        siteSettings = com.ferris.browser.engine.SiteSettings(this)
        downloadStore = com.ferris.browser.engine.DownloadStore(this)
        downloadsState = downloadStore.all()
        val first = BrowserTab(id = nextTabId++, url = "https://duckduckgo.com", title = "RRF Start")
        tabs.add(first); activeTabId = first.id; omniboxText = first.url

        setUpExtensionRuntime()

        setContent {
            FerrisTheme(
                darkMode = settingsState.darkMode,
                accentSeed = settingsState.accentSeed,
                themeId = settingsState.themeId,
            ) {
                // Aero Day is a bright surface: force dark system-bar icons, and vice versa.
                val aeroPalette = com.ferris.browser.ui.aero.LocalAero.current
                androidx.compose.runtime.SideEffect {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = !aeroPalette.isDark
                    controller.isAppearanceLightNavigationBars = !aeroPalette.isDark
                }
                BrowserScreen()
            }
        }
        // Load persisted state
        lifecycleScope.launch {
            app.settings.settings.collect {
                settingsState = it
                if (!restoreApplied) {
                    restoreApplied = true
                    restoreSessionIfAny()
                    applyFilterListSetting(it.easylistEnabled)
                }
            }
        }
        lifecycleScope.launch {
            app.db.extensionDao().all().let {
                extensionsState = it
                app.extensionEngine.cacheExtensions(it)
                workerHost?.sync(it)
                refreshContentScripts(it)
            }
        }
        lifecycleScope.launch {
            app.db.historyDao().recent(100).let { historyState = it }
        }
        lifecycleScope.launch {
            app.db.bookmarkDao().all().let { bookmarksState = it }
        }
    }

    // ------------------------------------------------------------------
    // Extension runtime (MV3 background service workers)
    // ------------------------------------------------------------------
    internal fun setUpExtensionRuntime() {
        val host = com.ferris.browser.engine.ExtensionWorkerHost(this, app.chromeBridge.storage)
        host.extensionsProvider = { extensionsState }
        host.tabsProvider = {
            tabs.map {
                com.ferris.browser.engine.TabInfo(it.id, it.url, it.title, it.id == activeTabId)
            }
        }
        host.onBadge = { id, text -> extBadges = extBadges + (id to text) }
        host.onLog = { id, msg -> extLogs = extLogs + (id to msg) }
        host.tabDispatcher = { tabId, reqId, json -> dispatchToTab(tabId, reqId, json) }
        host.tabOpener = { url -> newTab(url) }
        host.tabNavigator = { tabId, url -> app.webViewPool.webViewFor(tabId)?.loadUrl(url) }
        host.tabCloser = { id -> closeTab(id) }
        host.tabReloader = { id, _ -> app.webViewPool.webViewFor(id)?.reload() }
        host.tabDuplicator = { id ->
            tabs.firstOrNull { it.id == id }?.let { src -> newTab(src.url, src.isPrivate) }
        }
        host.tabActivator = { id -> switchTab(id) }
        host.codeInjector = { tabId, code ->
            app.webViewPool.webViewFor(tabId)?.evaluateJavascript(code, null)
        }
        // Keep the hidden 1dp worker container under the Compose hierarchy.
        (findViewById<ViewGroup>(android.R.id.content))?.let { host.attachTo(it) }
        app.chromeBridge.workerHost = host
        app.extensionEngine.cacheExtensions(extensionsState)
        host.blocker = app.requestBlocker
        host.pageViewsProvider = {
            tabs.mapNotNull { t -> app.webViewPool.webViewFor(t.id) }
        }
        app.requestBlocker.recompile()
        refreshContentScripts(extensionsState)
        app.chromeBridge.tabsProvider = { host.tabsJson() }
        app.chromeBridge.manifestProvider = { id ->
            extensionsState.firstOrNull { it.id == id }?.manifestJson ?: "{}"
        }
        app.chromeBridge.webStoreStatus = { storeId ->
            val extId = storePrefs.getString(storeId, null)
            val ext = extensionsState.firstOrNull { it.id == extId }
            if (ext != null) {
                org.json.JSONObject().put("installed", true).put("name", ext.name).toString()
            } else {
                org.json.JSONObject().put("installed", false).toString()
            }
        }
        app.chromeBridge.webStoreInstall = { id, pageUrl, done -> webStoreInstall(id, pageUrl, done) }
        workerHost = host
    }

    /** Deliver a worker's chrome.tabs.sendMessage to the page in [tabId]. */
    internal fun dispatchToTab(tabId: Long, reqId: String, dataJson: String): Boolean {
        val wv = app.webViewPool.webViewFor(tabId) ?: return false
        val js = "window.__rrfChromeDispatch && window.__rrfChromeDispatch(" +
            "${org.json.JSONObject.quote(reqId)}, ${org.json.JSONObject.quote(dataJson)});"
        wv.post { wv.evaluateJavascript(js, null) }
        return true
    }

    // ------------------------------------------------------------------
    // Chrome Web Store integration
    // ------------------------------------------------------------------
    internal val storePrefs by lazy { getSharedPreferences("webstore", MODE_PRIVATE) }

    /** True for both the new and the legacy store hosts. */
    internal fun isStoreUrl(url: String): Boolean =
        url.startsWith("https://chromewebstore.google.com") ||
            url.startsWith("https://chrome.google.com/webstore") ||
            url.startsWith("https://chrome.google.com/webstorecatalog")

    /**
     * Google shows "available on desktop" whenever the UA looks like a WebView,
     * so store pages get a desktop Chrome UA. Everything else keeps the normal
     * (mobile) UA unless the user asked for desktop mode in Settings.
     */
    internal fun applyUserAgent(wv: WebView, url: String) {
        // Per-site desktop override wins over the global mode (v2.5.0).
        val siteDesktop = if (url.isBlank()) null else siteSettings.forUrl(url).desktopUa
        val desktop = siteDesktop ?: settingsState.desktopUa
        val wanted = if (isStoreUrl(url) || desktop) WebViewPool.DESKTOP_UA else null
        if (wv.settings.userAgentString != wanted) runCatching { wv.settings.userAgentString = wanted }
    }

    /**
     * Google decides "available on desktop" from `navigator.userAgent` / UA-CH,
     * which the WebSettings UA string does not reliably change. A document-start
     * script (runs before any page JS) pins both on store origins.
     */
    internal fun installStoreDocumentScript(wv: WebView) {
        if (storeScriptDone.putIfAbsent(wv, true) != null) return
        if (!androidx.webkit.WebViewFeature.isFeatureSupported(
                androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT
            )
        ) return
        val ua = org.json.JSONObject.quote(WebViewPool.DESKTOP_UA)
        val js = """
            (function(){
              try {
                var DESKTOP_UA = $ua;
                Object.defineProperty(navigator, 'userAgent', { get: function(){ return DESKTOP_UA; }, configurable: true });
                Object.defineProperty(navigator, 'platform', { get: function(){ return 'Win32'; }, configurable: true });
                Object.defineProperty(navigator, 'vendor', { get: function(){ return 'Google Inc.'; }, configurable: true });
                Object.defineProperty(navigator, 'appVersion', { get: function(){ return DESKTOP_UA.replace('Mozilla/', ''); }, configurable: true });
                if (navigator.userAgentData) {
                  var brands = [
                    { brand: 'Chromium', version: '131' },
                    { brand: 'Google Chrome', version: '131' },
                    { brand: 'Not_A Brand', version: '24' }
                  ];
                  var high = {
                    architecture: 'x86', bitness: '64', model: '', platform: 'Windows',
                    platformVersion: '10.0.0', uaFullVersion: '131.0.6778.135', wow64: false,
                    fullVersionList: brands
                  };
                  Object.defineProperty(navigator, 'userAgentData', {
                    configurable: true,
                    get: function(){
                      return {
                        brands: brands, mobile: false, platform: 'Windows',
                        getHighEntropyValues: function(){ return Promise.resolve(high); },
                        toJSON: function(){ return { brands: brands, mobile: false, platform: 'Windows' }; }
                      };
                    }
                  });
                }
              } catch (e) { /* navigator may be locked down */ }
            })();
        """.trimIndent()
        runCatching {
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(
                wv,
                js,
                setOf(
                    "https://chromewebstore.google.com",
                    "https://chrome.google.com",
                    "https://chromewebstore.googleusercontent.com",
                ),
            )
        }
    }

    /** WebView gives us no resource type; derive the closest DNR equivalent. */
    internal fun guessResourceType(request: WebResourceRequest): String {
        if (request.isForMainFrame) return "main_frame"
        val accept = request.requestHeaders?.entries
            ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }?.value ?: ""
        if (accept.contains("text/css")) return "stylesheet"
        if (accept.startsWith("image/") || accept.contains("image/")) return "image"
        if (accept.contains("javascript")) return "script"
        if (accept.contains("font") || accept.contains("woff")) return "font"
        if (accept.contains("text/html")) return "sub_frame"
        if (accept.contains("json") || accept.contains("xmlhttprequest")) return "xmlhttprequest"
        return when (request.url.path?.substringAfterLast('.', "")?.lowercase()) {
            "css" -> "stylesheet"
            "js", "mjs" -> "script"
            "png", "jpg", "jpeg", "gif", "webp", "avif", "svg", "ico" -> "image"
            "woff", "woff2", "ttf", "otf" -> "font"
            "mp4", "webm", "m3u8", "mp3", "ogg" -> "media"
            "html", "htm" -> "sub_frame"
            "json" -> "xmlhttprequest"
            else -> "other"
        }
    }

    /** Canned response for a blocked request: a readable page for top-level loads. */
    internal fun blockedResponse(forMainFrame: Boolean, url: String?): WebResourceResponse {
        val headers = HashMap<String, String>()
        headers["Cache-Control"] = "no-store"
        headers[com.ferris.browser.engine.RequestBlocker.BLOCKED_HEADER] = "1"
        return if (forMainFrame) {
            val html = """
                <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
                <style>
                  body{margin:0;height:100vh;display:flex;align-items:center;justify-content:center;
                       background:linear-gradient(180deg,#0b1a26,#06111a);color:#dff1ff;
                       font:15px/1.6 system-ui,sans-serif;text-align:center;padding:28px}
                  .card{max-width:440px;background:rgba(255,255,255,.06);border:1px solid rgba(140,215,255,.28);
                        border-radius:20px;padding:26px 22px;backdrop-filter:blur(14px)}
                  h1{font-size:19px;margin:0 0 8px}
                  code{font-size:11.5px;color:#8fc7e6;word-break:break-all}
                  .tag{margin-top:14px;font-size:11px;color:#7fb7d6;letter-spacing:.08em;text-transform:uppercase}
                </style>
                <div class="card">
                  <div class="tag">RRF Browser</div>
                  <h1>Blocked by an extension</h1>
                  <div>A <b>declarativeNetRequest</b> rule in one of your installed extensions
                  stopped this page from loading.</div>
                  <div style="margin-top:12px"><code>${url?.replace("<", "&lt;") ?: ""}</code></div>
                  <div style="margin-top:14px;font-size:12.5px;color:#9dc9de">
                    Disable the extension or remove its rule in Menu → Extensions.</div>
                </div>
            """.trimIndent()
            WebResourceResponse("text/html", "utf-8", 200, "OK", headers, html.byteInputStream())
        } else {
            WebResourceResponse("text/plain", "utf-8", 204, "No Content", headers, java.io.ByteArrayInputStream(ByteArray(0)))
        }
    }

    /**
     * Replay the last session: tabs come back as "hibernated" entries and only
     * the tab you were on is loaded, so a cold start stays instant.
     */
    internal fun restoreSessionIfAny() {
        if (!settingsState.restoreTabs) return
        val session = sessionStore.load() ?: return
        val saved = session.tabs.filter { it.url.isNotBlank() }
        if (saved.isEmpty()) return
        // Drop the placeholder tab; there is nothing to release yet (no WebView).
        tabs.clear()
        groups.clear()
        nextGroupId = 1L
        session.groups.forEach { g ->
            groups.add(TabGroup(g.id, g.name, g.colorIndex, g.collapsed))
            if (g.id >= nextGroupId) nextGroupId = g.id + 1
        }
        saved.forEach { s ->
            val tab = BrowserTab(id = nextTabId++, url = s.url, title = s.title)
            tab.startPage = s.startPage
            tab.isPinned = s.pinned
            tab.groupId = if (s.groupId != null && groups.any { it.id == s.groupId }) s.groupId else null
            tabs.add(tab)
        }
        val active = tabs[session.activeIndex.coerceIn(0, tabs.size - 1)]
        activeTabId = active.id
        omniboxText = active.url
        if (!active.startPage) switchTab(active.id) else showTabSwitcher = false
        android.widget.Toast.makeText(
            this,
            "Restored ${tabs.size} tab" + (if (tabs.size == 1) "" else "s"),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    // ---------------------------------------------------------------- tab groups
    internal fun createGroup(name: String = "", colorIndex: Int = -1): TabGroup {
        val idx = if (colorIndex >= 0) colorIndex else groups.size
        val group = TabGroup(
            id = nextGroupId++,
            name = name.ifBlank { "Group ${groups.size + 1}" },
            colorIndex = idx % 8,
        )
        groups.add(group)
        return group
    }

    /** New tab created directly inside a group ("Open in new group", group header +). */
    internal fun newTabInGroup(groupId: Long, url: String = settingsState.homepage) {
        val tab = BrowserTab(id = nextTabId++, url = url)
        tab.groupId = groupId
        tab.startPage = false
        tabs.add(tab)
        switchTab(tab.id)
        saveSession()
    }

    /** Open a link in a brand-new group — the "Open in new group" menu action. */
    internal fun openInNewGroup(url: String) {
        val group = createGroup()
        newTabInGroup(group.id, url)
        android.widget.Toast.makeText(
            this,
            "Opened in ${group.name}",
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    internal fun assignTabToGroup(tabId: Long, groupId: Long?) {
        tabs.firstOrNull { it.id == tabId }?.groupId = groupId
        saveSession()
    }

    internal fun deleteGroup(groupId: Long) {
        // Tabs stay open; they simply become ungrouped.
        tabs.forEach { if (it.groupId == groupId) it.groupId = null }
        groups.removeAll { it.id == groupId }
        saveSession()
    }

    /** Persist the current tab list (private tabs are never saved). */
    internal fun saveSession() {
        val visible = tabs.filter { !it.isPrivate }
        val activeIdx = visible.indexOfFirst { it.id == activeTabId }
        sessionStore.save(
            visible.map {
                com.ferris.browser.engine.SavedTab(
                    url = it.url,
                    title = it.title,
                    startPage = it.startPage,
                    pinned = it.isPinned,
                    groupId = it.groupId,
                )
            },
            if (activeIdx < 0) 0 else activeIdx,
            groups.map {
                com.ferris.browser.engine.SavedGroup(
                    id = it.id,
                    name = it.name,
                    colorIndex = it.colorIndex,
                    collapsed = it.collapsed,
                )
            },
        )
    }

    /** Compile (or drop) the built-in EasyList layer and refresh the UI status. */
    internal fun applyFilterListSetting(enabled: Boolean) {
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val st = com.ferris.browser.engine.FilterLists.load(this@MainActivity, enabled)
            app.requestBlocker.noteFilterRules(st.networkRules)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { filterStatus = st }
        }
    }

    internal fun updateFilterLists() {
        if (filterBusy) return
        filterBusy = true
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val message = com.ferris.browser.engine.FilterLists.update(this@MainActivity)
            val st = com.ferris.browser.engine.FilterLists.status
            app.requestBlocker.noteFilterRules(st.networkRules)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                filterStatus = st
                filterBusy = false
                android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    internal fun refreshDownloads() {
        downloadsState = downloadStore.all()
    }

    override fun onStop() {
        super.onStop()
        saveSession()
    }

    /** Rebuild and re-register the document-start content-script bundle. */
    internal fun refreshContentScripts(list: List<com.ferris.browser.data.ExtensionEntity>) {
        val bundle = app.extensionEngine.contentScriptBundle(list)
        app.extensionEngine.contentBundle = bundle
        app.chromeBridge.contentBundleProvider = { app.extensionEngine.contentBundle }
        app.webViewPool.setContentScriptBundle(bundle)
    }

    // ------------------------------------------------------------ per-site controls
    internal fun currentHost(): String = siteSettings.keyFor(activeTab?.url ?: "")

    internal fun sitePrefs(): com.ferris.browser.engine.SitePrefs =
        siteSettings.forHost(currentHost())

    internal fun updateSitePrefs(transform: (com.ferris.browser.engine.SitePrefs) -> com.ferris.browser.engine.SitePrefs) {
        val host = currentHost()
        if (host.isEmpty()) return
        siteSettings.update(host, transform(siteSettings.forHost(host)))
        sitePrefsVersion++
        // Re-apply to the live WebView, then reload so JS/UA switches take effect.
        activeWebView()?.let { wv -> applySiteSettings(wv, activeTab?.url ?: "") }
        activeWebView()?.reload()
    }

    /** Push per-site overrides onto a WebView (called before/at every navigation). */
    internal fun applySiteSettings(wv: WebView, url: String) {
        if (url.isBlank() || url.startsWith("about:") || url.startsWith("data:")) return
        val prefs = siteSettings.forUrl(url)
        val js = prefs.jsEnabled ?: settingsState.jsEnabled
        if (wv.settings.javaScriptEnabled != js) {
            runCatching { wv.settings.javaScriptEnabled = js }
        }
        applyUserAgent(wv, url)
    }

    /** Expire every cookie stored for this host (there is no per-cookie delete API). */
    internal fun clearSiteData() {
        val host = currentHost()
        val url = activeTab?.url ?: return
        if (host.isEmpty()) return
        val cm = android.webkit.CookieManager.getInstance()
        val jar = cm.getCookie(url).orEmpty()
        var cleared = 0
        jar.split(';').forEach { pair ->
            val name = pair.substringBefore('=').trim()
            if (name.isEmpty()) return@forEach
            for (scheme in listOf("https", "http")) {
                runCatching {
                    cm.setCookie("$scheme://$host/", "$name=; Max-Age=0; Path=/")
                    cm.setCookie("$scheme://$host/", "$name=; Max-Age=0; Path=/; Domain=.$host")
                }
                cleared++
            }
        }
        cm.flush()
        android.widget.Toast.makeText(
            this,
            if (cleared == 0) "No cookies for $host" else "Cleared cookies for $host",
            android.widget.Toast.LENGTH_SHORT,
        ).show()
        activeWebView()?.reload()
    }

    internal fun copyToClipboard(text: String) {
        val cm = getSystemService(android.content.ClipboardManager::class.java)
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("RRF", text))
        android.widget.Toast.makeText(this, "Copied", android.widget.Toast.LENGTH_SHORT).show()
    }

    internal fun shareText(text: String) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(i, "Share"))
    }

    internal fun themeDisplayName(id: String): String =
        com.ferris.browser.ui.aero.FerrisThemes.firstOrNull { it.id == id }?.label ?: id

    /** Flip between phone and desktop rendering for every open tab. */
    internal fun setDesktopMode(enabled: Boolean) {
        lifecycleScope.launch { app.settings.setDesktopUa(enabled) }
        settingsState = settingsState.copy(desktopUa = enabled)
        tabs.forEach { tab ->
            app.webViewPool.webViewFor(tab.id)?.let { wv ->
                app.webViewPool.applyMode(wv, settingsState)
                applyUserAgent(wv, tab.url)
            }
        }
        // Reload so the server sees the new UA immediately.
        activeTab?.let { tab ->
            if (!tab.startPage) activeWebView()?.reload()
        }
    }

    /** Install a store id, record it, refresh the extension list and notify the page. */
    internal fun webStoreInstall(id: String, pageUrl: String, done: (Boolean, String) -> Unit) {
        if (id in storeInstallsInFlight) { done(false, "Already installing…"); return }
        storeInstallsInFlight.add(id)
        lifecycleScope.launch {
            try {
                val installer = com.ferris.browser.engine.WebStoreInstaller(this@MainActivity, app.extensionEngine)
                val res = installer.install(id)
                app.db.extensionDao().upsert(res.entity)
                storePrefs.edit().putString(res.storeId, res.entity.id).apply()
                extensionsState = app.db.extensionDao().all()
                workerHost?.sync(extensionsState)
                val msg = res.entity.name + (if (res.signatureVerified) " · verified" else "")
                android.widget.Toast.makeText(this@MainActivity, "Installed $msg", android.widget.Toast.LENGTH_LONG).show()
                done(true, "Added " + res.entity.name)
            } catch (e: Exception) {
                val msg = e.message ?: "unknown error"
                android.widget.Toast.makeText(this@MainActivity, "Install failed: $msg", android.widget.Toast.LENGTH_LONG).show()
                done(false, msg.take(90))
            } finally {
                storeInstallsInFlight.remove(id)
            }
        }
    }

    // ------------------------------------------------------------------
    // Navigation helpers
    // ------------------------------------------------------------------
    internal fun activeWebView(): WebView? = activeTabId?.let { app.webViewPool.webViewFor(it) }

    internal fun navigate(url: String) {
        val tab = activeTab ?: return
        val resolved = try {
            FerrisNative.nativeResolveUrl(url, settingsState.searchTemplate)
        } catch (_: UnsatisfiedLinkError) {
            if (url.startsWith("http")) url else "https://duckduckgo.com/?q=${url.replace(" ", "+")}"
        }
        val httpsOnly = siteSettings.forUrl(resolved).httpsOnly ?: settingsState.httpsFirst
        val finalUrl = if (httpsOnly && resolved.startsWith("http://")) {
            "https://" + resolved.removePrefix("http://")
        } else {
            resolved
        }
        tab.url = finalUrl; omniboxText = finalUrl
        tab.startPage = false
        activeWebView()?.let { wv ->
            applyUserAgent(wv, finalUrl)
            wv.loadUrl(finalUrl)
        }
        // Security check
        securityWarning = try {
            val reason = FerrisNative.nativeSuspiciousReason(finalUrl)
            val cleartext = try { FerrisNative.nativeIsCleartextPublic(finalUrl) } catch (_: Exception) { false }
            when {
                reason.isNotEmpty() -> reason
                cleartext -> "This site uses unencrypted HTTP. Data may be visible to the network."
                else -> ""
            }
        } catch (_: Exception) { "" }
    }

    internal fun newTab(url: String = settingsState.homepage, isPrivate: Boolean = false) {
        val tab = BrowserTab(id = nextTabId++, url = url, isPrivate = isPrivate)
        tabs.add(tab); activeTabId = tab.id; omniboxText = url
        val wv = app.webViewPool.obtain(tab.id, settingsState, app.chromeBridge)
        attachClients(wv, tab)
        applyUserAgent(wv, url)
        wv.loadUrl(url)
        showTabSwitcher = false
        saveSession()
    }

    /** Add a tab in the background (no WebView until it is switched to). */
    internal fun newBackgroundTab(url: String) {
        val tab = BrowserTab(id = nextTabId++, url = url, title = url)
        tab.startPage = false
        tabs.add(tab)
        saveSession()
        android.widget.Toast.makeText(this, "Opened in background", android.widget.Toast.LENGTH_SHORT).show()
    }

    internal fun closeTab(id: Long) {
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
        saveSession()
    }

    internal fun switchTab(id: Long) {
        activeTabId = id
        val tab = tabs.firstOrNull { it.id == id } ?: return
        omniboxText = tab.url
        // Ensure WebView exists (hibernated tabs recreate)
        val wv = app.webViewPool.obtain(id, settingsState, app.chromeBridge)
        attachClients(wv, tab)
        applyUserAgent(wv, tab.url)
        // A recycled/blank WebView would show nothing until a manual reload.
        if (!tab.startPage && (wv.url.isNullOrBlank() || wv.url == "about:blank")) {
            wv.loadUrl(tab.url)
        }
        showTabSwitcher = false
        saveSession()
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
                KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_P -> {
                    showPalette = true
                    paletteQuery = ""
                    return true
                }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (fullscreenView != null) { customViewCallback?.onCustomViewHidden(); return true }
            if (showPalette) {
                showPalette = false
                return true
            }
            if (showTabSwitcher || showMenu || showExtensions || showSettings || showHistory ||
                showBookmarks || showDownloads || showSiteSettings
            ) {
                showTabSwitcher = false; showMenu = false; showExtensions = false
                showSettings = false; showHistory = false; showBookmarks = false
                showDownloads = false; showSiteSettings = false; showPalette = false; return true
            }
            val wv = activeWebView()
            if (wv?.canGoBack() == true) { wv.goBack(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    internal fun bookmarkCurrent() {
        val tab = activeTab ?: return
        lifecycleScope.launch {
            app.db.bookmarkDao().insert(BookmarkEntity(url = tab.url, title = tab.title.ifBlank { tab.url }, createdMs = System.currentTimeMillis()))
            bookmarksState = app.db.bookmarkDao().all()
            android.widget.Toast.makeText(this@MainActivity, "Bookmarked", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // ------------------------------------------------------------------
    // Compose UI — "Aero Glass" (Frutiger Aero, 2026)
    // Address bar is docked at the BOTTOM of the screen.
    // ------------------------------------------------------------------

    @Composable
    internal fun SiteToggle(
        label: String,
        value: Boolean,
        overridden: Boolean,
        onChange: (Boolean) -> Unit,
    ) {
        val p = com.ferris.browser.ui.aero.LocalAero.current
        Row(
            Modifier.fillMaxWidth().padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f), color = p.textPrimary, fontSize = 13.sp)
            if (overridden) {
                Text(
                    "custom",
                    color = p.aqua,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            Switch(value, onCheckedChange = onChange)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    internal fun SettingSwitch(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
        val p = com.ferris.browser.ui.aero.LocalAero.current
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = p.textPrimary, fontSize = 13.sp)
            Switch(value, onCheckedChange = onChange)
        }
    }

    override fun onDestroy() {
        workerHost?.stopAll()
        app.chromeBridge.workerHost = null
        workerHost = null
        if (settingsState.clearHistoryOnExit) {
            lifecycleScope.launch {
                app.db.historyDao().clearAll()
            }
        }
        super.onDestroy()
    }
}
