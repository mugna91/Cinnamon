package com.sosauce.cinnamon.features.phone.presentation.dialer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.min

/**
 * Collapses the dialpad into its button and grows it back out of it: the dialpad's rectangle is
 * scaled, moved and rounded until it matches the button's exactly, then they cross fade.
 *
 * Apply [dialpadModifier] to the dialpad and [buttonModifier] to the button, both first in their chain.
 *
 * @param startExpanded whether the dialpad is open at first, or still in its button
 */
@Stable
class DialpadMorph(startExpanded: Boolean = true) {

    // 0 = dialpad open, 1 = shrunk into the button
    private val progress = Animatable(if (startExpanded) 0f else 1f)

    // On screen, the dialpad's without the morph applied
    var buttonBounds by mutableStateOf<Rect?>(null)
        private set
    private var dialpadBounds by mutableStateOf<Rect?>(null)

    val isCollapsed: Boolean get() = progress.value >= 1f

    suspend fun animateTo(expanded: Boolean) {
        if (expanded) {
            // Needs to know where both are to grow from one to the other
            snapshotFlow { buttonBounds != null && dialpadBounds != null }.first { it }
            progress.animateTo(
                targetValue = 0f,
                animationSpec = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)
            )
        } else {
            progress.animateTo(
                targetValue = 1f,
                // Slow enough to actually see the dialpad shrink into its button
                animationSpec = tween(550, easing = FastOutSlowInEasing)
            )
        }
    }

    // Always laid out, even under the dialpad, so the dialpad knows where to shrink to
    val buttonModifier: Modifier = Modifier
        .onGloballyPositioned { buttonBounds = it.boundsInRoot() }
        .graphicsLayer { alpha = handoff(progress.value) }

    val dialpadModifier: Modifier = Modifier
        // Measured before the morph, so it's the real, full size position
        .onGloballyPositioned { dialpadBounds = it.boundsInRoot() }
        .graphicsLayer {
            val value = progress.value
            val button = buttonBounds
            val dialpad = dialpadBounds

            if (button != null && dialpad != null && dialpad.width > 0f && dialpad.height > 0f) {
                // Scaled and moved from the top start corner so both rectangles match exactly
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = lerp(1f, button.width / dialpad.width, value)
                scaleY = lerp(1f, button.height / dialpad.height, value)
                translationX = lerp(0f, button.left - dialpad.left, value)
                translationY = lerp(0f, button.top - dialpad.top, value)
            }

            // Rounds into a bubble while shrinking, like the button it becomes
            val fullRound = dialpad?.let { min(it.width, it.height) / 2f } ?: 0f
            shape = RoundedCornerShape(lerp(24.dp.toPx(), fullRound, value))
            clip = true
            alpha = 1f - handoff(value)
        }

    private companion object {
        // Last part of the morph, where the dialpad fades out and the button in (and the reverse)
        const val HANDOFF_START = 0.8f

        fun handoff(progress: Float): Float =
            ((progress - HANDOFF_START) / (1f - HANDOFF_START)).coerceIn(0f, 1f)
    }
}

/**
 * Calls [onCollapse] when the list is scrolled on purpose, not when a finger slips a little on a key
 */
@Composable
fun rememberCollapseOnScroll(onCollapse: () -> Unit): NestedScrollConnection {
    val collapse by rememberUpdatedState(onCollapse)
    val distance = with(LocalDensity.current) { 48.dp.toPx() }

    return remember(distance) {
        object : NestedScrollConnection {
            var scrolled = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    scrolled += abs(available.y)
                    if (scrolled > distance) collapse()
                }
                return Offset.Zero // only listening, the list still scrolls
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                scrolled = 0f
                return Velocity.Zero
            }
        }
    }
}
