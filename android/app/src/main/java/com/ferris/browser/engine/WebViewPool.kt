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

    /** Document-start content-script bundle registered on every WebView (v2.1.0). */
    private var contentScripts: String = ""
    private val scriptIds = mutableMapOf<WebView, String>()

    /** True when content scripts run at document_start through WebViewCompat. */
    val contentScriptsActive: Boolean
        get() = contentScripts.isNotEmpty() && runCatching {
            androidx.webkit.WebViewFeature.isFeatureSupported(
                androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT,
            )
        }.getOrDefault(false)

    /**
     * Register (or replace) the content-script bundle. Called whenever the set of
     * enabled extensions changes; the AndroidX API only applies to *future*
     * navigations, so already-loaded pages keep what they were started with.
     */
    @Synchronized
    fun setContentScriptBundle(js: String) {
        contentScripts = js
        val all = (pool + inUse.values).distinct()
        all.forEach { applyBundle(it) }
    }

    @Synchronized
    private fun applyBundle(wv: WebView) {
        if (!runCatching {
                androidx.webkit.WebViewFeature.isFeatureSupported(
                    androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT,
                )
            }.getOrDefault(false)
        ) return
        scriptIds.remove(wv)?.let { id ->
            runCatching { androidx.webkit.WebViewCompat.removeDocumentStartJavaScript(wv, id) }
        }
        if (contentScripts.isEmpty()) return
        runCatching {
            scriptIds[wv] = androidx.webkit.WebViewCompat.addDocumentStartJavaScript(
                wv,
                contentScripts,
                setOf("*"),
            )
        }
    }

    @Synchronized
    fun obtain(tabId: Long, prefs: BrowserSettings, bridge: ChromeBridge): WebView {
        inUse[tabId]?.let { return it }
        val wv = pool.removeLastOrNull() ?: createWebView(prefs, bridge)
        applySettings(wv, prefs)
        applyBundle(wv)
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
        return WebView(context).apply {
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
        const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
