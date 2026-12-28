package com.arundharamods.detector.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arundharamods.detector.checks.DeepScanProgress
import kotlin.math.roundToInt

private data class LoadingStage(
    val code: String,
    val title: String,
    val detail: String
)

private val LOADING_STAGES = listOf(
    LoadingStage("PKGS", "Auditing installed packages", "Metadata · native libs · repackaged labels"),
    LoadingStage("UIDS", "Sweeping 10,000 UIDs", "Hidden root & hider manager detection"),
    LoadingStage("PROPS", "Inspecting system properties", "__system_property_foreach · in-process + isolated"),
    LoadingStage("SMAPS", "Auditing mapped libraries", "All-lib smaps · COW pages · dl_iterate_phdr"),
    LoadingStage("SYSCALL", "Measuring syscall latency", "12×200 faccessat & stat timing baselines"),
    LoadingStage("TEE", "Verifying hardware attestation", "3× EC · RSA · Device ID · StrongBox cross-check")
)

// One shared motion language for the inspection intro and outro so both read
// as the same continuous move: same curve, mirrored geometry, reverse staging.
private val TransitionEase = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
private const val ROOT_ENTER_MS = 520
private const val ROOT_EXIT_MS = 520
private const val SECTION_ENTER_MS = 380
private const val SECTION_EXIT_MS = 300
private const val ENTER_STAGGER_MS = 34
private const val EXIT_STAGGER_MS = 24
private const val SECTION_COUNT = 8
private const val CARD_ORDER = 2

/**
 * Full-screen Hex Inspector host driven entirely by real [progress] emitted by
 * the deep scan. [visible] drives a synchronized intro/outro: the overlay
 * zooms, unblurs and assembles itself section by section, then disassembles in
 * reverse order while zooming/blurring back out. Stage ticks (✓ done ·
 * ● active · ○ pending) and percentages always reflect the real scan.
 */
@Composable
fun ScanLoadingOverlay(
    visible: Boolean,
    colors: AppColors,
    progress: DeepScanProgress
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(durationMillis = ROOT_ENTER_MS, easing = TransitionEase)),
        exit = fadeOut(tween(durationMillis = ROOT_EXIT_MS, easing = TransitionEase))
    ) {
        val dismiss by transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.Visible) {
                    tween(durationMillis = ROOT_ENTER_MS + 120, easing = TransitionEase)
                } else {
                    tween(durationMillis = ROOT_EXIT_MS - 20, easing = TransitionEase)
                }
            },
            label = "overlayDismiss"
        ) { state ->
            if (state == EnterExitState.Visible) 0f else 1f
        }
        val density = LocalDensity.current
        val scope = this

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val zoom = 0.94f + 0.06f * (1f - dismiss)
                    scaleX = zoom
                    scaleY = zoom
                }
                .blur(
                    radius = with(density) { (dismiss * 10f).dp },
                    edgeTreatment = BlurredEdgeTreatment.Unbounded
                )
                .background(colors.bg)
        ) {
            if (colors.isGlass) {
                GlassAmbientBackdrop(colors = colors, modifier = Modifier.fillMaxSize())
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 26.dp.toPx()
                    var gy = step * 0.5f
                    while (gy < size.height) {
                        var gx = step * 0.5f
                        while (gx < size.width) {
                            drawCircle(colors.seed.copy(alpha = 0.055f), radius = 1.1.dp.toPx(), center = Offset(gx, gy))
                            gx += step
                        }
                        gy += step
                    }
                }
            }

            HexDumpLoading(scope, colors, progress)
        }
    }
}

private fun Modifier.scanReveal(
    scope: AnimatedVisibilityScope,
    order: Int,
    scaleFrom: Float = 1f
): Modifier = scanRevealDelayed(
    scope = scope,
    enterDelayMs = order * ENTER_STAGGER_MS,
    exitDelayMs = (SECTION_COUNT - 1 - order) * EXIT_STAGGER_MS,
    enterDurationMs = SECTION_ENTER_MS,
    exitDurationMs = SECTION_EXIT_MS,
    scaleFrom = scaleFrom
)

