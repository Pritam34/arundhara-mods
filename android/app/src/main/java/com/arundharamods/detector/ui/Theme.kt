package com.arundharamods.detector.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.arundharamods.detector.checks.DesignStyle
import com.arundharamods.detector.checks.PalettePreset

object PhiTokens {
    val s2 = 8.dp
    val s3 = 12.dp
    val s4 = 18.dp
    val s5 = 28.dp
    val s6 = 44.dp
}

/** Contrasting foreground color for content drawn on the accent [accent] fill. */
fun onAccent(accent: Color): Color =
    if (accent.luminance() > 0.45f) Color(0xFF110D10) else Color(0xFFFDF8FA)

data class AppColors(
    val bg: Color,
    val surface: Color,
    val surfaceSolid: Color,
    val surfaceSoft: Color,
    val border: Color,
    val glassTopSheen: Color,
    val glassEdgeTop: Color,
    val isGlass: Boolean,
    val text: Color,
    val muted: Color,
    val seed: Color,
    val seed2: Color,
    val deep: Color,
    val wine: Color,
    val plate: Color,
    val dot: Color,
    val pass: Color,
    val passHi: Color,
    val passOnSolid: Color,
    val warn: Color,
    val warnHi: Color,
    val err: Color,
    val errHi: Color,
    val cardRadiusDp: Float,
    val dark: Boolean
)

/** Material3 Switch colors derived from the active app palette (works with dynamic Material You colors too). */
@Composable
fun themedSwitchColors(colors: AppColors): SwitchColors {
    val onThumb = if (colors.seed.luminance() > 0.45f) Color(0xFF110D10) else Color(0xFFFDF8FA)
    return SwitchDefaults.colors(
        checkedThumbColor = onThumb,
        checkedTrackColor = colors.seed,
        checkedBorderColor = colors.seed,
        uncheckedThumbColor = colors.muted,
        uncheckedTrackColor = colors.surfaceSoft,
        uncheckedBorderColor = colors.border
    )
}

/**
 * Applies either crisp matte surface styling (Calm / Material You) or an iOS-style
 * Liquid Glass surface for Soft Glass: clear tinted translucency, internal color
 * refraction, bright specular rim, top gloss and soft colored shadow.
 */
fun Modifier.appCardSurface(
    colors: AppColors,
    shape: Shape,
    borderColor: Color = colors.border,
    useSolidFallback: Boolean = false
): Modifier {
    val base = this.clip(shape)
    return if (colors.isGlass && !useSolidFallback) {
        val dark = colors.dark
        base
            .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                val w = size.width
                val h = size.height
                val topSheen = if (dark) {
                    lerp(colors.surfaceSolid, Color.White, 0.14f).copy(alpha = 0.62f)
                } else {
                    Color.White.copy(alpha = 0.72f)
                }
                val baseFill = Brush.verticalGradient(
                    0f to topSheen,
                    0.32f to colors.surface,
                    1f to colors.surface.copy(alpha = (colors.surface.alpha * 0.92f)),
                    startY = 0f,
                    endY = h
                )
                val seedRefraction = Brush.radialGradient(
                    colors = listOf(
                        colors.seed.copy(alpha = if (dark) 0.16f else 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.10f, 0f),
                    radius = w * 0.92f
                )
                val seed2Refraction = Brush.radialGradient(
                    colors = listOf(
                        colors.seed2.copy(alpha = if (dark) 0.12f else 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.92f, h * 0.95f),
                    radius = w * 0.85f
                )
                val topGloss = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (dark) 0.18f else 0.48f),
                    0.18f to Color.White.copy(alpha = if (dark) 0.04f else 0.14f),
                    0.44f to Color.Transparent,
                    startY = 0f,
                    endY = h
                )
                val rim = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (dark) 0.42f else 0.92f),
                    0.38f to Color.White.copy(alpha = if (dark) 0.14f else 0.42f),
                    1f to colors.seed.copy(alpha = if (dark) 0.28f else 0.24f),
                    startY = 0f,
                    endY = h
                )
                onDrawBehind {
                    drawRect(brush = baseFill)
                    drawRect(brush = seedRefraction)
                    drawRect(brush = seed2Refraction)
                    drawRect(brush = topGloss)
                    drawOutline(outline, brush = rim, style = Stroke(width = 1.dp.toPx()))
                }
            }
    } else {
        base
            .background(if (useSolidFallback) colors.surfaceSolid else colors.surface)
            .border(1.dp, borderColor, shape)
    }
}

/**
 * iOS-style tinted Liquid Glass accent for primary buttons & selected pills.
 * Matte styles keep the original flat seed fill.
 */
