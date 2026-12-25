package com.ferris.browser.ui.aero

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class AeroQuickLink(val title: String, val url: String)

/**
 * New-tab / home surface: a glossy Aero sphere, wordmark, search pill and
 * frosted quick-link tiles built from the user's bookmarks.
 */
@Composable
fun AeroStartPage(
    isPrivate: Boolean,
    quickLinks: List<AeroQuickLink>,
    onFocusSearch: () -> Unit,
    onOpenLink: (String) -> Unit,
    rustVersion: String,
    extensionCount: Int,
    modifier: Modifier = Modifier,
) {
    val p = aero()
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(18.dp))

        // ---- Aero sphere logo ----
        Canvas(Modifier.size(104.dp)) {
            val r = size.minDimension / 2f
            val center = Offset(r, r)
            // outer glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(p.aqua.copy(alpha = 0.35f), Color.Transparent),
                    center = center,
                    radius = r * 1.9f,
                ),
                radius = r * 1.9f,
                center = center,
            )
            // glass ball
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        androidx.compose.ui.graphics.lerp(Color.White, p.aqua, 0.45f),
                        p.aqua,
                        p.deep,
                    ),
                    center = Offset(r * 1.28f, r * 1.24f),
                    radius = r * 2.1f,
                ),
                radius = r * 0.92f,
                center = center,
            )
            // specular highlight
            drawOval(
                color = Color.White.copy(alpha = 0.62f),
                topLeft = Offset(r * 0.52f, r * 0.26f),
                size = Size(r * 0.78f, r * 0.42f),
            )
            // lime rim light (bottom-right bounce)
            drawCircle(
                color = p.lime.copy(alpha = 0.55f),
                radius = r * 0.92f,
                center = center,
                style = Stroke(width = r * 0.10f),
            )
            // inner white rim
            drawCircle(
                color = Color.White.copy(alpha = 0.75f),
                radius = r * 0.92f,
                center = center,
                style = Stroke(width = r * 0.035f),
            )
        }

        Spacer(Modifier.height(14.dp))
        Text(
            "RRF",
            color = p.textPrimary,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
        )
        Text(
            if (isPrivate) "Private session · nothing is saved" else "A Rust-powered aero browser",
            color = p.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )

        Spacer(Modifier.height(22.dp))

        // ---- Search pill ----
        GlassCard(
            modifier = Modifier.fillMaxWidth().height(54.dp),
            corner = 27.dp,
            onClick = onFocusSearch,
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = p.aqua, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Search the web with RRF",
                    color = p.textSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Spacer(Modifier.height(26.dp))

        // ---- Quick links ----
        if (quickLinks.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Quick links",
                    color = p.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                AeroChip("${quickLinks.size}")
            }
            Spacer(Modifier.height(10.dp))
            // Chunked rows (avoids nested-scroll grid inside a scrollable column)
            quickLinks.chunked(4).take(3).forEach { rowItems ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowItems.forEach { link ->
                        QuickTile(link, onOpenLink, Modifier.weight(1f))
                    }
                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(18.dp))
        }

        // ---- Engine stats ----
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AeroChip("Rust core $rustVersion")
            AeroChip("MV3 × $extensionCount")
            if (isPrivate) AeroChip("Incognito")
        }

        Spacer(Modifier.height(24.dp))
        Text(
            "RRF Browser · RetroRustFrisbee · Rust core",
            color = p.textSecondary.copy(alpha = 0.7f),
            fontSize = 10.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun QuickTile(
    link: AeroQuickLink,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = aero()
    val letter = link.title.trim().take(1).uppercase().ifBlank { "•" }
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (p.isDark) 0.14f else 0.72f),
                        Color.White.copy(alpha = if (p.isDark) 0.04f else 0.30f),
                    )
                )
            )
            .border(1.dp, Color.White.copy(alpha = if (p.isDark) 0.20f else 0.75f), RoundedCornerShape(20.dp))
            .clickable { onOpen(link.url) }
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            p.aqua.copy(alpha = 0.95f),
                            if (p.isDark) p.deep else p.lime.copy(alpha = 0.9f),
                        )
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.75f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(letter, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(7.dp))
        Text(
            link.title.ifBlank { link.url },
            color = p.textPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
