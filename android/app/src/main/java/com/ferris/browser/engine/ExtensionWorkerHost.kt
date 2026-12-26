package com.ferris.browser.engine

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.MimeTypeMap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import com.ferris.browser.data.ExtensionEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder

/** Minimal tab description handed to extensions (chrome.tabs.Tab subset). */
data class TabInfo(val id: Long, val url: String, val title: String, val active: Boolean)

/** One `chrome.contextMenus.create` entry, surfaced in the browser's page menu. */
data class ContextMenuItem(
    val key: String,          // "<extId>|<menuItemId>"
    val menuItemId: String,
    val extId: String,
    val title: String,
    val contexts: List<String>,
    val parentId: String,
    val enabled: Boolean,
)

/**
 * MV3 `background.service_worker` runtime.
 *
 * Each enabled extension whose manifest declares `background.service_worker`
 * gets a hidden, 1dp WebView running a lightweight Chrome-API shim
 * (`assets/mv3/mv3-shim.js`) plus the extension's own worker script. The shim
 * exposes runtime / storage / tabs / alarms / action / scripting and talks to
 * Kotlin through two JavascriptInterfaces:
 *
 *   RRFWorker.call(method, json) -> String   synchronous (context, storage)
 *   RRFWorker.post(json)                     asynchronous (messages, alarms, tabs)
 *
 * Message routing forms a real bus across contexts:
 *
 *   page  --runtime.sendMessage-->  Kotlin  --__rrfWorkerDispatch--> worker
 *   page  <--__rrfChromeResolve--   Kotlin  <----reply (post)------  worker
 *   worker --tabs.sendMessage-->    Kotlin  --__rrfChromeDispatch--> page
 *   worker <--__rrfWorkerResolve--  Kotlin  <---tabs.reply----------  page
 *
 * Workers live as long as the activity; `sync()` reconciles them whenever the
 * installed-extension list changes. (Real Chrome terminates idle workers and
 * cold-starts them on an event — we keep one warm per extension instead, which
 * is simpler and costs ~1 MB each.)
 */