fun Modifier.appAccentSurface(colors: AppColors, shape: Shape): Modifier {
    if (!colors.isGlass) {
        return this.clip(shape).background(colors.seed)
    }
    val dark = colors.dark
    val top = lerp(colors.seed, Color.White, if (dark) 0.14f else 0.18f)
    val bottom = lerp(colors.seed, colors.seed2, 0.25f)
    return this
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val h = size.height
            val body = Brush.verticalGradient(
                0f to top,
                0.48f to colors.seed,
                1f to bottom,
                startY = 0f,
                endY = h
            )
            val gloss = Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (dark) 0.16f else 0.22f),
                0.36f to Color.White.copy(alpha = 0.04f),
                0.55f to Color.Transparent,
                startY = 0f,
                endY = h
            )
            val rim = Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (dark) 0.36f else 0.65f),
                0.50f to Color.White.copy(alpha = 0.12f),
                1f to colors.seed.copy(alpha = 0.35f),
                startY = 0f,
                endY = h
            )
            onDrawBehind {
                drawRect(brush = body)
                drawRect(brush = gloss)
                drawOutline(outline, brush = rim, style = Stroke(width = 1.dp.toPx()))
            }
        }
}

/**
 * Vivid iOS-style wallpaper mesh behind Liquid Glass cards: a soft color gradient
 * with large saturated blurred orbs of contrasting hues. Translucent glass cards
 * pick up these colors and refract them again per card.
 */
@Composable
fun GlassAmbientBackdrop(colors: AppColors, modifier: Modifier = Modifier) {
    if (!colors.isGlass) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val dark = colors.dark
        val cool = lerp(colors.seed2, Color(0xFF5478FF), 0.72f)
        val amber = lerp(colors.seed, Color(0xFFFFB25C), 0.72f)
        val teal = lerp(colors.pass, Color(0xFF28D3C4), 0.55f)
        val violet = lerp(colors.seed, Color(0xFF9D6BFF), 0.68f)

        val topBase = lerp(colors.bg, colors.seed, if (dark) 0.24f else 0.20f)
        val midBase = lerp(colors.bg, cool, if (dark) 0.16f else 0.12f)
        val bottomBase = lerp(colors.bg, amber, if (dark) 0.14f else 0.16f)
        drawRect(
            brush = Brush.verticalGradient(
                0f to topBase,
                0.48f to midBase,
                1f to bottomBase,
                startY = 0f,
                endY = h
            )
        )

        fun orb(color: Color, cx: Float, cy: Float, radius: Float, alpha: Float) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = alpha),
                        color.copy(alpha = alpha * 0.52f),
                        Color.Transparent
                    ),
                    center = Offset(w * cx, h * cy),
                    radius = w * radius
                ),
                radius = w * radius,
                center = Offset(w * cx, h * cy)
            )
        }

        orb(colors.seed, 0.02f, 0.02f, 1.00f, if (dark) 0.52f else 0.58f)
        orb(cool, 1.02f, 0.16f, 0.94f, if (dark) 0.46f else 0.46f)
        orb(amber, 0.96f, 0.52f, 0.72f, if (dark) 0.26f else 0.34f)
        orb(teal, 0.02f, 0.62f, 0.86f, if (dark) 0.36f else 0.40f)
        orb(violet, 0.54f, 0.96f, 0.92f, if (dark) 0.40f else 0.36f)
        orb(colors.seed2, 0.88f, 0.86f, 0.72f, if (dark) 0.30f else 0.30f)

        // Soft top light bloom
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (dark) 0.10f else 0.50f),
                    Color.Transparent
                ),
                center = Offset(w * 0.32f, h * 0.01f),
                radius = w * 0.78f
            ),
            radius = w * 0.78f,
            center = Offset(w * 0.32f, h * 0.01f)
        )
        // Diagonal liquid light ribbon
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = if (dark) 0.05f else 0.18f),
                    Color.Transparent
                ),
                start = Offset(0f, h * 0.18f),
                end = Offset(w, h * 0.46f)
            )
        )
    }
}

