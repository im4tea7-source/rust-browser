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

/**
 * One browser tab. Mutable fields are Compose state so the aero chrome
 * (progress sliver, back/forward enablement, favicon, title) repaints on change
 * without recomposing the whole screen.
 */
/** A named, coloured set of tabs (v2.3.0). */
class TabGroup(
    val id: Long,
    name: String,
    colorIndex: Int,
    collapsed: Boolean = false,
) {
    var name by mutableStateOf(name)
    var colorIndex by mutableStateOf(colorIndex)
    var collapsed by mutableStateOf(collapsed)
}

class BrowserTab(
    val id: Long,
    url: String,
    title: String = "",
    val isPrivate: Boolean = false,
) {
    var url by mutableStateOf(url)
    var title by mutableStateOf(title)
    var favicon by mutableStateOf<Bitmap?>(null)
    var isPinned by mutableStateOf(false)
    /** Whether this tab is showing the aero start page instead of web content. */
    var startPage by mutableStateOf(true)
    var isMuted by mutableStateOf(false)
    var isLoading by mutableStateOf(false)
    var progress by mutableStateOf(0)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    /** Tab group membership, null when ungrouped. */
    var groupId by mutableStateOf<Long?>(null)
}

class MainActivity : ComponentActivity() {
    private var nextTabId = 1L
    private val tabs = mutableStateListOf<BrowserTab>()
    private val groups = mutableStateListOf<TabGroup>()
    private var nextGroupId = 1L
    private lateinit var sessionStore: com.ferris.browser.engine.SessionStore
    private lateinit var downloadStore: com.ferris.browser.engine.DownloadStore
    private var restoreApplied = false
    private var downloadsState by mutableStateOf<List<com.ferris.browser.engine.DownloadRecord>>(emptyList())
    private var showDownloads by mutableStateOf(false)
    private var filterStatus by mutableStateOf(com.ferris.browser.engine.FilterLists.status)
    private lateinit var siteSettings: com.ferris.browser.engine.SiteSettings
    private var showSiteSettings by mutableStateOf(false)
    private var showPalette by mutableStateOf(false)
    private var paletteQuery by mutableStateOf("")
    private var sitePrefsVersion by mutableStateOf(0)
    private var filterBusy by mutableStateOf(false)
    private var activeTabId by mutableStateOf<Long?>(null)
    private val closedStack = mutableListOf<BrowserTab>()
    private var showTabSwitcher by mutableStateOf(false)
    private var showMenu by mutableStateOf(false)
    private var showFind by mutableStateOf(false)
    private var findQuery by mutableStateOf("")
    private var showExtensions by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)
    private var showThemes by mutableStateOf(false)
    private var pageMenu by mutableStateOf<PageContextMenu?>(null)

    /** What a long-press hit, so the page menu and extensions can act on it. */
    private data class PageContextMenu(
        val pageUrl: String,
        val linkUrl: String?,
        val imageUrl: String?,
        val selectionText: String?,
        val tabId: Long,
    )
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
    private var workerHost: com.ferris.browser.engine.ExtensionWorkerHost? = null
    private var extBadges by mutableStateOf<Map<String, String>>(emptyMap())
    private var showStoreInput by mutableStateOf(false)
    private var storeInput by mutableStateOf("")
    private var storeBusy by mutableStateOf(false)
    private val storeInstallsInFlight = mutableSetOf<String>()
    private val storeScriptDone = java.util.WeakHashMap<WebView, Boolean>()
    private var extLogs by mutableStateOf<Map<String, String>>(emptyMap())
    private var customViewCallback by mutableStateOf<WebChromeClient.CustomViewCallback?>(null)

    private val app get() = application as FerrisApplication
    private val activeTab: BrowserTab? get() = tabs.firstOrNull { it.id == activeTabId }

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
    private fun setUpExtensionRuntime() {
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
    private fun dispatchToTab(tabId: Long, reqId: String, dataJson: String): Boolean {
        val wv = app.webViewPool.webViewFor(tabId) ?: return false
        val js = "window.__rrfChromeDispatch && window.__rrfChromeDispatch(" +
            "${org.json.JSONObject.quote(reqId)}, ${org.json.JSONObject.quote(dataJson)});"
        wv.post { wv.evaluateJavascript(js, null) }
        return true
    }

    // ------------------------------------------------------------------
    // Chrome Web Store integration
    // ------------------------------------------------------------------
    private val storePrefs by lazy { getSharedPreferences("webstore", MODE_PRIVATE) }

    /** True for both the new and the legacy store hosts. */
    private fun isStoreUrl(url: String): Boolean =
        url.startsWith("https://chromewebstore.google.com") ||
            url.startsWith("https://chrome.google.com/webstore") ||
            url.startsWith("https://chrome.google.com/webstorecatalog")

    /**
     * Google shows "available on desktop" whenever the UA looks like a WebView,
     * so store pages get a desktop Chrome UA. Everything else keeps the normal
     * (mobile) UA unless the user asked for desktop mode in Settings.
     */
    private fun applyUserAgent(wv: WebView, url: String) {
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
    private fun installStoreDocumentScript(wv: WebView) {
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
    private fun guessResourceType(request: WebResourceRequest): String {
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
    private fun blockedResponse(forMainFrame: Boolean, url: String?): WebResourceResponse {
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
    private fun restoreSessionIfAny() {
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
    private fun createGroup(name: String = "", colorIndex: Int = -1): TabGroup {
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
    private fun newTabInGroup(groupId: Long, url: String = settingsState.homepage) {
        val tab = BrowserTab(id = nextTabId++, url = url)
        tab.groupId = groupId
        tab.startPage = false
        tabs.add(tab)
        switchTab(tab.id)
        saveSession()
    }

    /** Open a link in a brand-new group — the "Open in new group" menu action. */
    private fun openInNewGroup(url: String) {
        val group = createGroup()
        newTabInGroup(group.id, url)
        android.widget.Toast.makeText(
            this,
            "Opened in ${group.name}",
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    private fun assignTabToGroup(tabId: Long, groupId: Long?) {
        tabs.firstOrNull { it.id == tabId }?.groupId = groupId
        saveSession()
    }

    private fun deleteGroup(groupId: Long) {
        // Tabs stay open; they simply become ungrouped.
        tabs.forEach { if (it.groupId == groupId) it.groupId = null }
        groups.removeAll { it.id == groupId }
        saveSession()
    }

    /** Persist the current tab list (private tabs are never saved). */
    private fun saveSession() {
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
    private fun applyFilterListSetting(enabled: Boolean) {
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val st = com.ferris.browser.engine.FilterLists.load(this@MainActivity, enabled)
            app.requestBlocker.noteFilterRules(st.networkRules)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { filterStatus = st }
        }
    }

    private fun updateFilterLists() {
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

    private fun refreshDownloads() {
        downloadsState = downloadStore.all()
    }

    override fun onStop() {
        super.onStop()
        saveSession()
    }

    /** Rebuild and re-register the document-start content-script bundle. */
    private fun refreshContentScripts(list: List<com.ferris.browser.data.ExtensionEntity>) {
        val bundle = app.extensionEngine.contentScriptBundle(list)
        app.extensionEngine.contentBundle = bundle
        app.chromeBridge.contentBundleProvider = { app.extensionEngine.contentBundle }
        app.webViewPool.setContentScriptBundle(bundle)
    }

    // ------------------------------------------------------------ per-site controls
    private fun currentHost(): String = siteSettings.keyFor(activeTab?.url ?: "")

    private fun sitePrefs(): com.ferris.browser.engine.SitePrefs =
        siteSettings.forHost(currentHost())

    private fun updateSitePrefs(transform: (com.ferris.browser.engine.SitePrefs) -> com.ferris.browser.engine.SitePrefs) {
        val host = currentHost()
        if (host.isEmpty()) return
        siteSettings.update(host, transform(siteSettings.forHost(host)))
        sitePrefsVersion++
        // Re-apply to the live WebView, then reload so JS/UA switches take effect.
        activeWebView()?.let { wv -> applySiteSettings(wv, activeTab?.url ?: "") }
        activeWebView()?.reload()
    }

    /** Push per-site overrides onto a WebView (called before/at every navigation). */
    private fun applySiteSettings(wv: WebView, url: String) {
        if (url.isBlank() || url.startsWith("about:") || url.startsWith("data:")) return
        val prefs = siteSettings.forUrl(url)
        val js = prefs.jsEnabled ?: settingsState.jsEnabled
        if (wv.settings.javaScriptEnabled != js) {
            runCatching { wv.settings.javaScriptEnabled = js }
        }
        applyUserAgent(wv, url)
    }

    /** Expire every cookie stored for this host (there is no per-cookie delete API). */
    private fun clearSiteData() {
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

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(android.content.ClipboardManager::class.java)
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("RRF", text))
        android.widget.Toast.makeText(this, "Copied", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun shareText(text: String) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(i, "Share"))
    }

    private fun themeDisplayName(id: String): String =
        com.ferris.browser.ui.aero.FerrisThemes.firstOrNull { it.id == id }?.label ?: id

    /** Flip between phone and desktop rendering for every open tab. */
    private fun setDesktopMode(enabled: Boolean) {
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
    private fun webStoreInstall(id: String, pageUrl: String, done: (Boolean, String) -> Unit) {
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
    private fun activeWebView(): WebView? = activeTabId?.let { app.webViewPool.webViewFor(it) }

    private fun navigate(url: String) {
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

    private fun newTab(url: String = settingsState.homepage, isPrivate: Boolean = false) {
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
    private fun newBackgroundTab(url: String) {
        val tab = BrowserTab(id = nextTabId++, url = url, title = url)
        tab.startPage = false
        tabs.add(tab)
        saveSession()
        android.widget.Toast.makeText(this, "Opened in background", android.widget.Toast.LENGTH_SHORT).show()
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
        saveSession()
    }

    private fun switchTab(id: Long) {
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

    @SuppressLint("SetJavaScriptEnabled")
    private fun attachClients(wv: WebView, tab: BrowserTab) {
        installStoreDocumentScript(wv)
        // Long-press a link/image -> our page menu. Handled inside RRFWebView
        // (performLongClick), because WebView's own gesture detector swallows
        // View.setOnLongClickListener for anchors — that was the bug where
        // nothing appeared when holding a link.
        val openPageMenu: (WebView) -> Boolean = { webView ->
            val (link, image) = (webView as? com.ferris.browser.engine.RRFWebView)?.hitLinks()
                ?: (null to null)
            if (link == null && image == null) {
                false
            } else {
                pageMenu = PageContextMenu(tab.url, link, image, null, tab.id)
                true
            }
        }
        (wv as? com.ferris.browser.engine.RRFWebView)?.onLongPressHit = { view -> openPageMenu(view) }
        wv.setOnLongClickListener { view -> openPageMenu(view as WebView) }
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()

                // The store's own "Add to Chrome" ends up here when it falls back
                // to a navigation; capture it and run our verified installer.
                if (request.url.host == "clients2.google.com" && url.contains("service/update2/crx")) {
                    val decoded = android.net.Uri.decode(url)
                    val id = Regex("[a-p]{32}").find(decoded)?.value
                    if (id != null) {
                        webStoreInstall(id, url) { ok, message ->
                            runOnUiThread {
                                android.widget.Toast.makeText(
                                    this@MainActivity,
                                    if (ok) message else "Install failed: $message",
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                        return true
                    }
                }

                // Keep the desktop UA when crossing into (or out of) the store.
                applyUserAgent(view, url)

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
                val url = request.url.toString()
                if (url.startsWith("https://" + com.ferris.browser.engine.ExtensionWorkerHost.ASSET_DOMAIN)) return null

                // ---- built-in tracker heuristics (Settings → Blocker) ----
                if (settingsState.blockerEnabled && !request.isForMainFrame &&
                    siteSettings.forUrl(tab.url).blockerOff != true
                ) {
                    val tracked = try {
                        FerrisNative.nativeShouldBlockRequest(url)
                    } catch (_: UnsatisfiedLinkError) {
                        url.contains("doubleclick.net") || url.contains("google-analytics.com")
                    }
                    if (tracked) return blockedResponse(false, null)
                }

                // ---- per-site opt-out: the shield is off for this host ----
                val siteOptOut = siteSettings.forUrl(tab.url).blockerOff == true
                if (siteOptOut && request.isForMainFrame) {
                    workerHost?.notifyRequest("onBeforeRequest", tab.id, url, "main_frame", false)
                    return null
                }

                // ---- extension declarativeNetRequest rules ----
                val rType = guessResourceType(request)
                val blockedBy: String? = run {
                    val blocker = app.requestBlocker
                    if (siteOptOut) return@run null
                    if (blocker.rules == 0 && blocker.filterRules == 0) return@run null
                    val decision = blocker.decide(url, rType, tab.url)
                    if (decision.isEmpty()) return@run null
                    if (decision == "block") {
                        blocker.noteBlocked()
                        return@run "block"
                    }
                    if (decision.startsWith("redirect:")) {
                        val target = decision.removePrefix("redirect:")
                        if (target == url) return@run null
                        blocker.noteBlocked()
                        if (request.isForMainFrame) {
                            // A response can't redirect a top-level WebView load; drive it instead.
                            view.post { if (activeTabId == tab.id) view.loadUrl(target) }
                            return@run "block"
                        }
                        // Subresource redirects can't be expressed as a response from here;
                        // blocking is the safe outcome (a full reload would nuke the page).
                        return@run "block"
                    }
                    null
                }
                workerHost?.notifyRequest(
                    "onBeforeRequest", tab.id, url, rType, blockedBy != null,
                )
                if (blockedBy != null) {
                    return blockedResponse(request.isForMainFrame, url)
                }
                return null
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                tab.url = url; tab.isLoading = true; tab.progress = 0
                if (activeTabId == tab.id) omniboxText = url
                applySiteSettings(view, url)
                workerHost?.notifyNavigation("onBeforeNavigate", tab.id, url)
                workerHost?.notifyNavigation("onCommitted", tab.id, url)
                // Store pages reached through JS/history get the desktop UA too;
                // one reload at most (guarded by the View tag) avoids a loop.
                if (isStoreUrl(url) && !settingsState.desktopUa &&
                    view.settings.userAgentString != WebViewPool.DESKTOP_UA &&
                    view.tag != "store-ua"
                ) {
                    view.tag = "store-ua"
                    applyUserAgent(view, url)
                    view.post { view.reload() }
                } else if (!isStoreUrl(url) && view.tag == "store-ua" && !settingsState.desktopUa) {
                    view.tag = null
                    applyUserAgent(view, url)
                }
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
                // Content scripts: with DOCUMENT_START_SCRIPT support the bundle already
                // ran before HTML parsed, so only the legacy path injects here.
                if (settingsState.extensionInjection && !app.webViewPool.contentScriptsActive) {
                    app.extensionEngine.injectForUrl(view, url, extensionsState)
                }
                // chrome.tabs.onUpdated + chrome.webNavigation for workers
                workerHost?.notifyTabUpdated(tab.id, url, tab.title)
                workerHost?.notifyNavigation("onDOMContentLoaded", tab.id, url)
                workerHost?.notifyNavigation("onCompleted", tab.id, url)

                // Chrome Web Store: add our own install button + fix the UA banner.
                if (isStoreUrl(url)) {
                    val storeJs = app.extensionEngine.asset("mv3/webstore.js")
                    if (storeJs.isNotEmpty()) view.evaluateJavascript(storeJs, null)
                }
                // Cosmetic ad hiding
                if (settingsState.blockerEnabled && settingsState.cosmeticHiding &&
                    siteSettings.forUrl(url).blockerOff != true
                ) {
                    // Rust blocker generates the cosmetic filter list; inject it as a <style>.
                    val css = com.ferris.browser.engine.FilterLists.cosmeticCss
                        .ifBlank { com.ferris.browser.rust.FerrisNative.cosmeticCssSafe() }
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
            DownloadHandler(this@MainActivity, downloadStore) { refreshDownloads() }
                .handleDownload(url, userAgent, contentDisposition, mimeType)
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

    private fun bookmarkCurrent() {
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
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun BrowserScreen() {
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
                this@MainActivity,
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
            if (showTabSwitcher) {
                com.ferris.browser.ui.aero.AeroTabSwitcher(
                    tabs = tabs.map {
                        com.ferris.browser.ui.aero.AeroTabItem(
                            id = it.id,
                            title = it.title,
                            url = it.url,
                            favicon = it.favicon,
                            isPrivate = it.isPrivate,
                            groupId = it.groupId,
                        )
                    },
                    groups = groups.map {
                        com.ferris.browser.ui.aero.AeroGroupItem(
                            id = it.id,
                            name = it.name,
                            colorIndex = it.colorIndex,
                            collapsed = it.collapsed,
                        )
                    },
                    onNewGroup = {
                        val g = createGroup()
                        newTabInGroup(g.id)
                        showTabSwitcher = true
                    },
                    onToggleGroup = { id ->
                        groups.firstOrNull { it.id == id }?.let { it.collapsed = !it.collapsed }
                    },
                    onRenameGroup = { id, name ->
                        groups.firstOrNull { it.id == id }?.name = name
                        saveSession()
                    },
                    onRecolorGroup = { id, color ->
                        groups.firstOrNull { it.id == id }?.colorIndex = color
                        saveSession()
                    },
                    onDeleteGroup = { id -> deleteGroup(id) },
                    onAssignTab = { tabId, groupId -> assignTabToGroup(tabId, groupId) },
                    activeId = activeTabId,
                    onNewGroupTab = { groupId ->
                        newTabInGroup(groupId)
                        showTabSwitcher = true
                    },
                    onSelect = { switchTab(it); showTabSwitcher = false },
                    onClose = { closeTab(it) },
                    onNewTab = {
                        setStartPage(true)
                        newTab()
                        showTabSwitcher = false
                    },
                    onNewPrivate = {
                        setStartPage(true)
                        newTab(isPrivate = true)
                        showTabSwitcher = false
                    },
                    onUndo = {
                        val restored = closedStack.removeLastOrNull()
                        if (restored != null) {
                            tabs.add(restored)
                            switchTab(restored.id)
                        }
                    },
                    canUndo = closedStack.isNotEmpty(),
                    onDone = { showTabSwitcher = false },
                )
            }

            // ---- Menu (aero sheet) ----
            if (showMenu) {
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


            // ---- Command palette (Ctrl+K) ----
            if (showPalette) {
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

            // ---- Per-site controls ----
            if (showSiteSettings) {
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

            // ---- Downloads ----
            if (showDownloads) {
                com.ferris.browser.ui.aero.AeroSheet(
                    title = "Downloads",
                    subtitle = if (downloadsState.isEmpty()) "Nothing yet" else "${downloadsState.size} files",
                    onDismiss = { showDownloads = false },
                    content = {
                        if (downloadsState.isEmpty()) {
                            Text(
                                "Files you download from pages land here, with live progress. " +
                                    "They are saved to the system Downloads folder.",
                                color = p.textSecondary,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(8.dp),
                            )
                        } else {
                            Column(Modifier.heightIn(max = 420.dp)) {
                                androidx.compose.foundation.lazy.LazyColumn {
                                    items(downloadsState, key = { it.id }) { rec ->
                                        val info = com.ferris.browser.engine.DownloadStore.info(context, rec.id)
                                        val done = info?.done == true
                                        val failed = info?.failed == true
                                        Column {
                                            com.ferris.browser.ui.aero.AeroRow(
                                                icon = if (done) Icons.Filled.InsertDriveFile else Icons.Filled.Download,
                                                title = rec.fileName,
                                                subtitle = buildString {
                                                    append(info?.status ?: "Gone")
                                                    info?.total?.takeIf { it > 0 }?.let {
                                                        append(" · ")
                                                        append(com.ferris.browser.engine.DownloadStore.humanSize(it))
                                                    }
                                                    append(" · ")
                                                    append(
                                                        android.text.format.DateFormat.format(
                                                            "MMM d, HH:mm",
                                                            rec.startedAt,
                                                        ),
                                                    )
                                                },
                                                onClick = {
                                                    if (done) {
                                                        val uri = com.ferris.browser.engine.DownloadStore
                                                            .uriFor(context, rec.id)
                                                        if (uri != null) {
                                                            runCatching {
                                                                context.startActivity(
                                                                    Intent(Intent.ACTION_VIEW).apply {
                                                                        setDataAndType(uri, rec.mime.ifBlank { "*/*" })
                                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                    },
                                                                )
                                                            }.onFailure {
                                                                android.widget.Toast.makeText(
                                                                    context,
                                                                    "No app can open this file",
                                                                    android.widget.Toast.LENGTH_SHORT,
                                                                ).show()
                                                            }
                                                        }
                                                    } else {
                                                        shareText(rec.url)
                                                    }
                                                },
                                                trailing = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        IconButton(onClick = {
                                                            shareText(rec.url)
                                                        }) {
                                                            Icon(Icons.Filled.Share, "Share link", tint = p.textSecondary)
                                                        }
                                                        IconButton(onClick = {
                                                            com.ferris.browser.engine.DownloadStore
                                                                .removeFromManager(context, rec.id)
                                                            downloadStore.remove(rec.id)
                                                            refreshDownloads()
                                                        }) {
                                                            Icon(Icons.Filled.Delete, "Remove", tint = p.textSecondary)
                                                        }
                                                    }
                                                },
                                            )
                                            val progress = info?.progress ?: -1
                                            if (!done && !failed && progress >= 0) {
                                                LinearProgressIndicator(
                                                    progress = progress / 100f,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 44.dp, end = 16.dp, bottom = 8.dp)
                                                        .height(3.dp),
                                                    color = p.aqua,
                                                )
                                            }
                                            if (failed) {
                                                Text(
                                                    "Download failed — tap the row to copy the link.",
                                                    color = p.danger,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(start = 44.dp, bottom = 8.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                )
            }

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
                                    DownloadHandler(this@MainActivity, downloadStore) { refreshDownloads() }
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
            if (showThemes) {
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
            // ---- Extensions ----
            if (showExtensions) {
                com.ferris.browser.ui.aero.AeroSheet(
                    title = "Extensions",
                    subtitle = "MV3 · ${app.requestBlocker.rules} DNR rules · " +
                        "${app.requestBlocker.blocked} blocked",
                    onDismiss = { showExtensions = false },
                    content = {
                        com.ferris.browser.ui.aero.AeroPill(
                            "Install .zip / .crx file",
                            icon = Icons.Filled.Add,
                            filled = true,
                            onClick = {
                                extPicker.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/x-zip-compressed",
                                        "application/x-chrome-extension",
                                        "application/octet-stream",
                                    )
                                )
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        com.ferris.browser.ui.aero.AeroPill(
                            "Install from Chrome Web Store",
                            icon = Icons.Filled.Public,
                            onClick = {
                                showStoreInput = !showStoreInput
                                // Prefill when the user is looking at a store page.
                                if (showStoreInput && storeInput.isBlank()) {
                                    val u = activeTab?.url ?: ""
                                    if (u.contains("chromewebstore.google.com/detail") ||
                                        u.contains("chrome.google.com/webstore")
                                    ) storeInput = u
                                }
                            },
                        )
                        if (showStoreInput) {
                            Spacer(Modifier.height(8.dp))
                            com.ferris.browser.ui.aero.GlassCard(Modifier.fillMaxWidth()) {
                                androidx.compose.foundation.text.BasicTextField(
                                    value = storeInput,
                                    onValueChange = { storeInput = it },
                                    singleLine = true,
                                    textStyle = androidx.compose.ui.text.TextStyle(color = p.textPrimary, fontSize = 13.sp),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(p.aqua),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                    decorationBox = { inner ->
                                        Box {
                                            if (storeInput.isEmpty()) {
                                                Text(
                                                    "Paste a store link or a 32-char extension id",
                                                    color = p.textSecondary,
                                                    fontSize = 13.sp,
                                                )
                                            }
                                            inner()
                                        }
                                    },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                com.ferris.browser.ui.aero.AeroPill(
                                    "Paste",
                                    icon = Icons.Filled.ContentPaste,
                                    onClick = {
                                        val clip = clipboard.getText()?.text
                                        if (!clip.isNullOrBlank()) storeInput = clip.trim()
                                    },
                                )
                                Spacer(Modifier.width(8.dp))
                                com.ferris.browser.ui.aero.AeroPill(
                                    if (storeBusy) "Installing…" else "Install",
                                    icon = Icons.Filled.CloudDownload,
                                    filled = true,
                                    onClick = {
                                      if (!storeBusy && storeInput.isNotBlank()) {
                                        scope.launch {
                                            storeBusy = true
                                            try {
                                                val installer = com.ferris.browser.engine.WebStoreInstaller(
                                                    context, app.extensionEngine,
                                                )
                                                val res = installer.install(storeInput)
                                                app.db.extensionDao().upsert(res.entity)
                                                extensionsState = app.db.extensionDao().all()
                                                workerHost?.sync(extensionsState)
                                                storeInput = ""
                                                showStoreInput = false
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "Installed " + res.entity.name +
                                                        (if (res.signatureVerified) " \u00b7 signature verified" else " \u00b7 id verified"),
                                                    android.widget.Toast.LENGTH_LONG,
                                                ).show()
                                            } catch (e: Exception) {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "Install failed: " + (e.message ?: "unknown error"),
                                                    android.widget.Toast.LENGTH_LONG,
                                                ).show()
                                            } finally {
                                                storeBusy = false
                                            }
                                        }
                                      }
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Column(Modifier.heightIn(max = 380.dp)) {
                            androidx.compose.foundation.lazy.LazyColumn {
                                items(extensionsState, key = { it.id }) { ext ->
                                    val perms = remember(ext.id) {
                                        runCatching {
                                            val m = org.json.JSONObject(ext.manifestJson)
                                            val out = mutableListOf<String>()
                                            m.optJSONArray("permissions")?.let { a ->
                                                for (i in 0 until a.length()) out.add(a.optString(i))
                                            }
                                            m.optJSONArray("host_permissions")?.let { a ->
                                                for (i in 0 until a.length()) out.add(a.optString(i))
                                            }
                                            out
                                        }.getOrDefault(emptyList())
                                    }
                                    val hostAccess = perms.any { it == "<all_urls>" || it.startsWith("*://") }
                                    val risky = perms.any {
                                        it == "<all_urls>" || it == "webRequest" ||
                                            it == "declarativeNetRequestWithHostAccess" || it == "debugger"
                                    }
                                    val rules = app.requestBlocker.dynamicRules(ext.id).size +
                                        app.requestBlocker.sessionRules(ext.id).size
                                    val siteCount = perms.count {
                                        it.startsWith("http") || it.startsWith("*")
                                    }
                                    val siteLabel = if (hostAccess) "all sites" else "$siteCount sites"
                                    Column {
                                        com.ferris.browser.ui.aero.AeroRow(
                                            icon = Icons.Filled.Extension,
                                            title = ext.name,
                                            subtitle = buildString {
                                                append("v${ext.version} · ")
                                                append(if (ext.enabled) "enabled" else "disabled")
                                                if (ext.serviceWorkerPath.isNotBlank()) {
                                                    append(" · sw")
                                                    extBadges[ext.id]?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                                                }
                                                if (rules > 0) append(" · $rules rules")
                                            },
                                            onClick = {
                                                if (ext.popupPath.isNotEmpty()) popupExtension = ext
                                            },
                                            trailing = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Switch(
                                                        checked = ext.enabled,
                                                        onCheckedChange = { enabled ->
                                                            scope.launch {
                                                                app.db.extensionDao().setEnabled(ext.id, enabled)
                                                                extensionsState = app.db.extensionDao().all()
                                                                workerHost?.sync(extensionsState)
                                                                refreshContentScripts(extensionsState)
                                                            }
                                                        },
                                                    )
                                                    IconButton(onClick = {
                                                        // stop + start the service worker for this extension
                                                        workerHost?.sync(extensionsState.filter { it.id != ext.id })
                                                        workerHost?.sync(extensionsState)
                                                        app.requestBlocker.recompile()
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            "Restarted ${ext.name}",
                                                            android.widget.Toast.LENGTH_SHORT,
                                                        ).show()
                                                    }) { Icon(Icons.Filled.Refresh, "Reload worker", tint = p.textSecondary) }
                                                    IconButton(onClick = {
                                                        scope.launch {
                                                            app.db.extensionDao().delete(ext.id)
                                                            try { File(ext.installDir).deleteRecursively() } catch (_: Exception) {}
                                                            app.extensionStorage.drop(ext.id)
                                                            app.requestBlocker.forget(ext.id)
                                                            workerHost?.forgetExtension(ext.id)
                                                            extensionsState = app.db.extensionDao().all()
                                                            workerHost?.sync(extensionsState)
                                                            refreshContentScripts(extensionsState)
                                                        }
                                                    }) { Icon(Icons.Filled.Delete, "Remove", tint = p.textSecondary) }
                                                }
                                            },
                                        )
                                        // Permission chips: what this extension may touch.
                                        if (perms.isNotEmpty()) {
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 44.dp, end = 8.dp, bottom = 8.dp),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                if (risky) {
                                                    com.ferris.browser.ui.aero.AeroPill(
                                                        "⚠ full access",
                                                        icon = Icons.Filled.Warning,
                                                        filled = true,
                                                        onClick = {},
                                                    )
                                                }
                                                com.ferris.browser.ui.aero.AeroPill(
                                                    siteLabel,
                                                    icon = Icons.Filled.Public,
                                                    filled = false,
                                                    onClick = {},
                                                )
                                                perms.filter { !it.contains("://") && it != "<all_urls>" }
                                                    .take(3)
                                                    .forEach { perm ->
                                                        com.ferris.browser.ui.aero.AeroPill(
                                                            perm,
                                                            icon = Icons.Filled.Key,
                                                            filled = false,
                                                            onClick = {},
                                                        )
                                                    }
                                            }
                                            Text(
                                                text = ext.id,
                                                color = p.textSecondary.copy(alpha = 0.7f),
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(start = 44.dp, bottom = 8.dp),
                                            )
                                        }
                                    }
                                }
                                if (extensionsState.isNotEmpty() && extLogs.isNotEmpty()) {
                                    item {
                                        Text(
                                            extLogs.entries.last().let { (id, msg) ->
                                                val name = extensionsState.firstOrNull { it.id == id }?.name ?: id
                                                "sw: $name — $msg"
                                            },
                                            color = p.textSecondary,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                                if (extensionsState.isEmpty()) {
                                    item {
                                        Text(
                                            "No extensions yet. Zip one of the samples from /extensions and import it here.",
                                            color = p.textSecondary,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    },
                )
            }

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
            if (showHistory) {
                com.ferris.browser.ui.aero.AeroSheet(
                    title = "History",
                    subtitle = "${historyState.size} entries",
                    onDismiss = { showHistory = false },
                    content = {
                        Column(Modifier.heightIn(max = 420.dp)) {
                            androidx.compose.foundation.lazy.LazyColumn {
                                items(historyState, key = { it.url }) { h ->
                                    com.ferris.browser.ui.aero.AeroRow(
                                        icon = Icons.Filled.History,
                                        title = h.title.ifBlank { h.url },
                                        subtitle = h.url,
                                        onClick = { showHistory = false; setStartPage(false); navigate(h.url) },
                                        trailing = {
                                            IconButton(onClick = {
                                                scope.launch {
                                                    app.db.historyDao().delete(h.url)
                                                    historyState = app.db.historyDao().recent(100)
                                                }
                                            }) { Icon(Icons.Filled.Delete, "Delete", tint = p.textSecondary) }
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        com.ferris.browser.ui.aero.AeroPill("Clear all", onClick = {
                            scope.launch {
                                app.db.historyDao().clearAll()
                                historyState = emptyList()
                            }
                        })
                    },
                )
            }

            // ---- Bookmarks ----
            if (showBookmarks) {
                com.ferris.browser.ui.aero.AeroSheet(
                    title = "Bookmarks",
                    subtitle = "${bookmarksState.size} saved",
                    onDismiss = { showBookmarks = false },
                    content = {
                        Column(Modifier.heightIn(max = 420.dp)) {
                            androidx.compose.foundation.lazy.LazyColumn {
                                items(bookmarksState, key = { it.id }) { b ->
                                    com.ferris.browser.ui.aero.AeroRow(
                                        icon = Icons.Filled.Star,
                                        title = b.title.ifBlank { b.url },
                                        subtitle = b.url,
                                        onClick = { showBookmarks = false; setStartPage(false); navigate(b.url) },
                                        trailing = {
                                            IconButton(onClick = {
                                                scope.launch {
                                                    app.db.bookmarkDao().delete(b.id)
                                                    bookmarksState = app.db.bookmarkDao().all()
                                                }
                                            }) { Icon(Icons.Filled.Delete, "Delete", tint = p.textSecondary) }
                                        },
                                    )
                                }
                                if (bookmarksState.isEmpty()) {
                                    item { Text("No bookmarks yet — tap ☆ from the menu.", color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(8.dp)) }
                                }
                            }
                        }
                    },
                )
            }

            // ---- Settings ----
            if (showSettings) {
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
        }
    }

    @Composable
    private fun SiteToggle(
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
    private fun SettingSwitch(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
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
