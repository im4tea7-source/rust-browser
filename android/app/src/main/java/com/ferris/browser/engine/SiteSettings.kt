package com.ferris.browser.engine

import org.json.JSONObject
import java.io.File

/**
 * Per-site overrides (v2.5.0).
 *
 * Every field is nullable: `null` means "follow the global setting", so a site
 * only stores what you actually changed and global changes still flow through.
 */
data class SitePrefs(
    val jsEnabled: Boolean? = null,
    val desktopUa: Boolean? = null,
    val blockerOff: Boolean? = null,
    val httpsOnly: Boolean? = null,
    val updatedAt: Long = 0L,
) {
    val isEmpty: Boolean
        get() = jsEnabled == null && desktopUa == null && blockerOff == null && httpsOnly == null
}

/**
 * `filesDir/site-prefs.json` — a flat host → overrides map.
 *
 * Hosts are stored lowercased and without `www.`, so `www.example.com` and
 * `example.com` share one entry (what users expect when flipping a switch).
 */
class SiteSettings(private val file: File) {
    constructor(context: android.content.Context) : this(File(context.filesDir, "site-prefs.json"))

    private var cache: MutableMap<String, SitePrefs>? = null

    private fun map(): MutableMap<String, SitePrefs> {
        cache?.let { return it }
        val loaded = LinkedHashMap<String, SitePrefs>()
        if (file.isFile) {
            runCatching {
                val root = JSONObject(file.readText())
                val keys = root.keys()
                while (keys.hasNext()) {
                    val host = keys.next()
                    val o = root.optJSONObject(host) ?: continue
                    loaded[host] = SitePrefs(
                        jsEnabled = if (o.has("js") && !o.isNull("js")) o.optBoolean("js") else null,
                        desktopUa = if (o.has("desktop") && !o.isNull("desktop")) o.optBoolean("desktop") else null,
                        blockerOff = if (o.has("noBlock") && !o.isNull("noBlock")) o.optBoolean("noBlock") else null,
                        httpsOnly = if (o.has("https") && !o.isNull("https")) o.optBoolean("https") else null,
                        updatedAt = o.optLong("updatedAt", 0L),
                    )
                }
            }
        }
        cache = loaded
        return loaded
    }

    private fun persist() {
        val data = map()
        runCatching {
            val root = JSONObject()
            data.forEach { (host, p) ->
                root.put(
                    host,
                    JSONObject().apply {
                        put("js", p.jsEnabled ?: JSONObject.NULL)
                        put("desktop", p.desktopUa ?: JSONObject.NULL)
                        put("noBlock", p.blockerOff ?: JSONObject.NULL)
                        put("https", p.httpsOnly ?: JSONObject.NULL)
                        put("updatedAt", p.updatedAt)
                    },
                )
            }
            file.writeText(root.toString())
        }
    }

    /** Normalise a URL or host to the key we store. */
    fun keyFor(urlOrHost: String): String {
        var s = urlOrHost.trim().lowercase()
        s = s.substringAfter("://", s)
        s = s.substringBefore('/')
        s = s.substringBefore('?')
        s = s.substringBefore('#')
        s = s.substringAfter('@')
        s = s.substringBefore(':')
        return s.removePrefix("www.")
    }

    fun forUrl(url: String): SitePrefs = forHost(keyFor(url))

    fun forHost(host: String): SitePrefs = if (host.isEmpty()) SitePrefs() else map()[keyFor(host)] ?: SitePrefs()

    fun update(host: String, prefs: SitePrefs) {
        val key = keyFor(host)
        if (key.isEmpty()) return
        if (prefs.isEmpty) {
            map().remove(key)
        } else {
            map()[key] = prefs.copy(updatedAt = System.currentTimeMillis())
        }
        persist()
    }

    fun clear(host: String) {
        map().remove(keyFor(host))
        persist()
    }

    fun hosts(): List<String> = map().keys.toList()

    fun all(): Map<String, SitePrefs> = map().toMap()

    /** Drop entries that are empty (used after edits). */
    fun prune() {
        val m = map()
        m.entries.removeAll { it.value.isEmpty }
        persist()
    }
}
