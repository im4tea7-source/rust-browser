package com.ferris.browser.engine

import android.content.Context
import android.webkit.MimeTypeMap
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.webkit.WebViewAssetLoader
import com.ferris.browser.engine.ExtensionWorkerHost.Companion.ASSET_DOMAIN
import java.net.URLDecoder
import com.ferris.browser.data.ExtensionEntity
import com.ferris.browser.rust.FerrisNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Chrome Extensions MV3 engine for Android WebView.
 *
 * Pipeline (policy in Rust, mechanics here):
 *  1. Import: user picks a .zip via SAF -> unzip to filesDir/extensions/<id>/
 *  2. Parse: manifest.json validated by Rust nativeParseManifest (MV3 only).
 *  3. Store: ExtensionEntity in Room (manifest JSON kept verbatim for Rust matching).
 *  4. Inject: on every page commit, Rust nativeInjectionsForUrl decides which
 *     content scripts/styles apply to the URL; this engine reads those files
 *     and injects them into the WebView (JS via evaluateJavascript, CSS via <style>).
 *  5. Bridge: a chrome.* polyfill (storage, runtime, tabs, scripting) is installed
 *     before content scripts so extensions can use familiar APIs.
 *  6. Popup: action.default_popup opens in a bottom-sheet WebView with the same bridge.
 *
 * Security: extension files are only ever read from the app-private directory;
 * web_accessible_resources are served via a custom scheme handler in MainActivity.
 */
class ExtensionEngine(private val context: Context) {

    fun extensionsDir(): File = File(context.filesDir, "extensions").apply { mkdirs() }

    /**
     * Extension files served over `https://appassets.androidplatform.net/ext/<id>/<path>`.
     *
     * Popups (and the MV3 workers) need a real http(s) origin: relative `<link>`
     * and `<script src>` tags, `fetch()` and module imports all fail against a
     * custom scheme or `loadDataWithBaseURL`, which is why popups rendered blank.
     */
    /** Latest extension list, pushed in by the UI layer (the loader runs off-thread). */
    @Volatile
    private var cachedExtensions: List<ExtensionEntity> = emptyList()

    fun cacheExtensions(list: List<ExtensionEntity>) { cachedExtensions = list }

    val assetLoader: WebViewAssetLoader by lazy {
        WebViewAssetLoader.Builder()
            .setDomain(ASSET_DOMAIN)
            .addPathHandler("/mv3/", WebViewAssetLoader.AssetsPathHandler(context))
            .addPathHandler("/ext/", WebViewAssetLoader.PathHandler { path -> handleExtensionPath(path) })
            .build()
    }

    /** URL for an extension resource on the asset-loader origin. */
    fun resourceUrl(ext: ExtensionEntity, relPath: String): String =
        "https://$ASSET_DOMAIN/ext/${ext.id}/${relPath.trimStart('/')}"

    fun popupUrl(ext: ExtensionEntity): String = resourceUrl(ext, ext.popupPath)

    private fun handleExtensionPath(path: String): WebResourceResponse? {
        val decoded = runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
        val slash = decoded.indexOf('/')
        if (slash <= 0) return null
        val extId = decoded.substring(0, slash)
        val rel = decoded.substring(slash + 1).ifBlank { "index.html" }
        val ext = cachedExtensions.firstOrNull { it.id == extId } ?: return null
        val base = File(ext.installDir)
        val file = File(base, rel)
        if (!file.canonicalPath.startsWith(base.canonicalPath) || !file.isFile) return null
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
        return WebResourceResponse(mime, "utf-8", FileInputStream(file))
    }

