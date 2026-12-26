package com.ferris.browser.engine

import android.webkit.JavascriptInterface
import android.webkit.WebView
import kotlinx.coroutines.CoroutineScope
import org.json.JSONObject

/**
 * Per-WebView handle for the chrome.* polyfill. `@JavascriptInterface` methods
 * run on the WebView's JavaBridge thread and have no notion of the caller, so
 * every page context (tab or popup) gets its own thin instance that remembers
 * which WebView the calls came from. That is what lets async results be pushed
 * back into the right page.
 */
class PageBridge(
    private val core: ChromeBridge,
    private val webView: WebView,
) {
    @JavascriptInterface
    fun call(method: String, payloadJson: String): String = core.call(method, payloadJson, webView)
}

/**
 * Native side of the chrome.* polyfill for *page* contexts (tabs + popups).
 *
 * Everything that needs to outlive a single call (messaging into the extension's
 * MV3 service worker) is delegated to [ExtensionWorkerHost]; the synchronous
 * @JavascriptInterface contract is bridged to promises in the polyfill.
 */
class ChromeBridge(
    private val scope: CoroutineScope,
    private val currentUrlProvider: () -> String,
    val storage: ExtensionStorage,
) {
    /** Set by MainActivity once the host exists (avoids a construction cycle). */
    var workerHost: ExtensionWorkerHost? = null

    /** chrome.runtime.getManifest() for a page context (sync, no Room on this thread). */
    var manifestProvider: (String) -> String = { "{}" }

    /** Chrome Web Store helper injected into store pages (see assets/mv3/webstore.js). */
    var webStoreStatus: ((String) -> String)? = null
    var webStoreInstall: ((String, String, (Boolean, String) -> Unit) -> Unit)? = null

    /** Live content-script bundle for the document-start dispatcher. */
    var contentBundleProvider: () -> String = { "" }

    /** JSON array of the open tabs, for chrome.tabs.query in page contexts. */
    var tabsProvider: () -> String = { "[]" }

    fun call(method: String, payloadJson: String, caller: WebView? = null): String {
        val payload = runCatching { JSONObject(payloadJson) }.getOrDefault(JSONObject())
        val extId = payload.optString("extId").ifBlank { "default" }
        // chrome.storage.<area>.<op> — local, sync and session all route here.
        if (method.startsWith("storage.")) return storageCall(method, extId, payload) ?: "{}"

        return when (method) {

            // document-start dispatcher: hand the page the current script bundle
            "ext.bundle" -> try { contentBundleProvider() } catch (_: Exception) { "" }

            "runtime.getManifest" -> manifestJson(extId)
            "runtime.getURL" -> ""

            // page -> extension service worker (async; answered via __rrfChromeResolve)
            "runtime.sendMessage" -> {
                val data = payload.opt("data")
                val reqId = payload.optString("reqId")
                val ok = workerHost?.deliverToWorker(extId, data?.toString() ?: "null") { reply ->
                    resolveInPage(caller, reqId, reply)
                } ?: false
                if (!ok) resolveInPage(caller, reqId, "null")
                "{}"
            }

            "tabs.query" -> tabsProvider()
            "tabs.getCurrent" -> tabsProvider()
            "scripting.executeScript" -> """{"ok":true}"""

            // Chrome Web Store: {"installed":true,"name":"…"} for the store button
            "webstore.status" -> try {
                webStoreStatus?.invoke(payload.optString("id")) ?: "{}"
            } catch (_: Exception) { "{}" }

            "webstore.install" -> {
                val id = payload.optString("id")
                val callerWv = caller
                if (id.length == 32) {
                    webStoreInstall?.invoke(id, payload.optString("url")) { ok, message ->
                        val js = "window.__rrfStoreResult && window.__rrfStoreResult(" +
                            (if (ok) "true" else "false") + ", " +
                            JSONObject.quote(message) + ");"
                        callerWv?.post { callerWv.evaluateJavascript(js, null) }
                    }
                }
                "{}"
            }

            // chrome.runtime.connect from a content script: hand back the port id
            "port.open" -> {
                val callerWv = caller
                if (callerWv == null) "" else {
                    val sender = JSONObject().apply {
                        put("id", extId)
                        put("url", payload.optString("url"))
                    }
                    workerHost?.openPort(
                        extId,
                        callerWv,
                        payload.optString("name"),
                        sender.toString(),
                    ) ?: ""
                }
            }

            "port.post" -> {
                workerHost?.postFromPage(
                    payload.optString("portId"),
                    payload.opt("data")?.toString() ?: "null",
                )
                "{}"
            }

            "port.disconnect" -> {
                workerHost?.closePortFromPage(payload.optString("portId"))
                "{}"
            }

            // page answered a worker-initiated tabs.sendMessage
            "tabs.reply" -> {
                workerHost?.onTabReply(payload.optString("reqId"), payload.optString("data", "null"))
                "{}"
            }

            else -> "{}"
        }
    }

    private fun manifestJson(extId: String): String =
        runCatching { manifestProvider(extId) }.getOrDefault("{}")

    private fun resolveInPage(caller: WebView?, reqId: String, reply: String?) {
        if (caller == null || reqId.isBlank()) return
        val js = "window.__rrfChromeResolve && window.__rrfChromeResolve(" +
            "${JSONObject.quote(reqId)}, ${JSONObject.quote(reply ?: "null")});"
        caller.post { caller.evaluateJavascript(js, null) }
    }

    /** Dispatch `storage.<area>.<op>` from page contexts; null when malformed. */
    private fun storageCall(method: String, extId: String, payload: JSONObject): String? {
        val parts = method.split(".")
        if (parts.size != 3) return null
        val area = ExtensionStorage.normaliseArea(parts[1])
        return when (parts[2]) {
            "get" -> storage.get(extId, payload.optString("keys", ""), area)
            "set" -> {
                storage.set(extId, payload.optString("items", "{}"), area)
                "{}"
            }
            "remove" -> {
                storage.remove(extId, payload.optString("keys", ""), area)
                "{}"
            }
            "clear" -> {
                storage.clear(extId, area)
                "{}"
            }
            else -> null
        }
    }

}