private fun Modifier.scanRevealDelayed(
    scope: AnimatedVisibilityScope,
    enterDelayMs: Int,
    exitDelayMs: Int,
    enterDurationMs: Int,
    exitDurationMs: Int,
    scaleFrom: Float = 1f,
    horizontal: Boolean = false
): Modifier {
    val enterSpec = tween<Float>(enterDurationMs, delayMillis = enterDelayMs, easing = TransitionEase)
    val exitSpec = tween<Float>(exitDurationMs, delayMillis = exitDelayMs, easing = TransitionEase)
    val enterMove = tween<androidx.compose.ui.unit.IntOffset>(enterDurationMs, delayMillis = enterDelayMs, easing = TransitionEase)
    val exitMove = tween<androidx.compose.ui.unit.IntOffset>(exitDurationMs, delayMillis = exitDelayMs, easing = TransitionEase)

    val enter: EnterTransition = fadeIn(enterSpec) +
        if (horizontal) slideInHorizontally(enterMove) { -it / 2 }
        else slideInVertically(enterMove) { it / 5 } +
            if (scaleFrom != 1f) {
                scaleIn(
                    animationSpec = enterSpec,
                    initialScale = scaleFrom,
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                )
            } else EnterTransition.None
    val exit: ExitTransition = fadeOut(exitSpec) +
        if (horizontal) slideOutHorizontally(exitMove) { -it / 2 }
        else slideOutVertically(exitMove) { it / 6 } +
            if (scaleFrom != 1f) {
                scaleOut(
                    animationSpec = exitSpec,
                    targetScale = (scaleFrom + (1f - scaleFrom) * 0.4f),
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                )
            } else ExitTransition.None

    return with(scope) {
        this@scanRevealDelayed.animateEnterExit(
            enter = enter,
            exit = exit,
            label = "scanReveal"
        )
    }
}

@Composable
private fun LiveHeader(
    colors: AppColors,
    text: String = "SECURE FULL SCAN · LIVE",
    modifier: Modifier = Modifier,
    letterSpacing: TextUnit = 2.4.sp
) {
    Text(
        text = text,
        color = colors.seed,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        letterSpacing = letterSpacing,
        modifier = modifier
    )
}

