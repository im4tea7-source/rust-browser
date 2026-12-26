package com.ferris.browser.engine

import com.ferris.browser.rust.FerrisNative
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Native side of `chrome.declarativeNetRequest`.
 *
 * Extensions push rule sets (dynamic + session) at us; we merge them, hand the
 * whole array to the Rust engine once, and then evaluate a single decision per
 * request from `WebViewClient.shouldInterceptRequest`. Matching itself happens
 * in Rust (`rust/src/dnr.rs`) so the per-request cost stays off the JVM heap.
 *
 * Dynamic rules are persisted per extension under `filesDir/dnr-rules/<id>.json`
 * so they survive a restart; session rules are memory-only, like Chrome's.
 */
class RequestBlocker(private val dir: File) {

    private val lock = Any()
    private val dynamic = HashMap<String, MutableList<JSONObject>>()
    private val static = HashMap<String, MutableList<JSONObject>>()
    private val session = HashMap<String, MutableList<JSONObject>>()

    private val blockedCount = AtomicInteger(0)

    /** Rules compiled from the built-in EasyList/EasyPrivacy lists (v2.4.0). */
    @Volatile
    private var filterCount = 0
    private var ruleCount = 0
    private var unsupported = 0

    /** Register how many filter-list rules the native side now holds. */
    fun noteFilterRules(count: Int) {
        filterCount = if (count > 0) count else 0
    }

    /** Active filter-list rule count, for the UI. */
    val filterRules: Int get() = filterCount

    /** Number of requests blocked since launch (shown in the Extensions sheet). */
    val blocked: Int get() = blockedCount.get()
    val rules: Int get() = ruleCount

    init {
        dir.mkdirs()
    }

    /** Load every persisted rule file and compile once. */
    fun load() {
        synchronized(lock) {
            dynamic.clear()
            dir.listFiles()?.forEach { file ->
                val extId = file.name.removeSuffix(".json")
                runCatching {
                    val root = JSONObject(file.readText())
                    val list = root.optJSONArray("dynamic") ?: JSONArray()
                    val rules = mutableListOf<JSONObject>()
                    for (i in 0 until list.length()) list.optJSONObject(i)?.let { rules.add(it) }
                    dynamic[extId] = rules
                }
            }
        }
        recompile()
    }

    // ------------------------------------------------------------------ mutation

    /** Returns the extension's dynamic rule list after the update. */
    fun updateDynamic(extId: String, add: JSONArray?, removeIds: List<Long>): List<JSONObject> {
        val result = synchronized(lock) {
            val list = dynamic.getOrPut(extId) { mutableListOf() }
            list.removeAll { it.optLong("id", -1L) in removeIds }
            var nextId = (list.maxOfOrNull { it.optLong("id", 0L) } ?: 0L) + 1L
            for (i in 0 until (add?.length() ?: 0)) {
                val rule = add?.optJSONObject(i) ?: continue
                if (rule.optLong("id", 0L) <= 0L) rule.put("id", nextId)
                nextId++
                list.add(rule)
            }
            // keep insertion order stable for getDynamicRules
            list.toList()
        }
        persist(extId)
        recompile()
        return result
    }

    fun updateSession(extId: String, add: JSONArray?, removeIds: List<Long>): List<JSONObject> {
        val result = synchronized(lock) {
            val list = session.getOrPut(extId) { mutableListOf() }
            list.removeAll { it.optLong("id", -1L) in removeIds }
            var nextId = (list.maxOfOrNull { it.optLong("id", 0L) } ?: 100_000L) + 1L
            for (i in 0 until (add?.length() ?: 0)) {
                val rule = add?.optJSONObject(i) ?: continue
                if (rule.optLong("id", 0L) <= 0L) rule.put("id", nextId)
                nextId++
                list.add(rule)
            }
            list.toList()
        }
        recompile()
        return result
    }

    fun dynamicRules(extId: String): List<JSONObject> = synchronized(lock) {
        dynamic[extId]?.toList() ?: emptyList()
    }

    fun sessionRules(extId: String): List<JSONObject> = synchronized(lock) {
        session[extId]?.toList() ?: emptyList()
    }

