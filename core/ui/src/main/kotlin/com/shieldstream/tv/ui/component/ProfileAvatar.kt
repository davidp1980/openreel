package com.shieldstream.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shieldstream.tv.model.ProfileAvatars
import com.shieldstream.tv.ui.theme.LeopardTiles

@Composable
fun ProfileAvatar(
    initial: String,
    avatar: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(size * 0.14f),
) {
    val isLeopard = ProfileAvatars.isLeopard(avatar)
    val (start, end) = ProfileAvatars.colors[ProfileAvatars.safe(avatar)]
    val brush = remember(start, end, isLeopard) {
        if (isLeopard) LeopardTiles.accentBrush else Brush.linearGradient(listOf(Color(start), Color(end)))
    }
    Box(
        modifier
            .size(size)
            .background(brush, shape)
            .then(
                if (isLeopard) Modifier.background(Color(0xFF2B061B).copy(alpha = 0.24f), shape)
                else Modifier,
            )
            .border(
                width = if (isLeopard) 1.5.dp else 1.dp,
                color = if (isLeopard) Color(0xFFFFC4E5).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.12f),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = (size.value * 0.48f).sp,
            style = if (isLeopard) {
                TextStyle(shadow = Shadow(color = Color(0xFF240316), offset = Offset(0f, 1.5f), blurRadius = 6f))
            } else {
                TextStyle.Default
            },
        )
    }
}
