package com.arundharamods.detector.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arundharamods.detector.checks.BearMood
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val SCAN_INTRO_DURATION_MS = 3400
private const val SCAN_INTRO_OUTRO_START_MS = 2950f

private data class ScanIntroStage(
    val code: String,
    val title: String,
    val detail: String
)

private val SCAN_INTRO_STAGES = listOf(
    ScanIntroStage("PKGS", "Auditing installed packages", "Metadata · native libs · repackaged labels"),
    ScanIntroStage("UIDS", "Sweeping 10,000 UIDs", "Hidden root & hider manager detection"),
    ScanIntroStage("PROPS", "Inspecting system properties", "__system_property_foreach · in-process + isolated"),
    ScanIntroStage("SMAPS", "Auditing mapped libraries", "All-lib smaps · COW pages · dl_iterate_phdr"),
    ScanIntroStage("SYSCALL", "Measuring syscall latency", "12×200 faccessat & stat timing baselines"),
    ScanIntroStage("TEE", "Verifying hardware attestation", "3× EC · RSA · Device ID · StrongBox cross-check")
)

private fun scanClamp01(v: Float, a: Float = 0f, b: Float = 1f) = max(a, min(b, v))

private fun scanEaseInOutCubic(x: Float): Float =
    if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f

/**
 * Theatrical 3.4-second full-scan intro overlay. Plays while the real 6-stage deep scan
 * runs underneath, then dissolves into the live progress dashboard. Tap anywhere to skip.
 */
