package com.ferris.browser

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

    @SuppressLint("SetJavaScriptEnabled")
    internal fun attachClients(wv: WebView, tab: BrowserTab) {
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