@Composable
private fun StageMarksRow(
    colors: AppColors,
    stageIndex: Int,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 8.5.sp
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LOADING_STAGES.forEachIndexed { idx, s ->
            val done = idx < stageIndex
            val active = idx == stageIndex
            val col = when {
                done -> colors.pass
                active -> colors.seed
                else -> colors.muted.copy(alpha = 0.55f)
            }
            val prefix = when {
                done -> "✓"
                active -> "●"
                else -> "○"
            }
            Text(
                text = "$prefix ${s.code}",
                color = col,
                fontSize = fontSize,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LoadingBar(
    colors: AppColors,
    fraction: Float,
    completion: Float,
    modifier: Modifier = Modifier
) {
    val fill = lerp(colors.seed, colors.pass, completion.coerceIn(0f, 1f))
    Box(
        modifier = modifier
            .height(6.dp)
            .clip(CircleShape)
            .background(colors.surfaceSoft)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(fill)
        )
    }
}

@Composable
private fun HexDumpLoading(
    scope: AnimatedVisibilityScope,
    colors: AppColors,
    progress: DeepScanProgress
) {
    val animFrac by animateFloatAsState(
        targetValue = progress.fraction.coerceIn(0.02f, 1f),
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "loadingFraction"
    )
    val isComplete = progress.fraction >= 0.999f || progress.stageIndex >= LOADING_STAGES.size
    val completion by animateFloatAsState(
        targetValue = if (isComplete) 1f else 0f,
        animationSpec = tween(durationMillis = 300, easing = TransitionEase),
        label = "loadingCompletion"
    )

    val stageIdx = progress.stageIndex.coerceIn(0, LOADING_STAGES.size)
    val activeIdx = stageIdx.coerceIn(0, LOADING_STAGES.size - 1)
    val stage = LOADING_STAGES[activeIdx]
    val stageLabel = if (isComplete) "Inspection Complete" else progress.stageLabel.ifBlank { stage.title }
    val stageDetail = if (isComplete) {
        progress.detail.ifBlank { "All 6 stages verified · results ready" }
    } else {
        progress.detail.ifBlank { stage.detail }
    }
    val pct = (animFrac * 100f).roundToInt().coerceIn(0, 100)

    val ambient = rememberInfiniteTransition(label = "loadingAmbient")
    val sweep by ambient.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 4200, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep"
    )
    val pulse by ambient.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val blink by ambient.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 520, easing = LinearEasing), RepeatMode.Reverse),
        label = "blink"
    )

    var headerSettled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { headerSettled = true }
    val headerTracking by animateFloatAsState(
        targetValue = if (headerSettled) 2.4f else 9f,
        animationSpec = tween(durationMillis = 720, easing = TransitionEase),
        label = "headerTracking"
    )

    val seed = colors.seed
    val pass = colors.pass
    val rowCount = 8
    val tick = (sweep / 6f).toInt()
    val baseAddr = 0x7F00A000 + activeIdx * 0x1400 + tick * 8

    fun hexByte(row: Int, col: Int): Int {
        val seedVal = (row * 73 + col * 41 + activeIdx * 29 + tick * 17 + stageIdx * 11)
        return seedVal and 0xFF
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        LiveHeader(
            colors = colors,
            text = "HEX MEMORY INSPECTION · LIVE",
            letterSpacing = headerTracking.sp,
            modifier = Modifier.scanReveal(scope, 0)
        )
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .scanReveal(scope, 1),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isComplete -> pass
                                blink > 0.5f -> pass
                                else -> pass.copy(alpha = 0.35f)
                            }
                        )
                )
                Text(
                    text = if (isComplete) "COMPLETE · 6/6 STAGES" else "${stage.code} · 0x%08X".format(baseAddr),
                    color = if (isComplete) pass else seed,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "$pct%",
                color = colors.text,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .scanReveal(scope, CARD_ORDER, scaleFrom = 0.965f)
                .appCardSurface(colors = colors, shape = RoundedCornerShape(if (colors.isGlass) 18.dp else 12.dp))
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ADDRESS", color = colors.muted, fontSize = 8.5.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(76.dp))
                Text("BYTES", color = colors.muted, fontSize = 8.5.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                Text("ASCII", color = colors.muted, fontSize = 8.5.sp, fontFamily = FontFamily.Monospace)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
            val scanRow = (pulse * (rowCount - 1)).roundToInt().coerceIn(0, rowCount - 1)
            for (row in 0 until rowCount) {
                val addr = baseAddr + row * 8
                val bytes = (0 until 8).map { hexByte(row, it) }
                val hex = bytes.joinToString(" ") { "%02X".format(it) }
                val ascii = bytes.joinToString("") { b ->
                    val ch = (b and 0x7F)
                    if (ch in 32..126) ch.toChar().toString() else "."
                }
                val rowActive = !isComplete && row == scanRow
                val rowCol = when {
                    rowActive -> seed
                    row % 2 == 0 -> colors.text.copy(alpha = 0.86f)
                    else -> colors.text.copy(alpha = 0.62f)
                }
                val rowEnterDelay = CARD_ORDER * ENTER_STAGGER_MS + 110 + row * 26
                val rowExitDelay = (SECTION_COUNT - 1 - CARD_ORDER) * EXIT_STAGGER_MS + (rowCount - 1 - row) * 14
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (rowActive) {
                                Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(seed.copy(alpha = 0.10f))
                            } else Modifier
                        )
                        .padding(horizontal = 2.dp, vertical = 1.5.dp)
                        .scanRevealDelayed(
                            scope = scope,
                            enterDelayMs = rowEnterDelay,
                            exitDelayMs = rowExitDelay,
                            enterDurationMs = 260,
                            exitDurationMs = 220,
                            horizontal = true
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "0x%08X".format(addr),
                        color = if (rowActive) seed else colors.muted.copy(alpha = 0.7f),
                        fontSize = 8.6.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (rowActive) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.width(76.dp),
                        maxLines = 1
                    )
                    Text(
                        text = if (rowActive) hex.replace(" ", "·") else hex,
                        color = rowCol,
                        fontSize = 8.6.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (rowActive) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    Text(
                        text = ascii,
                        color = if (rowActive) seed else colors.muted.copy(alpha = 0.85f),
                        fontSize = 8.6.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .scanReveal(scope, 3)
                .clip(RoundedCornerShape(if (colors.isGlass) 12.dp else 8.dp))
                .background(colors.surfaceSoft)
                .border(1.dp, colors.border, RoundedCornerShape(if (colors.isGlass) 12.dp else 8.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "> ",
                color = if (isComplete) pass else seed,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Box(modifier = Modifier.weight(1f)) {
                Text(
                    text = stageDetail + if (!isComplete && blink > 0.5f) " ▌" else "",
                    color = colors.text,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 14.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer { alpha = 1f - completion }
                )
                if (completion > 0f) {
                    Text(
                        text = "✓ $stageDetail",
                        color = pass,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer { alpha = completion }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Crossfade(
            targetState = isComplete,
            animationSpec = tween(durationMillis = 280, easing = TransitionEase),
            label = "stageTitle",
            modifier = Modifier.scanReveal(scope, 4)
        ) { done ->
            Text(
                text = if (done) "Inspection Complete" else stageLabel,
                color = if (done) pass else colors.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(8.dp))
        StageMarksRow(
            colors = colors,
            stageIndex = stageIdx,
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .scanReveal(scope, 5)
        )
        Spacer(Modifier.height(9.dp))
        LoadingBar(
            colors = colors,
            fraction = animFrac,
            completion = completion,
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .scanReveal(scope, 6)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (isComplete) {
                "All 6 stages verified · results ready"
            } else {
                "Streaming live from stage ${(stageIdx + 1).coerceIn(1, LOADING_STAGES.size)}/${LOADING_STAGES.size} · real scan progress"
            },
            color = if (isComplete) pass.copy(alpha = 0.9f) else colors.muted.copy(alpha = 0.65f),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            modifier = Modifier.scanReveal(scope, 7)
        )
    }
}