@Composable
fun ScanIntroOverlay(
    colors: AppColors,
    onFinished: () -> Unit,
    replayKey: Int = 0
) {
    val scope = rememberCoroutineScope()
    val timeMs = remember { Animatable(0f) }
    val skipFade = remember { Animatable(1f) }
    val interaction = remember { MutableInteractionSource() }

    LaunchedEffect(replayKey) {
        skipFade.snapTo(1f)
        timeMs.snapTo(0f)
        timeMs.animateTo(
            targetValue = SCAN_INTRO_DURATION_MS.toFloat(),
            animationSpec = tween(durationMillis = SCAN_INTRO_DURATION_MS, easing = LinearEasing)
        )
        onFinished()
    }

    val t = timeMs.value
    val outro = if (t >= SCAN_INTRO_OUTRO_START_MS) {
        scanEaseInOutCubic(
            scanClamp01((t - SCAN_INTRO_OUTRO_START_MS) / (SCAN_INTRO_DURATION_MS - SCAN_INTRO_OUTRO_START_MS))
        )
    } else 0f
    val overlayAlpha = (1f - outro) * skipFade.value
    val overlayScale = 1f + outro * 0.07f
    val enter = scanClamp01(t / 260f)

    val progress = scanClamp01((t - 140f) / (SCAN_INTRO_OUTRO_START_MS - 140f))
    val pct = (progress * 100f).roundToInt().coerceIn(0, 100)
    val stageFloat = progress * SCAN_INTRO_STAGES.size
    val activeStage = stageFloat.toInt().coerceIn(0, SCAN_INTRO_STAGES.size - 1)
    val stage = SCAN_INTRO_STAGES[activeStage]

    val seed = colors.seed
    val seed2 = colors.seed2
    val textCol = colors.text
    val muted = colors.muted
    val pass = colors.pass
    val border = colors.border
    val surfaceSoft = colors.surfaceSoft

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = overlayAlpha
                scaleX = overlayScale
                scaleY = overlayScale
            }
            .background(colors.bg)
            .clickable(interactionSource = interaction, indication = null) {
                scope.launch {
                    timeMs.stop()
                    onFinished()
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 28.dp)
                .graphicsLayer { alpha = enter * skipFade.value },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "SECURE FULL SCAN",
                color = seed,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.4.sp
            )

            Spacer(Modifier.height(14.dp))

            // Radar / shield assembly
            Box(
                modifier = Modifier
                    .size(258.dp)
                    .graphicsLayer {
                        val pop = 0.92f + 0.08f * scanClamp01(t / 420f)
                        scaleX = pop
                        scaleY = pop
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = center
                    val r = size.minDimension * 0.335f
                    val pulse = 0.97f + 0.03f * sin(t / 165f)

                    // Subtle dot-matrix backdrop
                    val step = 24.dp.toPx()
                    var gy = step * 0.5f
                    while (gy < size.height) {
                        var gx = step * 0.5f
                        while (gx < size.width) {
                            val dist = kotlin.math.hypot((gx - c.x).toDouble(), (gy - c.y).toDouble()).toFloat()
                            val a = (1f - dist / (size.minDimension * 0.55f)).coerceIn(0f, 1f) * 0.16f
                            if (a > 0.01f) {
                                drawCircle(seed.copy(alpha = a), radius = 1.15.dp.toPx(), center = Offset(gx, gy))
                            }
                            gx += step
                        }
                        gy += step
                    }

                    // Expanding pulse rings
                    for (i in 0..2) {
                        val ph = ((t / 1350f + i / 3f) % 1f)
                        val rr = r * (0.62f + ph * 0.86f)
                        drawCircle(
                            color = seed.copy(alpha = (1f - ph) * 0.28f),
                            radius = rr,
                            center = c,
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }

                    // Outer bezel ring + rotating tick marks
                    drawCircle(
                        color = border.copy(alpha = 0.9f),
                        radius = r,
                        center = c,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    val tickPhase = (t / 16f) % 360f
                    val tickCount = 48
                    for (i in 0 until tickCount) {
                        val deg = i * 360f / tickCount + tickPhase
                        val ang = (deg * PI / 180.0).toFloat()
                        val r1 = r + 6.dp.toPx()
                        val r2 = r + (if (i % 4 == 0) 13.dp.toPx() else 9.dp.toPx())
                        val alpha = if (i % 4 == 0) 0.55f else 0.22f
                        drawLine(
                            color = seed.copy(alpha = alpha),
                            start = Offset(c.x + cos(ang) * r1, c.y + sin(ang) * r1),
                            end = Offset(c.x + cos(ang) * r2, c.y + sin(ang) * r2),
                            strokeWidth = 1.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    // Radar sweep wedge
                    rotate(degrees = (t * 0.55f) % 360f, pivot = c) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                0.0f to Color.Transparent,
                                0.72f to Color.Transparent,
                                1.0f to seed.copy(alpha = 0.34f),
                                center = c
                            ),
                            startAngle = 0f,
                            sweepAngle = 90f,
                            useCenter = true,
                            topLeft = Offset(c.x - r, c.y - r),
                            size = Size(r * 2f, r * 2f)
                        )
                        drawLine(
                            color = seed.copy(alpha = 0.55f),
                            start = c,
                            end = Offset(c.x + r, c.y),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    // Progress arc just inside the bezel
                    val pr = r - 9.dp.toPx()
                    drawArc(
                        color = border.copy(alpha = 0.55f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(c.x - pr, c.y - pr),
                        size = Size(pr * 2f, pr * 2f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = seed,
                        startAngle = -90f,
                        sweepAngle = progress * 360f,
                        useCenter = false,
                        topLeft = Offset(c.x - pr, c.y - pr),
                        size = Size(pr * 2f, pr * 2f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Six stage nodes on the bezel
                    for (i in 0 until 6) {
                        val deg = -90f + i * 60f
                        val ang = (deg * PI / 180.0).toFloat()
                        val np = Offset(c.x + cos(ang) * r, c.y + sin(ang) * r)
                        val done = i < activeStage
                        val active = i == activeStage
                        val nodeCol = when {
                            done -> pass
                            active -> seed
                            else -> border
                        }
                        if (active) {
                            val np2 = 4.dp.toPx() + 2.4.dp.toPx() * (0.5f + 0.5f * sin(t / 120f))
                            drawCircle(seed.copy(alpha = 0.22f), radius = np2 + 5.dp.toPx(), center = np)
                        }
                        drawCircle(colors.bg, radius = 7.dp.toPx(), center = np)
                        drawCircle(nodeCol, radius = if (active) 5.4.dp.toPx() else 4.4.dp.toPx(), center = np)
                    }

                    // Orbiting sparkles
                    for (i in 0..2) {
                        val ang = (t / 520f + i * 2.094f)
                        val rr = r * 0.78f
                        drawCircle(
                            color = pass.copy(alpha = 0.55f + 0.35f * (i % 2)),
                            radius = 1.8.dp.toPx(),
                            center = Offset(c.x + cos(ang) * rr, c.y + sin(ang) * rr)
                        )
                    }

                    // Center glowing shield
                    val sh = r * 0.94f * pulse
                    val shield = Path().apply {
                        moveTo(c.x, c.y - sh * 0.60f)
                        cubicTo(c.x + sh * 0.28f, c.y - sh * 0.60f, c.x + sh * 0.52f, c.y - sh * 0.48f, c.x + sh * 0.58f, c.y - sh * 0.43f)
                        cubicTo(c.x + sh * 0.61f, c.y - sh * 0.39f, c.x + sh * 0.63f, c.y - sh * 0.33f, c.x + sh * 0.63f, c.y - sh * 0.25f)
                        lineTo(c.x + sh * 0.63f, c.y + sh * 0.04f)
                        cubicTo(c.x + sh * 0.63f, c.y + sh * 0.35f, c.x + sh * 0.30f, c.y + sh * 0.54f, c.x, c.y + sh * 0.64f)
                        cubicTo(c.x - sh * 0.30f, c.y + sh * 0.54f, c.x - sh * 0.63f, c.y + sh * 0.35f, c.x - sh * 0.63f, c.y + sh * 0.04f)
                        lineTo(c.x - sh * 0.63f, c.y - sh * 0.25f)
                        cubicTo(c.x - sh * 0.63f, c.y - sh * 0.33f, c.x - sh * 0.61f, c.y - sh * 0.39f, c.x - sh * 0.58f, c.y - sh * 0.43f)
                        cubicTo(c.x - sh * 0.52f, c.y - sh * 0.48f, c.x - sh * 0.28f, c.y - sh * 0.60f, c.x, c.y - sh * 0.60f)
                        close()
                    }

                    // Soft halo behind the shield
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(seed.copy(alpha = 0.34f), Color.Transparent),
                            center = c,
                            radius = sh * 1.35f
                        ),
                        radius = sh * 1.35f,
                        center = c
                    )

                    drawPath(
                        path = shield,
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFFF5734), seed, seed2, colors.deep),
                            start = Offset(c.x - sh, c.y - sh),
                            end = Offset(c.x + sh, c.y + sh)
                        )
                    )
                    drawPath(
                        path = shield,
                        color = Color.White.copy(alpha = 0.24f),
                        style = Stroke(width = 1.6.dp.toPx())
                    )

                    // Moving highlight band clipped inside the shield
                    clipPath(shield) {
                        val bandH = sh * 0.16f
                        val yy = c.y - sh * 0.62f + ((t / 950f) % 1f) * (sh * 1.26f)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.24f), Color.Transparent),
                                startY = yy - bandH,
                                endY = yy + bandH
                            ),
                            topLeft = Offset(c.x - sh, yy - bandH),
                            size = Size(sh * 2f, bandH * 2f)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$pct%",
                        color = Color(0xFFFFF6F9),
                        fontSize = 38.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1).sp
                    )
                    Text(
                        text = stage.code,
                        color = Color(0xFFFFF6F9).copy(alpha = 0.92f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = stage.title,
                color = textCol,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = stage.detail,
                color = muted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp
            )

            Spacer(Modifier.height(16.dp))

            // Six stage pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SCAN_INTRO_STAGES.forEachIndexed { idx, s ->
                    val done = idx < activeStage
                    val active = idx == activeStage
                    val col = when {
                        done -> pass
                        active -> seed
                        else -> muted.copy(alpha = 0.5f)
                    }
                    val prefix = when {
                        done -> "✓"
                        active -> "●"
                        else -> "○"
                    }
                    Text(
                        text = "$prefix ${s.code}",
                        color = col,
                        fontSize = 8.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Progress bar
            Box(
                modifier = Modifier
                    .width(230.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(surfaceSoft)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(seed)
                )
            }

            Spacer(Modifier.height(16.dp))

            BearDuoPeek(mood = BearMood.SCAN, modifier = Modifier)

            Spacer(Modifier.height(10.dp))

            Text(
                text = "Tap anywhere to skip",
                color = muted.copy(alpha = 0.62f),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
