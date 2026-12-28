package com.sosauce.cinnamon.features.incall.presentation.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin

/**
 * Lets the ringing screen turn into the call screen in one movement: the swipe track becomes the
 * hang up pill, the handset becomes its icon, and the call controls rise out of it.
 * Null outside the call screen's transitions, where these modifiers do nothing.
 */
class CallTransition(
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope
)

const val HANG_UP_PILL_KEY = "hang_up_pill"
const val HANDSET_KEY = "handset"

val LocalCallTransition = compositionLocalOf<CallTransition?> { null }

/** Settles with a small overshoot, like the mockup */
private val OvershootEasing = CubicBezierEasing(0.34f, 1.45f, 0.64f, 1f)

private val morphSpec = spring<Rect>(dampingRatio = 0.8f, stiffness = Spring.StiffnessVeryLow * 2.5f)

/**
 * The same piece of UI on both sides of the transition: its bounds morph from one to the other
 * while the old content fades into the new one
 */
@Composable
fun Modifier.callSharedBounds(key: String, shape: Shape? = null): Modifier {
    val transition = LocalCallTransition.current ?: return this
    return with(transition.shared) {
        if (shape != null) {
            this@callSharedBounds.sharedBounds(
                sharedContentState = rememberSharedContentState(key),
                animatedVisibilityScope = transition.visibility,
                boundsTransform = { _, _ -> morphSpec },
                clipInOverlayDuringTransition = OverlayClip(shape)
            )
        } else {
            this@callSharedBounds.sharedBounds(
                sharedContentState = rememberSharedContentState(key),
                animatedVisibilityScope = transition.visibility,
                boundsTransform = { _, _ -> morphSpec }
            )
        }
    }
}

/** An element that flies from its old place to its new one (only the new one is drawn) */
@Composable
fun Modifier.callSharedElement(key: String): Modifier {
    val transition = LocalCallTransition.current ?: return this
    return with(transition.shared) {
        this@callSharedElement.sharedElement(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = transition.visibility,
            boundsTransform = { _, _ -> morphSpec }
        )
    }
}

/** Pops in from below with a bounce, after [delayMillis] */
@Composable
fun Modifier.callPopIn(delayMillis: Int): Modifier {
    val transition = LocalCallTransition.current ?: return this
    return with(transition.visibility) {
        this@callPopIn.animateEnterExit(
            enter = fadeIn(tween(300, delayMillis)) +
                    scaleIn(tween(750, delayMillis, OvershootEasing), initialScale = 0.5f) +
                    slideInVertically(tween(750, delayMillis, OvershootEasing)) { it },
            exit = fadeOut(tween(120))
        )
    }
}

/** Grows upwards from its bottom edge, after [delayMillis] */
@Composable
fun Modifier.callGrowFromBottom(delayMillis: Int): Modifier {
    val transition = LocalCallTransition.current ?: return this
    return with(transition.visibility) {
        this@callGrowFromBottom.animateEnterExit(
            enter = fadeIn(tween(350, delayMillis)) +
                    scaleIn(
                        tween(800, delayMillis, OvershootEasing),
                        initialScale = 0.85f,
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    ),
            exit = fadeOut(tween(120))
        )
    }
}
