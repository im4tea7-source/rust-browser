package com.ferris.browser.engine

import android.webkit.WebView

/** Lightweight reader mode: extracts article text via JS and re-renders clean HTML. */
object ReaderMode {
    private const val EXTRACT_JS = """
    (function(){
      var el = document.querySelector('article') || document.querySelector('main') || document.body;
      var clone = el.cloneNode(true);
      clone.querySelectorAll('script,style,nav,header,footer,aside,form,button').forEach(function(n){n.remove();});
      var paras = Array.from(clone.querySelectorAll('p,h1,h2,h3,li')).map(function(n){return n.innerText;}).filter(function(t){return t && t.length>40;});
      var title = document.title || 'Reader';
      var html = '<!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>'+title+'</title><style>body{font-family:system-ui;max-width:680px;margin:24px auto;padding:0 16px;line-height:1.7;font-size:18px}h1{font-size:28px}</style></head><body><h1>'+title+'</h1>' + paras.map(function(p){return '<p>'+p.replace(/</g,'&lt;')+'</p>';}).join('') + '</body></html>';
      return html;
    })();
    """

    /** evaluateJavascript hands back a JSON-encoded string literal; decode it. */
    private fun unquoteJsString(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty() || s == "null") return null
        if (!s.startsWith("\"")) return s
        return try {
            org.json.JSONTokener(s).nextValue() as? String
        } catch (_: Exception) {
            s.trim('"')
        }
    }

    fun enable(webView: WebView, onDone: (String?) -> Unit) {
        webView.evaluateJavascript(EXTRACT_JS) { result ->
            // result is a JSON-quoted string; unquote it.
            val html = try {
                result?.let { unquoteJsString(it) }
            } catch (_: Exception) { null }
            onDone(html?.takeIf { it.length > 200 })
        }
    }
}