    /**
     * Install the `declarative_net_request.rule_resources` JSON files shipped in
     * an extension package (uBlock Lite, AdGuard MV3 and friends use these for
     * their big filter lists). Ids are offset per ruleset so they cannot collide
     * with the extension's own dynamic rules.
     */
    fun installStaticRules(extId: String, installDir: File, manifestJson: String): Int {
        val manifest = runCatching { JSONObject(manifestJson) }.getOrNull() ?: return 0
        val dnr = manifest.optJSONObject("declarative_net_request") ?: return 0
        val resources = dnr.optJSONArray("rule_resources") ?: return 0
        val list = mutableListOf<JSONObject>()
        for (i in 0 until resources.length()) {
            val res = resources.optJSONObject(i) ?: continue
            if (!res.optBoolean("enabled", true)) continue
            val path = res.optString("path")
            if (path.isBlank()) continue
            val file = File(installDir, path)
            if (!file.isFile) continue
            val arr = runCatching { JSONArray(file.readText()) }.getOrNull() ?: continue
            val offset = (i + 1).toLong() * 1_000_000L
            for (j in 0 until arr.length()) {
                val rule = arr.optJSONObject(j) ?: continue
                rule.put("id", offset + rule.optLong("id", j.toLong()))
                list.add(rule)
            }
        }
        synchronized(lock) {
            if (list.isEmpty()) static.remove(extId) else static[extId] = list
        }
        recompile()
        return list.size
    }

    /** Drop everything an extension registered (called when it is removed). */
    fun forget(extId: String) {
        synchronized(lock) {
            dynamic.remove(extId)
            session.remove(extId)
            static.remove(extId)
        }
        File(dir, "$extId.json").delete()
        recompile()
    }

    // ------------------------------------------------------------------ matching

    /** Push the merged rule set into Rust. Safe to call often; it replaces the set. */
    fun recompile(): Int {
        val merged = JSONArray()
        synchronized(lock) {
            dynamic.forEach { (extId, list) ->
                list.take(MAX_PER_EXTENSION).forEach { rule ->
                    val copy = JSONObject(rule.toString())
                    copy.put("_ext", extId)
                    merged.put(copy)
                }
            }
            static.forEach { (extId, list) ->
                list.take(MAX_RULESET_RULES).forEach { rule ->
                    val copy = JSONObject(rule.toString())
                    copy.put("_ext", extId)
                    merged.put(copy)
                }
            }
            session.forEach { (extId, list) ->
                list.take(MAX_PER_EXTENSION).forEach { rule ->
                    val copy = JSONObject(rule.toString())
                    copy.put("_ext", extId)
                    merged.put(copy)
                }
            }
        }
        val n = try {
            FerrisNative.nativeDnrSetRules(merged.toString())
        } catch (_: UnsatisfiedLinkError) {
            -1
        }
        ruleCount = if (n >= 0) n else merged.length()
        unsupported = merged.length() - ruleCount
        return ruleCount
    }

    /** `""` allow · `"block"` · `"redirect:<url>"` */
    fun decide(url: String, resourceType: String, initiator: String): String {
        if (ruleCount == 0 && filterCount == 0) return ""
        return try {
            FerrisNative.nativeDnrDecide(url, resourceType, initiator)
        } catch (_: UnsatisfiedLinkError) {
            ""
        }
    }

    fun noteBlocked() {
        blockedCount.incrementAndGet()
    }

    /** `{"rules":n,"unsupported":n}` straight from Rust. */
    fun statsJson(): String = try {
        FerrisNative.nativeDnrStats()
    } catch (_: UnsatisfiedLinkError) {
        """{"rules":$ruleCount,"unsupported":$unsupported}"""
    }

    // ------------------------------------------------------------------ internal

    private fun persist(extId: String) {
        val list = synchronized(lock) { dynamic[extId]?.toList() ?: emptyList() }
        runCatching {
            if (list.isEmpty()) {
                File(dir, "$extId.json").delete()
            } else {
                val root = JSONObject()
                val arr = JSONArray()
                list.forEach { arr.put(it) }
                root.put("dynamic", arr)
                File(dir, "$extId.json").writeText(root.toString())
            }
        }
    }

    companion object {
        /** Chrome's dynamic+session rule cap; we allow this many per extension. */
        const val MAX_PER_EXTENSION = 5000

        /** Static rulesets may be much larger than the dynamic-rule API allows. */
        const val MAX_RULESET_RULES = 250_000

        /** Header we add to blocked responses so the page/js can see it. */
        const val BLOCKED_HEADER = "x-rrf-blocked"
    }
}
