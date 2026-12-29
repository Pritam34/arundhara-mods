package com.arundharamods.detector.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.overscroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Vertical scroll position for [bounceVerticalScroll]. Normal dragging and
 * flinging follow the exact stock Compose vertical scroll conventions; the
 * rubber-band distance past the top/bottom edge lives in [BounceOverscrollEffect].
 */
@Stable
class BounceScrollState internal constructor() : ScrollableState {
    private var offset by mutableFloatStateOf(0f)

    internal val value: Float get() = offset

    /**
     * Current vertical scroll offset in pixels (0f at the top). Backed by
     * snapshot state, so reading it from a snapshotFlow/composition tracks
     * scroll movement without extra bookkeeping.
     */
    val scrollOffset: Float get() = offset

    internal var maxValue: Float = 0f
        private set

    private val delegate = ScrollableState { delta ->
        val old = offset
        val limit = maxValue.coerceAtLeast(0f)
        val new = (old + delta).coerceIn(0f, limit)
        offset = new
        new - old
    }

    override val isScrollInProgress: Boolean
        get() = delegate.isScrollInProgress

    // Keep both directions "scrollable" so the scrollable node always hands
    // edge drags to the overscroll effect, even when content is shorter than
    // the viewport. Actual clamping still happens in delegate/dispatchRawDelta.
    override val canScrollForward: Boolean get() = true
    override val canScrollBackward: Boolean get() = true

    override fun dispatchRawDelta(delta: Float): Float = delegate.dispatchRawDelta(delta)

    override suspend fun scroll(priority: MutatePriority, block: suspend ScrollScope.() -> Unit) {
        delegate.scroll(priority, block)
    }

    internal fun updateBounds(limit: Float) {
        val safeLimit = limit.coerceAtLeast(0f)
        maxValue = safeLimit
        if (offset > safeLimit) offset = safeLimit
        if (offset < 0f) offset = 0f
    }
}

@Composable
fun rememberBounceScrollState(): BounceScrollState = remember { BounceScrollState() }

/**
 * Vertical scroll with an iOS-style rubber-band overscroll. Dragging past the
 * top or bottom edge meets progressive resistance and, on release, springs
 * back with a single soft bounce. All in-range scrolling, flings and nested
 * scrolling behave like standard `verticalScroll`.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.bounceVerticalScroll(
    state: BounceScrollState,
    enabled: Boolean = true
): Modifier {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val effect = remember(state, density) {
        BounceOverscrollEffect(
            maxOffsetPx = with(density) { 140.dp.toPx() },
            scope = scope
        )
    }
    val flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior()

    return this
        .clipToBounds()
        .layout { measurable, constraints ->
            val placeable = measurable.measure(
                constraints.copy(
                    minWidth = 0,
                    maxWidth = constraints.maxWidth,
                    minHeight = 0,
                    maxHeight = Constraints.Infinity
                )
            )
            val width = placeable.width.coerceIn(constraints.minWidth, constraints.maxWidth)
            val height = placeable.height.coerceIn(constraints.minHeight, constraints.maxHeight)
            state.updateBounds((placeable.height - height).toFloat())

            layout(width, height) {
                val scroll = state.value.coerceIn(0f, state.maxValue)
                placeable.placeRelativeWithLayer(0, -scroll.roundToInt())
            }
        }
        .overscroll(effect)
        .scrollable(
            state = state,
            orientation = Orientation.Vertical,
            overscrollEffect = effect,
            enabled = enabled,
            // Our ScrollableState adds deltas directly (positive delta = scroll
            // down), while pointer drags report the opposite sign, so the flag
            // mirrors the stock vertical scroll direction.
            reverseDirection = true,
            flingBehavior = flingBehavior,
            interactionSource = null,
            bringIntoViewSpec = null
        )
}

@OptIn(ExperimentalFoundationApi::class)
private class BounceOverscrollEffect(
    private val maxOffsetPx: Float,
    private val scope: CoroutineScope
) : OverscrollEffect {

    private var translationY by mutableFloatStateOf(0f)
    private var isInProgressState by mutableFloatStateOf(0f)
    private var animationJob: Job? = null

    override val isInProgress: Boolean
        get() = translationY != 0f || animationJob?.isActive == true

    override val effectModifier: Modifier
        get() = Modifier.graphicsLayer {
            translationY = this@BounceOverscrollEffect.translationY
        }

    private fun updateInProgress() {
        isInProgressState = if (translationY != 0f || animationJob?.isActive == true) 1f else 0f
    }

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset
    ): Offset {
        val dy = delta.y
        if (dy == 0f) return performScroll(delta)

        animationJob?.cancel()
        animationJob = null

        val current = translationY
        if (current != 0f) {
            if (current * dy < 0f) {
                // Moving back toward the content: follow the finger 1:1 until
                // the rubber-band distance has been fully returned.
                if (abs(dy) <= abs(current)) {
                    val next = current + dy
                    translationY = if (abs(next) < 0.01f) 0f else next
                    updateInProgress()
                    return delta
                }
                val remainder = dy + current
                translationY = 0f
                updateInProgress()
                return applyToScroll(
                    delta = Offset(delta.x, remainder),
                    source = source,
                    performScroll = performScroll
                )
            }
            // Pulling further past the edge: increase resistance.
            translationY = resisted(current, dy)
            updateInProgress()
            return delta
        }

        val scrollConsumed = performScroll(Offset(delta.x, dy))
        val leftoverY = dy - scrollConsumed.y
        if (leftoverY == 0f) {
            return Offset(scrollConsumed.x, dy)
        }

        if (source == NestedScrollSource.UserInput) {
            translationY = resisted(0f, leftoverY)
            updateInProgress()
            return Offset(delta.x, dy)
        }

        // Fling reaching the edge: let it stop naturally without bouncing.
        return Offset(scrollConsumed.x, scrollConsumed.y)
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity
    ) {
        if (translationY != 0f || animationJob?.isActive == true) {
            springBack(velocity.y)
            return
        }
        performFling(velocity)
    }

    /**
     * Classic rubber-band curve: starts nearly 1:1 with the finger and
     * asymptotically approaches [maxOffsetPx] as the pull grows.
     */
    private fun resisted(current: Float, delta: Float): Float {
        val room = (maxOffsetPx - abs(current)).coerceAtLeast(0f)
        if (room <= 0f) return current
        val direction = if (current != 0f) sign(current) else sign(delta)
        val pull = abs(delta)
        val extra = room * (pull * RESISTANCE / (room + pull * RESISTANCE))
        return current + direction * extra
    }

    private fun springBack(releaseVelocity: Float) {
        animationJob?.cancel()
        val start = translationY
        if (start == 0f) {
            animationJob = null
            updateInProgress()
            return
        }
        val initialVelocity = (releaseVelocity * 0.30f).coerceIn(-1400f, 1400f)
        updateInProgress()
        animationJob = scope.launch {
            try {
                animate(
                    initialValue = start,
                    targetValue = 0f,
                    initialVelocity = initialVelocity,
                    animationSpec = spring(
                        dampingRatio = 0.74f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) { value, _ ->
                    translationY = value
                }
            } finally {
                translationY = 0f
                animationJob = null
                updateInProgress()
            }
        }
    }

    private companion object {
        const val RESISTANCE = 0.55f
    }
}
