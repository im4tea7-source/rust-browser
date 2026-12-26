package com.ferris.browser.engine

import android.content.Context
import android.webkit.WebView

/**
 * WebView with a reliable long-press hook (v2.2.0).
 *
 * `View.setOnLongClickListener` is not dependable on WebView: Chromium's own
 * gesture detector consumes the press for text selection before the listener is
 * consulted, so the page-actions menu never opened. Overriding
 * `performLongClick()` — which that detector *does* call — is the hook that
 * reliably fires, with `hitTestResult` already populated for the pressed node.
 */
class RRFWebView(context: Context) : WebView(context) {

    /** Return true to consume the long press (we showed our own menu). */
    var onLongPressHit: ((RRFWebView) -> Boolean)? = null

    init {
        isLongClickable = true
    }

    override fun performLongClick(): Boolean {
        val handled = try {
            onLongPressHit?.invoke(this) ?: false
        } catch (_: Throwable) {
            false
        }
        return if (handled) true else super.performLongClick()
    }

    /** Node under the given point, or null when the press was on plain text/empty space. */
    fun hitLinks(): Pair<String?, String?> {
        val hit = hitTestResult ?: return null to null
        val extra = hit.extra
        val link = if (hit.type == HitTestResult.ANCHOR_TYPE ||
            hit.type == HitTestResult.SRC_ANCHOR_TYPE ||
            hit.type == HitTestResult.IMAGE_ANCHOR_TYPE
        ) extra else null
        val image = if (hit.type == HitTestResult.IMAGE_TYPE ||
            hit.type == HitTestResult.SRC_IMAGE_ANCHOR_TYPE
        ) extra else null
        return link to image
    }
}
