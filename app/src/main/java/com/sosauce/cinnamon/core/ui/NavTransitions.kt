package com.sosauce.cinnamon.core.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally

/**
 * Transition used by every NavDisplay when navigating to a new screen
 */
fun navForwardTransition(): ContentTransform = ContentTransform(
    targetContentEnter = slideInHorizontally { it } + fadeIn(),
    initialContentExit = slideOutHorizontally { -it / 4 } + fadeOut()
)

/**
 * Transition used by every NavDisplay when going back (regular and predictive)
 */
fun navBackTransition(): ContentTransform = ContentTransform(
    targetContentEnter = slideInHorizontally { -it / 4 } + fadeIn(),
    initialContentExit = slideOutHorizontally { it } + fadeOut()
)

/**
 * Switching between main tabs: a short fade through in place (the old tab fades out quickly, the new
 * one fades and grows in slightly), much lighter than sliding whole screens around
 */
fun tabSwitchTransition(): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)) +
            scaleIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing), initialScale = 0.96f),
    initialContentExit = fadeOut(tween(90, easing = FastOutLinearInEasing)),
    sizeTransform = null
)
