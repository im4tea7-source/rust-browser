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
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Label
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle

data class AeroTabItem(
    val id: Long,
    val title: String,
    val url: String,
    val favicon: Bitmap?,
    val isPrivate: Boolean,
    val groupId: Long? = null,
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
/** Group accent colours, shared by the switcher, the tab badge and the group header. */
val AeroGroupColors = listOf(
    Color(0xFF35C7F0), // aqua
    Color(0xFF7CE38B), // lime
    Color(0xFFFFC46B), // amber
    Color(0xFFFF8A80), // coral
    Color(0xFFB793FF), // violet
    Color(0xFF7FD1D9), // teal
    Color(0xFFFF9ED2), // pink
    Color(0xFF9FB4C7), // slate
)

fun groupColor(index: Int): Color = AeroGroupColors[(index % AeroGroupColors.size + AeroGroupColors.size) % AeroGroupColors.size]

/** A named, coloured set of tabs. */
data class AeroGroupItem(
    val id: Long,
    val name: String,
    val colorIndex: Int,
    val collapsed: Boolean = false,
)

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
    groups: List<AeroGroupItem> = emptyList(),
    onNewGroup: () -> Unit = {},
    onNewGroupTab: (Long) -> Unit = {},
    onToggleGroup: (Long) -> Unit = {},
    onRenameGroup: (Long, String) -> Unit = { _, _ -> },
    onRecolorGroup: (Long, Int) -> Unit = { _, _ -> },
    onDeleteGroup: (Long) -> Unit = {},
    onAssignTab: (tabId: Long, groupId: Long?) -> Unit = { _, _ -> },
) {
    val p = aero()
    var editingGroup by remember { mutableStateOf<Long?>(null) }
    var editingName by remember { mutableStateOf("") }
    var assigningTab by remember { mutableStateOf<Long?>(null) }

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
                        buildString {
                            append("${tabs.size} open")
                            if (groups.isNotEmpty()) append(" · ${groups.size} group" + if (groups.size == 1) "" else "s")
                            if (tabs.any { it.isPrivate }) append(" · private")
                        },
                        color = p.textSecondary,
                        fontSize = 12.sp,
                    )
                }
                AeroPill("Done", filled = true, onClick = onDone)
            }

            Spacer(Modifier.height(12.dp))

            if (tabs.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No tabs", color = p.textSecondary, fontSize = 14.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    groups.forEach { group ->
                        val members = tabs.filter { it.groupId == group.id }
                        item(key = "g-${group.id}") {
                            GroupHeader(
                                group = group,
                                count = members.size,
                                editing = editingGroup == group.id,
                                editingName = editingName,
                                onEditingName = { editingName = it },
                                onToggle = { onToggleGroup(group.id) },
                                onStartEdit = {
                                    editingGroup = if (editingGroup == group.id) null else group.id
                                    editingName = group.name
                                },
                                onCommitName = {
                                    if (editingName.isNotBlank()) onRenameGroup(group.id, editingName.trim())
                                    editingGroup = null
                                },
                                onColor = { onRecolorGroup(group.id, it) },
                                onDelete = { onDeleteGroup(group.id); editingGroup = null },
                                onAddTab = { onNewGroupTab(group.id) },
                            )
                        }
                        if (!group.collapsed) {
                            val rows = members.chunked(2)
                            items(rows.size, key = { "g-${group.id}-r$it" }) { idx ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    rows[idx].forEach { t ->
                                        Box(Modifier.weight(1f)) {
                                            TabCard(
                                                tab = t,
                                                active = t.id == activeId,
                                                groupColor = groupColor(group.colorIndex),
                                                onSelect = { onSelect(t.id) },
                                                onClose = { onClose(t.id) },
                                                onGroup = {
                                                    assigningTab = if (assigningTab == t.id) null else t.id
                                                },
                                            )
                                        }
                                    }
                                    if (rows[idx].size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // Ungrouped tabs
                    val loose = tabs.filter { t -> groups.none { it.id == t.groupId } }
                    if (loose.isNotEmpty()) {
                        if (groups.isNotEmpty()) {
                            item(key = "loose-header") {
                                Text(
                                    "Ungrouped",
                                    color = p.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.sp,
                                    modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                                )
                            }
                        }
                        val rows = loose.chunked(2)
                        items(rows.size, key = { "loose-r$it" }) { idx ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rows[idx].forEach { t ->
                                    Box(Modifier.weight(1f)) {
                                        TabCard(
                                            tab = t,
                                            active = t.id == activeId,
                                            onSelect = { onSelect(t.id) },
                                            onClose = { onClose(t.id) },
                                            onGroup = {
                                                assigningTab = if (assigningTab == t.id) null else t.id
                                            },
                                        )
                                    }
                                }
                                if (rows[idx].size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Assign-to-group panel for the tapped tab
            assigningTab?.let { tabId ->
                val tab = tabs.firstOrNull { it.id == tabId }
                if (tab != null) {
                    Spacer(Modifier.height(8.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = if (p.isDark) 0.08f else 0.5f))
                            .padding(10.dp),
                    ) {
                        val label = tab.title.ifBlank { "tab" }
                        Text(
                            "Move “" + label + "” to",
                            color = p.textSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            groups.forEach { g ->
                                AeroPill(
                                    g.name,
                                    filled = tab.groupId == g.id,
                                    onClick = {
                                        onAssignTab(tabId, g.id)
                                        assigningTab = null
                                    },
                                )
                            }
                            AeroPill(
                                "＋ New group",
                                onClick = {
                                    onNewGroup()
                                    assigningTab = null
                                },
                            )
                            if (tab.groupId != null) {
                                AeroPill(
                                    "Remove",
                                    onClick = {
                                        onAssignTab(tabId, null)
                                        assigningTab = null
                                    },
                                )
                            }
                        }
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
                AeroPill("Group", icon = Icons.Filled.CreateNewFolder, onClick = onNewGroup)
                AeroPill("Private", icon = Icons.Filled.VisibilityOff, onClick = onNewPrivate)
                if (canUndo) AeroPill("Undo", onClick = onUndo)
            }
        }
    }
}

@Composable
private fun GroupHeader(
    group: AeroGroupItem,
    count: Int,
    editing: Boolean,
    editingName: String,
    onEditingName: (String) -> Unit,
    onToggle: () -> Unit,
    onStartEdit: () -> Unit,
    onCommitName: () -> Unit,
    onColor: (Int) -> Unit,
    onDelete: () -> Unit,
    onAddTab: () -> Unit,
) {
    val p = aero()
    val tint = groupColor(group.colorIndex)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(tint.copy(alpha = if (p.isDark) 0.18f else 0.24f))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
            Spacer(Modifier.width(8.dp))
            Text(
                group.name,
                color = p.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("$count", color = p.textSecondary, fontSize = 11.sp)
            Spacer(Modifier.width(8.dp))
            Icon(
                if (group.collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                contentDescription = if (group.collapsed) "Expand" else "Collapse",
                tint = p.textSecondary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Filled.Add,
                contentDescription = "New tab in group",
                tint = p.textSecondary,
                modifier = Modifier.size(16.dp).clickable { onAddTab() },
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Filled.Edit,
                contentDescription = "Edit group",
                tint = p.textSecondary,
                modifier = Modifier.size(15.dp).clickable { onStartEdit() },
            )
        }
        if (editing) {
            Spacer(Modifier.height(8.dp))
            BasicTextField(
                value = editingName,
                onValueChange = onEditingName,
                singleLine = true,
                textStyle = TextStyle(color = p.textPrimary, fontSize = 13.sp),
                cursorBrush = SolidColor(tint),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = if (p.isDark) 0.1f else 0.7f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AeroGroupColors.forEachIndexed { i, c ->
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(
                                width = if (i == group.colorIndex) 2.dp else 0.dp,
                                color = Color.White,
                                shape = CircleShape,
                            )
                            .clickable { onColor(i) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AeroPill("Save", filled = true, onClick = onCommitName)
                AeroPill("Delete group", onClick = onDelete)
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
    groupColor: Color? = null,
    onGroup: (() -> Unit)? = null,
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
            if (groupColor != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(groupColor),
                )
                Spacer(Modifier.height(6.dp))
            }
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
                if (onGroup != null) {
                    Box(
                        Modifier.size(20.dp).clip(CircleShape).clickable { onGroup() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Label,
                            contentDescription = "Move to group",
                            tint = p.textSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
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
