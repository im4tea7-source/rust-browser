package com.ferris.browser.ui.aero

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One runnable row in the command palette. */
data class AeroCommand(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val icon: ImageVector? = null,
    val keywords: String = "",
    val tint: Color? = null,
    val run: () -> Unit,
)

/**
 * Ctrl+K command palette (v2.6.0).
 *
 * Fuzzy-ish: every whitespace-separated token must appear somewhere in the
 * title, subtitle or keywords (case-insensitive); prefix hits and title hits
 * rank above subtitle hits so typing "the" surfaces *Themes* before
 * "Switch to themeforest.com".
 *
 * With no query it shows actions first and open tabs after, so Enter on an empty
 * box repeats the last useful action.
 */
@Composable
fun AeroCommandPalette(
    commands: List<AeroCommand>,
    initialQuery: String = "",
    onDismiss: () -> Unit,
    onSearchWeb: (String) -> Unit,
) {
    val p = aero()
    var query by remember { mutableStateOf(initialQuery) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val results = remember(query, commands) { rank(commands, query) }

    Box(Modifier.fillMaxSize()) {
        AeroScrim()
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 40.dp),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        if (p.isDark) Color(0xF00A1A26) else Color(0xF2FFFFFF),
                    )
                    .border(1.dp, p.glassBorder, RoundedCornerShape(26.dp))
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = p.textSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = p.textPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(p.aqua),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                results.firstOrNull()?.let {
                                    it.run()
                                    onDismiss()
                                }
                            },
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focus),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text(
                                    "Search or run a command…",
                                    color = p.textSecondary.copy(alpha = 0.75f),
                                    fontSize = 15.sp,
                                )
                            }
                            inner()
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(p.textSecondary.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    ) {
                        Text("esc", color = p.textSecondary, fontSize = 9.5.sp)
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (results.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                        Text(
                            if (query.isBlank()) "No commands" else "Nothing matches “$query”",
                            color = p.textSecondary,
                            fontSize = 12.5.sp,
                        )
                        if (query.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            AeroPill(
                                "Search the web for “$query”",
                                icon = Icons.Filled.Search,
                                filled = true,
                                onClick = {
                                    onSearchWeb(query)
                                    onDismiss()
                                },
                            )
                        }
                    }
                } else {
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(results, key = { it.id }) { cmd ->
                            PaletteRow(cmd) {
                                cmd.run()
                                onDismiss()
                            }
                        }
                    }
                    if (query.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        AeroPill(
                            "Search the web for “$query”",
                            icon = Icons.Filled.Search,
                            onClick = {
                                onSearchWeb(query)
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteRow(cmd: AeroCommand, onClick: () -> Unit) {
    val p = aero()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background((cmd.tint ?: p.aqua).copy(alpha = if (p.isDark) 0.22f else 0.28f)),
            contentAlignment = Alignment.Center,
        ) {
            cmd.icon?.let {
                Icon(it, contentDescription = null, tint = cmd.tint ?: p.aqua, modifier = Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                cmd.title,
                color = p.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (cmd.subtitle.isNotEmpty()) {
                Text(
                    cmd.subtitle,
                    color = p.textSecondary,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Rank commands against a query; blank query keeps the supplied order. */
fun rank(commands: List<AeroCommand>, query: String): List<AeroCommand> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return commands
    val tokens = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
    return commands
        .mapNotNull { cmd ->
            val title = cmd.title.lowercase()
            val sub = cmd.subtitle.lowercase()
            val keys = cmd.keywords.lowercase()
            val haystack = "$title $sub $keys"
            if (!tokens.all { haystack.contains(it) }) return@mapNotNull null
            var score = 0
            if (title.startsWith(q)) score += 100
            if (title.contains(q)) score += 40
            // Shorter titles win ties: "the" should hit *Themes* before "themeforest.net".
            score += ((20 - title.length).coerceAtLeast(0)) * 2
            if (keys.contains(q)) score += 20
            if (sub.contains(q)) score += 10
            tokens.forEach { t ->
                if (title.startsWith(t)) score += 12
                else if (title.contains(t)) score += 6
            }
            cmd to score
        }
        .sortedByDescending { it.second }
        .map { it.first }
}
