package com.ferris.browser.ui.panels

import com.ferris.browser.MainActivity
import com.ferris.browser.PageContextMenu
import com.ferris.browser.BrowserTab
import com.ferris.browser.TabGroup
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.ferris.browser.data.BookmarkEntity
import com.ferris.browser.data.ExtensionEntity
import com.ferris.browser.engine.WebViewPool
import com.ferris.browser.data.HistoryEntity
import com.ferris.browser.engine.DownloadHandler
import com.ferris.browser.engine.ReaderMode
import com.ferris.browser.rust.FerrisNative
import com.ferris.browser.ui.theme.FerrisTheme
import kotlinx.coroutines.launch
import java.io.File

@androidx.compose.runtime.Composable
internal fun MainActivity.DownloadsPanel() {
    if (!showDownloads) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val p = com.ferris.browser.ui.aero.LocalAero.current

            com.ferris.browser.ui.aero.AeroSheet(
                title = "Downloads",
                subtitle = if (downloadsState.isEmpty()) "Nothing yet" else "${downloadsState.size} files",
                onDismiss = { showDownloads = false },
                content = {
                    if (downloadsState.isEmpty()) {
                        Text(
                            "Files you download from pages land here, with live progress. " +
                                "They are saved to the system Downloads folder.",
                            color = p.textSecondary,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(8.dp),
                        )
                    } else {
                        Column(Modifier.heightIn(max = 420.dp)) {
                            androidx.compose.foundation.lazy.LazyColumn {
                                items(downloadsState, key = { it.id }) { rec ->
                                    val info = com.ferris.browser.engine.DownloadStore.info(context, rec.id)
                                    val done = info?.done == true
                                    val failed = info?.failed == true
                                    Column {
                                        com.ferris.browser.ui.aero.AeroRow(
                                            icon = if (done) Icons.Filled.InsertDriveFile else Icons.Filled.Download,
                                            title = rec.fileName,
                                            subtitle = buildString {
                                                append(info?.status ?: "Gone")
                                                info?.total?.takeIf { it > 0 }?.let {
                                                    append(" · ")
                                                    append(com.ferris.browser.engine.DownloadStore.humanSize(it))
                                                }
                                                append(" · ")
                                                append(
                                                    android.text.format.DateFormat.format(
                                                        "MMM d, HH:mm",
                                                        rec.startedAt,
                                                    ),
                                                )
                                            },
                                            onClick = {
                                                if (done) {
                                                    val uri = com.ferris.browser.engine.DownloadStore
                                                        .uriFor(context, rec.id)
                                                    if (uri != null) {
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent(Intent.ACTION_VIEW).apply {
                                                                    setDataAndType(uri, rec.mime.ifBlank { "*/*" })
                                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                },
                                                            )
                                                        }.onFailure {
                                                            android.widget.Toast.makeText(
                                                                context,
                                                                "No app can open this file",
                                                                android.widget.Toast.LENGTH_SHORT,
                                                            ).show()
                                                        }
                                                    }
                                                } else {
                                                    shareText(rec.url)
                                                }
                                            },
                                            trailing = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    IconButton(onClick = {
                                                        shareText(rec.url)
                                                    }) {
                                                        Icon(Icons.Filled.Share, "Share link", tint = p.textSecondary)
                                                    }
                                                    IconButton(onClick = {
                                                        com.ferris.browser.engine.DownloadStore
                                                            .removeFromManager(context, rec.id)
                                                        downloadStore.remove(rec.id)
                                                        refreshDownloads()
                                                    }) {
                                                        Icon(Icons.Filled.Delete, "Remove", tint = p.textSecondary)
                                                    }
                                                }
                                            },
                                        )
                                        val progress = info?.progress ?: -1
                                        if (!done && !failed && progress >= 0) {
                                            LinearProgressIndicator(
                                                progress = progress / 100f,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 44.dp, end = 16.dp, bottom = 8.dp)
                                                    .height(3.dp),
                                                color = p.aqua,
                                            )
                                        }
                                        if (failed) {
                                            Text(
                                                "Download failed — tap the row to copy the link.",
                                                color = p.danger,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(start = 44.dp, bottom = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
            )
}
