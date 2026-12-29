package com.arundharamods.detector.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arundharamods.detector.R

enum class AppTab(val label: String, @DrawableRes val iconRes: Int) {
    HOME("Home", R.drawable.ic_nav_home),
    INTEGRITY("Play Integrity", R.drawable.ic_nav_integrity)
}

/**
 * Sticky floating bottom dock with the app's two primary tabs.
 *
 * [visible] is driven by the active tab's scroll direction: it slides down out
 * of sight when the content scrolls down, and snaps back the instant the user
 * scrolls up (no waiting for the scroll to settle or reach the top).
 */
@Composable
fun BottomNavDock(
    selectedTab: AppTab,
    onSelect: (AppTab) -> Unit,
    visible: Boolean,
    colors: AppColors,
    modifier: Modifier = Modifier,
    pagerFraction: Float = selectedTab.ordinal.toFloat()
) {
    // 0f = fully shown, 1f = fully hidden below the viewport edge.
    val hidden = remember { Animatable(if (visible) 0f else 1f) }
    LaunchedEffect(visible) {
        if (visible) {
            hidden.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 300f)
            )
        } else {
            hidden.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        }
    }

    val shape = if (colors.isGlass) CircleShape else RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = hidden.value.coerceIn(0f, 1.1f)
                val vis = (1f - p).coerceIn(0f, 1f)
                translationY = p * (size.height * 1.15f)
                alpha = vis
                val sc = 0.94f + 0.06f * vis
                scaleX = sc
                scaleY = sc
            }
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .fillMaxWidth()
                .shadow(
                    elevation = if (colors.isGlass) 12.dp else 7.dp,
                    shape = shape,
                    clip = false
                )
                .background(
                    color = if (colors.isGlass) {
                        colors.surfaceSolid.copy(alpha = if (colors.dark) 0.90f else 0.94f)
                    } else {
                        colors.surface
                    },
                    shape = shape
                )
                .appCardSurface(colors = colors, shape = shape)
                .padding(5.dp)
        ) {
            val tabCount = AppTab.entries.size
            val gap = 4.dp
            val slotW = (maxWidth - gap * (tabCount - 1)) / tabCount
            val density = LocalDensity.current
            val stepPx = with(density) { (slotW + gap).toPx() }.coerceAtLeast(1f)
            var isDragging by remember { mutableStateOf(false) }
            var dragFraction by remember { mutableFloatStateOf(selectedTab.ordinal.toFloat()) }
            var settlingTarget by remember { mutableStateOf<Float?>(null) }

            LaunchedEffect(pagerFraction, settlingTarget) {
                val st = settlingTarget
                if (st != null && kotlin.math.abs(pagerFraction - st) < 0.02f) {
                    settlingTarget = null
                }
            }

            val smoothFraction = when {
                isDragging -> dragFraction
                settlingTarget != null -> {
                    val settled by animateFloatAsState(
                        targetValue = settlingTarget!!,
                        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
                        label = "dockPillSettle"
                    )
                    settled
                }
                else -> pagerFraction.coerceIn(0f, (tabCount - 1).toFloat())
            }
            val pillOffset = (slotW + gap) * smoothFraction
            val tabShape = if (colors.isGlass) CircleShape else RoundedCornerShape(17.dp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(stepPx, selectedTab) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                settlingTarget = null
                                isDragging = true
                                dragFraction = pagerFraction.coerceIn(0f, (tabCount - 1).toFloat())
                            },
                            onHorizontalDrag = { _, dragAmount ->
                                dragFraction = (dragFraction + dragAmount / stepPx).coerceIn(0f, (tabCount - 1).toFloat())
                            },
                            onDragEnd = {
                                val targetIdx = kotlin.math.round(dragFraction).toInt().coerceIn(0, tabCount - 1)
                                settlingTarget = targetIdx.toFloat()
                                isDragging = false
                                onSelect(AppTab.entries[targetIdx])
                            },
                            onDragCancel = {
                                settlingTarget = null
                                isDragging = false
                            }
                        )
                    }
            ) {
                // Sliding spring pill behind the active tab
                Box(
                    modifier = Modifier
                        .offset(x = pillOffset)
                        .width(slotW)
                        .height(41.dp)
                        .appAccentSurface(colors, tabShape)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                AppTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val scale by animateFloatAsState(
                        targetValue = if (selected) 1f else 0.96f,
                        animationSpec = tween(durationMillis = 180),
                        label = "dockTabScale"
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(41.dp)
                            .clip(tabShape)
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                onClick = { onSelect(tab) }
                            )
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val fg = if (selected) onAccent(colors.seed) else colors.muted
                        Image(
                            painter = painterResource(id = tab.iconRes),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(fg),
                            modifier = Modifier
                                .size(17.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                }
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            color = fg,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            letterSpacing = 0.1.sp,
                            modifier = Modifier.graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                        )
                    }
                }
            }
            }
        }
    }
}