class ExtensionWorkerHost(
    private val context: Context,
    val storage: ExtensionStorage,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val workers = LinkedHashMap<String, WebView>()
    private var container: android.widget.FrameLayout? = null
    private val pending = HashMap<String, (String?) -> Unit>()
    private val alarms = HashMap<String, Runnable>()
    private val contextMenus = LinkedHashMap<String, ContextMenuItem>()

    /** Live `chrome.runtime.connect` channels: page context <-> extension worker. */
    private class Port(
        val id: String,
        val extId: String,
        val name: String,
        val worker: WebView,
        var page: WebView?,
    )

    private val ports = LinkedHashMap<String, Port>()
    private var portSeq = 0
    private var seq = 0

    /** Supplied by the activity. */
    var extensionsProvider: () -> List<ExtensionEntity> = { emptyList() }
    var tabsProvider: () -> List<TabInfo> = { emptyList() }
    var onBadge: ((extId: String, text: String) -> Unit)? = null
    var tabDispatcher: ((tabId: Long, reqId: String, json: String) -> Boolean)? = null
    var tabOpener: ((url: String) -> Unit)? = null
    var tabNavigator: ((tabId: Long, url: String) -> Unit)? = null
    var codeInjector: ((tabId: Long, code: String) -> Unit)? = null
    var tabCloser: ((Long) -> Unit)? = null
    var tabReloader: ((Long, Boolean) -> Unit)? = null
    var tabDuplicator: ((Long) -> Unit)? = null
    var tabActivator: ((Long) -> Unit)? = null
    var blocker: RequestBlocker? = null

    /** Supplies the page-context WebViews (content scripts, popups) for port fan-out. */
    var pageViewsProvider: () -> List<WebView> = { emptyList() }

    /** Extensions that registered a `chrome.webRequest` listener (observational). */
    private val requestObservers = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    val wantsRequestEvents: Boolean get() = requestObservers.isNotEmpty()
    var onLog: ((String, String) -> Unit)? = null

    // ------------------------------------------------------------------ setup
    fun attachTo(parent: ViewGroup) {
        if (container != null) return
        val frame = android.widget.FrameLayout(context)
        container = frame
        parent.addView(frame, ViewGroup.LayoutParams(1, 1))
    }

    /** Start/stop workers so they match the currently installed extension set. */
    fun sync(extensions: List<ExtensionEntity>) {
        // Static declarativeNetRequest rulesets (rule_resources) load before any
        // request can be made, so an ad blocker is armed the moment it is enabled.
        extensions.filter { it.enabled }.forEach { ext ->
            blocker?.installStaticRules(ext.id, java.io.File(ext.installDir), ext.manifestJson)
        }
        extensions.filter { !it.enabled }.forEach { ext -> blocker?.forget(ext.id) }

        handler.post {
            val wanted = extensions.filter { it.enabled && it.serviceWorkerPath.isNotBlank() }
            val ids = wanted.map { it.id }.toSet()
            workers.keys.toList().forEach { id -> if (id !in ids) stopWorker(id) }
            wanted.forEach { ext -> if (workers[ext.id] == null) startWorker(ext) }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startWorker(ext: ExtensionEntity) {
        val wv = WebView(context)
        wv.setBackgroundColor(0x00000000)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.allowFileAccess = false
        wv.settings.allowContentAccess = false
        wv.settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE

        val loader = WebViewAssetLoader.Builder()
            .setDomain(ASSET_DOMAIN)
            .addPathHandler("/mv3/", WebViewAssetLoader.AssetsPathHandler(context))
            .addPathHandler("/ext/", ExtensionPathHandler())
            .build()

        wv.webViewClient = object : WebViewClientCompat() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                onLog?.invoke(ext.id, "[sw] ${msg.message()} (${msg.lineNumber()})")
                return true
            }
        }
        wv.addJavascriptInterface(WorkerBridge(this, ext.id, wv), "RRFWorker")
        container?.addView(wv, ViewGroup.LayoutParams(1, 1))
        workers[ext.id] = wv
        wv.loadUrl("https://$ASSET_DOMAIN/mv3/worker.html?ext=${ext.id}")
        onLog?.invoke(ext.id, "service worker started")
    }

    /** Drop every trace of an extension: worker, webRequest subscription, DNR rules. */
    fun forgetExtension(extId: String) {
        synchronized(requestObservers) { requestObservers.remove(extId) }
        blocker?.forget(extId)
        handler.post { stopWorker(extId) }
    }

    private fun dropPortsOf(extId: String) {
        val dead = synchronized(ports) {
            ports.values.filter { it.extId == extId }.map { it.id }
        }
        dead.forEach { id ->
            val port = synchronized(ports) { ports.remove(id) }
            port?.page?.post {
                port.page?.evaluateJavascript(
                    "window.__rrfPortDisconnect && window.__rrfPortDisconnect(" +
                        "${JSONObject.quote(id)});",
                    null,
                )
            }
        }
    }

    private fun stopWorker(extId: String) {
        dropPortsOf(extId)
        workers.remove(extId)?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.loadUrl("about:blank")
            wv.destroy()
        }
        alarms.keys.filter { it.startsWith("$extId/") }.forEach { k ->
            alarms.remove(k)?.let { handler.removeCallbacks(it) }
        }
        pending.keys.filter { it.startsWith(extId + "-") }.forEach { pending.remove(it) }
        onLog?.invoke(extId, "service worker stopped")
    }

    fun stopAll() {
        handler.post {
            workers.keys.toList().forEach { stopWorker(it) }
            pending.clear()
            alarms.values.forEach { handler.removeCallbacks(it) }
            alarms.clear()
        }
    }

    // ------------------------------------------------- worker -> kotlin (sync)
    /** `RRFWorker.call("context")` — who am I, and is this an install or a start? */
    fun contextJson(extId: String): String {
        val ext = extensionsProvider().firstOrNull { it.id == extId }
        val prefs = context.getSharedPreferences("ext-runtime", Context.MODE_PRIVATE)
        val seenKey = "version:$extId"
        val seen = prefs.getString(seenKey, null)
        val version = ext?.version ?: "0"
        val event = if (seen != version) "installed" else "startup"
        if (seen != version) prefs.edit().putString(seenKey, version).apply()
        val manifest = try { JSONObject(ext?.manifestJson ?: "{}") } catch (_: Exception) { JSONObject() }
        val bg = manifest.optJSONObject("background")
        return JSONObject().apply {
            put("extId", extId)
            put("name", ext?.name ?: "")
            put("version", version)
            put("event", event)
            put("serviceWorker", ext?.serviceWorkerPath ?: "")
            put("swType", bg?.optString("type", "classic") ?: "classic")
            put("manifest", manifest)
            put("tabs", tabsJson())
        }.toString()
    }

    // ---------------------------------------------- page -> worker messaging
    /** Route a `chrome.runtime.sendMessage` from a page into the worker. */
    fun deliverToWorker(extId: String, dataJson: String, onReply: (String?) -> Unit): Boolean {
        val wv = workers[extId] ?: return false
        val reqId = "$extId-${seq++}"
        pending[reqId] = onReply
        handler.post {
            wv.evaluateJavascript(
                "window.__rrfWorkerDispatch && window.__rrfWorkerDispatch(${JSONObject.quote(reqId)}, ${JSONObject.quote(dataJson)});",
                null,
            )
        }
        // Safety net: never leave a page promise hanging if the worker dies.
        handler.postDelayed({ pending.remove(reqId)?.invoke("null") }, 15_000)
        return true
    }

    /** A page answered a worker's `tabs.sendMessage`. */
    fun onTabReply(reqId: String?, dataJson: String?) {
        if (reqId.isNullOrBlank()) return
        pending.remove(reqId)?.invoke(dataJson ?: "null")
    }

    // ---------------------------------------------- worker -> kotlin (async)
    internal fun onWorkerPost(extId: String, wv: WebView, payloadJson: String) {
        val p = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return
        handler.post {
            when (p.optString("kind")) {
                "reply" -> pending.remove(p.optString("id"))?.invoke(p.optString("result", "null"))

                "tabs.query" -> {
                    val id = p.optString("id")
                    val q = p.optJSONObject("query") ?: JSONObject()
                    val tabs = tabsProvider()
                    val filtered = when {
                        q.has("active") && q.optBoolean("active") -> tabs.filter { it.active }
                        q.has("url") -> tabs.filter { it.url.contains(q.optString("url")) }
                        else -> tabs
                    }
                    wv.evaluateJavascript(resolveJs(id, tabsArray(filtered).toString()), null)
                }

                "tabs.sendMessage" -> {
                    val reqId = p.optString("id")
                    val tabId = p.optLong("tabId", -1L)
                    val data = p.opt("data")?.toString() ?: "null"
                    val dispatched = tabDispatcher?.invoke(tabId, reqId, data) ?: false
                    if (dispatched) {
                        pending[reqId] = { reply -> resolveInWorker(wv, reqId, reply) }
                        handler.postDelayed({ pending.remove(reqId)?.invoke("null") }, 15_000)
                    } else {
                        resolveInWorker(wv, reqId, "null")
                    }
                }

                "tabs.create" -> {
                    val url = p.optString("url")
                    tabOpener?.invoke(url)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "{}"), null)
                }

                "tabs.update" -> {
                    val tabId = p.optLong("tabId", -1L)
                    val target = if (tabId < 0) tabsProvider().firstOrNull { it.active }?.id ?: -1L else tabId
                    val url = p.optString("url")
                    if (url.isNotBlank() && target > 0) tabNavigator?.invoke(target, url)
                    if (p.optBoolean("active", false) && target > 0) tabActivator?.invoke(target)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "{}"), null)
                }

                "tabs.remove" -> {
                    val ids = p.optJSONArray("tabIds")
                    if (ids != null) {
                        for (i in 0 until ids.length()) tabCloser?.invoke(ids.getLong(i))
                    }
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "tabs.reload" -> {
                    val tabId = p.optLong("tabId", -1L)
                    val target = if (tabId < 0) tabsProvider().firstOrNull { it.active }?.id ?: -1L else tabId
                    if (target > 0) tabReloader?.invoke(target, p.optBoolean("bypassCache", false))
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "{}"), null)
                }

                "tabs.duplicate" -> {
                    val tabId = p.optLong("tabId", -1L)
                    if (tabId > 0) tabDuplicator?.invoke(tabId)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "{}"), null)
                }

                "contextMenus.create" -> {
                    val menuId = p.optString("id")
                    if (menuId.isNotEmpty()) {
                        val contexts = ArrayList<String>()
                        p.optJSONArray("contexts")?.let { a ->
                            for (i in 0 until a.length()) contexts.add(a.optString(i))
                        }
                        val item = ContextMenuItem(
                            key = "$extId|$menuId",
                            menuItemId = menuId,
                            extId = extId,
                            title = p.optString("title").ifBlank { menuId },
                            contexts = contexts.ifEmpty { listOf("page") },
                            parentId = p.optString("parentId"),
                            enabled = p.optBoolean("enabled", true),
                        )
                        contextMenus[item.key] = item
                        onLog?.invoke(extId, "contextMenus.create ${item.title}")
                    }
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "contextMenus.update" -> {
                    val item = contextMenus["$extId|${p.optString("id")}"]
                    val changes = p.optJSONObject("changes")
                    if (item != null && changes != null) {
                        contextMenus[item.key] = item.copy(
                            title = changes.optString("title", item.title),
                            enabled = changes.optBoolean("enabled", item.enabled),
                        )
                    }
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "contextMenus.remove" -> {
                    contextMenus.remove("$extId|${p.optString("id")}")
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "contextMenus.removeAll" -> {
                    contextMenus.keys.filter { it.startsWith("$extId|") }.forEach { contextMenus.remove(it) }
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "declarativeNetRequest.updateDynamicRules" -> {
                    val ids = ArrayList<Long>()
                    p.optJSONArray("removeRuleIds")?.let { a ->
                        for (i in 0 until a.length()) ids.add(a.optLong(i))
                    }
                    blocker?.updateDynamic(extId, p.optJSONArray("addRules"), ids)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "declarativeNetRequest.updateSessionRules" -> {
                    val ids = ArrayList<Long>()
                    p.optJSONArray("removeRuleIds")?.let { a ->
                        for (i in 0 until a.length()) ids.add(a.optLong(i))
                    }
                    blocker?.updateSession(extId, p.optJSONArray("addRules"), ids)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "declarativeNetRequest.getDynamicRules" -> {
                    val arr = JSONArray()
                    blocker?.dynamicRules(extId)?.forEach { arr.put(it) }
                    wv.evaluateJavascript(resolveJs(p.optString("id"), arr.toString()), null)
                }

                "declarativeNetRequest.getSessionRules" -> {
                    val arr = JSONArray()
                    blocker?.sessionRules(extId)?.forEach { arr.put(it) }
                    wv.evaluateJavascript(resolveJs(p.optString("id"), arr.toString()), null)
                }

                "port.post" -> {
                    val portId = p.optString("portId")
                    val data = p.optString("data", "null")
                    val port = ports[portId]
                    val pageView = port?.page
                    if (pageView != null) {
                        pageView.post {
                            pageView.evaluateJavascript(
                                "window.__rrfPortMessage && window.__rrfPortMessage(" +
                                    "${JSONObject.quote(portId)}, ${JSONObject.quote(data)});",
                                null,
                            )
                        }
                    } else {
                        // worker-initiated port: fan out to this extension's page contexts
                        pageViewsOf(extId).forEach { view ->
                            view.post {
                                view.evaluateJavascript(
                                    "window.__rrfPortMessage && window.__rrfPortMessage(" +
                                        "${JSONObject.quote(portId)}, ${JSONObject.quote(data)});",
                                    null,
                                )
                            }
                        }
                    }
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "port.openWorker" -> {
                    val portId = p.optString("portId").ifBlank { "w" + (++portSeq) }
                    ports[portId] = Port(portId, extId, p.optString("name"), wv, null)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), JSONObject.quote(portId)), null)
                }

                "port.disconnect" -> {
                    val portId = p.optString("portId")
                    val port = ports.remove(portId)
                    port?.page?.post {
                        port.page?.evaluateJavascript(
                            "window.__rrfPortDisconnect && window.__rrfPortDisconnect(" +
                                "${JSONObject.quote(portId)});",
                            null,
                        )
                    }
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "webRequest.subscribe" -> {
                    requestObservers.add(extId)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "scripting.executeScript" -> {
                    val tabId = p.optLong("tabId", -1L)
                    val code = p.optString("code")
                    if (code.isNotBlank()) codeInjector?.invoke(tabId, code)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), """{"ok":true}"""), null)
                }

                "action.setBadgeText", "action.setTitle" -> {
                    val text = p.optString("text")
                    onBadge?.invoke(extId, text)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "alarms.create" -> {
                    val name = p.optString("name", "")
                    val delayMs = (p.optDouble("delayInMinutes", 0.0) * 60_000).toLong()
                    val periodMs = (p.optDouble("periodInMinutes", 0.0) * 60_000).toLong()
                    scheduleAlarm(extId, name, delayMs, periodMs)
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }

                "alarms.clear" -> {
                    val key = "$extId/${p.optString("name", "")}"
                    alarms.remove(key)?.let { handler.removeCallbacks(it) }
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "true"), null)
                }

                "log" -> onLog?.invoke(extId, p.optString("message"))

                else -> {
                    // unknown op: resolve so the JS promise never hangs
                    wv.evaluateJavascript(resolveJs(p.optString("id"), "null"), null)
                }
            }
        }
    }

    private fun resolveJs(id: String, json: String): String =
        "window.__rrfWorkerResolve && window.__rrfWorkerResolve(${JSONObject.quote(id)}, ${JSONObject.quote(json)});"

    private fun resolveInWorker(wv: WebView, id: String, json: String?) {
        wv.post { wv.evaluateJavascript(resolveJs(id, json ?: "null"), null) }
    }

    private fun scheduleAlarm(extId: String, name: String, delayMs: Long, periodMs: Long) {
        val key = "$extId/$name"
        alarms.remove(key)?.let { handler.removeCallbacks(it) }
        if (delayMs <= 0 && periodMs <= 0) return
        lateinit var runnable: Runnable
        runnable = Runnable {
            workers[extId]?.evaluateJavascript(
                "window.__rrfWorkerAlarm && window.__rrfWorkerAlarm(${JSONObject.quote(name)});", null,
            )
            if (periodMs > 0) handler.postDelayed(runnable, periodMs)
        }
        alarms[key] = runnable
        handler.postDelayed(runnable, if (delayMs > 0) delayMs else periodMs)
    }

    // ------------------------------------------------------------ tab events
    fun notifyTabUpdated(tabId: Long, url: String, title: String) {
        val payload = JSONObject().apply { put("id", tabId); put("url", url); put("title", title) }
        broadcast("__rrfWorkerTabUpdated", payload.toString())
    }

    fun notifyTabActivated(tabId: Long, url: String) {
        val payload = JSONObject().apply { put("id", tabId); put("url", url) }
        broadcast("__rrfWorkerTabActivated", payload.toString())
    }

    private fun broadcast(fn: String, json: String) {
        handler.post {
            workers.values.forEach { wv ->
                wv.evaluateJavascript("window.$fn && window.$fn(${JSONObject.quote(json)});", null)
            }
        }
    }

    // ------------------------------------------------------------------ ports
    /** Page content script called `chrome.runtime.connect`: open the channel. */
    fun openPort(extId: String, pageWv: WebView, name: String, senderJson: String): String {
        val portId = "p" + (++portSeq) + "-" + System.currentTimeMillis().toString(36)
        val workerWv = workers[extId]
        if (workerWv == null) return ""
        synchronized(ports) { ports[portId] = Port(portId, extId, name, workerWv, pageWv) }
        handler.post {
            workerWv.evaluateJavascript(
                "window.__rrfWorkerPortConnect && window.__rrfWorkerPortConnect(" +
                    "${JSONObject.quote(portId)}, ${JSONObject.quote(name)}, " +
                    "${JSONObject.quote(senderJson)});",
                null,
            )
        }
        return portId
    }

    /** Page side `port.postMessage`. */
    fun postFromPage(portId: String, data: String) {
        val port = synchronized(ports) { ports[portId] } ?: return
        handler.post {
            port.worker.evaluateJavascript(
                "window.__rrfWorkerPortMessage && window.__rrfWorkerPortMessage(" +
                    "${JSONObject.quote(portId)}, ${JSONObject.quote(data)});",
                null,
            )
        }
    }

    /** Page side `port.disconnect`. */
    fun closePortFromPage(portId: String) {
        val port = synchronized(ports) { ports.remove(portId) } ?: return
        handler.post {
            port.worker.evaluateJavascript(
                "window.__rrfWorkerPortDisconnect && window.__rrfWorkerPortDisconnect(" +
                    "${JSONObject.quote(portId)});",
                null,
            )
        }
    }

    fun openPortCount(): Int = synchronized(ports) { ports.size }

    /** Every WebView that hosts page contexts of this extension (content scripts / popup). */
    private fun pageViewsOf(extId: String): List<WebView> =
        try { pageViewsProvider() } catch (_: Exception) { emptyList() }

    // ----------------------------------------------------- context menus / nav
    /** Items an extension registered for this hit-test context (page/link/image/selection). */
    fun menuItemsFor(contexts: Set<String>): List<ContextMenuItem> =
        contextMenus.values.filter { item ->
            item.enabled && item.parentId.isBlank() &&
                item.contexts.any { it == "all" || it in contexts }
        }

    /** Dispatch `chrome.contextMenus.onClicked` to the extension that created the item. */
    fun fireContextMenuClick(item: ContextMenuItem, info: JSONObject) {
        val wv = workers[item.extId] ?: return
        val payload = JSONObject(info.toString()).apply { put("menuItemId", item.menuItemId) }
        handler.post {
            wv.evaluateJavascript(
                "window.__rrfWorkerContextMenu && window.__rrfWorkerContextMenu(${JSONObject.quote(payload.toString())});",
                null,
            )
        }
    }

    /** Fan a `chrome.webRequest` event out to the extensions that asked for them. */
    fun notifyRequest(kind: String, tabId: Long, url: String, resourceType: String, blocked: Boolean) {
        val targets = synchronized(requestObservers) { requestObservers.toList() }
        if (targets.isEmpty()) return
        val details = JSONObject().apply {
            put("requestId", tabId.toString() + "-" + url.hashCode())
            put("tabId", tabId)
            put("url", url)
            put("type", resourceType)
            put("method", "GET")
            put("timeStamp", System.currentTimeMillis())
            put("frameId", 0)
            put("parentFrameId", -1)
            if (blocked) put("rrfBlocked", true)
        }
        handler.post {
            targets.forEach { id ->
                workers[id]?.evaluateJavascript(
                    "window.__rrfWorkerRequest && window.__rrfWorkerRequest(" +
                        "${JSONObject.quote(kind)}, ${JSONObject.quote(details.toString())});",
                    null,
                )
            }
        }
    }

    /** chrome.webNavigation events: onBeforeNavigate / onCommitted / onDOMContentLoaded / onCompleted. */
    fun notifyNavigation(kind: String, tabId: Long, url: String) {
        val details = JSONObject().apply {
            put("tabId", tabId)
            put("url", url)
            put("frameId", 0)
            put("parentFrameId", -1)
            put("timeStamp", System.currentTimeMillis())
            if (kind == "onCommitted") {
                put("transitionType", "link")
                put("transitionQualifiers", JSONArray())
            }
        }
        handler.post {
            workers.values.forEach { wv ->
                wv.evaluateJavascript(
                    "window.__rrfWorkerWebNav && window.__rrfWorkerWebNav(" +
                        "${JSONObject.quote(kind)}, ${JSONObject.quote(details.toString())});",
                    null,
                )
            }
        }
    }

    // ------------------------------------------------------------- helpers
    fun tabsJson(): String = tabsArray(tabsProvider()).toString()

    private fun tabsArray(tabs: List<TabInfo>): JSONArray {
        val arr = JSONArray()
        tabs.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id); put("url", t.url); put("title", t.title)
                put("active", t.active); put("index", arr.length())
            })
        }
        return arr
    }

    fun workerCount(): Int = workers.size

    internal fun log(extId: String, msg: String) {
        Log.d("RRF-Ext", "$extId: $msg")
    }

    /** Serves `<ext-id>/<path>` out of each extension's private install dir. */
    private inner class ExtensionPathHandler : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? {
            val decoded = runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
            val slash = decoded.indexOf('/')
            if (slash <= 0) return null
            val extId = decoded.substring(0, slash)
            val rel = decoded.substring(slash + 1).ifBlank { "index.html" }
            val ext = extensionsProvider().firstOrNull { it.id == extId } ?: return null
            val base = File(ext.installDir)
            val file = File(base, rel)
            if (!file.canonicalPath.startsWith(base.canonicalPath) || !file.isFile) return null
            val mime = MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
            return WebResourceResponse(mime, "utf-8", FileInputStream(file))
        }
    }

    companion object {
        const val ASSET_DOMAIN = "appassets.androidplatform.net"
    }
}
