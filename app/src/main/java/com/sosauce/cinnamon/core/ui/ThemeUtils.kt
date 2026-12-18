package com.sosauce.cinnamon.core.ui

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext


@Composable
fun rememberSeedColor(
    isDark: Boolean
): Color {
    return if (isDark) anyDarkColorScheme().primary else anyLightColorScheme().primary
}

@Composable
fun anyLightColorScheme(): ColorScheme {
    val context = LocalContext.current

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicLightColorScheme(context)
    } else {
        lightColorScheme()
    }
}

@Composable
fun anyDarkColorScheme(): ColorScheme {
    val context = LocalContext.current

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context)
    } else {
        darkColorScheme()
    }
}

/** The app's blue, the default seed where there are no wallpaper colors (before Android 12) */
val CinnamonBlue = Color(0xFF3B6FD9)

/** Seeds offered in the settings, besides the wallpaper and a custom color */
val PresetSeedColors = listOf(
    CinnamonBlue,
    Color(0xFF3BAEE3), // light blue
    Color(0xFF2E9E6B), // green
    Color(0xFF6750A4), // purple
    Color(0xFFD9578A), // pink
    Color(0xFFC8433A), // red
    Color(0xFFE07B2F), // orange
    Color(0xFFA0522D)  // cinnamon
)

/**
 * The seed the theme is generated from: the [chosen] one (ARGB, 0 = none), else the wallpaper's
 * where Android has one, else the app's blue
 */
fun appSeedColor(chosen: Int, wallpaperSeed: Color): Color = when {
    chosen != 0 -> Color(chosen)
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> wallpaperSeed
    else -> CinnamonBlue
}

object ChatColor {
    var color by mutableStateOf<Color?>(null)
}