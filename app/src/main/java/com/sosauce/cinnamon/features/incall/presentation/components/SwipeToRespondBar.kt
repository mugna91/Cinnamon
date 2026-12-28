@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.features.incall.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.ui.CinnamonTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TRIGGER_THRESHOLD = 0.75f
private const val HANG_UP_ROTATION = 135f
private const val PICK_UP_ROTATION = -24f
private val ThumbSize = 80.dp
private val BarPadding = 4.dp

/**
 * Answer and decline keep the same green and red whatever the theme, so they read at a glance
 */
private fun answerGreen(dark: Boolean) = if (dark) Color(0xFF34A853) else Color(0xFF1B873F)

private fun declineRed(dark: Boolean) = if (dark) Color(0xFFE5534B) else Color(0xFFC5221F)

@Composable
fun SwipeToRespondBar(
    answerLabel: String,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    // Plain state while dragging: no coroutine per delta that could land after the release and stop the settle
    var offset by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    fun settleTo(target: Float) {
        settleJob?.cancel()
        settleJob = scope.launch {
            animate(
                initialValue = offset,
                targetValue = target,
                // Springy enough to see it bounce back into the middle
                animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)
            ) { value, _ -> offset = value }
        }
    }
    var isDragging by remember { mutableStateOf(false) }
    var hasResponded by remember { mutableStateOf(false) }
    val declineLabel = stringResource(R.string.decline)
    val colors = MaterialTheme.colorScheme
    // Follows Cinnamon's own light/dark choice, not just the system's
    val dark = colors.background.luminance() < 0.5f
    val green = answerGreen(dark)
    val red = declineRed(dark)

    val transition = rememberInfiniteTransition()
    // The handset wiggles like a ringing phone
    val shake by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                // A burst of strong rings, then a pause, like a real ringer
                durationMillis = 1500
                22f at 50
                -22f at 110
                20f at 170
                -20f at 230
                16f at 290
                -16f at 350
                10f at 410
                -6f at 470
                0f at 540
            }
        )
    )
    // The handset swells during each burst of rings
    val hop by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 1500
                1f at 120
                1f at 420
                0f at 600
            }
        )
    )
    // The handset gently breathes while it waits
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse)
    )
    // A wave runs through the chevrons, outwards
    val wave by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing))
    )
    val idle by animateFloatAsState(if (isDragging || hasResponded) 0f else 1f)

    val trackColor = if (dark) colors.surfaceContainerHigh else colors.surfaceContainerHighest
    val thumbColor = if (dark) colors.surfaceBright else colors.surfaceContainerLowest

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth()
    ) {
        val maxOffset = with(density) { ((maxWidth - ThumbSize) / 2 - BarPadding).toPx() }
        val progress by remember(maxOffset) {
            computedStateOf { (offset / maxOffset).coerceIn(-1f, 1f) }
        }
        val isPastThreshold by remember {
            computedStateOf { abs(progress) >= TRIGGER_THRESHOLD }
        }
        // The side being dragged to, kept while the handset springs back so its overshoot doesn't flash the other color
        var side by remember { mutableFloatStateOf(1f) }
        if (isDragging && progress != 0f) side = if (progress > 0f) 1f else -1f
        val tint = if (side > 0f) green else red
        // How far towards the chosen side; the overshoot past the middle counts as nothing
        val reach = (progress * side).coerceAtLeast(0f)
        val engaged by animateFloatAsState(
            targetValue = if (isDragging || hasResponded) 1f else 0f,
            animationSpec = tween(if (isDragging || hasResponded) 0 else 250)
        )

        LaunchedEffect(isPastThreshold) {
            if (isPastThreshold) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val hint = when {
                isPastThreshold && progress > 0f -> R.string.release_to_answer
                isPastThreshold -> R.string.release_to_decline
                else -> R.string.swipe_to_respond_hint
            }
            AnimatedContent(
                targetState = hint,
                transitionSpec = { fadeIn() togetherWith fadeOut() }
            ) {
                Text(
                    text = stringResource(it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                )
            }

            Box(
                modifier = Modifier
                    // Once answered, the track becomes the call's hang up pill
                    .callSharedBounds(HANG_UP_PILL_KEY, CircleShape)
                    .fillMaxWidth()
                    .height(ThumbSize + BarPadding * 2)
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction(answerLabel) { onAnswer(); true },
                            CustomAccessibilityAction(declineLabel) { onDecline(); true }
                        )
                    }
            ) {
                // The track floods with the color of the side the handset goes to, solid once letting go responds
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(trackColor)
                        .drawBehind {
                            if (reach > 0f && engaged > 0f) {
                                drawRect(
                                    color = tint,
                                    alpha = engaged * if (isPastThreshold) 1f else 0.12f + 0.45f * reach
                                )
                            }
                        }
                )

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SideHint(
                        label = declineLabel,
                        tint = red,
                        wave = { wave * idle },
                        alpha = { 1f - (abs(progress) * 1.6f).coerceAtMost(1f) },
                        modifier = Modifier.weight(1f)
                    )
                    Box(Modifier.size(ThumbSize))
                    SideHint(
                        label = answerLabel,
                        tint = green,
                        wave = { wave * idle },
                        alpha = { 1f - (abs(progress) * 1.6f).coerceAtMost(1f) },
                        modifier = Modifier.weight(1f),
                        alignEnd = true
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset { IntOffset(offset.roundToInt(), 0) }
                        .size(ThumbSize)
                        .graphicsLayer {
                            // Stays a circle inside the track, so it nests in the track's rounded ends
                            val scale = 1f - 0.05f * breath * idle
                            scaleX = scale
                            scaleY = scale
                        }
                        .shadow(if (dark) 0.dp else 3.dp, CircleShape)
                        .clip(CircleShape)
                        .background(thumbColor)
                        .draggable(
                            state = rememberDraggableState { delta ->
                                offset = (offset + delta).coerceIn(-maxOffset, maxOffset)
                            },
                            orientation = Orientation.Horizontal,
                            enabled = !hasResponded,
                            reverseDirection = isRtl,
                            onDragStarted = {
                                settleJob?.cancel()
                                isDragging = true
                            },
                            onDragStopped = {
                                isDragging = false
                                when {
                                    progress >= TRIGGER_THRESHOLD -> {
                                        hasResponded = true
                                        onAnswer()
                                        settleTo(maxOffset)
                                    }

                                    progress <= -TRIGGER_THRESHOLD -> {
                                        hasResponded = true
                                        onDecline()
                                        settleTo(-maxOffset)
                                    }

                                    else -> settleTo(0f)
                                }
                            }
                        )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.phone_filled),
                        contentDescription = null,
                        modifier = Modifier
                            // …and the handset becomes the pill's icon
                            .callSharedElement(HANDSET_KEY)
                            .size(32.dp)
                            .graphicsLayer {
                                // Lifted towards answer, put down to hang up
                                rotationZ = (if (side > 0f) PICK_UP_ROTATION else HANG_UP_ROTATION) * reach +
                                        shake * idle
                                val swell = 1f + 0.18f * hop * idle
                                scaleX = swell
                                scaleY = swell
                                colorFilter = ColorFilter.tint(if ((isDragging || hasResponded) && reach > 0f) tint else green)
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun SideHint(
    label: String,
    tint: Color,
    wave: () -> Float,
    alpha: () -> Float,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false
) {
    // Two chevrons lighting up one after the other, pointing to where the handset goes
    val chevrons = @Composable {
        Row {
            repeat(2) { index ->
                // The one nearer the handset lights first
                val order = if (alignEnd) index else 1 - index
                Icon(
                    painter = painterResource(if (alignEnd) R.drawable.chevron_right else R.drawable.chevron_left),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer {
                            val w = wave()
                            val phase = ((w - order * 0.25f) % 1f + 1f) % 1f
                            val glow = if (w == 0f) 1f else (1f - abs(phase - 0.3f) * 2.5f).coerceIn(0f, 1f)
                            this.alpha = 0.3f + 0.7f * glow
                            translationX = (if (alignEnd) -6.dp.toPx() else 6.dp.toPx()) * order
                        }
                )
            }
        }
    }
    Row(
        modifier = modifier.graphicsLayer { this.alpha = alpha() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start
    ) {
        if (!alignEnd) chevrons()
        Text(
            text = label,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = tint,
            maxLines = 1,
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(horizontal = 4.dp)
                .basicMarquee()
        )
        if (alignEnd) chevrons()
    }
}

@Preview
@Composable
private fun SwipeToRespondPreview() {
    CinnamonTheme {
        SwipeToRespondBar(
            answerLabel = "Answer",
            onAnswer = {},
            onDecline = {}
        )
    }
}