@Composable
fun rememberAppColors(
    design: DesignStyle,
    palette: PalettePreset,
    dark: Boolean,
    useWallpaperDynamic: Boolean
): AppColors {
    val context = LocalContext.current
    val isGlass = design == DesignStyle.HYPEROS
    val dynamicScheme = if (design == DesignStyle.MATERIAL && useWallpaperDynamic && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null

    val seed = dynamicScheme?.primary ?: Color(palette.c1)
    val seed2 = dynamicScheme?.primary ?: Color(palette.c2)
    val deep = Color(palette.deep)
    val wine = Color(palette.wine)

    val bg = dynamicScheme?.background ?: if (dark) Color(palette.darkBg) else Color(palette.lightBg)

    val surface: Color
    val surfaceSolid: Color
    val surfaceSoft: Color
    val border: Color
    val glassTopSheen: Color
    val glassEdgeTop: Color
    val text: Color
    val muted: Color

    if (dynamicScheme != null) {
        surface = dynamicScheme.surfaceContainer
        surfaceSolid = dynamicScheme.surfaceContainerHigh
        surfaceSoft = dynamicScheme.surfaceContainerHighest
        border = dynamicScheme.outlineVariant.copy(alpha = 0.50f)
        glassTopSheen = surface
        glassEdgeTop = border
        text = dynamicScheme.onSurface
        muted = dynamicScheme.onSurfaceVariant
    } else if (palette == PalettePreset.ROSE) {
        if (isGlass) {
            surface = if (dark) {
                lerp(Color(0xFF1B1217), seed, 0.18f).copy(alpha = 0.52f)
            } else {
                lerp(Color.White, seed, 0.04f).copy(alpha = 0.48f)
            }
            surfaceSolid = if (dark) Color(0xFF1E161B) else Color(0xFFFFFAFC)
            surfaceSoft = if (dark) {
                lerp(Color(0xFF2B1D25), seed, 0.18f).copy(alpha = 0.44f)
            } else {
                lerp(Color.White, seed, 0.06f).copy(alpha = 0.40f)
            }
            border = Color.White.copy(alpha = if (dark) 0.24f else 0.40f)
            glassTopSheen = if (dark) {
                lerp(Color.White, seed, 0.20f).copy(alpha = 0.50f)
            } else {
                Color.White.copy(alpha = 0.85f)
            }
            glassEdgeTop = Color.White.copy(alpha = if (dark) 0.80f else 1f)
        } else {
            surface = if (dark) lerp(Color(0xFF181316), seed, 0.02f) else lerp(Color.White, seed, 0.008f)
            surfaceSolid = if (dark) Color(0xFF1B1519) else Color.White
            surfaceSoft = if (dark) Color(0xFF231B20) else Color(0xFFF5EBF0)
            border = if (dark) Color(0xFF34262E) else Color(0xFFE8D7DF)
            glassTopSheen = surface
            glassEdgeTop = border
        }
        text = if (dark) Color(0xFFF3ECEF) else Color(0xFF1C1317)
        muted = if (dark) Color(0xFFA08E97) else Color(0xFF6E5A63)
    } else {
        if (isGlass) {
            surface = if (dark) {
                lerp(Color(0xFF141B24), seed, 0.18f).copy(alpha = 0.52f)
            } else {
                lerp(Color.White, seed, 0.04f).copy(alpha = 0.48f)
            }
            surfaceSolid = if (dark) Color(0xFF181E27) else Color(0xFFFCFDFF)
            surfaceSoft = if (dark) {
                lerp(Color(0xFF232D3C), seed, 0.18f).copy(alpha = 0.44f)
            } else {
                lerp(Color.White, seed, 0.06f).copy(alpha = 0.40f)
            }
            border = Color.White.copy(alpha = if (dark) 0.24f else 0.40f)
            glassTopSheen = if (dark) {
                lerp(Color.White, seed, 0.20f).copy(alpha = 0.50f)
            } else {
                Color.White.copy(alpha = 0.85f)
            }
            glassEdgeTop = Color.White.copy(alpha = if (dark) 0.80f else 1f)
        } else {
            surface = if (dark) lerp(Color(0xFF13171D), seed, 0.01f) else lerp(Color.White, seed, 0.005f)
            surfaceSolid = if (dark) Color(0xFF161B22) else Color.White
            surfaceSoft = if (dark) Color(0xFF1B212A) else Color(0xFFEDF0F4)
            border = if (dark) Color(0xFF252C36) else Color(0xFFDCE1E8)
            glassTopSheen = surface
            glassEdgeTop = border
        }
        text = if (dark) Color(0xFFE8EDF2) else Color(0xFF14181F)
        muted = if (dark) Color(0xFF8B96A5) else Color(0xFF5D6775)
    }

    val radius = when (design) {
        DesignStyle.CALM -> 14f
        DesignStyle.HYPEROS -> 26f
        DesignStyle.MATERIAL -> 24f
    }

    return AppColors(
        bg = bg,
        surface = surface,
        surfaceSolid = surfaceSolid,
        surfaceSoft = surfaceSoft,
        border = border,
        glassTopSheen = glassTopSheen,
        glassEdgeTop = glassEdgeTop,
        isGlass = isGlass,
        text = text,
        muted = muted,
        seed = seed,
        seed2 = seed2,
        deep = deep,
        wine = wine,
        plate = if (dynamicScheme != null) lerp(bg, Color.Black, 0.35f) else Color(palette.plate),
        dot = if (dynamicScheme != null) Color(0xFFE5EAF0) else Color(palette.dot),
        pass = if (dark) Color(0xFF2EBD72) else Color(0xFF1F9456),
        passHi = if (dark) Color(0xFF42CE84) else Color(0xFF28AB66),
        passOnSolid = if (dark) Color(0xFF062113) else Color.White,
        warn = if (dark) Color(0xFFD49B38) else Color(0xFFB57C18),
        warnHi = if (dark) Color(0xFFE3B155) else Color(0xFFC98D24),
        err = if (dark) Color(0xFFDC5A5A) else Color(0xFFC53C3C),
        errHi = if (dark) Color(0xFFE67070) else Color(0xFFD44C4C),
        cardRadiusDp = radius,
        dark = dark
    )
}
