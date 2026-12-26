package com.ferris.browser.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One restorable tab. Private tabs are intentionally never persisted. */
data class SavedTab(
    val url: String,
    val title: String,
    val startPage: Boolean,
    val pinned: Boolean,
)

data class SavedSession(val tabs: List<SavedTab>, val activeIndex: Int, val savedAt: Long)

/**
 * Session / tab restore (v2.2.0).
 *
 * Writes the tab list to `filesDir/session.json` on pause/stop and after every
 * tab change, and replays it on the next launch. Only the active tab is loaded
 * immediately — the rest stay "hibernated" until you switch to them, which is
 * what keeps cold starts fast and memory low.
 *
 * Private tabs are deliberately excluded: a private session should not survive
 * the app being closed.
 */
class SessionStore(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "session.json"))

    fun save(tabs: List<SavedTab>, activeIndex: Int) {
        if (tabs.isEmpty()) {
            file.delete()
            return
        }
        runCatching {
            val root = JSONObject()
            root.put("savedAt", System.currentTimeMillis())
            root.put("activeIndex", activeIndex)
            val arr = JSONArray()
            tabs.forEach { t ->
                arr.put(
                    JSONObject().apply {
                        put("url", t.url)
                        put("title", t.title)
                        put("startPage", t.startPage)
                        put("pinned", t.pinned)
                    },
                )
            }
            root.put("tabs", arr)
            file.writeText(root.toString())
        }
    }

    fun load(): SavedSession? {
        if (!file.isFile) return null
        return runCatching {
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("tabs") ?: return null
            val tabs = ArrayList<SavedTab>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url")
                if (url.isEmpty()) continue
                tabs.add(
                    SavedTab(
                        url = url,
                        title = o.optString("title"),
                        startPage = o.optBoolean("startPage", false),
                        pinned = o.optBoolean("pinned", false),
                    ),
                )
            }
            if (tabs.isEmpty()) return null
            SavedSession(
                tabs = tabs,
                activeIndex = root.optInt("activeIndex", 0).coerceIn(0, tabs.size - 1),
                savedAt = root.optLong("savedAt", 0L),
            )
        }.getOrNull()
    }

    fun clear() {
        file.delete()
    }
}
