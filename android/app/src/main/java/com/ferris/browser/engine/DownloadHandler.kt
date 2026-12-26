package com.ferris.browser.engine

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.widget.Toast
import com.ferris.browser.rust.FerrisNative

/** DownloadManager-backed downloads with dangerous-file warnings (Rust security check). */
class DownloadHandler(
    private val context: Context,
    private val store: DownloadStore? = null,
    private val onEnqueued: (() -> Unit)? = null,
) {
    fun handleDownload(url: String, userAgent: String, contentDisposition: String, mimeType: String) {
        val ext = try { FerrisNative.nativeDangerousExtension(url) } catch (_: UnsatisfiedLinkError) { "" }
        if (ext.isNotEmpty()) {
            Toast.makeText(context, "⚠️ Dangerous file (.$ext) — download blocked. Check the URL.", Toast.LENGTH_LONG).show()
            return
        }
        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        val request = DownloadManager.Request(Uri.parse(url)).apply {
            setMimeType(mimeType)
            addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url))
            addRequestHeader("User-Agent", userAgent)
            setTitle(fileName)
            setDescription("Downloading via RRF Browser")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        try {
            val id = dm.enqueue(request)
            store?.add(
                DownloadRecord(
                    id = id,
                    fileName = fileName,
                    url = url,
                    mime = mimeType,
                    startedAt = System.currentTimeMillis(),
                ),
            )
            onEnqueued?.invoke()
            Toast.makeText(context, "Downloading $fileName", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
