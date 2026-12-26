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
internal fun MainActivity.ExtensionsPanel(extPicker: androidx.activity.result.ActivityResultLauncher<Array<String>>) {
    if (!showExtensions) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val p = com.ferris.browser.ui.aero.LocalAero.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

            com.ferris.browser.ui.aero.AeroSheet(
                title = "Extensions",
                subtitle = "MV3 · ${app.requestBlocker.rules} DNR rules · " +
                    "${app.requestBlocker.blocked} blocked",
                onDismiss = { showExtensions = false },
                content = {
                    com.ferris.browser.ui.aero.AeroPill(
                        "Install .zip / .crx file",
                        icon = Icons.Filled.Add,
                        filled = true,
                        onClick = {
                            extPicker.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/x-zip-compressed",
                                    "application/x-chrome-extension",
                                    "application/octet-stream",
                                )
                            )
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    com.ferris.browser.ui.aero.AeroPill(
                        "Install from Chrome Web Store",
                        icon = Icons.Filled.Public,
                        onClick = {
                            showStoreInput = !showStoreInput
                            // Prefill when the user is looking at a store page.
                            if (showStoreInput && storeInput.isBlank()) {
                                val u = activeTab?.url ?: ""
                                if (u.contains("chromewebstore.google.com/detail") ||
                                    u.contains("chrome.google.com/webstore")
                                ) storeInput = u
                            }
                        },
                    )
                    if (showStoreInput) {
                        Spacer(Modifier.height(8.dp))
                        com.ferris.browser.ui.aero.GlassCard(Modifier.fillMaxWidth()) {
                            androidx.compose.foundation.text.BasicTextField(
                                value = storeInput,
                                onValueChange = { storeInput = it },
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(color = p.textPrimary, fontSize = 13.sp),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(p.aqua),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                decorationBox = { inner ->
                                    Box {
                                        if (storeInput.isEmpty()) {
                                            Text(
                                                "Paste a store link or a 32-char extension id",
                                                color = p.textSecondary,
                                                fontSize = 13.sp,
                                            )
                                        }
                                        inner()
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            com.ferris.browser.ui.aero.AeroPill(
                                "Paste",
                                icon = Icons.Filled.ContentPaste,
                                onClick = {
                                    val clip = clipboard.getText()?.text
                                    if (!clip.isNullOrBlank()) storeInput = clip.trim()
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            com.ferris.browser.ui.aero.AeroPill(
                                if (storeBusy) "Installing…" else "Install",
                                icon = Icons.Filled.CloudDownload,
                                filled = true,
                                onClick = {
                                  if (!storeBusy && storeInput.isNotBlank()) {
                                    scope.launch {
                                        storeBusy = true
                                        try {
                                            val installer = com.ferris.browser.engine.WebStoreInstaller(
                                                context, app.extensionEngine,
                                            )
                                            val res = installer.install(storeInput)
                                            app.db.extensionDao().upsert(res.entity)
                                            extensionsState = app.db.extensionDao().all()
                                            workerHost?.sync(extensionsState)
                                            storeInput = ""
                                            showStoreInput = false
                                            android.widget.Toast.makeText(
                                                context,
                                                "Installed " + res.entity.name +
                                                    (if (res.signatureVerified) " \u00b7 signature verified" else " \u00b7 id verified"),
                                                android.widget.Toast.LENGTH_LONG,
                                            ).show()
                                        } catch (e: Exception) {
                                            android.widget.Toast.makeText(
                                                context,
                                                "Install failed: " + (e.message ?: "unknown error"),
                                                android.widget.Toast.LENGTH_LONG,
                                            ).show()
                                        } finally {
                                            storeBusy = false
                                        }
                                    }
                                  }
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.heightIn(max = 380.dp)) {
                        androidx.compose.foundation.lazy.LazyColumn {
                            items(extensionsState, key = { it.id }) { ext ->
                                val perms = remember(ext.id) {
                                    runCatching {
                                        val m = org.json.JSONObject(ext.manifestJson)
                                        val out = mutableListOf<String>()
                                        m.optJSONArray("permissions")?.let { a ->
                                            for (i in 0 until a.length()) out.add(a.optString(i))
                                        }
                                        m.optJSONArray("host_permissions")?.let { a ->
                                            for (i in 0 until a.length()) out.add(a.optString(i))
                                        }
                                        out
                                    }.getOrDefault(emptyList())
                                }
                                val hostAccess = perms.any { it == "<all_urls>" || it.startsWith("*://") }
                                val risky = perms.any {
                                    it == "<all_urls>" || it == "webRequest" ||
                                        it == "declarativeNetRequestWithHostAccess" || it == "debugger"
                                }
                                val rules = app.requestBlocker.dynamicRules(ext.id).size +
                                    app.requestBlocker.sessionRules(ext.id).size
                                val siteCount = perms.count {
                                    it.startsWith("http") || it.startsWith("*")
                                }
                                val siteLabel = if (hostAccess) "all sites" else "$siteCount sites"
                                Column {
                                    com.ferris.browser.ui.aero.AeroRow(
                                        icon = Icons.Filled.Extension,
                                        title = ext.name,
                                        subtitle = buildString {
                                            append("v${ext.version} · ")
                                            append(if (ext.enabled) "enabled" else "disabled")
                                            if (ext.serviceWorkerPath.isNotBlank()) {
                                                append(" · sw")
                                                extBadges[ext.id]?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                                            }
                                            if (rules > 0) append(" · $rules rules")
                                        },
                                        onClick = {
                                            if (ext.popupPath.isNotEmpty()) popupExtension = ext
                                        },
                                        trailing = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Switch(
                                                    checked = ext.enabled,
                                                    onCheckedChange = { enabled ->
                                                        scope.launch {
                                                            app.db.extensionDao().setEnabled(ext.id, enabled)
                                                            extensionsState = app.db.extensionDao().all()
                                                            workerHost?.sync(extensionsState)
                                                            refreshContentScripts(extensionsState)
                                                        }
                                                    },
                                                )
                                                IconButton(onClick = {
                                                    // stop + start the service worker for this extension
                                                    workerHost?.sync(extensionsState.filter { it.id != ext.id })
                                                    workerHost?.sync(extensionsState)
                                                    app.requestBlocker.recompile()
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        "Restarted ${ext.name}",
                                                        android.widget.Toast.LENGTH_SHORT,
                                                    ).show()
                                                }) { Icon(Icons.Filled.Refresh, "Reload worker", tint = p.textSecondary) }
                                                IconButton(onClick = {
                                                    scope.launch {
                                                        app.db.extensionDao().delete(ext.id)
                                                        try { File(ext.installDir).deleteRecursively() } catch (_: Exception) {}
                                                        app.extensionStorage.drop(ext.id)
                                                        app.requestBlocker.forget(ext.id)
                                                        workerHost?.forgetExtension(ext.id)
                                                        extensionsState = app.db.extensionDao().all()
                                                        workerHost?.sync(extensionsState)
                                                        refreshContentScripts(extensionsState)
                                                    }
                                                }) { Icon(Icons.Filled.Delete, "Remove", tint = p.textSecondary) }
                                            }
                                        },
                                    )
                                    // Permission chips: what this extension may touch.
                                    if (perms.isNotEmpty()) {
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(start = 44.dp, end = 8.dp, bottom = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (risky) {
                                                com.ferris.browser.ui.aero.AeroPill(
                                                    "⚠ full access",
                                                    icon = Icons.Filled.Warning,
                                                    filled = true,
                                                    onClick = {},
                                                )
                                            }
                                            com.ferris.browser.ui.aero.AeroPill(
                                                siteLabel,
                                                icon = Icons.Filled.Public,
                                                filled = false,
                                                onClick = {},
                                            )
                                            perms.filter { !it.contains("://") && it != "<all_urls>" }
                                                .take(3)
                                                .forEach { perm ->
                                                    com.ferris.browser.ui.aero.AeroPill(
                                                        perm,
                                                        icon = Icons.Filled.Key,
                                                        filled = false,
                                                        onClick = {},
                                                    )
                                                }
                                        }
                                        Text(
                                            text = ext.id,
                                            color = p.textSecondary.copy(alpha = 0.7f),
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(start = 44.dp, bottom = 8.dp),
                                        )
                                    }
                                }
                            }
                            if (extensionsState.isNotEmpty() && extLogs.isNotEmpty()) {
                                item {
                                    Text(
                                        extLogs.entries.last().let { (id, msg) ->
                                            val name = extensionsState.firstOrNull { it.id == id }?.name ?: id
                                            "sw: $name — $msg"
                                        },
                                        color = p.textSecondary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            if (extensionsState.isEmpty()) {
                                item {
                                    Text(
                                        "No extensions yet. Zip one of the samples from /extensions and import it here.",
                                        color = p.textSecondary,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                            }
                        }
                    }
                },
            )
}
