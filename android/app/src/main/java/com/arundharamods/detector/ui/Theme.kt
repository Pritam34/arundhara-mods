package com.arundharamods.detector.ui

import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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

@Composable
fun rememberAppColors(
    design: DesignStyle,
    palette: PalettePreset,
    dark: Boolean,
    useWallpaperDynamic: Boolean
): AppColors {
    val context = LocalContext.current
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
    val text: Color
    val muted: Color

    if (dynamicScheme != null) {
        surface = dynamicScheme.surfaceContainer
        surfaceSolid = dynamicScheme.surfaceContainerHigh
        surfaceSoft = dynamicScheme.surfaceContainerHighest
        border = dynamicScheme.outlineVariant.copy(alpha = 0.50f)
        text = dynamicScheme.onSurface
        muted = dynamicScheme.onSurfaceVariant
    } else if (palette == PalettePreset.ROSE) {
        val softMix = if (design == DesignStyle.HYPEROS) 0.06f else 0.02f
        surface = if (dark) lerp(Color(0xFF181316), seed, softMix) else lerp(Color.White, seed, softMix * 0.4f)
        surfaceSolid = if (dark) Color(0xFF1B1519) else Color.White
        surfaceSoft = if (dark) Color(0xFF231B20) else Color(0xFFF5EBF0)
        border = if (dark) Color(0xFF34262E) else Color(0xFFE8D7DF)
        text = if (dark) Color(0xFFF3ECEF) else Color(0xFF1C1317)
        muted = if (dark) Color(0xFFA08E97) else Color(0xFF6E5A63)
    } else {
        val neutralTint = if (design == DesignStyle.HYPEROS) 0.05f else 0.01f
        surface = if (dark) lerp(Color(0xFF13171D), seed, neutralTint) else lerp(Color.White, seed, neutralTint * 0.5f)
        surfaceSolid = if (dark) Color(0xFF161B22) else Color.White
        surfaceSoft = if (dark) Color(0xFF1B212A) else Color(0xFFEDF0F4)
        border = if (dark) Color(0xFF252C36) else Color(0xFFDCE1E8)
        text = if (dark) Color(0xFFE8EDF2) else Color(0xFF14181F)
        muted = if (dark) Color(0xFF8B96A5) else Color(0xFF5D6775)
    }

    val radius = when (design) {
        DesignStyle.CALM -> 14f
        DesignStyle.HYPEROS -> 20f
        DesignStyle.MATERIAL -> 24f
    }

    return AppColors(
        bg = bg,
        surface = surface,
        surfaceSolid = surfaceSolid,
        surfaceSoft = surfaceSoft,
        border = border,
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
