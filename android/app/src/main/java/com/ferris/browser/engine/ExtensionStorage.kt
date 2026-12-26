package com.ferris.browser.engine

import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Per-extension `chrome.storage.local` / `.sync` / `.session` implementation.
 *
 * Values are stored as *raw JSON text* so objects, arrays, numbers, booleans and
 * null round-trip exactly the way they do in Chrome (the previous bridge used
 * `getString`, which threw on anything that was not a primitive). Each extension
 * gets its own file, so two extensions can no longer see each other's keys.
 *
 * The three areas are real, separate namespaces (v2.7.0): `local` and `sync`
 * persist to `<extId>.json` / `<extId>.sync.json`, while `session` lives in
 * memory only and is dropped with the process — exactly when Chrome drops it.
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

    /** Areas that persist to disk. `session` deliberately does not. */
    private val persistentAreas = setOf(AREA_LOCAL, AREA_SYNC)

    private fun cacheKey(extId: String, area: String) =
        if (area == AREA_LOCAL) extId else "$extId.$area"

    private fun fileFor(extId: String, area: String) =
        File(dir, if (area == AREA_LOCAL) "$extId.json" else "$extId.$area.json")

    private fun bucket(extId: String, area: String = AREA_LOCAL): MutableMap<String, String> = synchronized(lock) {
        cache.getOrPut(cacheKey(extId, area)) {
            val m = mutableMapOf<String, String>()
            val f = fileFor(extId, area)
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
    fun get(extId: String, keysJson: String?, area: String = AREA_LOCAL): String {
        val store = bucket(extId, area)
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
    fun set(extId: String, itemsJson: String, area: String = AREA_LOCAL) {
        val items = runCatching { JSONObject(itemsJson) }.getOrNull() ?: return
        val store = bucket(extId, area)
        synchronized(lock) { items.keys().forEach { k -> store[k] = items.get(k).toString() } }
        persist(extId, area)
    }

    fun remove(extId: String, keysJson: String, area: String = AREA_LOCAL) {
        val store = bucket(extId, area)
        val keys = runCatching { org.json.JSONArray(keysJson) }.getOrNull()
        synchronized(lock) {
            when {
                keys != null -> for (i in 0 until keys.length()) store.remove(keys.getString(i))
                else -> store.remove(keysJson.trim('"'))
            }
        }
        persist(extId, area)
    }

    fun clear(extId: String, area: String = AREA_LOCAL) {
        synchronized(lock) { bucket(extId, area).clear() }
        persist(extId, area)
    }

    /** Whole namespace as a JSON object (used by the worker `context` call). */
    fun snapshot(extId: String, area: String = AREA_LOCAL): String = get(extId, null, area)

    fun drop(extId: String) {
        synchronized(lock) {
            cache.keys.filter { it == extId || it.startsWith("$extId.") }.forEach { cache.remove(it) }
        }
        persistentAreas.forEach { runCatching { fileFor(extId, it).delete() } }
    }

    private fun persist(extId: String, area: String = AREA_LOCAL) {
        if (area !in persistentAreas) return   // session never touches disk
        val copy = synchronized(lock) { HashMap(bucket(extId, area)) }
        val target = fileFor(extId, area)
        scope.launch(Dispatchers.IO) {
            runCatching {
                dir.mkdirs()
                val o = JSONObject()
                copy.forEach { (k, v) ->
                    o.put(k, runCatching { JSONTokener(v).nextValue() }.getOrDefault(v))
                }
                target.writeText(o.toString())
            }
        }
    }

    companion object {
        const val AREA_LOCAL = "local"
        const val AREA_SYNC = "sync"
        const val AREA_SESSION = "session"

        /** Unknown/absent area names fall back to local, like Chrome does. */
        fun normaliseArea(raw: String?): String = when (raw?.trim()?.lowercase()) {
            AREA_SYNC -> AREA_SYNC
            AREA_SESSION -> AREA_SESSION
            else -> AREA_LOCAL
        }
    }
}
