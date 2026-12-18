package com.sosauce.cinnamon.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sosauce.cinnamon.R

@Composable
fun AppIcon(
    size: Dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .padding(15.dp)
            .background(
                // same corners as the cards around it
                shape = MaterialTheme.shapes.extraLarge,
                color = colorResource(R.color.app_icon_blue)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.app_icon),
            contentDescription = null,
            // The glyph's bounds include the bubble's tail: move it so the bubble body is centered
            modifier = Modifier
                .size(size / 2)
                .offset(y = size / 2 * GLYPH_BODY_OFFSET),
            tint = colorResource(R.color.app_icon_glyph)
        )
    }
}

// Distance between the bubble body's center and app_icon's center, as a fraction of its size
private const val GLYPH_BODY_OFFSET = 0.105f
