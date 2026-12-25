package com.arundharamods.detector.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Clover Project-inspired adaptive device specification card:
 * - Reads real Android device model, codename, SoC, OS version, security patch
 * - Renders an area-proportional halftone dot-matrix bitmap
 * - Plays a ONE-TIME bottom-to-top wipe reveal into original colors on launch / new photo
 * - Tap the plate or toggle pill to switch Dots <-> Color
 */
@Composable
fun DeviceSpecCard(
    colors: AppColors,
    githubRepo: String,
    customBitmap: Bitmap?,
    onPickPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val dm = context.resources.displayMetrics
    val displayRatio = (minOf(dm.widthPixels, dm.heightPixels).toFloat() / max(1, maxOf(dm.widthPixels, dm.heightPixels)).toFloat()).coerceIn(0.45f, 0.62f)

    var remoteAsset by remember(githubRepo) { mutableStateOf(com.arundharamods.detector.checks.RemoteDeviceAsset()) }
    LaunchedEffect(githubRepo) {
        remoteAsset = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.arundharamods.detector.checks.DeviceCatalog.load(context, githubRepo)
        }
    }

    val modelLabel = remember(remoteAsset.entry) {
        remoteAsset.entry?.name?.takeIf { it.isNotBlank() } ?: run {
            val market = if (com.arundharamods.detector.checks.NativeBridge.isLoaded) {
                com.arundharamods.detector.checks.NativeBridge.parseKv(
                    com.arundharamods.detector.checks.NativeBridge.probeKernelAndProps()
                )["market_name"].orEmpty().trim()
            } else ""
            if (market.isNotBlank()) market else {
                val m = Build.MODEL.orEmpty().trim()
                val mk = Build.MANUFACTURER.orEmpty().trim()
                if (m.startsWith(mk, ignoreCase = true) || mk.isBlank()) m else "$mk $m"
            }
        }
    }
    val codeSoc = remember(remoteAsset.entry) {
        val rawSoc = if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL.isNotBlank() && Build.SOC_MODEL != "unknown") {
            Build.SOC_MODEL
        } else {
            Build.HARDWARE.orEmpty()
        }
        val friendlySoc = remoteAsset.entry?.socName ?: rawSoc
        val disp = remoteAsset.entry?.displaySummary?.let { " · $it" }.orEmpty()
        "${Build.DEVICE} · $friendlySoc$disp"
    }
    val osBadge = remember { "A${Build.VERSION.RELEASE.substringBefore('.')}" }
    val patchLabel = remember { Build.VERSION.SECURITY_PATCH.ifBlank { "SDK ${Build.VERSION.SDK_INT}" } }

    // Real physical aspect from GitHub/TechAPI (widthMm / heightMm), else real DisplayMetrics ratio
    val fallbackAspect = remember(remoteAsset.entry, displayRatio) {
        val w = remoteAsset.entry?.widthMm
        val h = remoteAsset.entry?.heightMm
        if (w != null && h != null && h > 0f) (w / h).coerceIn(0.45f, 0.62f) else displayRatio
    }

    val sourceBmp = remember(customBitmap, remoteAsset.bitmap, remoteAsset.entry, fallbackAspect, colors.seed, colors.seed2, colors.plate) {
        customBitmap ?: remoteAsset.bitmap ?: buildProceduralPhoneBitmap(
            modelLabel,
            Build.DEVICE.orEmpty(),
            fallbackAspect,
            remoteAsset.entry?.rearCameras ?: 2,
            colors
        )
    }
    val dotBmp = remember(sourceBmp, colors.plate, colors.dot) {
        buildHalftoneBitmap(sourceBmp, colors.plate.toArgb(), colors.dot.toArgb())
    }
    val colorImg = remember(sourceBmp) { sourceBmp.asImageBitmap() }
    val dotImg = remember(dotBmp) { dotBmp.asImageBitmap() }

    val aspect = (sourceBmp.width.toFloat() / max(1, sourceBmp.height).toFloat()).coerceIn(0.48f, 2.2f)
    val isWide = aspect > 0.95f

    var revealColor by remember(sourceBmp) { mutableStateOf(false) }
    LaunchedEffect(sourceBmp) {
        revealColor = false
        delay(680)
        revealColor = true
    }
    val revealProgress by animateFloatAsState(
        targetValue = if (revealColor) 1f else 0f,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "cloverReveal"
    )

    val cardShape = RoundedCornerShape(colors.cardRadiusDp.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.surface)
            .border(1.dp, colors.border, cardShape)
            .padding(13.dp)
    ) {
        @Composable
        fun plateBox(plateMod: Modifier) {
            Box(
                modifier = plateMod
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.plate)
                    .border(1.dp, colors.seed.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .clickable { revealColor = !revealColor }
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clipToBounds()
                ) {
                    val dstSize = IntSize(size.width.toInt(), size.height.toInt())
                    // Base dot-matrix layer
                    drawImage(
                        image = dotImg,
                        dstSize = dstSize,
                        alpha = 1f - (revealProgress * 0.85f)
                    )
                    // Bottom-to-top wipe reveal of full-color layer
                    if (revealProgress > 0.01f) {
                        val hPx = (size.height * revealProgress).toInt().coerceIn(1, size.height.toInt().coerceAtLeast(1))
                        val srcH = (colorImg.height * revealProgress).toInt().coerceIn(1, colorImg.height)
                        val srcY = (colorImg.height - srcH).coerceAtLeast(0)
                        val dstY = (size.height.toInt() - hPx).coerceAtLeast(0)
                        drawImage(
                            image = colorImg,
                            srcOffset = IntOffset(0, srcY),
                            srcSize = IntSize(colorImg.width, srcH),
                            dstOffset = IntOffset(0, dstY),
                            dstSize = IntSize(dstSize.width, hPx)
                        )
                    }
                }
            }
        }

        @Composable
        fun infoCol(colMod: Modifier) {
            Column(
                modifier = colMod,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = modelLabel.uppercase(),
                            color = colors.text,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.SansSerif,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = codeSoc,
                            color = colors.muted,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surfaceSoft)
                            .border(1.dp, colors.border, CircleShape)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(colors.pass)
                        )
                        Text(
                            text = osBadge,
                            color = colors.text,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(colors.seed.copy(alpha = 0.35f), colors.border)
                            )
                        )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = patchLabel,
                        color = colors.muted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallPillButton(
                            label = if (revealColor) "Show Dots" else "Show Color",
                            colors = colors,
                            onClick = { revealColor = !revealColor }
                        )
                        SmallPillButton(
                            label = "Photo",
                            colors = colors,
                            onClick = onPickPhoto
                        )
                    }
                }
            }
        }

        if (isWide) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                plateBox(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect.coerceIn(1.1f, 2.0f))
                        .padding(horizontal = 12.dp)
                )
                infoCol(Modifier.fillMaxWidth())
            }
        } else {
            val plateW = 64f
            val plateH = (plateW / aspect).coerceIn(92f, 114f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                plateBox(
                    Modifier
                        .width(plateW.dp)
                        .height(plateH.dp)
                )
                infoCol(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SmallPillButton(
    label: String,
    colors: AppColors,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.seed.copy(alpha = 0.14f))
            .border(1.dp, colors.seed.copy(alpha = 0.38f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = colors.text,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

private fun buildProceduralPhoneBitmap(
    model: String,
    deviceCode: String,
    physicalAspect: Float,
    rearCameras: Int,
    colors: AppColors
): Bitmap {
    val dev = "$model $deviceCode".lowercase()
    val isNothing = dev.contains("nothing") || dev.contains("pacman")
    val w = if (isNothing) 340 else 288
    // Compute height dynamically from real physical widthMm/heightMm or DisplayMetrics ratio
    val h = if (isNothing) 224 else (w / physicalAspect.coerceIn(0.45f, 0.65f)).toInt().coerceIn(440, 620)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    c.drawColor(colors.plate.toArgb())

    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val s = 2f
    val outer = RectF(10f * s, 10f * s, w - 10f * s, h - 10f * s)
    val inner = RectF(12f * s, 12f * s, w - 12f * s, h - 12f * s)

    // Clean flat matte-satin unstriped back — NO fake diagonal stripes!
    val isOnyx = dev.contains("onyx") || dev.contains("25053pc47") || dev.contains("poco f7")
    val isXaga = dev.contains("xaga") || dev.contains("k50i") || dev.contains("22041216") || dev.contains("x4 gt")
    val isRodin = dev.contains("rodin") || dev.contains("poco x7 pro")

    val (topCol, botCol, rimCol, ringCol) = when {
        isXaga -> listOf(0xFF3E526E.toInt(), 0xFF1A2436.toInt(), 0xFFB8CDE6.toInt(), 0xFF93C5FD.toInt())
        isOnyx -> listOf(0xFF3F1625.toInt(), 0xFF1A070F.toInt(), 0xFFFFCCD9.toInt(), 0xFFFF2E79.toInt())
        isRodin -> listOf(0xFFEAB308.toInt(), 0xFFCA8A04.toInt(), 0xFFFEF08A.toInt(), 0xFFA1A1AA.toInt())
        else -> listOf(0xFF353842.toInt(), 0xFF17191F.toInt(), 0xFFC7CBD4.toInt(), 0xFFE5E7EB.toInt())
    }

    p.shader = LinearGradient(inner.left, inner.top, inner.right, inner.bottom, intArrayOf(topCol, botCol), null, Shader.TileMode.CLAMP)
    c.drawRoundRect(outer, 24f * s, 24f * s, p)
    p.shader = null

    p.style = Paint.Style.STROKE
    p.strokeWidth = 2.8f * s
    p.color = rimCol
    c.drawRoundRect(RectF(11f * s, 11f * s, w - 11f * s, h - 11f * s), 23f * s, 23f * s, p)

    // Clean adaptive camera island driven by real camera count (TechAPI) / model
    val lensCount = when {
        isXaga -> 3
        isOnyx || isRodin -> 2
        else -> rearCameras.coerceIn(1, 3)
    }

    val camRect = if (lensCount >= 3) {
        RectF(22f * s, 22f * s, 72f * s, 108f * s)
    } else if (lensCount == 2) {
        RectF(24f * s, 24f * s, 64f * s, 102f * s)
    } else {
        RectF(24f * s, 24f * s, 64f * s, 64f * s)
    }
    p.style = Paint.Style.FILL
    p.color = 0xFF0E1016.toInt()
    c.drawRoundRect(camRect, if (lensCount == 2) 20f * s else 14f * s, if (lensCount == 2) 20f * s else 14f * s, p)
    p.style = Paint.Style.STROKE
    p.strokeWidth = 2f * s
    p.color = rimCol
    p.alpha = 180
    c.drawRoundRect(camRect, if (lensCount == 2) 20f * s else 14f * s, if (lensCount == 2) 20f * s else 14f * s, p)
    p.alpha = 255

    fun drawLens(cx: Float, cy: Float, r: Float) {
        p.style = Paint.Style.FILL; p.color = 0xFF05070B.toInt(); c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f * s; p.color = ringCol; c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.FILL; p.color = 0xCCBFE0FF.toInt(); c.drawCircle(cx - r * 0.28f, cy - r * 0.28f, r * 0.2f, p)
    }

    when (lensCount) {
        3 -> {
            drawLens(40f * s, 44f * s, 12.5f * s)
            drawLens(40f * s, 84f * s, 12.5f * s)
            drawLens(60f * s, 64f * s, 7f * s)
            p.color = 0xFFFEF3C7.toInt(); c.drawCircle(60f * s, 42f * s, 3.6f * s, p)
        }
        2 -> {
            drawLens(44f * s, 44f * s, 12.5f * s)
            drawLens(44f * s, 82f * s, 12.5f * s)
            p.color = 0xFFFEF3C7.toInt(); c.drawCircle(78f * s, 63f * s, 4f * s, p)
        }
        else -> {
            drawLens(44f * s, 44f * s, 12.5f * s)
            p.color = 0xFFFEF3C7.toInt(); c.drawCircle(78f * s, 44f * s, 4f * s, p)
        }
    }
    return bmp
}

private fun buildHalftoneBitmap(src: Bitmap, bgArgb: Int, dotArgb: Int): Bitmap {
    val cols = if (src.width > src.height) 62 else 34
    val aspect = src.height.toFloat() / max(1, src.width).toFloat()
    val rows = (cols * aspect).toInt().coerceIn(22, 74)
    val cell = 6f
    val outW = (cols * cell).toInt()
    val outH = (rows * cell).toInt()
    val scaled = Bitmap.createScaledBitmap(src, cols, rows, true)
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(out)
    c.drawColor(bgArgb)

    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = dotArgb
        style = Paint.Style.FILL
    }
    val maxR = cell * 0.47f
    for (y in 0 until rows) {
        for (x in 0 until cols) {
            val px = scaled.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            if (lum < 0.05f) continue
            val rad = maxR * sqrt(lum.pow(0.85f))
            if (rad > 0.35f) {
                c.drawCircle((x + 0.5f) * cell, (y + 0.5f) * cell, rad, p)
            }
        }
    }
    return out
}
