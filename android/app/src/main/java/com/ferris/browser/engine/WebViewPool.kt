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

    @Synchronized
    fun obtain(tabId: Long, prefs: BrowserSettings, bridge: ChromeBridge): WebView {
        inUse[tabId]?.let { return it }
        val wv = pool.removeLastOrNull() ?: createWebView(prefs, bridge)
        applySettings(wv, prefs)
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
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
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
