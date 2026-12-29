package com.arundharamods.detector.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * CursorSwarm-inspired multi-agent choreography that targets real measured
 * component bounds ([targetRects]) and drives [onStepChange] / [onTypingFraction]
 * so cards, scan lines, headline typing, and Basic/Device/Strong pills actually
 * pop into view as each agent clicks them.
 */
@Composable
fun CursorSwarmOverlay(
    playTrigger: Int,
    modeLabel: String,
    targetRects: Map<String, Rect>,
    isFlaggedMode: Boolean = false,
    colors: AppColors,
    onStepChange: (Int) -> Unit = {},
    onTypingFraction: (Float) -> Unit = {},
    onFinished: () -> Unit = {}
) {
    if (playTrigger <= 0) return

    var visible by remember(playTrigger) { mutableStateOf(true) }
    if (!visible) return

    val ease = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val maxTagXPx = (wPx - with(density) { 82.dp.toPx() }).coerceAtLeast(0f)

        val layoutX = remember(playTrigger) { Animatable(-60f) }
        val layoutY = remember(playTrigger) { Animatable(hPx * 0.14f) }
        val shieldX = remember(playTrigger) { Animatable(wPx + 40f) }
        val shieldY = remember(playTrigger) { Animatable(hPx * 0.20f) }
        val verifyX = remember(playTrigger) { Animatable(wPx * 0.50f) }
        val verifyY = remember(playTrigger) { Animatable(hPx + 40f) }

        val layoutScale = remember(playTrigger) { Animatable(1f) }
        val shieldScale = remember(playTrigger) { Animatable(1f) }

        val cursorsAlpha = remember(playTrigger) { Animatable(0f) }
        val marqueeAlpha = remember(playTrigger) { Animatable(0f) }
        var marqueeRect by remember(playTrigger) { mutableStateOf(Rect(20f, hPx * 0.2f, wPx - 20f, hPx * 0.42f)) }
        val scanLineY = remember(playTrigger) { Animatable(0f) }
        val scanLineAlpha = remember(playTrigger) { Animatable(0f) }
        val sparkProgress = remember(playTrigger) { Animatable(0f) }

        var sparkOrigin by remember(playTrigger) { mutableStateOf(Offset(wPx * 0.5f, hPx * 0.35f)) }
        var sparkColor by remember(playTrigger) { mutableStateOf(colors.seed) }
        var hudText by remember(playTrigger) { mutableStateOf("SWARM · $modeLabel") }
        var pct by remember(playTrigger) { mutableIntStateOf(0) }

        fun rectOr(key: String, fallback: Rect): Rect = targetRects[key] ?: fallback

        suspend fun emitSparks(at: Offset, color: Color) {
            sparkOrigin = at
            sparkColor = color
            sparkProgress.snapTo(0f)
            sparkProgress.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
        }

        LaunchedEffect(playTrigger) {
            val hasPlayTargets = targetRects.containsKey("badge_0")
            val hasHomeTargets = targetRects.containsKey("home_badge_1")
            if (hasPlayTargets) {
                onStepChange(1)
                onTypingFraction(0f)
            } else if (hasHomeTargets) {
                onStepChange(10)
            }
            cursorsAlpha.animateTo(1f, tween(180))

            if (hasPlayTargets) {
                // 1. LAYOUT frames Hero Card
                val hero = rectOr("hero", Rect(24f, hPx * 0.16f, wPx - 24f, hPx * 0.46f))
                hudText = "LAYOUT · HERO FRAME"
                pct = 20
                marqueeRect = hero
                marqueeAlpha.snapTo(0.95f)
                launch { layoutX.animateTo(hero.right - 36f, tween(340, easing = ease)) }
                launch { layoutY.animateTo(hero.bottom - 18f, tween(340, easing = ease)) }
                launch { shieldX.animateTo(wPx * 0.72f, tween(360, easing = ease)) }
                launch { shieldY.animateTo(hero.top + 32f, tween(360, easing = ease)) }
                launch { verifyX.animateTo(wPx * 0.32f, tween(380, easing = ease)) }
                launch { verifyY.animateTo(hero.bottom + 24f, tween(380, easing = ease)) }
                delay(360)

                layoutScale.animateTo(0.84f, tween(90))
                onStepChange(2)
                launch { layoutScale.animateTo(1f, tween(140)) }
                emitSparks(Offset(hero.right - 28f, hero.bottom - 14f), colors.seed)
                marqueeAlpha.animateTo(0f, tween(140))

                // 2. SHIELD scans shield ring + VERIFY types headline
                val shield = rectOr("shield", Rect(wPx * 0.4f, hero.top + 20f, wPx * 0.6f, hero.top + 100f))
                val headline = rectOr("headline", Rect(40f, shield.bottom + 20f, wPx - 40f, shield.bottom + 48f))
                hudText = "SHIELD + VERIFY · SCAN"
                pct = 48
                launch { shieldX.animateTo(shield.center.x, tween(280, easing = ease)) }
                launch { shieldY.animateTo(shield.center.y, tween(280, easing = ease)) }
                launch { verifyX.animateTo(headline.right - 24f, tween(300, easing = ease)) }
                launch { verifyY.animateTo(headline.center.y, tween(300, easing = ease)) }

                scanLineAlpha.snapTo(1f)
                scanLineY.snapTo(0f)
                launch { scanLineY.animateTo(1f, tween(460, easing = LinearEasing)) }
                for (step in 1..10) {
                    onTypingFraction(step / 10f)
                    delay(48)
                }
                scanLineAlpha.animateTo(0f, tween(120))

                // 3. LAYOUT reveals Verdicts Card
                val verdicts = rectOr("verdicts", Rect(24f, hero.bottom + 16f, wPx - 24f, hero.bottom + 220f))
                hudText = "LAYOUT · VERDICTS"
                pct = 65
                marqueeRect = verdicts
                marqueeAlpha.animateTo(0.9f, tween(120))
                launch { layoutX.animateTo(verdicts.left + 24f, tween(260, easing = ease)) }
                launch { layoutY.animateTo(verdicts.top + 14f, tween(260, easing = ease)) }
                delay(240)
                onStepChange(3)
                marqueeAlpha.animateTo(0f, tween(120))

                // 4. SHIELD clicks Basic, Device, Strong pills one by one
                val badgeSteps = listOf("badge_0" to 4, "badge_1" to 5, "badge_2" to 6)
                for ((key, stepVal) in badgeSteps) {
                    val br = rectOr(key, Rect(wPx - 96f, verdicts.top + 20f, wPx - 36f, verdicts.top + 48f))
                    hudText = "SHIELD · ${key.uppercase()}"
                    pct = 68 + (stepVal - 3) * 8
                    launch { shieldX.animateTo(br.center.x, tween(200, easing = ease)) }
                    launch { shieldY.animateTo(br.center.y, tween(200, easing = ease)) }
                    delay(210)
                    shieldScale.animateTo(0.82f, tween(80))
                    onStepChange(stepVal)
                    launch { shieldScale.animateTo(1f, tween(130)) }
                    emitSparks(br.center, colors.pass)
                }

                // 5. Reveal Play Services Details
                val details = rectOr("details", Rect(24f, verdicts.bottom + 16f, wPx - 24f, verdicts.bottom + 110f))
                hudText = "VERIFY · DETAILS"
                pct = 96
                launch { verifyX.animateTo(details.right - 36f, tween(240, easing = ease)) }
                launch { verifyY.animateTo(details.center.y, tween(240, easing = ease)) }
                delay(200)
                onStepChange(7)
                emitSparks(Offset(details.right - 32f, details.center.y), colors.warn)
            } else if (hasHomeTargets) {
                val accentSpark = if (isFlaggedMode) colors.err else colors.pass
                val focusRect = if (isFlaggedMode && targetRects.containsKey("home_findings")) {
                    rectOr("home_findings", Rect(24f, hPx * 0.18f, wPx - 24f, hPx * 0.40f))
                } else {
                    rectOr("home_filter", Rect(24f, hPx * 0.22f, wPx - 24f, hPx * 0.30f))
                }

                // 1. Focus Findings (if root/mod detected) or Filter Bar (if clean)
                hudText = if (isFlaggedMode) "LAYOUT · FLAGGED" else "LAYOUT · CLEAN TIERS"
                pct = 24
                marqueeRect = focusRect
                marqueeAlpha.snapTo(0.95f)
                launch { layoutX.animateTo(focusRect.right - 36f, tween(300, easing = ease)) }
                launch { layoutY.animateTo(focusRect.bottom - 14f, tween(300, easing = ease)) }
                launch { shieldX.animateTo(focusRect.center.x, tween(320, easing = ease)) }
                launch { shieldY.animateTo(focusRect.center.y, tween(320, easing = ease)) }
                launch { verifyX.animateTo(focusRect.left + 28f, tween(340, easing = ease)) }
                launch { verifyY.animateTo(focusRect.top + 18f, tween(340, easing = ease)) }
                delay(320)

                layoutScale.animateTo(0.84f, tween(80))
                onStepChange(12)
                launch { layoutScale.animateTo(1f, tween(130)) }
                emitSparks(Offset(focusRect.right - 28f, focusRect.bottom - 14f), accentSpark)
                marqueeAlpha.animateTo(0f, tween(120))

                // 2. Sweep scan line over focus card, then reveal tier rows
                scanLineAlpha.snapTo(1f)
                scanLineY.snapTo(0f)
                launch { scanLineY.animateTo(1f, tween(380, easing = LinearEasing)) }
                delay(380)
                scanLineAlpha.animateTo(0f, tween(120))
                onStepChange(13)

                // 3. SHIELD clicks EASY, MODERATE, ADVANCED badges one by one
                val homeBadges = listOf(
                    Triple("home_badge_1", 14, "EASY"),
                    Triple("home_badge_2", 15, "MODERATE"),
                    Triple("home_badge_3", 16, "ADVANCED")
                )
                for ((key, stepVal, label) in homeBadges) {
                    val rawBr = rectOr(key, Rect(wPx - 108f, hPx * (0.40f + (stepVal - 14) * 0.11f), wPx - 32f, hPx * (0.45f + (stepVal - 14) * 0.11f)))
                    val clampedY = rawBr.center.y.coerceIn(hPx * 0.14f, hPx * 0.84f)
                    hudText = if (isFlaggedMode) "SHIELD · $label" else "VERIFY · $label"
                    pct = 55 + (stepVal - 13) * 14
                    launch { shieldX.animateTo(rawBr.center.x, tween(210, easing = ease)) }
                    launch { shieldY.animateTo(clampedY, tween(210, easing = ease)) }
                    delay(220)
                    shieldScale.animateTo(0.82f, tween(80))
                    onStepChange(stepVal)
                    launch { shieldScale.animateTo(1f, tween(130)) }
                    emitSparks(Offset(rawBr.center.x, clampedY), accentSpark)
                }
            } else {
                // Fallback
                val lower = Rect(24f, hPx * 0.48f, wPx - 24f, hPx * 0.70f)
                hudText = "VERIFY · CHECK CARDS"
                pct = 86
                marqueeRect = lower
                marqueeAlpha.animateTo(0.85f, tween(140))
                launch { verifyX.animateTo(lower.right - 32f, tween(320, easing = ease)) }
                launch { verifyY.animateTo(lower.center.y, tween(320, easing = ease)) }
                delay(340)
                emitSparks(Offset(lower.right - 32f, lower.center.y), colors.pass)
                marqueeAlpha.animateTo(0f, tween(140))
            }

            // 6. Clean edge exit
            hudText = "SWARM · DONE"
            pct = 100
            onStepChange(99)
            onTypingFraction(1f)
            launch { layoutX.animateTo(-90f, tween(300, easing = ease)) }
            launch { layoutY.animateTo(hPx * 0.12f, tween(300, easing = ease)) }
            launch { shieldX.animateTo(wPx + 90f, tween(300, easing = ease)) }
            launch { shieldY.animateTo(hPx * 0.16f, tween(300, easing = ease)) }
            launch { verifyX.animateTo(wPx * 0.5f, tween(300, easing = ease)) }
            launch { verifyY.animateTo(hPx + 90f, tween(300, easing = ease)) }
            cursorsAlpha.animateTo(0f, tween(280))
            visible = false
            onFinished()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(cursorsAlpha.value)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val lx = layoutX.value.coerceIn(0f, wPx)
                val ly = layoutY.value.coerceIn(0f, hPx)
                if (marqueeAlpha.value > 0.05f) {
                    val guideCol = colors.seed.copy(alpha = 0.25f * marqueeAlpha.value)
                    drawLine(guideCol, Offset(0f, ly), Offset(wPx, ly), strokeWidth = 1.dp.toPx())
                    drawLine(guideCol, Offset(lx, 0f), Offset(lx, hPx), strokeWidth = 1.dp.toPx())

                    // Figma-style red/coral ruler guide along the card's left edge (swarm-cursors style)
                    drawLine(
                        color = colors.err.copy(alpha = 0.72f * marqueeAlpha.value),
                        start = Offset(marqueeRect.left, 0f),
                        end = Offset(marqueeRect.left, hPx),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )

                    drawRoundRect(
                        color = colors.seed.copy(alpha = 0.09f * marqueeAlpha.value),
                        topLeft = marqueeRect.topLeft,
                        size = marqueeRect.size,
                        cornerRadius = CornerRadius(16.dp.toPx())
                    )
                    drawRoundRect(
                        color = colors.seed.copy(alpha = 0.85f * marqueeAlpha.value),
                        topLeft = marqueeRect.topLeft,
                        size = marqueeRect.size,
                        cornerRadius = CornerRadius(16.dp.toPx()),
                        style = Stroke(
                            width = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                        )
                    )
                }

                if (scanLineAlpha.value > 0.01f) {
                    val shield = rectOr("shield", Rect(wPx * 0.35f, hPx * 0.20f, wPx * 0.65f, hPx * 0.34f))
                    val y = shield.top + scanLineY.value * shield.height
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, colors.pass.copy(alpha = scanLineAlpha.value), Color.Transparent)
                        ),
                        start = Offset(shield.left - 12f, y),
                        end = Offset(shield.right + 12f, y),
                        strokeWidth = 2.5.dp.toPx()
                    )
                }

                val sp = sparkProgress.value
                if (sp > 0.01f && sp < 0.99f) {
                    val maxR = 30.dp.toPx()
                    for (i in 0 until 8) {
                        val ang = (Math.PI * 2.0 * i) / 8.0
                        val dist = maxR * sp
                        drawCircle(
                            color = sparkColor.copy(alpha = (1f - sp)),
                            radius = 3.dp.toPx() * (1f - sp * 0.5f),
                            center = Offset(
                                sparkOrigin.x + (cos(ang) * dist).toFloat(),
                                sparkOrigin.y + (sin(ang) * dist).toFloat()
                            )
                        )
                    }
                }
            }

            // Live Figma-style W x H dimension badge while drawing a box (swarm-cursors style)
            if (marqueeAlpha.value > 0.15f) {
                val dimW = marqueeRect.width.roundToInt()
                val dimH = marqueeRect.height.roundToInt()
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (marqueeRect.right - 92f).roundToInt().coerceIn(12, maxTagXPx.roundToInt()),
                                y = (marqueeRect.bottom + 4f).roundToInt().coerceIn(20, (hPx - 48f).roundToInt())
                            )
                        }
                        .clip(RoundedCornerShape(5.dp))
                        .background(colors.seed)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "$dimW × $dimH",
                        color = Color(0xFF110D10),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(top = 52.dp, start = 16.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceSolid.copy(alpha = 0.92f))
                    .border(1.dp, colors.border, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(colors.pass))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "$hudText · $pct%",
                    color = colors.text,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }

            AgentCursorTag(
                name = "LAYOUT",
                color = colors.seed,
                scale = layoutScale.value,
                xPx = layoutX.value.roundToInt().coerceIn(-70, maxTagXPx.roundToInt()),
                yPx = layoutY.value.roundToInt()
            )
            AgentCursorTag(
                name = "SHIELD",
                color = colors.pass,
                scale = shieldScale.value,
                xPx = shieldX.value.roundToInt().coerceIn(-70, maxTagXPx.roundToInt()),
                yPx = shieldY.value.roundToInt()
            )
            AgentCursorTag(
                name = "VERIFY",
                color = colors.warn,
                scale = 1f,
                xPx = verifyX.value.roundToInt().coerceIn(-70, maxTagXPx.roundToInt()),
                yPx = verifyY.value.roundToInt()
            )
        }
    }
}

@Composable
private fun AgentCursorTag(
    name: String,
    color: Color,
    scale: Float,
    xPx: Int,
    yPx: Int
) {
    Box(
        modifier = Modifier
            .offset { IntOffset(xPx, yPx) }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val p = Path().apply {
                moveTo(2f, 2f)
                lineTo(size.width * 0.88f, size.height * 0.48f)
                lineTo(size.width * 0.48f, size.height * 0.58f)
                lineTo(size.width * 0.34f, size.height * 0.92f)
                close()
            }
            drawPath(p, color = color)
            drawPath(p, color = Color(0xFF110D10), style = Stroke(width = 1.4.dp.toPx()))
        }
        Box(
            modifier = Modifier
                .padding(start = 14.dp, top = 13.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(color)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = name,
                color = Color(0xFF110D10),
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
