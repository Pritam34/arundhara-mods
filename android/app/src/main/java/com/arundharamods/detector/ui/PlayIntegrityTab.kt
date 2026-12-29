package com.arundharamods.detector.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arundharamods.detector.R
import com.arundharamods.detector.checks.PlayIntegrityResult
import kotlin.math.roundToInt

/**
 * Play Integrity tab: clean preview-matched layout using the official
 * Google Play Integrity API (Basic, Device, Strong verdicts + Play Services).
 * Supports staged CursorSwarm reveal ([swarmStep], [typingFraction]) and
 * reports exact root bounds to [onTargetBounds].
 */
@Composable
fun PlayIntegrityTabContent(
    result: PlayIntegrityResult,
    isScanning: Boolean,
    isOfflineMode: Boolean,
    onOfflineModeChange: (Boolean) -> Unit,
    swarmStep: Int,
    typingFraction: Float,
    onTargetBounds: (String, Rect) -> Unit,
    cloudProject: String,
    verifyUrl: String,
    onCloudProjectChange: (String) -> Unit,
    onVerifyUrlChange: (String) -> Unit,
    colors: AppColors,
    onCheckIntegrity: () -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {}
) {
    val accent = when {
        isScanning -> colors.seed
        result.strong == true -> colors.pass
        result.device == true || result.basic == true -> colors.warn
        result.isLiveApiVerdict -> colors.err
        result.isError -> colors.warn
        else -> colors.seed
    }

    val needsSetup = (cloudProject.trim().toLongOrNull() ?: 0L) <= 0L ||
        !verifyUrl.trim().startsWith("https://", ignoreCase = true)
    var showSetup by remember { mutableStateOf(needsSetup) }

    val heroVisible = swarmStep >= 2
    val verdictsVisible = swarmStep >= 3
    val detailsVisible = swarmStep >= 7

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(PhiTokens.s3)
    ) {
        header()

        IntegrityHeroCard(
            result = result,
            accent = accent,
            isScanning = isScanning,
            visible = heroVisible,
            typingFraction = typingFraction,
            onTargetBounds = onTargetBounds,
            colors = colors,
            onCheckIntegrity = onCheckIntegrity
        )

        IntegrityVerdictsCard(
            result = result,
            isScanning = isScanning,
            cardVisible = verdictsVisible,
            swarmStep = swarmStep,
            onTargetBounds = onTargetBounds,
            colors = colors
        )

        PlayServicesCard(
            playStorePresent = result.playStorePresent,
            gmsPresent = result.gmsPresent,
            visible = detailsVisible,
            onTargetBounds = onTargetBounds,
            colors = colors
        )

        Spacer(Modifier.height(92.dp))
    }
}

@Composable
private fun IntegrityHeroCard(
    result: PlayIntegrityResult,
    accent: Color,
    isScanning: Boolean,
    visible: Boolean,
    typingFraction: Float,
    onTargetBounds: (String, Rect) -> Unit,
    colors: AppColors,
    onCheckIntegrity: () -> Unit
) {
    val alpha by animateFloatAsState(if (visible) 1f else 0.08f, tween(260), label = "heroAlpha")
    val scale by animateFloatAsState(
        if (visible) 1f else 0.95f,
        spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "heroScale"
    )
    val fullHeadline = if (isScanning) "CHECKING INTEGRITY…" else result.headline
    val shownHeadline = if (typingFraction < 0.99f && !isScanning) {
        val count = (fullHeadline.length * typingFraction).roundToInt().coerceIn(0, fullHeadline.length)
        fullHeadline.take(count) + if (count < fullHeadline.length) "▌" else ""
    } else fullHeadline

    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onTargetBounds("hero", it.boundsInRoot()) }
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
            }
            .appCardSurface(colors = colors, shape = shape)
    ) {
        Text(
            text = "BETA",
            color = colors.muted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 14.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.surfaceSoft)
                .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .onGloballyPositioned { onTargetBounds("shield", it.boundsInRoot()) }
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.12f))
                .border(3.dp, accent, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_nav_integrity),
                contentDescription = null,
                colorFilter = ColorFilter.tint(accent),
                modifier = Modifier.size(34.dp)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "GOOGLE PLAY INTEGRITY",
                color = colors.seed,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp
            )
            Text(
                text = shownHeadline,
                color = colors.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.onGloballyPositioned { onTargetBounds("headline", it.boundsInRoot()) }
            )
            Text(
                text = if (isScanning) "Requesting Play Integrity token…" else result.subtitle,
                color = colors.muted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp
            )
        }

        if (!isScanning) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .appAccentSurface(colors, if (colors.isGlass) CircleShape else RoundedCornerShape(10.dp))
                    .clickable(onClick = onCheckIntegrity),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (result.isLiveApiVerdict) "Check Play Integrity Again" else "Check Play Integrity",
                    color = onAccent(colors.seed),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        }
    }
}

