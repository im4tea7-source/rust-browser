package com.ferris.browser.engine

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One download we enqueued, kept so the list survives restarts. */
data class DownloadRecord(
    val id: Long,
    val fileName: String,
    val url: String,
    val mime: String,
    val startedAt: Long,
)

/** Live DownloadManager state for a record. */
data class DownloadInfo(
    val status: String,
    val progress: Int,      // 0..100, -1 when unknown
    val bytes: Long,
    val total: Long,
    val failed: Boolean,
    val done: Boolean,
)

/**
 * Downloads list (v2.2.0): a small JSON index next to the DownloadManager rows.
 *
 * DownloadManager owns the bytes; we only remember which requests were ours so
 * the browser can show a proper list with open / share / delete and live
 * progress, and forget the ones the user removed outside the app.
 */
class DownloadStore(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "downloads.json"))

    fun all(): List<DownloadRecord> {
        if (!file.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            val out = ArrayList<DownloadRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    DownloadRecord(
                        id = o.optLong("id"),
                        fileName = o.optString("fileName"),
                        url = o.optString("url"),
                        mime = o.optString("mime"),
                        startedAt = o.optLong("startedAt"),
                    ),
                )
            }
            out.sortedByDescending { it.startedAt }
        }.getOrDefault(emptyList())
    }

    fun add(record: DownloadRecord) {
        val list = (all() + record).distinctBy { it.id }
        write(list)
    }

    fun remove(id: Long) {
        write(all().filterNot { it.id == id })
    }

    fun clear() {
        file.delete()
    }

    private fun write(list: List<DownloadRecord>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { r ->
                arr.put(
                    JSONObject().apply {
                        put("id", r.id)
                        put("fileName", r.fileName)
                        put("url", r.url)
                        put("mime", r.mime)
                        put("startedAt", r.startedAt)
                    },
                )
            }
            file.writeText(arr.toString())
        }
    }

    companion object {
        /** Query DownloadManager for progress/status of one record. */
        fun info(context: Context, id: Long): DownloadInfo? {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                ?: return null
            val cursor = runCatching {
                dm.query(DownloadManager.Query().setFilterById(id))
            }.getOrNull() ?: return null
            cursor.use {
                if (!it.moveToFirst()) return null
                val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val bytes = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val progress = when {
                    total > 0 -> ((bytes * 100) / total).toInt().coerceIn(0, 100)
                    status == DownloadManager.STATUS_SUCCESSFUL -> 100
                    else -> -1
                }
                return DownloadInfo(
                    status = when (status) {
                        DownloadManager.STATUS_PENDING -> "Queued"
                        DownloadManager.STATUS_RUNNING -> if (progress >= 0) "Downloading $progress%" else "Downloading"
                        DownloadManager.STATUS_PAUSED -> "Paused"
                        DownloadManager.STATUS_SUCCESSFUL -> "Complete"
                        DownloadManager.STATUS_FAILED -> "Failed"
                        else -> "Unknown"
                    },
                    progress = progress,
                    bytes = bytes,
                    total = total,
                    failed = status == DownloadManager.STATUS_FAILED,
                    done = status == DownloadManager.STATUS_SUCCESSFUL,
                )
            }
        }

        fun uriFor(context: Context, id: Long): Uri? {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                ?: return null
            return runCatching { dm.getUriForDownloadedFile(id) }.getOrNull()
        }

        fun removeFromManager(context: Context, id: Long) {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                ?: return
            runCatching { dm.remove(id) }
        }

        fun humanSize(bytes: Long): String = when {
            bytes <= 0 -> ""
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format("%.0f KB", bytes / 1024.0)
            bytes < 1024L * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
            else -> String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
        }
    }
}