    /** Read any bundled asset (shims, store helper) with a small cache. */
    fun asset(path: String): String = assetCache.getOrPut(path) {
        runCatching {
            context.assets.open(path).bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    private val assetCache = HashMap<String, String>()

    /** chrome.* shim injected into every page (kept as an asset so it stays readable). */
    private val pageShim: String by lazy {
        runCatching {
            context.assets.open("mv3/page-shim.js").bufferedReader().use { it.readText() }
        }.getOrDefault(ChromePolyfillFallback)
    }

    /** Unzip an extension .zip (SAF InputStream) and register it. Returns the entity. */
    suspend fun importZip(input: FileInputStream, displayName: String): ExtensionEntity =
        withContext(Dispatchers.IO) {
            val tmpDir = File(extensionsDir(), "import-${System.currentTimeMillis()}").apply { mkdirs() }
            unzip(input, tmpDir)
            val manifestFile = findManifest(tmpDir)
                ?: throw IllegalArgumentException("No manifest.json found in $displayName")
            val manifestJson = manifestFile.readText()
            val parsed = try { FerrisNative.nativeParseManifest(manifestJson) } catch (_: UnsatisfiedLinkError) {
                // Fallback parse for JVM tests
                val o = JSONObject(manifestJson)
                """{"name":"${o.optString("name","Extension")}","version":"${o.optString("version","1.0")}","description":"${o.optString("description","")}","permissions":[],"host_permissions":[],"content_scripts":${o.optJSONArray("content_scripts")?.length() ?: 0},"has_popup":"","service_worker":""}"""
            }
            if (parsed.startsWith("ERROR:")) throw IllegalArgumentException(parsed.removePrefix("ERROR: ").trim())
            val meta = JSONObject(parsed)
            val manifestObj = JSONObject(manifestJson)
            val id = "ext-" + Integer.toUnsignedString(manifestJson.hashCode(), 36) + "-" + System.currentTimeMillis().toString(36)
            val dest = File(extensionsDir(), id).apply { mkdirs() }
            tmpDir.copyRecursively(dest, overwrite = true)
            tmpDir.deleteRecursively()
            val action = manifestObj.optJSONObject("action")
            val background = manifestObj.optJSONObject("background")
            val perms = JSONArray()
            manifestObj.optJSONArray("permissions")?.let { for (i in 0 until it.length()) perms.put(it.getString(i)) }
            manifestObj.optJSONArray("host_permissions")?.let { for (i in 0 until it.length()) perms.put(it.getString(i)) }
            ExtensionEntity(
                id = id,
                name = meta.optString("name", manifestObj.optString("name", "Extension")),
                version = meta.optString("version", manifestObj.optString("version", "1.0")),
                description = meta.optString("description", manifestObj.optString("description", "")),
                manifestJson = manifestJson,
                installDir = dest.absolutePath,
                enabled = true,
                permissionsJson = perms.toString(),
                popupPath = action?.optString("default_popup", "") ?: "",
                serviceWorkerPath = background?.optString("service_worker", "") ?: "",
            )
        }

    private fun unzip(input: FileInputStream, dest: File) {
        ZipInputStream(input).use { zin ->
            var entry: ZipEntry? = zin.nextEntry
            while (entry != null) {
                val outFile = File(dest, entry.name)
                // Zip-slip guard
                if (!outFile.canonicalPath.startsWith(dest.canonicalPath)) {
                    zin.closeEntry(); entry = zin.nextEntry; continue
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { out -> zin.copyTo(out) }
                }
                zin.closeEntry()
                entry = zin.nextEntry
            }
        }
    }

    private fun findManifest(dir: File): File? {
        return dir.walkTopDown().firstOrNull { it.isFile && it.name.equals("manifest.json", ignoreCase = true) }
    }

    /** Build the manifests JSON array Rust expects: [{id, manifest}, ...] for enabled extensions. */
    fun manifestsJson(extensions: List<ExtensionEntity>): String {
        val arr = JSONArray()
        for (e in extensions.filter { it.enabled }) {
            val item = JSONObject()
            item.put("id", e.id)
            item.put("manifest", JSONObject(e.manifestJson))
            arr.put(item)
        }
        return arr.toString()
    }

    /** Current content-script bundle, fetched by the document-start dispatcher. */
    @Volatile
    var contentBundle: String = ""

    /** The chrome.* shim injected into pages (content scripts and popups). */
    fun pageShimCode(): String = pageShim

    /**
     * Document-start bundle for the given extension list; "" when nothing matches.
     * Registered on every WebView by [WebViewPool.setContentScriptBundle].
     */
    fun contentScriptBundle(extensions: List<com.ferris.browser.data.ExtensionEntity>): String =
        ContentScriptBundle.build(extensions, pageShim)

    /** Inject matching content scripts/styles for [url] into [webView]. Called on page commit. */
    fun injectForUrl(webView: WebView, url: String, extensions: List<ExtensionEntity>, extensionId: String? = null) {
        if (url.isBlank() || url.startsWith("about:") || url.startsWith("data:")) return
        val manifests = manifestsJson(extensions)
        val injectionsJson = try { FerrisNative.nativeInjectionsForUrl(manifests, url) } catch (_: UnsatisfiedLinkError) { "[]" }
        val arr = try { JSONArray(injectionsJson) } catch (_: Exception) { JSONArray() }
        // Install the chrome.* shim first (once per page); it reads
        // window.__ferrisExtId lazily, so it is safe to inject before any script.
        webView.evaluateJavascript(pageShim, null)
        for (i in 0 until arr.length()) {
            val inj = arr.getJSONObject(i)
            val extId = inj.optString("extension_id")
            val ext = extensions.firstOrNull { it.id == extId } ?: continue
            val base = File(ext.installDir)
            // CSS first (document_start semantics approximated by injecting immediately)
            val cssFiles = inj.optJSONArray("js_files") // placeholder to keep lint quiet
            val cssArr = inj.optJSONArray("css_files")
            if (cssArr != null) {
                for (j in 0 until cssArr.length()) {
                    val cssText = readExtFile(base, cssArr.getString(j)) ?: continue
                    val js = "var s=document.createElement('style');s.textContent=${JSONObject.quote(cssText)};document.head.appendChild(s);"
                    webView.evaluateJavascript(js, null)
                }
            }
            val jsArr = inj.optJSONArray("js_files")
            if (jsArr != null) {
                for (j in 0 until jsArr.length()) {
                    val jsText = readExtFile(base, jsArr.getString(j)) ?: continue
                    // Wrap with extension id for debugging / storage scoping.
                    val wrapped = "(function(){window.__ferrisExtId=${JSONObject.quote(extId)};\n$jsText\n})();"
                    webView.evaluateJavascript(wrapped, null)
                }
            }
            @Suppress("UNUSED_EXPRESSION") cssFiles
        }
    }

    private fun readExtFile(base: File, rel: String): String? {
        val clean = rel.trimStart('/')
        val f = File(base, clean)
        if (!f.canonicalPath.startsWith(base.canonicalPath) || !f.isFile) return null
        return try { f.readText() } catch (_: Exception) { null }
    }

    /** Read a web-accessible resource for the custom scheme handler. */
    fun readResource(extensionId: String, path: String, extensions: List<ExtensionEntity>): String? {
        val ext = extensions.firstOrNull { it.id == extensionId } ?: return null
        return readExtFile(File(ext.installDir), path)
    }

    companion object {
        /**
         * Fallback used only if assets/mv3/page-shim.js cannot be read.
         * Minimal chrome.* polyfill backed by the native bridge (ChromeBridge).
         * Supports: storage.local/sync (in-memory + DataStore-backed via bridge),
         * runtime.getURL / sendMessage / onMessage, tabs.query, scripting.executeScript (basic).
         */
        val ChromePolyfillFallback: String = """
        (function(){
          if (window.chrome && window.chrome.__ferris) return;
          var extId = window.__ferrisExtId || 'unknown';
          function bridge(method, payload){ return window.FerrisBridge && window.FerrisBridge.call(method, JSON.stringify(payload||{})); }
          window.chrome = window.chrome || {};
          window.chrome.__ferris = true;
          window.chrome.runtime = {
            id: extId,
            getURL: function(p){ return 'ferris-extension://' + extId + '/' + String(p).replace(/^\//,''); },
            sendMessage: function(a,b,cb){ var r = bridge('runtime.sendMessage', {to:a, data:b}); if(cb) cb(r); return r; },
            onMessage: { addListener: function(fn){ window.__ferrisOnMessage = fn; } },
            getManifest: function(){ return JSON.parse(bridge('runtime.getManifest', {}) || '{}'); }
          };
          window.chrome.storage = {
            local: {
              get: function(k, cb){ var r = JSON.parse(bridge('storage.local.get', {keys:k}) || '{}'); if(cb) cb(r); return r; },
              set: function(o, cb){ bridge('storage.local.set', {items:o}); if(cb) cb(); },
              remove: function(k, cb){ bridge('storage.local.remove', {keys:k}); if(cb) cb(); },
              clear: function(cb){ bridge('storage.local.clear', {}); if(cb) cb(); }
            },
            sync: {
              get: function(k, cb){ var r = JSON.parse(bridge('storage.sync.get', {keys:k}) || '{}'); if(cb) cb(r); return r; },
              set: function(o, cb){ bridge('storage.sync.set', {items:o}); if(cb) cb(); }
            }
          };
          window.chrome.tabs = {
            query: function(q, cb){ var r = JSON.parse(bridge('tabs.query', q||{}) || '[]'); if(cb) cb(r); return r; },
            getCurrent: function(cb){ var r = JSON.parse(bridge('tabs.getCurrent', {}) || '{}'); if(cb) cb(r); return r; }
          };
          window.chrome.scripting = {
            executeScript: function(opts, cb){ var r = bridge('scripting.executeScript', opts||{}); if(cb) cb(r); }
          };
          window.chrome.action = { onClicked: { addListener: function(fn){ window.__ferrisActionClicked = fn; } } };
          // Firefox-style alias
          window.browser = window.chrome;
        })();
        """.trimIndent()
    }
}
