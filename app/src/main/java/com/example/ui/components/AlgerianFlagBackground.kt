package com.example.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val AlgeriaGreen = Color(0xFF006233)
private val AlgeriaWhite = Color(0xFFF3F6F4)
private val AlgeriaRed = Color(0xFFD21034)
private val ObsidianOverlay = Color(0xFF070C12)
private val ScrimColor = ObsidianOverlay.copy(alpha = 0.54f)

@Composable
fun AlgerianFlagBackground(
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val halfW = w / 2f

                val cx = halfW
                val cy = h * 0.48f
                val outerR = min(w, h) * 0.30f
                val innerR = outerR * 0.80f
                val innerOffsetX = outerR * 0.40f

                val outerCircle = Path().apply {
                    addOval(Rect(center = Offset(cx, cy), radius = outerR))
                }
                val innerCircle = Path().apply {
                    addOval(Rect(center = Offset(cx + innerOffsetX, cy), radius = innerR))
                }
                val crescent = Path.combine(
                    operation = PathOperation.Difference,
                    path1 = outerCircle,
                    path2 = innerCircle
                )

                val starOuterR = outerR * 0.42f
                val starInnerR = starOuterR * 0.381966f
                val starCx = cx + outerR * 0.52f
                val starPath = Path().apply {
                    for (i in 0 until 10) {
                        val angle = PI + i * (PI / 5.0)
                        val r = if (i % 2 == 0) starOuterR else starInnerR
                        val px = (starCx + r * cos(angle)).toFloat()
                        val py = (cy + r * sin(angle)).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }

                val verticalGradient = Brush.verticalGradient(
                    colors = listOf(
                        ObsidianOverlay.copy(alpha = 0.42f),
                        Color.Transparent,
                        ObsidianOverlay.copy(alpha = 0.58f)
                    )
                )

                onDrawBehind {
                    drawRect(
                        color = AlgeriaGreen,
                        topLeft = Offset.Zero,
                        size = Size(halfW, h)
                    )
                    drawRect(
                        color = AlgeriaWhite,
                        topLeft = Offset(halfW, 0f),
                        size = Size(w - halfW, h)
                    )
                    drawPath(path = crescent, color = AlgeriaRed)
                    drawPath(path = starPath, color = AlgeriaRed)
                    drawRect(
                        color = ScrimColor,
                        topLeft = Offset.Zero,
                        size = size
                    )
                    drawRect(
                        brush = verticalGradient,
                        topLeft = Offset.Zero,
                        size = size
                    )
                }
            }
    )
}
