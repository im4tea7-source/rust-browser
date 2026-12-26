package com.ferris.browser.engine

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebSettings
import android.webkit.WebView
import com.ferris.browser.data.BrowserSettings

/**
 * Thread-safe pool of WebViews (one per tab, reused on tab close).
 * Each WebView gets Chromium System WebView rendering with hardware acceleration.
 * Private tabs use a separate WebView profile where WebView 123+ supports it.
 */
class WebViewPool(private val context: Context) {
    private val pool = mutableListOf<WebView>()
    private val inUse = mutableMapOf<Long, WebView>() // tabId -> WebView

    /**
     * Document-start content scripts (v2.1.0).
     *
     * Instead of re-registering a script every time the extension set changes
     * (the AndroidX API has no reliable removal on older webkit versions), each
     * WebView gets ONE tiny dispatcher at document start. It asks the native
     * bridge for the current bundle and runs it — so a newly installed extension
     * applies on the very next navigation without touching existing WebViews.
     */
    private var contentScripts: String = ""
    private val dispatcherInstalled = mutableSetOf<WebView>()

    @Volatile
    var docStartSupported: Boolean = false
        private set

    /** True when content scripts run at document_start through WebViewCompat. */
    val contentScriptsActive: Boolean
        get() = contentScripts.isNotEmpty() && docStartSupported

    init {
        docStartSupported = runCatching {
            androidx.webkit.WebViewFeature.isFeatureSupported(
                androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT,
            )
        }.getOrDefault(false)
    }

    /** Called whenever the enabled-extension set changes. */
    @Synchronized
    fun setContentScriptBundle(js: String) {
        contentScripts = js
        (pool + inUse.values).distinct().forEach { installDispatcher(it) }
    }

    @Synchronized
    private fun installDispatcher(wv: WebView) {
        if (!docStartSupported || contentScripts.isEmpty()) return
        if (!dispatcherInstalled.add(wv)) return
        runCatching {
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(wv, DISPATCHER_JS, setOf("*"))
        }
    }

    @Synchronized
    fun obtain(tabId: Long, prefs: BrowserSettings, bridge: ChromeBridge): WebView {
        inUse[tabId]?.let { return it }
        val wv = pool.removeLastOrNull() ?: createWebView(prefs, bridge)
        applySettings(wv, prefs)
        installDispatcher(wv)
        inUse[tabId] = wv
        return wv
    }

    @Synchronized
    fun release(tabId: Long) {
        val wv = inUse.remove(tabId) ?: return
        wv.stopLoading()
        wv.evaluateJavascript("window.__ferrisOnMessage=null;", null)
        wv.loadUrl("about:blank")
        pool.add(wv)
    }

    @Synchronized
    fun webViewFor(tabId: Long): WebView? = inUse[tabId]

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun createWebView(prefs: BrowserSettings, bridge: ChromeBridge): WebView {
        return RRFWebView(context).apply {
            settings.javaScriptEnabled = prefs.jsEnabled
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.loadsImagesAutomatically = true
            applyViewport(settings, prefs)
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.safeBrowsingEnabled = true
            settings.userAgentString = if (prefs.desktopUa) DESKTOP_UA else null
            // JS bridge for chrome.* polyfill. One instance per WebView so async
            // replies (extension messaging) can be routed back to this exact page.
            addJavascriptInterface(PageBridge(bridge, this), "FerrisBridge")
            // Hardware acceleration + layer type for smooth scrolling
            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
        }
    }

    private fun applySettings(wv: WebView, prefs: BrowserSettings) {
        wv.settings.javaScriptEnabled = prefs.jsEnabled
        wv.settings.userAgentString = if (prefs.desktopUa) DESKTOP_UA else null
        applyViewport(wv.settings, prefs)
    }

    /**
     * Two genuinely different rendering modes:
     *
     * * **phone** — mobile UA; the viewport meta tag is honoured and pages are
     *   scaled to fit the screen width (what a phone browser should do).
     * * **desktop** — desktop UA and the page is rendered at its own (wide)
     *   layout width, so sites give you their desktop design and you pan/zoom.
     */
    private fun applyViewport(settings: WebSettings, prefs: BrowserSettings) {
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = !prefs.desktopUa
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportZoom(true)
        settings.textZoom = 100
        if (prefs.desktopUa) {
            // Match a desktop window closely enough for responsive layouts.
            settings.userAgentString = DESKTOP_UA
        }
    }

    /** Re-apply mode to a live WebView (toggle without recreating tabs). */
    fun applyMode(wv: WebView, prefs: BrowserSettings) {
        applySettings(wv, prefs)
    }

    fun destroyAll() {
        synchronized(this) {
            (pool + inUse.values).forEach { it.destroy() }
            pool.clear(); inUse.clear()
        }
    }

    companion object {
        /**
         * Runs before the page's HTML exists: fetches the live content-script
         * bundle from `FerrisBridge` and evaluates it in this document.
         */
        private val DISPATCHER_JS = """
            (function () {
              try {
                if (window.__rrfDispatcher) return;
                window.__rrfDispatcher = true;
                var bundle = window.FerrisBridge && window.FerrisBridge.call('ext.bundle', '{}');
                if (bundle && bundle.length > 2) { (new Function(bundle))(); }
              } catch (e) { /* no bridge yet: nothing to inject */ }
            })();
        """.trimIndent()

        const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
