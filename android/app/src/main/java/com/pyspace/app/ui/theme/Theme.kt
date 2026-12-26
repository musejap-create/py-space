package com.pyspace.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object PyColors {
    val Obsidian = Color(0xFF09090C)
    val Card = Color(0xFF121217)
    val CardElevated = Color(0xFF181820)
    val GoldLight = Color(0xFFF2D06B)
    val Gold = Color(0xFFD4AF37)
    val GoldDark = Color(0xFFA67C1E)
    val GoldSoftBg = Color(0xFF1D1910)
    val GoldBorder = Color(0x52D4AF37)
    val SubtleBorder = Color(0x1FFFFFFF)
    val Ivory = Color(0xFFF6F2E7)
    val Muted = Color(0xFF9E988B)
    val Emerald = Color(0xFF34D399)
    val EmeraldBg = Color(0x2634D399)
    val Crimson = Color(0xFFFB7185)
    val CrimsonBg = Color(0x26FB7185)
    val Amber = Color(0xFFFBBF24)

    val GoldBrush = Brush.horizontalGradient(listOf(GoldLight, Gold, GoldDark))
}

private val PyDarkColorScheme = darkColorScheme(
    primary = PyColors.Gold,
    onPrimary = PyColors.Obsidian,
    secondary = PyColors.GoldLight,
    onSecondary = PyColors.Obsidian,
    background = PyColors.Obsidian,
    onBackground = PyColors.Ivory,
    surface = PyColors.Card,
    onSurface = PyColors.Ivory,
    surfaceVariant = PyColors.CardElevated,
    onSurfaceVariant = PyColors.Muted,
    error = PyColors.Crimson,
    outline = PyColors.GoldBorder
)

@Composable
fun PySpaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PyDarkColorScheme,
        content = content
    )
}

@Composable
fun QuotaProgressBar(
    percent: Int,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp
) {
    val clamped = percent.coerceIn(0, 100) / 100f
    val fillBrush = when {
        percent <= 20 -> Brush.horizontalGradient(listOf(PyColors.Crimson, PyColors.Amber))
        else -> PyColors.GoldBrush
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0x24FFFFFF))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .clip(RoundedCornerShape(999.dp))
                .background(fillBrush)
        )
    }
}

fun Modifier.goldCard(highlight: Boolean = false, radius: Dp = 16.dp): Modifier =
    this
        .clip(RoundedCornerShape(radius))
        .background(if (highlight) PyColors.GoldSoftBg else PyColors.Card)
        .border(
            width = 1.dp,
            color = if (highlight) PyColors.Gold else PyColors.SubtleBorder,
            shape = RoundedCornerShape(radius)
        )
