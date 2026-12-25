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
    val s3 = 13.dp
    val s4 = 21.dp
    val s5 = 34.dp
    val s6 = 55.dp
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
    val seed2 = dynamicScheme?.tertiary ?: Color(palette.c2)
    val deep = Color(palette.deep)
    val wine = Color(palette.wine)

    val isRose = palette == PalettePreset.ROSE && dynamicScheme == null
    val darkBg = dynamicScheme?.background ?: Color(palette.darkBg)
    val lightBg = dynamicScheme?.background ?: Color(palette.lightBg)
    val bg = if (dark) darkBg else lightBg

    val surface: Color
    val surfaceSolid: Color
    val surfaceSoft: Color
    val border: Color
    val text: Color
    val muted: Color

    if (dynamicScheme != null) {
        surface = dynamicScheme.surfaceContainer.copy(alpha = 0.92f)
        surfaceSolid = dynamicScheme.surfaceContainerHigh
        surfaceSoft = dynamicScheme.surfaceContainerHighest
        border = dynamicScheme.outlineVariant.copy(alpha = 0.55f)
        text = dynamicScheme.onSurface
        muted = dynamicScheme.onSurfaceVariant
    } else if (isRose) {
        surface = if (dark) Color(0xDB2A0C15) else Color(0xE6FFFFFF)
        surfaceSolid = if (dark) Color(0xFF240A12) else Color.White
        surfaceSoft = if (dark) Color(0xFF320F1A) else Color(0xFFFDE6ED)
        border = if (dark) Color(0x38FF5782) else Color(0x33FF2E79)
        text = if (dark) Color(0xFFFFEDF2) else Color(0xFF340B18)
        muted = if (dark) Color(0xFFDFA6B8) else Color(0xFF7A3B4E)
    } else {
        surface = if (dark) lerp(darkBg, seed, 0.10f).copy(alpha = 0.90f) else Color.White.copy(alpha = 0.92f)
        surfaceSolid = if (dark) lerp(darkBg, seed, 0.10f) else Color.White
        surfaceSoft = if (dark) lerp(darkBg, seed, 0.16f) else lerp(Color.White, seed, 0.09f)
        border = if (dark) seed.copy(alpha = 0.28f) else seed.copy(alpha = 0.22f)
        text = if (dark) Color(0xFFF4F6FB) else lerp(Color(0xFF0B0D12), wine, 0.88f)
        muted = if (dark) lerp(Color(0xFFC7CFDC), seed2, 0.28f) else lerp(Color(0xFF64748B), wine, 0.58f)
    }

    val radius = when (design) {
        DesignStyle.HYPEROS -> 21f
        DesignStyle.HYBRID -> 26f
        DesignStyle.MATERIAL -> 34f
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
        plate = if (dynamicScheme != null) lerp(darkBg, Color.Black, 0.45f) else Color(palette.plate),
        dot = if (dynamicScheme != null) Color(0xFFF5F5F7) else Color(palette.dot),
        pass = if (dark) Color(0xFF22FF7A) else Color(0xFF00B853),
        passHi = if (dark) Color(0xFF69F0AE) else Color(0xFF00E676),
        passOnSolid = if (dark) Color(0xFF052E16) else Color.White,
        warn = Color(0xFFFFB020),
        warnHi = Color(0xFFFFD166),
        err = Color(0xFFFF3B5C),
        errHi = Color(0xFFFF2E79),
        cardRadiusDp = radius,
        dark = dark
    )
}
