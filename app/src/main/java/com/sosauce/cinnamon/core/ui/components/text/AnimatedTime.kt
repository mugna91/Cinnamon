package com.sosauce.cinnamon.core.ui.components.text

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.sosauce.nekobites.animations.bouncySpec

/**
 * A time like 1:23 whose digits roll up one by one when they change
 */
@Composable
fun AnimatedTime(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current
) {
    Row(modifier = modifier) {
        text.forEachIndexed { index, char ->
            key(index) {
                AnimatedContent(
                    targetState = char,
                    transitionSpec = {
                        (slideInVertically(bouncySpec()) { it }) togetherWith
                                (slideOutVertically(bouncySpec()) { -it })
                    }
                ) { c ->
                    Text(
                        text = c.toString(),
                        style = style,
                        color = color
                    )
                }
            }
        }
    }
}
