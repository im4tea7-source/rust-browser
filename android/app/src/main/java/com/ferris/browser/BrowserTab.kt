package com.ferris.browser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.graphics.Bitmap

/** A named, coloured set of tabs (v2.3.0). */
class TabGroup(
    val id: Long,
    name: String,
    colorIndex: Int,
    collapsed: Boolean = false,
) {
    var name by mutableStateOf(name)
    var colorIndex by mutableStateOf(colorIndex)
    var collapsed by mutableStateOf(collapsed)
}

/**
 * One browser tab. Mutable fields are Compose state so the aero chrome
 * (progress sliver, back/forward enablement, favicon, title) repaints on change
 * without recomposing the whole screen.
 */
class BrowserTab(
    val id: Long,
    url: String,
    title: String = "",
    val isPrivate: Boolean = false,
) {
    var url by mutableStateOf(url)
    var title by mutableStateOf(title)
    var favicon by mutableStateOf<Bitmap?>(null)
    var isPinned by mutableStateOf(false)
    /** Whether this tab is showing the aero start page instead of web content. */
    var startPage by mutableStateOf(true)
    var isMuted by mutableStateOf(false)
    var isLoading by mutableStateOf(false)
    var progress by mutableStateOf(0)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    /** Tab group membership, null when ungrouped. */
    var groupId by mutableStateOf<Long?>(null)
}