@Composable
private fun IntegrityVerdictsCard(
    result: PlayIntegrityResult,
    isScanning: Boolean,
    cardVisible: Boolean,
    swarmStep: Int,
    onTargetBounds: (String, Rect) -> Unit,
    colors: AppColors
) {
    val cardAlpha by animateFloatAsState(if (cardVisible) 1f else 0.08f, tween(240), label = "verdictsAlpha")
    val cardScale by animateFloatAsState(
        if (cardVisible) 1f else 0.96f,
        spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        label = "verdictsScale"
    )
    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    val rows = listOf(
        Triple("Basic Integrity", "MEETS_BASIC_INTEGRITY", result.basic),
        Triple("Device Integrity", "MEETS_DEVICE_INTEGRITY", result.device),
        Triple("Strong Integrity", "MEETS_STRONG_INTEGRITY", result.strong)
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onTargetBounds("verdicts", it.boundsInRoot()) }
            .graphicsLayer {
                alpha = cardAlpha
                scaleX = cardScale
                scaleY = cardScale
            }
            .appCardSurface(colors = colors, shape = shape)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        rows.forEachIndexed { idx, (label, code, passed) ->
            if (idx > 0) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.border.copy(alpha = 0.55f))
                )
            }
            val badgePopped = swarmStep >= (4 + idx)
            val bAlpha by animateFloatAsState(if (badgePopped) 1f else 0f, tween(180), label = "bAlpha$idx")
            val bScale by animateFloatAsState(
                if (badgePopped) 1f else 0.55f,
                spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium),
                label = "bScale$idx"
            )
            val pillColor = when {
                isScanning || passed == null -> colors.muted
                passed -> colors.pass
                else -> colors.err
            }
            val pillText = when {
                isScanning -> "…"
                passed == null -> "IDLE"
                passed -> "PASS"
                else -> "FAIL"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, color = colors.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(code, color = colors.muted, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                }
                Box(
                    modifier = Modifier
                        .onGloballyPositioned { onTargetBounds("badge_$idx", it.boundsInRoot()) }
                        .graphicsLayer {
                            alpha = bAlpha
                            scaleX = bScale
                            scaleY = bScale
                        }
                        .clip(CircleShape)
                        .background(pillColor.copy(alpha = 0.14f))
                        .border(1.dp, pillColor.copy(alpha = 0.42f), CircleShape)
                        .padding(horizontal = 11.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = pillText,
                        color = pillColor,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayServicesCard(
    playStorePresent: Boolean,
    gmsPresent: Boolean,
    visible: Boolean,
    onTargetBounds: (String, Rect) -> Unit,
    colors: AppColors
) {
    val alpha by animateFloatAsState(if (visible) 1f else 0.08f, tween(240), label = "detailsAlpha")
    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onTargetBounds("details", it.boundsInRoot()) }
            .graphicsLayer { this.alpha = alpha }
            .appCardSurface(colors = colors, shape = shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "PLAY SERVICES DETAILS",
            color = colors.muted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Google Play Store", color = colors.muted, fontSize = 12.sp)
            Text(
                text = if (playStorePresent) "INSTALLED" else "MISSING",
                color = if (playStorePresent) colors.pass else colors.warn,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Google Play Services", color = colors.muted, fontSize = 12.sp)
            Text(
                text = if (gmsPresent) "INSTALLED" else "MISSING",
                color = if (gmsPresent) colors.pass else colors.warn,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun PlayApiSetupCard(
    expanded: Boolean,
    cloudProject: String,
    verifyUrl: String,
    onToggle: () -> Unit,
    onCloudProjectChange: (String) -> Unit,
    onVerifyUrlChange: (String) -> Unit,
    colors: AppColors
) {
    val shape = RoundedCornerShape(colors.cardRadiusDp.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.text,
        unfocusedTextColor = colors.text,
        focusedLabelColor = colors.seed,
        unfocusedLabelColor = colors.muted,
        focusedBorderColor = colors.seed,
        unfocusedBorderColor = colors.border,
        cursorColor = colors.seed
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .appCardSurface(colors = colors, shape = shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PLAY INTEGRITY API CONFIG",
                color = colors.muted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
            Text(if (expanded) "−" else "+", color = colors.muted, fontSize = 13.sp)
        }
        if (expanded) {
            OutlinedTextField(
                value = cloudProject,
                onValueChange = onCloudProjectChange,
                label = { Text("Google Cloud Project # (Play Console)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = verifyUrl,
                onValueChange = onVerifyUrlChange,
                label = { Text("Token Verify Backend URL (HTTPS)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
