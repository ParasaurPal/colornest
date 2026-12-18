package com.colornest.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun MinimalSwatchDots(
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp
) {
    val colors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.primaryContainer
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        colors.forEach { dotColor ->
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
        }
    }
}

@Composable
fun SketchbookDivider(
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth()
    ) {
        HorizontalDivider(
            color = lineColor,
            thickness = 1.dp,
            modifier = Modifier.weight(1f)
        )
        MinimalSwatchDots(
            dotSize = 6.dp,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        HorizontalDivider(
            color = lineColor,
            thickness = 1.dp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun BotanicalLineFlourish(
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    val accentColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
    ) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)

        // Delicate horizon stem
        val stem = Path().apply {
            moveTo(0f, h * 0.78f)
            cubicTo(w * 0.28f, h * 0.62f, w * 0.66f, h * 0.88f, w, h * 0.56f)
        }
        drawPath(stem, color = lineColor, style = stroke)

        // Minimalist leaf arcs
        val leaf1 = Path().apply {
            moveTo(w * 0.22f, h * 0.70f)
            quadraticTo(w * 0.26f, h * 0.22f, w * 0.34f, h * 0.36f)
            quadraticTo(w * 0.30f, h * 0.68f, w * 0.22f, h * 0.70f)
        }
        drawPath(leaf1, color = accentColor, style = stroke)

        val leaf2 = Path().apply {
            moveTo(w * 0.72f, h * 0.74f)
            quadraticTo(w * 0.78f, h * 0.20f, w * 0.86f, h * 0.34f)
            quadraticTo(w * 0.81f, h * 0.68f, w * 0.72f, h * 0.74f)
        }
        drawPath(leaf2, color = accentColor, style = stroke)

        drawCircle(
            color = accentColor,
            radius = 2.5.dp.toPx(),
            center = Offset(w * 0.50f, h * 0.42f)
        )
    }
}

@Composable
fun TransparencyCheckerboardBackground(
    modifier: Modifier = Modifier,
    squareSize: Dp = 10.dp
) {
    val lightTile = MaterialTheme.colorScheme.surface
    val darkTile = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    Canvas(modifier = modifier) {
        drawRect(color = lightTile)
        val tilePx = squareSize.toPx().coerceAtLeast(4f)
        val cols = kotlin.math.ceil(size.width / tilePx).toInt()
        val rows = kotlin.math.ceil(size.height / tilePx).toInt()
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                if ((row + col) % 2 == 1) {
                    drawRect(
                        color = darkTile,
                        topLeft = Offset(col * tilePx, row * tilePx),
                        size = androidx.compose.ui.geometry.Size(tilePx, tilePx)
                    )
                }
            }
        }
    }
}

