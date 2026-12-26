package com.ferris.browser.engine

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Builds the document-start content-script bundle (v2.1.0).
 *
 * Chromium's `WebViewCompat.addDocumentStartJavaScript` runs a single script
 * before any page HTML is parsed, so the bundle has to be self-gating: every
 * content script carries its manifest `matches` patterns pre-translated to
 * regexes plus its `run_at`, and the runner decides per document what to run and
 * when (document_start → immediately, document_end → DOMContentLoaded,
 * document_idle → window load).
 */
internal object ContentScriptBundle {

    /** Chrome match pattern → JS regex source, or null when unusable. */
    fun matchPatternToRegex(pattern: String): String? {
        val p = pattern.trim()
        if (p.isEmpty()) return null
        if (p == "<all_urls>") return "^https?://"
        val schemeEnd = p.indexOf("://")
        if (schemeEnd <= 0) {
            // e.g. "file:///*" has the scheme but no host
            if (p.startsWith("file://")) return "^file://.*$"
            return null
        }
        val scheme = p.substring(0, schemeEnd)
        val rest = p.substring(schemeEnd + 3)
        val slash = rest.indexOf('/')
        val host = if (slash < 0) rest else rest.substring(0, slash)
        val path = if (slash < 0) "/" else rest.substring(slash)

        val schemeRe = when (scheme) {
            "*" -> "https?"
            "http", "https", "file", "ftp" -> scheme
            else -> return null
        }
        val hostRe = when {
            host == "*" -> "[^/]+"
            host.startsWith("*.") -> "([^/]+\\.)?" + globEscape(host.substring(2))
            else -> globEscape(host)
        }
        return "^$schemeRe://$hostRe" + globEscape(path).replace("\\*", ".*")
    }

    private fun globEscape(s: String): String = buildString {
        for (c in s) {
            when (c) {
                '*' -> append("\\*")
                '.', '+', '?', '(', ')', '[', ']', '{', '}', '^', '$', '|', '\\', '/' -> append(c)
                else -> append(c)
            }
        }
    }

    /**
     * Serialise every content script of every enabled extension into one bundle.
     * Returns "" when there is nothing to inject (the pool then clears its script).
     */
    fun build(
        extensions: List<com.ferris.browser.data.ExtensionEntity>,
        pageShim: String,
    ): String {
        val scripts = JSONArray()
        for (ext in extensions.filter { it.enabled }) {
            val manifest = runCatching { JSONObject(ext.manifestJson) }.getOrNull() ?: continue
            val entries = manifest.optJSONArray("content_scripts") ?: continue
            val base = File(ext.installDir)
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val patterns = JSONArray()
                entry.optJSONArray("matches")?.let { arr ->
                    for (k in 0 until arr.length()) {
                        matchPatternToRegex(arr.optString(k))?.let { patterns.put(it) }
                    }
                }
                if (patterns.length() == 0) continue

                val css = StringBuilder()
                entry.optJSONArray("css")?.let { arr ->
                    for (k in 0 until arr.length()) {
                        readFile(base, arr.optString(k))?.let { css.append(it).append('\n') }
                    }
                }
                val js = StringBuilder()
                entry.optJSONArray("js")?.let { arr ->
                    for (k in 0 until arr.length()) {
                        readFile(base, arr.optString(k))?.let { js.append(it).append("\n;\n") }
                    }
                }
                if (css.isEmpty() && js.isEmpty()) continue

                scripts.put(
                    JSONObject().apply {
                        put("e", ext.id)
                        put("p", patterns)
                        put("r", entry.optString("run_at", "document_idle"))
                        if (css.isNotEmpty()) put("c", css.toString())
                        if (js.isNotEmpty()) put("s", js.toString())
                    },
                )
            }
        }
        if (scripts.length() == 0) return ""
        return runner(pageShim, scripts)
    }

    private fun readFile(base: File, rel: String): String? = runCatching {
        val f = File(base, rel.trimStart('/'))
        if (f.isFile) f.readText() else null
    }.getOrNull()

    private fun runner(pageShim: String, scripts: JSONArray): String {
        val json = JSONObject.quote(scripts.toString())
        return """
(function () {
  if (window.__rrfContentScripts) return;
  window.__rrfContentScripts = true;

  // chrome.* polyfill for content scripts (same shim the popups use)
  $pageShim

  var SCRIPTS = JSON.parse($json);

  function hits(s) {
    var href = String(location.href);
    for (var i = 0; i < s.p.length; i++) {
      try { if (new RegExp(s.p[i]).test(href)) return true; } catch (e) {}
    }
    return false;
  }

  function run(s) {
    try {
      window.__ferrisExtId = s.e;
      if (s.c) {
        var st = document.createElement('style');
        st.setAttribute('data-rrf-ext', s.e);
        st.textContent = s.c;
        (document.head || document.documentElement).appendChild(st);
      }
      if (s.s) (new Function(s.s)).call(window);
    } catch (err) {
      console.warn('[rrf] content script ' + s.e + ' failed:', err);
    }
  }

  function group(at) {
    for (var i = 0; i < SCRIPTS.length; i++) {
      var s = SCRIPTS[i];
      if (s.r === at && hits(s)) run(s);
    }
  }

  group('document_start');
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', function () { group('document_end'); });
    window.addEventListener('load', function () {
      setTimeout(function () { group('document_idle'); }, 0);
    });
  } else {
    group('document_end');
    setTimeout(function () { group('document_idle'); }, 0);
  }
})();
        """.trimIndent()
    }
}
