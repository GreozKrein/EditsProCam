package com.editsprocam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object C {
    val bg = Color(0xFF0A0A0C)
    val surface = Color(0xD1141418) // #141418 @ 82%
    val border = Color(0x1FFFFFFF)  // white @ 12%
    val accent = Color(0xFFFF2A6D)
}

@Composable
fun EditsTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = C.accent, onPrimary = Color.White,
        background = C.bg, surface = Color(0xFF141418), onSurface = Color.White,
        surfaceVariant = Color(0xFF1C1C22),
    ),
    content = content,
)

fun Modifier.glass(shape: Shape = RoundedCornerShape(20.dp)): Modifier =
    clip(shape).background(C.surface, shape).border(1.dp, C.border, shape)

@Composable
fun GlassIcon(icon: ImageVector, desc: String, active: Boolean = false, label: String? = null, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(44.dp).glass(CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, desc, tint = if (active) C.accent else Color.White, modifier = Modifier.size(22.dp)) }
        if (label != null) Text(label, fontSize = 10.sp, color = Color.White)
    }
}

@Composable
fun Pill(text: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) C.accent else Color.White.copy(alpha = 0.08f))
            .border(1.dp, C.border, RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(text, fontSize = 13.sp, color = Color.White.copy(alpha = if (enabled) 1f else 0.3f)) }
}
