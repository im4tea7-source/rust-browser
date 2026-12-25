package com.ferris.browser.ui.aero

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Visual theme gallery: every card renders its own palette (sky gradient +
 * accent dots), so you can pick a skin by look instead of by name.
 */
@Composable
fun AeroThemePicker(
    currentId: String,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        FerrisThemes.chunked(2).forEach { pair ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { spec ->
                    ThemeCard(
                        spec = spec,
                        selected = spec.id == currentId,
                        onPick = onPick,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ThemeCard(
    spec: FerrisThemeSpec,
    selected: Boolean,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pal = spec.day
    val shape = remember { RoundedCornerShape(18.dp) }
    val sky = remember(spec.id) { Brush.verticalGradient(listOf(pal.skyTop, pal.skyBottom)) }
    val active = aero()

    Column(
        modifier
            .clip(shape)
            .background(sky)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) active.aqua else Color.White.copy(alpha = if (pal.isDark) 0.30f else 0.75f),
                shape = shape,
            )
            .clickable { onPick(spec.id) }
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // accent dots: shows the theme's identity at a glance
            listOf(pal.aqua, pal.lime, pal.blobC).forEach { c ->
                Box(
                    Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                )
                Spacer(Modifier.width(3.dp))
            }
            Spacer(Modifier.weight(1f))
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = active.aqua,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            spec.label,
            color = pal.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            spec.subtitle,
            color = pal.textSecondary,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
