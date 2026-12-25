package com.ferris.browser.ui.aero

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class AeroTabItem(
    val id: Long,
    val title: String,
    val url: String,
    val favicon: Bitmap?,
    val isPrivate: Boolean,
)

/** Frosted bottom sheet used for every Ferris panel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AeroSheet(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = aero()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.Transparent,
        scrimColor = p.deep.copy(alpha = if (p.isDark) 0.55f else 0.32f),
        dragHandle = {
            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (p.isDark) 0.35f else 0.85f))
                )
            }
        },
    ) {
        GlassCard(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            corner = 30.dp,
            elevated = false,   // animated sheet: no RenderNode shadow on every frame
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text(title, color = p.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                if (subtitle != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(subtitle, color = p.textSecondary, fontSize = 12.sp)
                }
                Spacer(Modifier.height(14.dp))
                content()
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/** Tappable glass row with icon, title, optional subtitle and trailing slot. */
@Composable
fun AeroRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    danger: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = aero()
    val rowShape = remember { RoundedCornerShape(16.dp) }
    val iconFill = remember(danger, p.isDark, p.aqua, p.danger) {
        Brush.verticalGradient(
            listOf(
                (if (danger) p.danger else p.aqua).copy(alpha = if (p.isDark) 0.30f else 0.20f),
                Color.White.copy(alpha = if (p.isDark) 0.04f else 0.28f),
            )
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(iconFill)
                .border(1.dp, Color.White.copy(alpha = if (p.isDark) 0.18f else 0.60f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (danger) p.danger else p.aqua,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (danger) p.danger else p.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = p.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** Full-screen frutiger-aero tab switcher. */
@Composable
fun AeroTabSwitcher(
    tabs: List<AeroTabItem>,
    activeId: Long?,
    onSelect: (Long) -> Unit,
    onClose: (Long) -> Unit,
    onNewTab: () -> Unit,
    onNewPrivate: () -> Unit,
    onUndo: () -> Unit,
    canUndo: Boolean,
    onDone: () -> Unit,
) {
    val p = aero()
    Box(Modifier.fillMaxSize()) {
        AeroScrim()
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tabs", color = p.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${tabs.size} open" + if (tabs.any { it.isPrivate }) " · private" else "",
                        color = p.textSecondary,
                        fontSize = 12.sp,
                    )
                }
                AeroPill("Done", filled = true, onClick = onDone)
            }

            Spacer(Modifier.height(14.dp))

            if (tabs.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No tabs", color = p.textSecondary, fontSize = 14.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(tabs) { t ->
                        TabCard(
                            tab = t,
                            active = t.id == activeId,
                            onSelect = { onSelect(t.id) },
                            onClose = { onClose(t.id) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AeroPill("New tab", icon = Icons.Filled.Add, filled = true, onClick = onNewTab)
                AeroPill("Private", icon = Icons.Filled.VisibilityOff, onClick = onNewPrivate)
                if (canUndo) AeroPill("Undo", onClick = onUndo)
            }
        }
    }
}

@Composable
private fun TabCard(
    tab: AeroTabItem,
    active: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val p = aero()
    GlassCard(
        modifier = Modifier.heightIn(min = 118.dp),
        corner = 22.dp,
        tint = if (active) p.aqua.copy(alpha = if (p.isDark) 0.28f else 0.42f) else null,
        elevated = false,   // scrolling grid
        onClick = onSelect,
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (p.isDark) 0.12f else 0.66f))
                        .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    val fav = tab.favicon
                    if (fav != null) {
                        Image(fav.asImageBitmap(), null, Modifier.size(16.dp))
                    } else {
                        Icon(
                            if (tab.isPrivate) Icons.Filled.VisibilityOff else Icons.Filled.Check,
                            contentDescription = null,
                            tint = p.textSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    tab.title.ifBlank { "New tab" },
                    color = p.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close tab",
                        tint = p.textSecondary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                tab.url.removePrefix("https://").removePrefix("http://"),
                color = p.textSecondary,
                fontSize = 10.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
            )
        }
    }
}
