package com.arundharamods.detector.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.arundharamods.detector.checks.BearMood
import kotlinx.coroutines.delay

/**
 * Original Bubu & Dudu-inspired minimalist bear duo peeking calmly atop the Hero Card.
 * Reacts cleanly across IDLE, SCAN, OK (happy + sparkles), WARN (suspicious side-eye + ?),
 * and ERR (angry V-brows + anger vein mark). Tap to hop!
 */
@Composable
fun BearDuoPeek(
    mood: BearMood,
    modifier: Modifier = Modifier
) {
    var hopTick by remember { mutableIntStateOf(0) }
    var hopping by remember { mutableIntStateOf(0) }
    LaunchedEffect(hopTick) {
        if (hopTick > 0) {
            hopping = 1
            delay(220)
            hopping = 0
        }
    }
    val hopY by animateFloatAsState(
        targetValue = if (hopping == 1) -7f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bearHop"
    )

    val espresso = Color(0xFF4A1520)
    val cream = Color(0xFFFBE4EA)
    val cocoa = Color(0xFFD4685E)
    val blush = when (mood) {
        BearMood.OK -> Color(0xFFFF477E)
        BearMood.ERR -> Color(0xFFFF294E)
        BearMood.WARN -> Color(0xFFFF8B9E)
        else -> Color(0xFFFF6B91)
    }
    val blushAlpha = if (mood == BearMood.ERR) 0.88f else 0.72f

    Canvas(
        modifier = modifier
            .width(120.dp)
            .height(46.dp)
            .offset(y = hopY.dp)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { hopTick++ }
    ) {
        val sx = size.width / 120f
        val sy = size.height / 46f
        fun pt(x: Float, y: Float) = Offset(x * sx, y * sy)
        fun sw(w: Float) = w * sx

        // Mood FX floating above
        when (mood) {
            BearMood.OK -> {
                // Heart between bears
                val h = Path().apply {
                    moveTo(59.5f * sx, 16f * sy)
                    cubicTo(59.5f * sx, 16f * sy, 56f * sx, 13.4f * sy, 56f * sx, 10.6f * sy)
                    cubicTo(56f * sx, 8.2f * sy, 59.2f * sx, 8.2f * sy, 59.5f * sx, 10.8f * sy)
                    cubicTo(59.8f * sx, 8.2f * sy, 63f * sx, 8.2f * sy, 63f * sx, 10.6f * sy)
                    cubicTo(63f * sx, 13.4f * sy, 59.5f * sx, 16f * sy, 59.5f * sx, 16f * sy)
                    close()
                }
                drawPath(h, Color(0xFFFF2E79))
                // Luminous achievement green sparkles
                fun star(cx: Float, cy: Float, r: Float, c: Color) {
                    val p = Path().apply {
                        moveTo(cx * sx, (cy - r) * sy)
                        lineTo((cx + r * 0.3f) * sx, (cy - r * 0.25f) * sy)
                        lineTo((cx + r) * sx, cy * sy)
                        lineTo((cx + r * 0.3f) * sx, (cy + r * 0.25f) * sy)
                        lineTo(cx * sx, (cy + r) * sy)
                        lineTo((cx - r * 0.3f) * sx, (cy + r * 0.25f) * sy)
                        lineTo((cx - r) * sx, cy * sy)
                        lineTo((cx - r * 0.3f) * sx, (cy - r * 0.25f) * sy)
                        close()
                    }
                    drawPath(p, c)
                }
                star(16f, 15f, 4.4f, Color(0xFF22FF7A))
                star(101f, 13.5f, 3.8f, Color(0xFF69F0AE))
            }
            BearMood.WARN -> {
                // Amber '?' mark above right bear
                val q = Path().apply {
                    moveTo(95.5f * sx, 9.5f * sy)
                    cubicTo(95.5f * sx, 6.2f * sy, 101.8f * sx, 6.2f * sy, 101.8f * sx, 9.6f * sy)
                    cubicTo(101.8f * sx, 12f * sy, 98.7f * sx, 12f * sy, 98.7f * sx, 14.2f * sy)
                }
                drawPath(q, Color(0xFFFFB020), style = Stroke(sw(2.0f), cap = StrokeCap.Round))
                drawCircle(Color(0xFFFFB020), radius = 1.15f * sx, center = pt(98.7f, 17.2f))
            }
            BearMood.ERR -> {
                // Crimson anger vein mark
                val c = Color(0xFFFF3B5C)
                val v1 = Path().apply {
                    moveTo(96.5f * sx, 8f * sy); lineTo(99.5f * sx, 11.5f * sy); lineTo(96.5f * sx, 13f * sy)
                }
                val v2 = Path().apply {
                    moveTo(104.2f * sx, 9.3f * sy); lineTo(101f * sx, 12.2f * sy); lineTo(104.4f * sx, 14.8f * sy)
                }
                val v3 = Path().apply {
                    moveTo(97.8f * sx, 16.5f * sy); lineTo(100.5f * sx, 14f * sy); lineTo(103.2f * sx, 16.5f * sy)
                }
                listOf(v1, v2, v3).forEach {
                    drawPath(it, c, style = Stroke(sw(1.9f), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            else -> Unit
        }

        // Cream Panda (left)
        drawCircle(espresso, radius = 6f * sx, center = pt(25f, 17.5f))
        drawCircle(espresso, radius = 6f * sx, center = pt(54f, 17.5f))
        drawOval(cream, topLeft = pt(22f, 16.5f), size = Size(38f * sx, 32f * sy))
        drawOval(blush.copy(alpha = blushAlpha), topLeft = pt(25.8f, 30.5f), size = Size(8.4f * sx, 5f * sy))
        drawOval(blush.copy(alpha = blushAlpha), topLeft = pt(47.8f, 30.5f), size = Size(8.4f * sx, 5f * sy))

        // Cocoa Bear (right)
        drawCircle(espresso, radius = 5.5f * sx, center = pt(62f, 19.5f))
        drawCircle(espresso, radius = 5.5f * sx, center = pt(91f, 19.5f))
        drawOval(cocoa, topLeft = pt(57f, 18.5f), size = Size(36f * sx, 30f * sy))
        drawOval(blush.copy(alpha = (blushAlpha - 0.05f).coerceAtLeast(0.5f)), topLeft = pt(61.2f, 31.1f), size = Size(7.6f * sx, 4.8f * sy))
        drawOval(blush.copy(alpha = (blushAlpha - 0.05f).coerceAtLeast(0.5f)), topLeft = pt(81.2f, 31.1f), size = Size(7.6f * sx, 4.8f * sy))

        when (mood) {
            BearMood.OK -> {
                // Happy ^ ^ curved eyes + joyful open grins
                listOf(31f to 27.5f, 44f to 27.5f).forEach { (x, y) ->
                    val arc = Path().apply {
                        moveTo(x * sx, y * sy)
                        quadraticTo((x + 3.5f) * sx, (y - 4.5f) * sy, (x + 7f) * sx, y * sy)
                    }
                    drawPath(arc, espresso, style = Stroke(sw(2.1f), cap = StrokeCap.Round))
                }
                val pm = Path().apply {
                    moveTo(36f * sx, 32f * sy)
                    quadraticTo(41f * sx, 38.5f * sy, 46f * sx, 32f * sy)
                    close()
                }
                drawPath(pm, Color(0xFFFF3B6B))
                drawPath(pm, espresso, style = Stroke(sw(1.5f), join = StrokeJoin.Round))

                listOf(65.5f to 28.5f, 77.5f to 28.5f).forEach { (x, y) ->
                    val arc = Path().apply {
                        moveTo(x * sx, y * sy)
                        quadraticTo((x + 3.5f) * sx, (y - 4.5f) * sy, (x + 7f) * sx, y * sy)
                    }
                    drawPath(arc, espresso, style = Stroke(sw(2.1f), cap = StrokeCap.Round))
                }
                val dm = Path().apply {
                    moveTo(70.5f * sx, 32.5f * sy)
                    quadraticTo(75f * sx, 38f * sy, 79.5f * sx, 32.5f * sy)
                    close()
                }
                drawPath(dm, Color(0xFFFF3B6B))
                drawPath(dm, espresso, style = Stroke(sw(1.5f), join = StrokeJoin.Round))
            }
            BearMood.WARN -> {
                // Suspicious side-eye + asymmetric brows + crooked/wavy smirk
                val pb1 = Path().apply {
                    moveTo(31f * sx, 22.5f * sy); quadraticTo(34.5f * sx, 20.5f * sy, 38f * sx, 22.5f * sy)
                }
                drawPath(pb1, espresso, style = Stroke(sw(1.7f), cap = StrokeCap.Round))
                drawLine(espresso, pt(44f, 23.5f), pt(51f, 23.5f), strokeWidth = sw(1.8f), cap = StrokeCap.Round)
                drawLine(espresso, pt(31f, 27.2f), pt(38f, 27.2f), strokeWidth = sw(1.8f), cap = StrokeCap.Round)
                drawLine(espresso, pt(44f, 27.2f), pt(51f, 27.2f), strokeWidth = sw(1.8f), cap = StrokeCap.Round)
                drawCircle(espresso, 1.9f * sx, pt(35.8f, 29f))
                drawCircle(espresso, 1.9f * sx, pt(48.8f, 29f))
                drawLine(espresso, pt(37.5f, 34.5f), pt(44.5f, 33.2f), strokeWidth = sw(1.7f), cap = StrokeCap.Round)

                drawLine(espresso, pt(65.5f, 24f), pt(72.5f, 24.4f), strokeWidth = sw(1.8f), cap = StrokeCap.Round)
                val db2 = Path().apply {
                    moveTo(77.5f * sx, 23.2f * sy); quadraticTo(81f * sx, 20.4f * sy, 84.5f * sx, 22.8f * sy)
                }
                drawPath(db2, espresso, style = Stroke(sw(1.7f), cap = StrokeCap.Round))
                drawLine(espresso, pt(65.5f, 28f), pt(72.5f, 28f), strokeWidth = sw(1.8f), cap = StrokeCap.Round)
                drawLine(espresso, pt(77.5f, 28f), pt(84.5f, 28f), strokeWidth = sw(1.8f), cap = StrokeCap.Round)
                drawCircle(espresso, 1.9f * sx, pt(67.8f, 29.8f))
                drawCircle(espresso, 1.9f * sx, pt(79.8f, 29.8f))
                val dm = Path().apply {
                    moveTo(70.5f * sx, 34.5f * sy)
                    quadraticTo(72.5f * sx, 33f * sy, 75f * sx, 34.5f * sy)
                    quadraticTo(77.5f * sx, 36f * sy, 79.5f * sx, 34.5f * sy)
                }
                drawPath(dm, espresso, style = Stroke(sw(1.6f), cap = StrokeCap.Round))
            }
            BearMood.ERR -> {
                // Angry V-shaped brows + fierce scowls
                drawLine(espresso, pt(30.5f, 22.2f), pt(38.5f, 26f), strokeWidth = sw(2.3f), cap = StrokeCap.Round)
                drawLine(espresso, pt(51.5f, 22.2f), pt(43.5f, 26f), strokeWidth = sw(2.3f), cap = StrokeCap.Round)
                drawCircle(espresso, 2.1f * sx, pt(34.8f, 28.6f))
                drawCircle(espresso, 2.1f * sx, pt(47.2f, 28.6f))
                val pm = Path().apply {
                    moveTo(36.5f * sx, 35.8f * sy)
                    quadraticTo(41f * sx, 31.2f * sy, 45.5f * sx, 35.8f * sy)
                }
                drawPath(pm, espresso, style = Stroke(sw(1.9f), cap = StrokeCap.Round))

                drawLine(espresso, pt(65f, 23f), pt(73f, 26.8f), strokeWidth = sw(2.3f), cap = StrokeCap.Round)
                drawLine(espresso, pt(85f, 23f), pt(77f, 26.8f), strokeWidth = sw(2.3f), cap = StrokeCap.Round)
                drawCircle(espresso, 2.1f * sx, pt(69f, 29.4f))
                drawCircle(espresso, 2.1f * sx, pt(81f, 29.4f))
                val dm = Path().apply {
                    moveTo(69.8f * sx, 36.2f * sy)
                    quadraticTo(75f * sx, 31f * sy, 80.2f * sx, 36.2f * sy)
                    close()
                }
                drawPath(dm, espresso)
            }
            BearMood.SCAN -> {
                drawCircle(espresso, 2.3f * sx, pt(34.5f, 28f))
                drawCircle(espresso, 2.3f * sx, pt(47.5f, 28f))
                drawOval(espresso, topLeft = pt(38.9f, 32.2f), size = Size(4.2f * sx, 3.6f * sy))
                drawLine(espresso, pt(66.5f, 24f), pt(72f, 24.8f), strokeWidth = sw(1.6f), cap = StrokeCap.Round)
                drawLine(espresso, pt(83.5f, 24f), pt(78f, 24.8f), strokeWidth = sw(1.6f), cap = StrokeCap.Round)
                drawCircle(espresso, 2.2f * sx, pt(69f, 29f))
                drawCircle(espresso, 2.2f * sx, pt(81f, 29f))
                drawRoundRect(
                    espresso,
                    topLeft = pt(73f, 32.9f),
                    size = Size(4f * sx, 3f * sy),
                    cornerRadius = CornerRadius(2f * sx, 2f * sy)
                )
            }
            BearMood.IDLE -> {
                drawCircle(espresso, 2.3f * sx, pt(34.5f, 28f))
                drawCircle(espresso, 2.3f * sx, pt(47.5f, 28f))
                val pm = Path().apply {
                    moveTo(38f * sx, 33.8f * sy); quadraticTo(41f * sx, 36.4f * sy, 44f * sx, 33.8f * sy)
                }
                drawPath(pm, espresso, style = Stroke(sw(1.6f), cap = StrokeCap.Round))
                drawCircle(espresso, 2.2f * sx, pt(69f, 29f))
                drawCircle(espresso, 2.2f * sx, pt(81f, 29f))
                val dm = Path().apply {
                    moveTo(71f * sx, 34.4f * sy)
                    quadraticTo(73f * sx, 36.4f * sy, 75f * sx, 34.4f * sy)
                    quadraticTo(77f * sx, 36.4f * sy, 79f * sx, 34.4f * sy)
                }
                drawPath(dm, espresso, style = Stroke(sw(1.5f), cap = StrokeCap.Round))
            }
        }
    }
}
