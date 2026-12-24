package com.ferris.browser.engine

import android.webkit.JavascriptInterface
import com.ferris.browser.data.ExtensionDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Native side of the chrome.* polyfill. Exposed to WebView as `FerrisBridge`.
 * Storage is kept per-extension in memory (persisted via Room in a fuller build;
 * here DataStore-backed JSON files under filesDir/ext-storage/<id>.json).
 */
class ChromeBridge(
    private val extensionDao: ExtensionDao,
    private val scope: CoroutineScope,
    private val currentUrlProvider: () -> String,
    private val storageDir: java.io.File,
) {
    private val memory = ConcurrentHashMap<String, MutableMap<String, String>>()

    @JavascriptInterface
    fun call(method: String, payloadJson: String): String {
        val payload = try { JSONObject(payloadJson) } catch (_: Exception) { JSONObject() }
        return when (method) {
            "storage.local.get", "storage.sync.get" -> storageGet(payload)
            "storage.local.set", "storage.sync.set" -> { storageSet(payload); "{}" }
            "storage.local.remove" -> { storageRemove(payload); "{}" }
            "storage.local.clear" -> { memory.clear(); "{}" }
            "runtime.getManifest" -> "{}"
            "runtime.sendMessage" -> """{"ok":true}"""
            "tabs.query" -> """[{"url":"${currentUrlProvider()}","active":true}]"""
            "tabs.getCurrent" -> """{"url":"${currentUrlProvider()}","active":true}"""
            "scripting.executeScript" -> """{"ok":true}"""
            else -> "{}"
        }
    }

    private fun storeFile(extId: String) = java.io.File(storageDir, "$extId.json")

    private fun load(extId: String): MutableMap<String, String> {
        return memory.getOrPut(extId) {
            try {
                val f = storeFile(extId)
                if (f.exists()) {
                    val o = JSONObject(f.readText())
                    val m = mutableMapOf<String, String>()
                    o.keys().forEach { m[it] = o.getString(it) }
                    m
                } else mutableMapOf()
            } catch (_: Exception) { mutableMapOf() }
        }
    }

    private fun persist(extId: String) {
        scope.launch(Dispatchers.IO) {
            try {
                storageDir.mkdirs()
                val o = JSONObject()
                load(extId).forEach { (k, v) -> o.put(k, v) }
                storeFile(extId).writeText(o.toString())
            } catch (_: Exception) { }
        }
    }

    // Extension id is not passed by the polyfill per-call; use a single shared bucket
    // keyed by the page's current extension context if available, else "default".
    // (A production build threads extId through the bridge payload.)
    private fun extId(payload: JSONObject): String = payload.optString("extId", "default")

    private fun storageGet(payload: JSONObject): String {
        val store = load(extId(payload))
        val out = JSONObject()
        val keys = payload.opt("keys")
        when (keys) {
            is String -> store[keys]?.let { out.put(keys, it) }
            is org.json.JSONArray -> for (i in 0 until keys.length()) {
                val k = keys.getString(i); store[k]?.let { out.put(k, it) }
            }
            else -> store.forEach { (k, v) -> out.put(k, v) }
        }
        return out.toString()
    }

    private fun storageSet(payload: JSONObject) {
        val items = payload.optJSONObject("items") ?: return
        val store = load(extId(payload))
        items.keys().forEach { store[it] = items.getString(it) }
        persist(extId(payload))
    }

    private fun storageRemove(payload: JSONObject) {
        val store = load(extId(payload))
        val keys = payload.opt("keys")
        when (keys) {
            is String -> store.remove(keys)
            is org.json.JSONArray -> for (i in 0 until keys.length()) store.remove(keys.getString(i))
        }
        persist(extId(payload))
    }
}
