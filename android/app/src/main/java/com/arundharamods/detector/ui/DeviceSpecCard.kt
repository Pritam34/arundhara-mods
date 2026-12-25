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
    customBitmap: Bitmap?,
    onPickPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val modelLabel = remember {
        val m = Build.MODEL.orEmpty().trim()
        val mk = Build.MANUFACTURER.orEmpty().trim()
        if (m.startsWith(mk, ignoreCase = true) || mk.isBlank()) m else "$mk $m"
    }
    val codeSoc = remember {
        val soc = if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL.isNotBlank() && Build.SOC_MODEL != "unknown") {
            Build.SOC_MODEL
        } else {
            Build.HARDWARE.orEmpty()
        }
        "${Build.DEVICE} · $soc"
    }
    val osBadge = remember { "A${Build.VERSION.RELEASE.substringBefore('.')}" }
    val patchLabel = remember { Build.VERSION.SECURITY_PATCH.ifBlank { "SDK ${Build.VERSION.SDK_INT}" } }

    val sourceBmp = remember(customBitmap, colors.seed, colors.seed2, colors.plate) {
        customBitmap ?: buildProceduralPhoneBitmap(modelLabel, Build.DEVICE.orEmpty(), colors)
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

private fun buildProceduralPhoneBitmap(model: String, deviceCode: String, colors: AppColors): Bitmap {
    val dev = "$model $deviceCode".lowercase()
    val isNothing = dev.contains("nothing") || dev.contains("pacman")
    val w = if (isNothing) 340 else 288
    val h = if (isNothing) 224 else 512
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    c.drawColor(colors.plate.toArgb())

    val p = Paint(Paint.ANTI_ALIAS_FLAG)

    if (isNothing) {
        // Exact dual front/back Nothing Phone silhouette from index.html
        val front = RectF(18f, 18f, 152f, h - 18f)
        p.shader = LinearGradient(18f, 18f, 152f, h - 18f, intArrayOf(0xFFFF5734.toInt(), 0xFFFF2E79.toInt(), 0xFF3B0F1A.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(front, 24f, 24f, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = 0xFFFFEAF0.toInt()
        c.drawRoundRect(front, 24f, 24f, p)
        p.style = Paint.Style.FILL; p.color = 0xFF0A0407.toInt(); c.drawCircle(85f, 36f, 6f, p)
        p.color = 0xEBFFFFFF.toInt(); c.drawRoundRect(RectF(44f, 82f, 126f, 92f), 5f, 5f, p)
        p.color = 0xA6FFFFFF.toInt(); c.drawRoundRect(RectF(58f, 102f, 112f, 108f), 3f, 3f, p)

        val back = RectF(188f, 18f, 322f, h - 18f)
        p.shader = LinearGradient(188f, 18f, 322f, h - 18f, intArrayOf(0xFF2A1821.toInt(), 0xFF12080E.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(back, 24f, 24f, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = 0xFFFFEAF0.toInt()
        c.drawRoundRect(back, 24f, 24f, p)
        p.strokeWidth = 7f; p.strokeCap = Paint.Cap.ROUND; p.color = 0xFFFFF7FA.toInt()
        val ring = RectF(219f, 40f, 291f, 112f)
        c.drawArc(ring, 202f, 136f, false, p)
        c.drawArc(ring, 25f, 50f, false, p)
        c.drawArc(ring, 104f, 50f, false, p)
        p.style = Paint.Style.FILL; p.color = 0xFF12080D.toInt(); c.drawRoundRect(RectF(224f, 62f, 286f, 90f), 14f, 14f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = 0xFFF3CAD7.toInt(); c.drawRoundRect(RectF(224f, 62f, 286f, 90f), 14f, 14f, p)
        p.style = Paint.Style.FILL
        p.color = 0xFF070305.toInt(); c.drawCircle(242f, 76f, 9f, p); c.drawCircle(268f, 76f, 9f, p)
        p.color = 0xFFFF5734.toInt(); c.drawCircle(242f, 76f, 3f, p)
        p.color = 0xFFFF2E79.toInt(); c.drawCircle(268f, 76f, 3f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0x73FFDCE8.toInt()
        c.drawRoundRect(RectF(212f, 132f, 298f, 188f), 12f, 12f, p)
        return bmp
    }

    // 2x resolution of the exact index.html onyx/vertical phone silhouette (144x256 -> 288x512)
    val s = 2f
    val outer = RectF(10f * s, 10f * s, w - 10f * s, h - 10f * s)
    val inner = RectF(12f * s, 12f * s, w - 12f * s, h - 12f * s)
    p.shader = LinearGradient(
        outer.left, outer.top, outer.right, outer.bottom,
        intArrayOf(0xFFFFD4E2.toInt(), 0xFF8C6A77.toInt(), 0xFF2B1820.toInt()),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    c.drawRoundRect(outer, 26f * s, 26f * s, p)
    p.shader = null
    p.style = Paint.Style.STROKE
    p.strokeWidth = 4f * s
    p.color = 0xFFFFF5F8.toInt()
    c.drawRoundRect(outer, 26f * s, 26f * s, p)

    // Clipped glossy two-tone diagonal back matching index.html onyx EXACTLY
    c.save()
    val clipPath = android.graphics.Path().apply {
        addRoundRect(inner, 24f * s, 24f * s, android.graphics.Path.Direction.CW)
    }
    c.clipPath(clipPath)

    p.style = Paint.Style.FILL
    if (dev.contains("rodin") || dev.contains("poco x7 pro")) {
        p.shader = LinearGradient(inner.left, inner.top, inner.right, inner.bottom, intArrayOf(0xFFFACC15.toInt(), 0xFFEAB308.toInt(), 0xFFCA8A04.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(inner, p)
        p.shader = null
        p.color = 0xFF18181B.toInt()
        c.drawRect(w - 62f * s, inner.top, inner.right, inner.bottom, p)
    } else {
        val topHalf = android.graphics.Path().apply {
            moveTo(10f * s, 10f * s)
            lineTo(w - 10f * s, 10f * s)
            lineTo(w - 10f * s, 74f * s)
            lineTo(10f * s, h - 46f * s)
            close()
        }
        p.shader = LinearGradient(10f * s, 10f * s, w - 10f * s, 120f * s, intArrayOf(0xFF2A1019.toInt(), 0xFF4A1B2B.toInt()), null, Shader.TileMode.CLAMP)
        c.drawPath(topHalf, p)

        val botHalf = android.graphics.Path().apply {
            moveTo(w - 10f * s, 82f * s)
            lineTo(10f * s, h - 38f * s)
            lineTo(10f * s, h - 10f * s)
            lineTo(w - 10f * s, h - 10f * s)
            close()
        }
        p.shader = LinearGradient(10f * s, 100f * s, w - 10f * s, h - 10f * s, intArrayOf(0xFFFFE3EC.toInt(), 0xFFE8A2B9.toInt()), null, Shader.TileMode.CLAMP)
        c.drawPath(botHalf, p)
        p.shader = null
    }
    c.restore()

    // Inner pastel metallic bezel rim
    p.style = Paint.Style.STROKE
    p.strokeWidth = 3f * s
    p.color = 0xFFFFCCD9.toInt()
    c.drawRoundRect(RectF(11f * s, 11f * s, w - 11f * s, h - 11f * s), 25f * s, 25f * s, p)

    // Exact onyx vertical camera island
    val cam = RectF(26f * s, 26f * s, 66f * s, 110f * s)
    p.style = Paint.Style.FILL
    p.color = 0xFF18060C.toInt()
    c.drawRoundRect(cam, 20f * s, 20f * s, p)
    p.style = Paint.Style.STROKE
    p.strokeWidth = 2.5f * s
    p.color = 0xFFFF5734.toInt()
    c.drawRoundRect(cam, 20f * s, 20f * s, p)

    // Dual crisp obsidian lenses + hot magenta rings + glossy glint
    for (cy in listOf(48f * s, 88f * s)) {
        p.style = Paint.Style.FILL
        p.color = 0xFF070204.toInt()
        c.drawCircle(46f * s, cy, 13f * s, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f * s
        p.color = 0xFFFF2E79.toInt()
        c.drawCircle(46f * s, cy, 13f * s, p)
        p.style = Paint.Style.FILL
        p.color = 0xFFFFB3C7.toInt()
        c.drawCircle(43f * s, cy - 3f * s, 2.8f * s, p)
    }
    // Warm LED flash
    p.color = 0xFFFDE68A.toInt()
    c.drawCircle(82f * s, 68f * s, 4.5f * s, p)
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
