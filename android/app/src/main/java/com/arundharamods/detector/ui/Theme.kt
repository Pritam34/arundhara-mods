package com.arundharamods.detector.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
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

/**
 * Applies either crisp matte surface styling (Calm / Material You) or true layered
 * frosted Soft Glass styling (tinted translucency + top-edge specular highlight).
 */
fun Modifier.appCardSurface(
    colors: AppColors,
    shape: Shape,
    borderColor: Color = colors.border,
    useSolidFallback: Boolean = false
): Modifier {
    val base = this.clip(shape)
    return if (colors.isGlass && !useSolidFallback) {
        base
            .background(
                Brush.verticalGradient(
                    colors = listOf(colors.glassTopSheen, colors.surface)
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(colors.glassEdgeTop, borderColor.copy(alpha = 0.72f))
                ),
                shape = shape
            )
    } else {
        base
            .background(if (useSolidFallback) colors.surfaceSolid else colors.surface)
            .border(1.dp, borderColor, shape)
    }
}

/**
 * Soft radial ambient backdrop orbs so translucent Soft Glass cards show visible depth
 * across all Android versions (API 26–36+).
 */
@Composable
fun GlassAmbientBackdrop(colors: AppColors, modifier: Modifier = Modifier) {
    if (!colors.isGlass) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val orbAlpha1 = if (colors.dark) 0.24f else 0.16f
        val orbAlpha2 = if (colors.dark) 0.18f else 0.13f
        val orbAlpha3 = if (colors.dark) 0.14f else 0.10f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.seed.copy(alpha = orbAlpha1), Color.Transparent),
                center = Offset(w * 0.16f, h * 0.14f),
                radius = w * 0.78f
            ),
            radius = w * 0.78f,
            center = Offset(w * 0.16f, h * 0.14f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.seed2.copy(alpha = orbAlpha2), Color.Transparent),
                center = Offset(w * 0.88f, h * 0.42f),
                radius = w * 0.72f
            ),
            radius = w * 0.72f,
            center = Offset(w * 0.88f, h * 0.42f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.pass.copy(alpha = orbAlpha3), Color.Transparent),
                center = Offset(w * 0.25f, h * 0.82f),
                radius = w * 0.68f
            ),
            radius = w * 0.68f,
            center = Offset(w * 0.25f, h * 0.82f)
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
                lerp(Color(0xFF1D1419), seed, 0.14f).copy(alpha = 0.66f)
            } else {
                lerp(Color.White, seed, 0.08f).copy(alpha = 0.72f)
            }
            surfaceSolid = if (dark) Color(0xFF1E161B) else Color(0xFFFFFAFC)
            surfaceSoft = if (dark) {
                lerp(Color(0xFF281D24), seed, 0.12f).copy(alpha = 0.76f)
            } else {
                lerp(Color(0xFFF6ECF0), seed, 0.06f).copy(alpha = 0.78f)
            }
            border = if (dark) Color(0xFF533B48).copy(alpha = 0.72f) else Color(0xFFE4CAD6).copy(alpha = 0.85f)
            glassTopSheen = if (dark) {
                lerp(Color(0xFF2B1D25), Color.White, 0.08f).copy(alpha = 0.72f)
            } else {
                Color.White.copy(alpha = 0.90f)
            }
            glassEdgeTop = if (dark) {
                lerp(Color.White, seed, 0.35f).copy(alpha = 0.28f)
            } else {
                Color.White.copy(alpha = 0.95f)
            }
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
                lerp(Color(0xFF161C24), seed, 0.13f).copy(alpha = 0.66f)
            } else {
                lerp(Color.White, seed, 0.07f).copy(alpha = 0.74f)
            }
            surfaceSolid = if (dark) Color(0xFF181E27) else Color(0xFFFCFDFF)
            surfaceSoft = if (dark) {
                lerp(Color(0xFF1F2733), seed, 0.10f).copy(alpha = 0.76f)
            } else {
                lerp(Color(0xFFEEF2F6), seed, 0.05f).copy(alpha = 0.78f)
            }
            border = if (dark) Color(0xFF384556).copy(alpha = 0.72f) else Color(0xFFD2DAE6).copy(alpha = 0.85f)
            glassTopSheen = if (dark) {
                lerp(Color(0xFF222B38), Color.White, 0.08f).copy(alpha = 0.72f)
            } else {
                Color.White.copy(alpha = 0.90f)
            }
            glassEdgeTop = if (dark) {
                lerp(Color.White, seed, 0.35f).copy(alpha = 0.28f)
            } else {
                Color.White.copy(alpha = 0.95f)
            }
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
        DesignStyle.HYPEROS -> 22f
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
