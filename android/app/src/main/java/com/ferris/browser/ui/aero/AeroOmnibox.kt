package com.ferris.browser.ui.aero

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Floating Aero address bar, docked at the BOTTOM of the screen.
 *
 * Layout:  [ ◀ ] [ ▶ ]  [ 🔒 example.com           ✕ ]  [ ⟳ ]  [ ▤ 3 ]  [ ••• ]
 * All controls are glossy glass; the omnibox pill carries a specular highlight
 * and a live aqua→lime progress sliver while the page loads.
 */
@Composable
fun AeroBottomBar(
    urlText: String,
    onUrlChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    isSecure: Boolean,
    isPrivate: Boolean,
    isLoading: Boolean,
    progressProvider: () -> Float,
    canGoBack: Boolean,
    canGoForward: Boolean,
    tabCount: Int,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
) {
    val p = aero()

    Column(
        Modifier
            .fillMaxWidth()
            // Bottom inset = navigation bar OR keyboard, whichever is bigger,
            // so the omnibox always stays visible above the IME.
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp, top = 6.dp)
    ) {
        GlassCard(Modifier.fillMaxWidth(), corner = 30.dp) {
            Column {
                if (isLoading) BarProgress(progressProvider)

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 7.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Back / forward
                    AeroIconButton(
                        onClick = onBack,
                        description = "Back",
                        enabled = canGoBack,
                        size = 36.dp,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            tint = if (canGoBack) p.textPrimary else p.textSecondary.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    AeroIconButton(
                        onClick = onForward,
                        description = "Forward",
                        enabled = canGoForward,
                        size = 36.dp,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = if (canGoForward) p.textPrimary else p.textSecondary.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    // ---- Omnibox pill ----
                    val pillShape = remember { RoundedCornerShape(22.dp) }
                    val pillFill = remember(p.isDark) {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (p.isDark) 0.16f else 0.86f),
                                Color.White.copy(alpha = if (p.isDark) 0.05f else 0.42f),
                            )
                        )
                    }
                    val pillBorder = remember(p.isDark, p.aqua) {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (p.isDark) 0.30f else 0.95f),
                                p.aqua.copy(alpha = 0.25f),
                            )
                        )
                    }
                    val specular = remember(p.isDark) {
                        Brush.horizontalGradient(
                            listOf(
                                Color.White.copy(alpha = 0f),
                                Color.White.copy(alpha = if (p.isDark) 0.06f else 0.28f),
                                Color.White.copy(alpha = 0f),
                            )
                        )
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 7.dp)
                            .height(40.dp)
                            .clip(pillShape)
                            .background(pillFill)
                            .border(1.dp, pillBorder, pillShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { focusRequester.requestFocus() }
                    ) {
                        // specular streak
                        Box(Modifier.fillMaxSize().background(specular))
                        Row(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                when {
                                    isPrivate -> Icons.Filled.VisibilityOff
                                    isSecure -> Icons.Filled.Lock
                                    else -> Icons.Filled.Warning
                                },
                                contentDescription = null,
                                tint = if (isSecure || isPrivate) p.aqua else p.danger,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (urlText.isEmpty()) {
                                    Text(
                                        if (isPrivate) "Search privately" else "Search or enter address",
                                        color = p.textSecondary.copy(alpha = 0.75f),
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = urlText,
                                    onValueChange = onUrlChange,
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = p.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    cursorBrush = SolidColor(p.aqua),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                        .onFocusChanged { onFocusChanged(it.isFocused) },
                                )
                            }
                            if (urlText.isNotEmpty()) {
                                Box(
                                    Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = if (p.isDark) 0.10f else 0.55f))
                                        .clickable { onClear() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Clear,
                                        contentDescription = "Clear",
                                        tint = p.textSecondary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            } else {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = p.textSecondary.copy(alpha = 0.6f),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }

                    // Reload / stop
                    AeroIconButton(onClick = onReload, description = "Reload", size = 36.dp) {
                        Icon(
                            if (isLoading) Icons.Filled.Close else Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = p.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    // Tabs with count badge
                    Spacer(Modifier.width(4.dp))
                    Box {
                        AeroIconButton(onClick = onTabs, description = "Tabs", size = 36.dp) {
                            Icon(
                                Icons.Filled.Layers,
                                contentDescription = null,
                                tint = p.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(p.aqua, p.aqua.copy(alpha = 0.75f))
                                    )
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                tabCount.toString(),
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    // Menu
                    Spacer(Modifier.width(4.dp))
                    AeroIconButton(onClick = onMenu, description = "Menu", size = 36.dp) {
                        Icon(
                            Icons.Filled.MoreHoriz,
                            contentDescription = null,
                            tint = p.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Reads the live page progress in its own tiny node, so a 0→100% load only
 *  recomposes this sliver instead of the whole address bar. */
@Composable
private fun BarProgress(progressProvider: () -> Float) {
    AeroProgress(progressProvider(), Modifier.fillMaxWidth())
}

/** Glass suggestion list shown directly above the docked omnibox. */
@Composable
fun AeroSuggestions(
    suggestions: List<AeroSuggestion>,
    onPick: (AeroSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = aero()
    if (suggestions.isEmpty()) return
    GlassCard(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        corner = 24.dp,
        elevated = false,
    ) {
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.heightIn(max = 232.dp).padding(vertical = 6.dp)
        ) {
            items(suggestions.take(6), key = { it.url }) { s ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(s) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (s.isBookmark) Icons.Filled.Star else Icons.Filled.History,
                        contentDescription = null,
                        tint = p.aqua,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            s.title.ifBlank { s.url },
                            color = p.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            s.url,
                            color = p.textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

data class AeroSuggestion(
    val title: String,
    val url: String,
    val isBookmark: Boolean = false,
)
