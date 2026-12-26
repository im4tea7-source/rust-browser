package com.ferris.browser.engine

import android.content.Context
import com.ferris.browser.rust.FerrisNative
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Where the active list came from. */
enum class FilterSource { BUNDLED, DOWNLOADED }

data class FilterStatus(
    val enabled: Boolean,
    val networkRules: Int,
    val cosmeticRules: Int,
    val skipped: Int,
    val source: FilterSource,
    val updatedAt: Long,
    val cosmeticCss: String,
)

/**
 * Real EasyList / EasyPrivacy support (v2.4.0).
 *
 * The lists are Adblock-Plus syntax text. `rust/src/easylist.rs` translates them
 * into the very same rule objects `chrome.declarativeNetRequest` produces, so the
 * Rust matcher stays the single hot path. Compiled rules are installed as the
 * *base* layer: extension rules (and extension `allow` rules) still outrank them.
 *
 * A curated subset ships in `assets/filters/easylist-mini.txt`; the full list can
 * be pulled over the network from Settings → Update filter lists and is cached in
 * `filesDir/filters/`.
 */
object FilterLists {
    private const val ASSET = "filters/easylist-mini.txt"
    private const val DEFAULT_URL = "https://easylist.to/easylist/easylist.txt"
    private const val MAX_BYTES = 12 * 1024 * 1024

    /** Cosmetic CSS for this session, injected on every page load. */
    @Volatile
    var cosmeticCss: String = ""
        private set

    @Volatile
    var status: FilterStatus = FilterStatus(false, 0, 0, 0, FilterSource.BUNDLED, 0L, "")
        private set

    private fun dir(context: Context) = File(context.filesDir, "filters").apply { mkdirs() }
    private fun cacheFile(context: Context) = File(dir(context), "active.txt")
    private fun metaFile(context: Context) = File(dir(context), "meta.json")

    /** Install the list (cached full list if present, else the bundled subset). */
    fun load(context: Context, enabled: Boolean): FilterStatus {
        if (!enabled) {
            install("[]")
            cosmeticCss = ""
            status = status.copy(enabled = false, networkRules = 0, cosmeticRules = 0)
            return status
        }
        val cached = cacheFile(context)
        val text = when {
            cached.isFile && cached.length() > 0 -> runCatching { cached.readText() }.getOrNull()
            else -> bundled(context)
        }
        if (text.isNullOrEmpty()) return status
        val source = if (cached.isFile && cached.length() > 0) FilterSource.DOWNLOADED else FilterSource.BUNDLED
        val updatedAt = runCatching {
            JSONObject(metaFile(context).readText()).optLong("updatedAt")
        }.getOrDefault(0L)
        return compile(text, enabled = true, source = source, updatedAt = updatedAt)
    }

    fun bundled(context: Context): String = runCatching {
        context.assets.open(ASSET).bufferedReader().use { it.readText() }
    }.getOrDefault("")

    /** Parse + install one list text. Returns the new status. */
    fun compile(text: String, enabled: Boolean = true, source: FilterSource, updatedAt: Long): FilterStatus {
        val parsed = try {
            JSONObject(FerrisNative.nativeFilterParse(text))
        } catch (_: UnsatisfiedLinkError) {
            JSONObject()
        } catch (_: Exception) {
            JSONObject()
        }
        val rulesJson = parsed.optJSONArray("rules")?.toString() ?: "[]"
        val network = install(rulesJson)
        val cosmetic = parsed.optInt("cosmetic", 0)
        val skipped = parsed.optInt("skipped", 0)
        cosmeticCss = try {
            FerrisNative.nativeFilterCosmetic(text)
        } catch (_: Throwable) {
            ""
        }
        status = FilterStatus(
            enabled = enabled,
            networkRules = network,
            cosmeticRules = cosmetic,
            skipped = skipped,
            source = source,
            updatedAt = updatedAt,
            cosmeticCss = cosmeticCss,
        )
        return status
    }

    private fun install(rulesJson: String): Int = try {
        FerrisNative.nativeDnrSetFilters(rulesJson)
    } catch (_: UnsatisfiedLinkError) {
        -1
    }

    /**
     * Fetch a list over the network, cache it and compile it.
     * Returns a human message for the UI (never throws).
     */
    fun update(context: Context, url: String = DEFAULT_URL): String {
        return try {
            val body = download(url)
            if (body.length < 1000) return "List looks empty (${body.length} bytes) — kept the old one"
            val cached = cacheFile(context)
            cached.writeText(body)
            val meta = JSONObject().apply {
                put("sourceUrl", url)
                put("updatedAt", System.currentTimeMillis())
                put("bytes", body.length)
            }
            metaFile(context).writeText(meta.toString())
            val st = compile(body, enabled = true, source = FilterSource.DOWNLOADED, updatedAt = System.currentTimeMillis())
            if (st.networkRules <= 0) {
                cached.delete()
                "List parsed 0 rules — kept the bundled subset"
            } else {
                "Updated: ${st.networkRules} network + ${st.cosmeticRules} cosmetic filters"
            }
        } catch (e: Exception) {
            "Update failed: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun download(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "RRF-Browser/2.4 (+filterlist)")
        conn.setRequestProperty("Accept", "text/plain,*/*")
        try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${conn.responseCode}")
            }
            val out = StringBuilder()
            conn.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    out.append(line).append('\n')
                    if (out.length > MAX_BYTES) break
                }
            }
            return out.toString()
        } finally {
            conn.disconnect()
        }
    }

    fun reset(context: Context): FilterStatus {
        cacheFile(context).delete()
        metaFile(context).delete()
        return load(context, enabled = true)
    }
}
