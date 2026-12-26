package com.ferris.browser.web

import com.ferris.browser.MainActivity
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

internal fun MainActivity.attachClients(wv: WebView, tab: BrowserTab) {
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
            pageMenu = MainActivity.PageContextMenu(tab.url, link, image, null, tab.id)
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
                                this@attachClients,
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
            android.widget.Toast.makeText(this@attachClients, message ?: "", android.widget.Toast.LENGTH_LONG).show()
            result?.confirm(); return true
        }
        override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
            result?.confirm(); return true
        }
    }
    wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
        DownloadHandler(this@attachClients, downloadStore) { refreshDownloads() }
            .handleDownload(url, userAgent, contentDisposition, mimeType)
    }
}
