package com.ferris.browser.engine

import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject

/**
 * The `RRFWorker` JavascriptInterface inside a service-worker WebView.
 *
 * `call` is synchronous and only used for things we can answer from memory
 * (context/manifest/storage). Everything that needs to touch other tabs, alarms
 * or native UI goes through `post`, which is fire-and-forget: results come back
 * as `__rrfWorkerResolve(id, json)`.
 */
class WorkerBridge(
    private val host: ExtensionWorkerHost,
    private val extId: String,
    private val webView: WebView,
) {
    @JavascriptInterface
    fun call(method: String, payloadJson: String): String {
        val payload = runCatching { JSONObject(payloadJson) }.getOrDefault(JSONObject())
        return when (method) {
            "context" -> host.contextJson(extId)
            "storage.get" -> host.storage.get(
                extId,
                payload.optString("keys", ""),
                ExtensionStorage.normaliseArea(payload.optString("area", "local")),
            )
            "storage.set" -> {
                host.storage.set(
                    extId,
                    payload.optString("items", "{}"),
                    ExtensionStorage.normaliseArea(payload.optString("area", "local")),
                )
                "{}"
            }
            "storage.remove" -> {
                host.storage.remove(
                    extId,
                    payload.optString("keys", ""),
                    ExtensionStorage.normaliseArea(payload.optString("area", "local")),
                )
                "{}"
            }
            "storage.clear" -> {
                host.storage.clear(extId, ExtensionStorage.normaliseArea(payload.optString("area", "local")))
                "{}"
            }
            "storage.snapshot" -> host.storage.snapshot(
                extId,
                ExtensionStorage.normaliseArea(payload.optString("area", "local")),
            )
            "tabs.snapshot" -> host.tabsJson()
            else -> "{}"
        }
    }

    @JavascriptInterface
    fun post(payloadJson: String) {
        host.onWorkerPost(extId, webView, payloadJson)
    }
}
