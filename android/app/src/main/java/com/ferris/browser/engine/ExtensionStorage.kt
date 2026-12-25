package com.ferris.browser.engine

import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Per-extension `chrome.storage.local` / `.sync` implementation.
 *
 * Values are stored as *raw JSON text* so objects, arrays, numbers, booleans and
 * null round-trip exactly the way they do in Chrome (the previous bridge used
 * `getString`, which threw on anything that was not a primitive). Each extension
 * gets its own file, so two extensions can no longer see each other's keys.
 *
 * Thread-safe: the JavaBridge thread (page/worker → Kotlin) calls [get]/[set],
 * while writes are persisted on IO.
 */
class ExtensionStorage(
    private val dir: File,
    private val scope: CoroutineScope,
) {
    private val cache = HashMap<String, MutableMap<String, String>>()
    private val lock = Any()

    private fun bucket(extId: String): MutableMap<String, String> = synchronized(lock) {
        cache.getOrPut(extId) {
            val m = mutableMapOf<String, String>()
            val f = File(dir, "$extId.json")
            if (f.isFile) {
                try {
                    val o = JSONObject(f.readText())
                    o.keys().forEach { k -> m[k] = o.get(k).toString() }
                } catch (_: Exception) { /* corrupt file -> start empty */ }
            }
            m
        }
    }

    /** chrome.storage.local.get(keys) -> JSON object of key -> raw value. */
    fun get(extId: String, keysJson: String?): String {
        val store = bucket(extId)
        val out = JSONObject()
        val keysRaw = keysJson?.takeIf { it.isNotBlank() && it != "null" }
        val keys: List<String> = when {
            keysRaw == null -> store.keys.toList()
            keysRaw.startsWith("[") -> try {
                val a = org.json.JSONArray(keysRaw)
                (0 until a.length()).map { a.getString(it) }
            } catch (_: Exception) { store.keys.toList() }
            keysRaw.startsWith("{") -> store.keys.toList()      // defaults object -> return everything
            else -> listOf(keysRaw.trim('"'))
        }
        for (k in keys) store[k]?.let { raw ->
            runCatching { out.put(k, JSONTokener(raw).nextValue()) }
                .onFailure { out.put(k, raw) }
        }
        return out.toString()
    }

    /** chrome.storage.local.set({k: v}). Values arrive as JSON text already. */
    fun set(extId: String, itemsJson: String) {
        val items = runCatching { JSONObject(itemsJson) }.getOrNull() ?: return
        val store = bucket(extId)
        synchronized(lock) { items.keys().forEach { k -> store[k] = items.get(k).toString() } }
        persist(extId)
    }

    fun remove(extId: String, keysJson: String) {
        val store = bucket(extId)
        val keys = runCatching { org.json.JSONArray(keysJson) }.getOrNull()
        synchronized(lock) {
            when {
                keys != null -> for (i in 0 until keys.length()) store.remove(keys.getString(i))
                else -> store.remove(keysJson.trim('"'))
            }
        }
        persist(extId)
    }

    fun clear(extId: String) {
        synchronized(lock) { bucket(extId).clear() }
        persist(extId)
    }

    /** Whole namespace as a JSON object (used by the worker `context` call). */
    fun snapshot(extId: String): String = get(extId, null)

    fun drop(extId: String) {
        synchronized(lock) { cache.remove(extId) }
        File(dir, "$extId.json").delete()
    }

    private fun persist(extId: String) {
        val copy = synchronized(lock) { HashMap(bucket(extId)) }
        scope.launch(Dispatchers.IO) {
            runCatching {
                dir.mkdirs()
                val o = JSONObject()
                copy.forEach { (k, v) ->
                    o.put(k, runCatching { JSONTokener(v).nextValue() }.getOrDefault(v))
                }
                File(dir, "$extId.json").writeText(o.toString())
            }
        }
    }
}
