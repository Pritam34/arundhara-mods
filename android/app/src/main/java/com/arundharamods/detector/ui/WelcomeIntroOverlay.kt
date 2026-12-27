package com.arundharamods.detector.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val INTRO_DURATION_MS = 5200
private const val OUTRO_START_MS = 4720f

private fun clamp01(v: Float, a: Float = 0f, b: Float = 1f) = max(a, min(b, v))
private fun easeOutCubic(x: Float): Float = 1f - (1f - x).pow(3)
private fun easeInOutCubic(x: Float): Float =
    if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f

private fun easeOutBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    return 1f + c3 * (x - 1f).pow(3) + c1 * (x - 1f).pow(2)
}

/**
 * 5.2-second 5-act Bubu & Dudu articulated walking intro + theatrical zoom outro.
 * Mirrors the approved storyboard; reflects live scan state when a scan has already run,
 * or finishes on a neutral "Ready to Scan" state when the app opens idle.
 */
@Composable
fun WelcomeIntroOverlay(
    colors: AppColors,
    scanFinishedClean: Boolean,
    scanFinishedFlagged: Boolean,
    scanPending: Boolean = false,
    onOutroProgress: (Float) -> Unit,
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
        onOutroProgress(0f)
        timeMs.animateTo(
            targetValue = INTRO_DURATION_MS.toFloat(),
            animationSpec = tween(durationMillis = INTRO_DURATION_MS, easing = LinearEasing)
        ) {
            if (value >= OUTRO_START_MS) {
                val ep = easeInOutCubic(clamp01((value - OUTRO_START_MS) / (INTRO_DURATION_MS - OUTRO_START_MS)))
                onOutroProgress(ep)
            }
        }
        onOutroProgress(1f)
        onFinished()
    }

    val t = timeMs.value
    val outroProgress = if (t >= OUTRO_START_MS) {
        easeInOutCubic(clamp01((t - OUTRO_START_MS) / (INTRO_DURATION_MS - OUTRO_START_MS)))
    } else 0f
    val overlayAlpha = (1f - outroProgress) * skipFade.value
    val overlayScale = 1f + outroProgress * 0.07f

    val isDark = colors.dark
    val bg = colors.bg
    val fg = colors.text
    val muted = colors.muted
    val seed = colors.seed
    val passCol = colors.pass
    val warnCol = colors.warn
    val cardBg = if (isDark) Color(0xFF1B1519) else Color.White
    val logBg = if (isDark) Color(0xFF181316) else Color.White
    val screenBg = if (isDark) Color(0xFF110D10) else Color(0xFFF4ECEF)
    val rowBg = if (isDark) Color(0xFF231B20) else Color.White
    val barBg = if (isDark) Color(0xFF231B20) else Color(0xFFF0E5EA)
    val phoneStroke = if (isDark) Color(0xFF5A424E) else Color(0xFFCBB2BD)
    val border = if (isDark) Color(0xFF34262E) else Color(0xFFE8D7DF)
    val offDot = if (isDark) Color(0xFF4B3842) else Color(0xFFCBB2BD)
    val offTxt = if (isDark) Color(0xFF6E5A63) else Color(0xFF967F8A)

    val shieldBrush = remember {
        Brush.linearGradient(
            colorStops = arrayOf(
                0f to Color(0xFFFF5734),
                0.52f to Color(0xFFFF2E79),
                1f to Color(0xFFD4135B)
            ),
            start = Offset(-26f, -24f),
            end = Offset(26f, 25f)
        )
    }

    val titlePaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
    }
    val monoPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }
    }
    val monoNormalPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.MONOSPACE
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = overlayAlpha
                scaleX = overlayScale
                scaleY = overlayScale
            }
            .background(bg)
            .clickable(interactionSource = interaction, indication = null) {
                scope.launch {
                    timeMs.stop()
                    onOutroProgress(1f)
                    skipFade.animateTo(0f, tween(180))
                    onFinished()
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val logicalW = 300f
            val logicalH = 368f
            val rawFit = min(size.width / logicalW, size.height / logicalH)
            val fitScale = min(rawFit * 0.94f, 1.8f * density)
            val tx = (size.width - logicalW * fitScale) / 2f
            val ty = (size.height - logicalH * fitScale) / 2f

            translate(left = tx, top = ty) {
                scale(scaleX = fitScale, scaleY = fitScale, pivot = Offset.Zero) {
                    val walkT = clamp01(t / 1050f)
                    val xOff = -158f * (1f - easeOutCubic(walkT))
                    val phoneX = 95f * (1f - easeOutCubic(clamp01((t - 80f) / 760f)))
                    val isWalking = t < 1050f
                    val inEasy = t in 1050f..2149.9f
                    val inMod = t in 2150f..3149.9f
                    val inAdv = t in 3150f..4049.9f
                    val isVerified = t >= 4050f
                    val isScanning = inEasy || inMod || inAdv

                    val verdictCol = when {
                        isVerified && scanFinishedFlagged -> warnCol
                        isVerified && !scanPending -> passCol
                        else -> seed
                    }
                    val pct = if (isVerified) 100 else (clamp01(t / 4050f) * 99f).roundToInt()

                    // Ambient radial glow behind characters & phone
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(seed.copy(alpha = 0.25f * clamp01(t / 700f)), Color.Transparent),
                            center = Offset(150f, 154f),
                            radius = 136f
                        ),
                        radius = 136f,
                        center = Offset(150f, 154f)
                    )

                    // Subtle dot-matrix grid backdrop
                    var gy = 56f
                    while (gy < 220f) {
                        var gx = 20f
                        while (gx < 288f) {
                            val da = 0.22f * (0.12f + 0.22f * (1f - abs(gx - 150f) / 150f))
                            drawCircle(seed.copy(alpha = da), radius = 1.3f, center = Offset(gx, gy))
                            gx += 26f
                        }
                        gy += 26f
                    }

                    // Floor gradient line
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, seed.copy(alpha = 0.44f), Color.Transparent),
                            startX = 18f,
                            endX = 282f
                        ),
                        start = Offset(18f, 224f),
                        end = Offset(282f, 224f),
                        strokeWidth = 1.5f
                    )

                    // Header wordmark "Arundhara MODS" (single progress bar lives inside bottom console card)
                    val bp = easeOutCubic(clamp01((t - 180f) / 480f))
                    val brandY = 46f - (1f - bp) * 8f
                    if (bp > 0.01f) {
                        titlePaint.color = fg.copy(alpha = bp).toArgb()
                        titlePaint.textSize = 16f
                        titlePaint.textAlign = android.graphics.Paint.Align.CENTER
                        drawContext.canvas.nativeCanvas.drawText("Arundhara", 130f, brandY, titlePaint)

                        drawRoundRect(
                            color = seed.copy(alpha = 0.20f * bp),
                            topLeft = Offset(178f, brandY - 12f),
                            size = Size(38f, 15f),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                        monoPaint.color = seed.copy(alpha = bp).toArgb()
                        monoPaint.textSize = 9.5f
                        monoPaint.textAlign = android.graphics.Paint.Align.CENTER
                        drawContext.canvas.nativeCanvas.drawText("MODS", 197f, brandY - 1.5f, monoPaint)
                    }

                    // Verification bloom + expanding shockwave ring + deterministic sparkles
                    if (isVerified) {
                        val vp = clamp01((t - 4050f) / 380f)
                        val rp = clamp01((t - 4050f) / 600f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(verdictCol.copy(alpha = 0.30f * vp), Color.Transparent),
                                center = Offset(231f, 149f),
                                radius = 95f
                            ),
                            radius = 95f,
                            center = Offset(231f, 149f)
                        )
                        drawCircle(
                            color = verdictCol.copy(alpha = (1f - rp) * 0.78f),
                            radius = 16f + rp * 62f,
                            center = Offset(231f, 149f),
                            style = Stroke(width = 2.5f)
                        )
                        val spLife = clamp01((t - 4050f) / 620f)
                        if (spLife < 1f) {
                            val spCols = listOf(passCol, Color(0xFF4CE090), seed, Color(0xFFFFB8CD))
                            for (i in 0 until 12) {
                                val ang = (i / 12f) * (2f * PI.toFloat())
                                val dist = (1f - (1f - spLife).pow(2.4f)) * (36f + (i % 3) * 14f)
                                val sx = 231f + cos(ang) * dist
                                val sy = 149f + sin(ang) * dist
                                drawCircle(
                                    color = spCols[i % spCols.size].copy(alpha = 1f - spLife),
                                    radius = (2.8f + (i % 2) * 1.1f) * (1f - spLife * 0.45f),
                                    center = Offset(sx, sy)
                                )
                            }
                        }
                    }

                    // Target phone silhouette sliding in from right
                    val phoneAlpha = easeOutCubic(clamp01((t - 80f) / 380f))
                    if (phoneAlpha > 0.01f) {
                        translate(left = phoneX, top = 0f) {
                            drawOval(
                                color = Color.Black.copy(alpha = (if (isDark) 0.34f else 0.14f) * phoneAlpha),
                                topLeft = Offset(198f, 219f),
                                size = Size(66f, 10f)
                            )
                            drawRoundRect(
                                color = cardBg.copy(alpha = phoneAlpha),
                                topLeft = Offset(191f, 79f),
                                size = Size(80f, 140f),
                                cornerRadius = CornerRadius(15f, 15f)
                            )
                            drawRoundRect(
                                color = phoneStroke.copy(alpha = phoneAlpha),
                                topLeft = Offset(191f, 79f),
                                size = Size(80f, 140f),
                                cornerRadius = CornerRadius(15f, 15f),
                                style = Stroke(width = 2f)
                            )
                            drawRoundRect(
                                color = screenBg.copy(alpha = phoneAlpha),
                                topLeft = Offset(198f, 88f),
                                size = Size(66f, 122f),
                                cornerRadius = CornerRadius(8f, 8f)
                            )
                            drawRoundRect(
                                color = offDot.copy(alpha = phoneAlpha),
                                topLeft = Offset(220f, 92f),
                                size = Size(22f, 3.2f),
                                cornerRadius = CornerRadius(1.6f, 1.6f)
                            )

                            val rows = listOf(
                                Triple("EASY", 108f, if (inEasy) 1 else if (inMod || inAdv || isVerified) 2 else 0),
                                Triple("MOD", 138f, if (inMod) 1 else if (inAdv || isVerified) 2 else 0),
                                Triple("ADV", 168f, if (inAdv) 1 else if (isVerified) 2 else 0)
                            )
                            rows.forEach { (label, ry, state) ->
                                val ra = phoneAlpha * if (state == 0) 0.42f else 1f
                                val rc = when (state) {
                                    2 -> if (scanFinishedFlagged && label == "ADV") warnCol else passCol
                                    1 -> seed
                                    else -> border
                                }
                                drawRoundRect(
                                    color = rowBg.copy(alpha = ra),
                                    topLeft = Offset(204f, ry),
                                    size = Size(54f, 22f),
                                    cornerRadius = CornerRadius(5f, 5f)
                                )
                                drawRoundRect(
                                    color = rc.copy(alpha = ra),
                                    topLeft = Offset(204f, ry),
                                    size = Size(54f, 22f),
                                    cornerRadius = CornerRadius(5f, 5f),
                                    style = Stroke(width = 1f)
                                )
                                monoPaint.color = (if (state == 1) seed else if (state == 2) fg else muted).copy(alpha = ra).toArgb()
                                monoPaint.textSize = 8.5f
                                monoPaint.textAlign = android.graphics.Paint.Align.LEFT
                                drawContext.canvas.nativeCanvas.drawText(label, 210f, ry + 14f, monoPaint)

                                val dc = when (state) {
                                    2 -> if (scanFinishedFlagged && label == "ADV") warnCol else passCol
                                    1 -> seed
                                    else -> offDot
                                }
                                drawCircle(dc.copy(alpha = ra), radius = 3.6f, center = Offset(248f, ry + 11f))
                                if (state == 2) {
                                    val chk = Path().apply {
                                        moveTo(246.2f, ry + 11f)
                                        lineTo(247.6f, ry + 12.5f)
                                        lineTo(250.2f, ry + 9.4f)
                                    }
                                    drawPath(
                                        chk,
                                        Color.White.copy(alpha = ra),
                                        style = Stroke(width = 1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }

                            // Active sweeping Rose scan beam clipped cleanly inside phone screen
                            if (isScanning) {
                                val beamY = when {
                                    inEasy -> 96f + clamp01((t - 1050f) / 1100f) * 34f
                                    inMod -> 130f + clamp01((t - 2150f) / 1000f) * 32f
                                    else -> 162f + clamp01((t - 3150f) / 900f) * 36f
                                }
                                val clip = Path().apply {
                                    addRoundRect(RoundRect(Rect(198f, 88f, 264f, 210f), CornerRadius(8f, 8f)))
                                }
                                clipPath(clip) {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0f to seed.copy(alpha = 0f),
                                                0.68f to seed.copy(alpha = 0.34f),
                                                1f to seed.copy(alpha = 0.96f)
                                            ),
                                            startY = beamY - 26f,
                                            endY = beamY
                                        ),
                                        topLeft = Offset(198f, beamY - 26f),
                                        size = Size(66f, 26f)
                                    )
                                    drawLine(
                                        color = seed,
                                        start = Offset(198f, beamY),
                                        end = Offset(264f, beamY),
                                        strokeWidth = 2f
                                    )
                                }
                            }

                            // Stamped shield seal + animated check over phone center
                            if (isVerified) {
                                val vp = clamp01((t - 4050f) / 380f)
                                val sc = easeOutBack(vp)
                                val cp = easeOutCubic(clamp01((t - 4220f) / 280f))
                                translate(left = 231f, top = 149f) {
                                    scale(scaleX = sc, scaleY = sc, pivot = Offset.Zero) {
                                        drawBrandShield(1f, shieldBrush)
                                        val fullChk = Path().apply {
                                            moveTo(-10f, 1f)
                                            lineTo(-2.8f, 8.5f)
                                            lineTo(11.5f, -6.5f)
                                        }
                                        val pm = PathMeasure()
                                        pm.setPath(fullChk, false)
                                        val seg = Path()
                                        pm.getSegment(0f, pm.length * cp, seg, true)
                                        drawPath(
                                            seg,
                                            Color(0xFFFFF4F7),
                                            style = Stroke(width = 4.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Walk cycle math + deterministic rose footstep dust puffs
                    val cycle = (t / 255f) * (2f * PI.toFloat())
                    val swing = if (isWalking) 1f - walkT.pow(5) else 0f
                    val legAng = sin(cycle) * 26f * swing
                    val bob = if (isWalking) abs(sin(cycle)) * -6f * swing else sin(t / 300f) * -1.4f
                    val sqY = if (isWalking) 1f + cos(cycle * 2f) * 0.028f * swing else 1f
                    val tilt = if (isWalking) sin(cycle) * 4.5f * swing else 0f

                    // Footstep dust puffs for steps 0..7
                    for (si in 0..7) {
                        val stepAt = si * 135f
                        val age = t - stepAt
                        if (age in 0f..420f) {
                            val k = age / 420f
                            val st = clamp01(stepAt / 1050f)
                            val sxOff = -158f * (1f - easeOutCubic(st))
                            val driftX = -k * 26f
                            val driftY = -k * 13f
                            val pr = (2.4f + (si % 2) * 1.1f) * (1f + k * 0.65f)
                            val pa = (1f - k) * 0.42f
                            drawCircle(seed.copy(alpha = pa), radius = pr, center = Offset(62f + sxOff + driftX, 222f + driftY))
                            drawCircle(seed.copy(alpha = pa), radius = pr, center = Offset(128f + sxOff + driftX, 222f + driftY))
                        }
                    }

                    // Ground shadows tracking Bubu & Dudu
                    val shadowAlpha = if (isDark) 0.42f else 0.16f
                    val shRx = 19f + bob * 0.55f
                    drawOval(Color.Black.copy(alpha = shadowAlpha), topLeft = Offset(68f + xOff - shRx, 219.2f), size = Size(shRx * 2f, 9.6f))
                    drawOval(Color.Black.copy(alpha = shadowAlpha), topLeft = Offset(134f + xOff - shRx, 219.2f), size = Size(shRx * 2f, 9.6f))

                    val look = if (isScanning) 6.5f else 0f
                    val blink = !isVerified && ((t in 580f..680f) || (t in 2480f..2570f))

                    val bubuArmAng = when {
                        inEasy -> -118f + sin(clamp01((t - 1050f) / 1100f) * PI.toFloat()) * 6f
                        inMod -> -98f + sin(clamp01((t - 2150f) / 1000f) * PI.toFloat()) * 5f
                        inAdv -> -76f + sin(clamp01((t - 3150f) / 900f) * PI.toFloat()) * 4f
                        isVerified -> 18f
                        else -> -55f + legAng * 0.4f
                    }
                    val lensAng = when {
                        inEasy -> -22f
                        inMod -> -30f
                        inAdv -> -36f
                        isVerified -> 132f
                        else -> -42f
                    }
                    val duduArmAng = when {
                        isVerified -> -134f + sin((t - 4050f) / 90f) * 19f
                        inAdv -> -95f
                        isScanning -> -68f + sin(t / 160f) * 6f
                        else -> -40f
                    }

                    // Articulated Bubu & Dudu duo
                    translate(left = xOff, top = 0f) {
                        // BUBU (Cream Panda + Rose Magnifier)
                        translate(left = 68f, top = 178f + bob) {
                            scale(scaleX = 2f - sqY, scaleY = sqY, pivot = Offset.Zero) {
                                drawBubu(
                                    legAng = legAng,
                                    armRAng = bubuArmAng,
                                    lensAng = lensAng,
                                    headAng = tilt + look,
                                    happy = isVerified,
                                    blink = blink,
                                    seed = seed
                                )
                            }
                        }
                        // DUDU (Cocoa Bear + Mini Brand Shield)
                        translate(left = 134f, top = 178f + bob * 0.92f) {
                            scale(scaleX = 2f - sqY, scaleY = sqY, pivot = Offset.Zero) {
                                drawDudu(
                                    legAng = legAng,
                                    armRAng = duduArmAng,
                                    headAng = -tilt + look * 0.7f,
                                    happy = isVerified,
                                    blink = blink,
                                    showShield = !isVerified,
                                    shieldBrush = shieldBrush
                                )
                            }
                        }
                        // Floating rose heart on celebration
                        if (isVerified) {
                            val vp = clamp01((t - 4050f) / 380f)
                            val hy = 126f - vp * 9f + sin(t / 170f) * 3f
                            val hs = 0.95f * easeOutBack(vp)
                            translate(left = 101f, top = hy) {
                                scale(scaleX = hs, scaleY = hs, pivot = Offset.Zero) {
                                    val h = Path().apply {
                                        moveTo(0f, 7f)
                                        cubicTo(-10f, -1f, -11f, -10f, -5f, -12f)
                                        cubicTo(-1.5f, -13f, 0f, -9.5f, 0f, -9.5f)
                                        cubicTo(0f, -9.5f, 1.5f, -13f, 5f, -12f)
                                        cubicTo(11f, -10f, 10f, -1f, 0f, 7f)
                                        close()
                                    }
                                    drawPath(h, Color(0xFFFF3B73))
                                }
                            }
                        }
                    }

                    // Structured Loading Console Panel below floor
                    translate(left = 24f, top = 244f) {
                        drawRoundRect(
                            color = logBg,
                            topLeft = Offset.Zero,
                            size = Size(252f, 72f),
                            cornerRadius = CornerRadius(12f, 12f)
                        )
                        drawRoundRect(
                            color = border,
                            topLeft = Offset.Zero,
                            size = Size(252f, 72f),
                            cornerRadius = CornerRadius(12f, 12f),
                            style = Stroke(width = 1f)
                        )

                        val captionTitle = when {
                            isWalking -> "Initializing Engine…"
                            inEasy -> "Scanning Apps & Hiders"
                            inMod -> "Probing Kernel & Syscalls"
                            inAdv -> "Verifying Hardware TEE"
                            scanPending -> "Ready to Scan"
                            scanFinishedFlagged -> "Scan Complete"
                            else -> "All 3 Tiers Verified"
                        }
                        val captionSub = when {
                            isWalking -> "Loading native probes & 40+ root rules"
                            inEasy -> "40+ managers · HMA-OSS · UID 2000..11200"
                            inMod -> "faccessat · mountinfo · smaps · timing"
                            inAdv -> "Google Root SPKI · live CRL · vbmeta"
                            scanPending -> "Tap Run the Test to begin full scan"
                            else -> "Opening live report dashboard…"
                        }
                        titlePaint.color = fg.toArgb()
                        titlePaint.textSize = 11f
                        titlePaint.textAlign = android.graphics.Paint.Align.LEFT
                        drawContext.canvas.nativeCanvas.drawText(captionTitle, 14f, 21f, titlePaint)

                        monoPaint.color = verdictCol.toArgb()
                        monoPaint.textSize = 11f
                        monoPaint.textAlign = android.graphics.Paint.Align.RIGHT
                        drawContext.canvas.nativeCanvas.drawText("$pct%", 238f, 21f, monoPaint)

                        drawRoundRect(
                            color = barBg,
                            topLeft = Offset(14f, 30f),
                            size = Size(224f, 5f),
                            cornerRadius = CornerRadius(2.5f, 2.5f)
                        )
                        drawRoundRect(
                            color = verdictCol,
                            topLeft = Offset(14f, 30f),
                            size = Size(224f * (pct / 100f), 5f),
                            cornerRadius = CornerRadius(2.5f, 2.5f)
                        )

                        monoNormalPaint.color = muted.toArgb()
                        monoNormalPaint.textSize = 9.5f
                        monoNormalPaint.textAlign = android.graphics.Paint.Align.LEFT
                        drawContext.canvas.nativeCanvas.drawText(captionSub, 14f, 51f, monoNormalPaint)

                        val pendingEnd = scanPending && isVerified
                        val p1Txt = if (isWalking || pendingEnd) "○ APPS" else if (inEasy) "● APPS" else "✓ APPS"
                        val p1Col = if (isWalking || pendingEnd) offTxt else if (inEasy) seed else passCol
                        val p2Txt = if (isWalking || inEasy || pendingEnd) "○ KERNEL" else if (inMod) "● KERNEL" else "✓ KERNEL"
                        val p2Col = if (isWalking || inEasy || pendingEnd) offTxt else if (inMod) seed else passCol
                        val p3Txt = when {
                            isWalking || inEasy || inMod || pendingEnd -> "○ TEE/CRL"
                            inAdv -> "● TEE/CRL"
                            scanFinishedFlagged -> "! TEE/CRL"
                            else -> "✓ TEE/CRL"
                        }
                        val p3Col = when {
                            isWalking || inEasy || inMod || pendingEnd -> offTxt
                            inAdv -> seed
                            scanFinishedFlagged -> warnCol
                            else -> passCol
                        }

                        monoPaint.textSize = 8f
                        monoPaint.textAlign = android.graphics.Paint.Align.LEFT
                        monoPaint.color = p1Col.toArgb()
                        drawContext.canvas.nativeCanvas.drawText(p1Txt, 14f, 64f, monoPaint)
                        monoPaint.color = p2Col.toArgb()
                        drawContext.canvas.nativeCanvas.drawText(p2Txt, 78f, 64f, monoPaint)
                        monoPaint.color = p3Col.toArgb()
                        drawContext.canvas.nativeCanvas.drawText(p3Txt, 152f, 64f, monoPaint)
                    }

                    // Bottom skip hint
                    monoNormalPaint.color = muted.copy(alpha = 0.65f).toArgb()
                    monoNormalPaint.textSize = 10f
                    monoNormalPaint.textAlign = android.graphics.Paint.Align.CENTER
                    drawContext.canvas.nativeCanvas.drawText("Tap anywhere to skip", 150f, 346f, monoNormalPaint)
                }
            }
        }
    }
}

private fun DrawScope.drawBrandShield(s: Float, fillBrush: Brush) {
    scale(scaleX = s, scaleY = s, pivot = Offset.Zero) {
        val outer = Path().apply {
            moveTo(0f, -27f)
            cubicTo(13f, -27f, 23.5f, -23f, 27.5f, -21f)
            cubicTo(29f, -20f, 30f, -18.3f, 30f, -15f)
            lineTo(30f, -3f)
            cubicTo(30f, 13.5f, 16.5f, 23f, 0f, 29f)
            cubicTo(-16.5f, 23f, -30f, 13.5f, -30f, -3f)
            lineTo(-30f, -15f)
            cubicTo(-30f, -18.3f, -29f, -20f, -27.5f, -21f)
            cubicTo(-23.5f, -23f, -13f, -27f, 0f, -27f)
            close()
        }
        drawPath(outer, Color(0xFF14040A))

        val inner = Path().apply {
            moveTo(0f, -23.5f)
            cubicTo(11.2f, -23.5f, 20.5f, -20f, 24f, -18.2f)
            cubicTo(25.2f, -17.5f, 26f, -16f, 26f, -13.5f)
            lineTo(26f, -3f)
            cubicTo(26f, 11f, 14f, 19.5f, 0f, 24.8f)
            cubicTo(-14f, 19.5f, -26f, 11f, -26f, -3f)
            lineTo(-26f, -13.5f)
            cubicTo(-26f, -16f, -25.2f, -17.5f, -24f, -18.2f)
            cubicTo(-20.5f, -20f, -11.2f, -23.5f, 0f, -23.5f)
            close()
        }
        drawPath(inner, brush = fillBrush)
    }
}

private fun DrawScope.drawBubu(
    legAng: Float,
    armRAng: Float,
    lensAng: Float,
    headAng: Float,
    happy: Boolean,
    blink: Boolean,
    seed: Color
) {
    val darkBrown = Color(0xFF4B1724)
    val darkLeg = Color(0xFF3B101C)
    val cream = Color(0xFFFBE8EE)
    val rim = Color(0xFFE5C8D2)
    val ink = Color(0xFF290912)
    val blush = Color(0xFFFF6A92)

    rotate(legAng, pivot = Offset(-8f, 28f)) {
        drawRoundRect(darkBrown, Offset(-13.5f, 28f), Size(11f, 17f), CornerRadius(5.5f, 5.5f))
    }
    rotate(-legAng * 0.85f, pivot = Offset(-20f, 8f)) {
        drawRoundRect(darkBrown, Offset(-24.8f, 8f), Size(9.6f, 19f), CornerRadius(4.8f, 4.8f))
    }
    rotate(-legAng, pivot = Offset(8f, 28f)) {
        drawRoundRect(darkLeg, Offset(2.5f, 28f), Size(11f, 17f), CornerRadius(5.5f, 5.5f))
    }

    drawOval(cream, Offset(-22f, -3.5f), Size(44f, 39f))
    drawOval(rim, Offset(-22f, -3.5f), Size(44f, 39f), style = Stroke(1f))
    drawOval(Color(0xFFFFF6F9).copy(alpha = 0.72f), Offset(-10f, 9f), Size(24f, 20f))

    translate(0f, -16f) {
        rotate(headAng, pivot = Offset.Zero) {
            drawCircle(darkBrown, 9f, Offset(-18f, -18f))
            drawCircle(darkBrown, 9f, Offset(18f, -18f))
            drawCircle(Color(0xFF7D3549).copy(alpha = 0.55f), 3.8f, Offset(-18f, -18f))
            drawCircle(Color(0xFF7D3549).copy(alpha = 0.55f), 3.8f, Offset(18f, -18f))
            drawOval(cream, Offset(-24.5f, -21f), Size(49f, 42f))
            drawOval(rim, Offset(-24.5f, -21f), Size(49f, 42f), style = Stroke(1f))
            drawOval(blush.copy(alpha = 0.56f), Offset(-18.5f, 0.7f), Size(10f, 5.6f))
            drawOval(blush.copy(alpha = 0.56f), Offset(8.5f, 0.7f), Size(10f, 5.6f))

            if (happy) {
                val e1 = Path().apply { moveTo(-12.5f, -1f); quadraticTo(-8.5f, -5.8f, -4.5f, -1f) }
                val e2 = Path().apply { moveTo(4.5f, -1f); quadraticTo(8.5f, -5.8f, 12.5f, -1f) }
                drawPath(e1, ink, style = Stroke(2.2f, cap = StrokeCap.Round))
                drawPath(e2, ink, style = Stroke(2.2f, cap = StrokeCap.Round))
            } else if (!blink) {
                drawCircle(ink, 3f, Offset(-8.2f, -2f))
                drawCircle(ink, 3f, Offset(8.2f, -2f))
                drawCircle(Color.White, 1.05f, Offset(-9.1f, -3f))
                drawCircle(Color.White, 1.05f, Offset(7.3f, -3f))
            }
            drawOval(ink, Offset(-2.2f, 0.7f), Size(4.4f, 3f))
            val sm = Path().apply { moveTo(-4.5f, 5.5f); quadraticTo(0f, 9.8f, 4.5f, 5.5f) }
            drawPath(sm, ink, style = Stroke(2f, cap = StrokeCap.Round))
        }
    }

    rotate(armRAng, pivot = Offset(18f, 8f)) {
        drawRoundRect(darkBrown, Offset(13.2f, 8f), Size(9.6f, 19f), CornerRadius(4.8f, 4.8f))
        translate(21f, 26f) {
            rotate(lensAng, pivot = Offset.Zero) {
                drawRoundRect(darkBrown, Offset(-2f, 2f), Size(4f, 12f), CornerRadius(2f, 2f))
                drawCircle(seed.copy(alpha = 0.16f), 10.5f, Offset(0f, -6f))
                drawCircle(seed, 10.5f, Offset(0f, -6f), style = Stroke(2.6f))
                val shine = Path().apply { moveTo(-5f, -10f); quadraticTo(-3f, -13.5f, 1f, -13f) }
                drawPath(shine, Color(0xFFFFF4F7).copy(alpha = 0.8f), style = Stroke(1.5f, cap = StrokeCap.Round))
            }
        }
    }
}

private fun DrawScope.drawDudu(
    legAng: Float,
    armRAng: Float,
    headAng: Float,
    happy: Boolean,
    blink: Boolean,
    showShield: Boolean,
    shieldBrush: Brush
) {
    val cocoa = Color(0xFFD16A5E)
    val cocoaStroke = Color(0xFFB65448)
    val armCol = Color(0xFFB5554B)
    val legCol = Color(0xFF9E483E)
    val legDark = Color(0xFF8C3C34)
    val darkEar = Color(0xFF4B1724)
    val ink = Color(0xFF290912)
    val blush = Color(0xFFFF6A92)

    rotate(-legAng, pivot = Offset(-8f, 28f)) {
        drawRoundRect(legCol, Offset(-13.5f, 28f), Size(11f, 17f), CornerRadius(5.5f, 5.5f))
    }
    rotate(legAng * 0.8f, pivot = Offset(-19f, 8f)) {
        drawRoundRect(armCol, Offset(-23.8f, 8f), Size(9.6f, 19f), CornerRadius(4.8f, 4.8f))
    }
    rotate(legAng, pivot = Offset(8f, 28f)) {
        drawRoundRect(legDark, Offset(2.5f, 28f), Size(11f, 17f), CornerRadius(5.5f, 5.5f))
    }

    drawOval(cocoa, Offset(-21.5f, -3f), Size(43f, 38f))
    drawOval(cocoaStroke, Offset(-21.5f, -3f), Size(43f, 38f), style = Stroke(1f))
    drawOval(Color(0xFFE89D93).copy(alpha = 0.55f), Offset(-12.5f, 10f), Size(23f, 19f))

    translate(0f, -15f) {
        rotate(headAng, pivot = Offset.Zero) {
            drawCircle(darkEar, 8.4f, Offset(-17f, -17f))
            drawCircle(darkEar, 8.4f, Offset(17f, -17f))
            drawCircle(cocoa.copy(alpha = 0.45f), 3.6f, Offset(-17f, -17f))
            drawCircle(cocoa.copy(alpha = 0.45f), 3.6f, Offset(17f, -17f))
            drawOval(cocoa, Offset(-24f, -20.5f), Size(48f, 41f))
            drawOval(cocoaStroke, Offset(-24f, -20.5f), Size(48f, 41f), style = Stroke(1f))
            drawOval(Color(0xFFFBE8EE).copy(alpha = 0.65f), Offset(-9f, -1.6f), Size(18f, 12.4f))
            drawOval(blush.copy(alpha = 0.48f), Offset(-17.7f, 0.9f), Size(9.4f, 5.2f))
            drawOval(blush.copy(alpha = 0.48f), Offset(8.3f, 0.9f), Size(9.4f, 5.2f))

            if (happy) {
                val e1 = Path().apply { moveTo(-11.8f, -1f); quadraticTo(-8f, -5.5f, -4.2f, -1f) }
                val e2 = Path().apply { moveTo(4.2f, -1f); quadraticTo(8f, -5.5f, 11.8f, -1f) }
                drawPath(e1, ink, style = Stroke(2.2f, cap = StrokeCap.Round))
                drawPath(e2, ink, style = Stroke(2.2f, cap = StrokeCap.Round))
            } else if (!blink) {
                drawCircle(ink, 2.9f, Offset(-7.8f, -2f))
                drawCircle(ink, 2.9f, Offset(7.8f, -2f))
                drawCircle(Color.White, 1f, Offset(-8.7f, -3f))
                drawCircle(Color.White, 1f, Offset(6.9f, -3f))
            }
            drawOval(ink, Offset(-2.1f, 0.8f), Size(4.2f, 2.8f))
            val sm = Path().apply {
                moveTo(-4.6f, 5.8f)
                quadraticTo(-2.3f, 8.6f, 0f, 5.8f)
                quadraticTo(2.3f, 8.6f, 4.6f, 5.8f)
            }
            drawPath(sm, ink, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    rotate(armRAng, pivot = Offset(19f, 8f)) {
        drawRoundRect(armCol, Offset(14.2f, 8f), Size(9.6f, 19f), CornerRadius(4.8f, 4.8f))
        if (showShield) {
            translate(25f, 20f) {
                drawBrandShield(0.42f, shieldBrush)
            }
        }
    }
}
