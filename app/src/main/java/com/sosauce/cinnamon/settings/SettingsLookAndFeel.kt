package com.sosauce.cinnamon.settings

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.datastore.rememberAppTheme
import com.sosauce.cinnamon.core.datastore.rememberContrastLevel
import com.sosauce.cinnamon.core.datastore.rememberIncomingCallFullscreen
import com.sosauce.cinnamon.core.datastore.rememberPaletteStyle
import com.sosauce.cinnamon.core.datastore.rememberSeedColorPreference
import com.sosauce.cinnamon.core.datastore.rememberSwipeToRespond
import com.sosauce.cinnamon.core.datastore.rememberUseSystemFont
import com.sosauce.cinnamon.core.ui.CinnamonBlue
import com.sosauce.cinnamon.core.ui.PresetSeedColors
import com.sosauce.cinnamon.core.ui.anyDarkColorScheme
import com.sosauce.cinnamon.core.ui.anyLightColorScheme
import com.sosauce.cinnamon.core.ui.rememberSeedColor
import com.sosauce.cinnamon.core.utils.CutePaletteStyle
import com.sosauce.cinnamon.core.utils.CuteTheme
import com.sosauce.cinnamon.settings.components.PaletteTile
import com.sosauce.nekobites.components.ColorPickerDialog
import com.sosauce.nekobites.components.settings.SelectableTile
import com.sosauce.nekobites.components.settings.SettingsGroup
import com.sosauce.nekobites.components.settings.SettingsItem
import com.sosauce.nekobites.components.settings.SettingsRow
import com.sosauce.nekobites.components.settings.SettingsPicker
import com.sosauce.nekobites.components.settings.SettingsSwitch

@Composable
fun SettingsLookAndFeel(onNavigateToGlobalChatTheme: () -> Unit) {

    var theme by rememberAppTheme()
    var useSystemFont by rememberUseSystemFont()
    var paletteStyle by rememberPaletteStyle()
    var seedColor by rememberSeedColorPreference()
    var contrastLevel by rememberContrastLevel()
    var showColorPicker by remember { mutableStateOf(false) }
    var incomingFullscreen by rememberIncomingCallFullscreen()
    var swipeToRespond by rememberSwipeToRespond()
    val isSystemDark = isSystemInDarkTheme()
    val anyDark = anyDarkColorScheme()
    val anyLight = anyLightColorScheme()

    val themes = listOf(
        ThemeOption(
            value = CuteTheme.SYSTEM,
            label = R.string.system,
            icon = R.drawable.system_theme,
            background = if (isSystemDark) anyDark.surfaceContainerHighest else anyLight.surfaceContainerHighest,
            iconColor = if (isSystemDark) anyDark.onSurface else anyLight.onSurface
        ),
        ThemeOption(
            value = CuteTheme.DARK,
            label = R.string.dark,
            icon = R.drawable.dark_mode,
            background = anyDark.surfaceContainerHighest,
            iconColor = anyDark.onSurface
        ),
        ThemeOption(
            value = CuteTheme.LIGHT,
            label = R.string.light,
            icon = R.drawable.light_mode,
            background = anyLight.surfaceContainerHighest,
            iconColor = anyLight.onSurface
        ),
        ThemeOption(
            value = CuteTheme.AMOLED,
            label = R.string.amoled,
            icon = R.drawable.amoled,
            background = Color.Black,
            iconColor = Color.White
        )
    )

    val palettes = listOf(
        CutePaletteStyle.TONAL_SPOT,
        CutePaletteStyle.EXPRESSIVE,
        CutePaletteStyle.VIBRANT,
        CutePaletteStyle.FIDELITY,
        CutePaletteStyle.NEUTRAL,
        CutePaletteStyle.MONOCHROME,
        CutePaletteStyle.FRUIT_SALAD
    )

    if (showColorPicker) {
        ColorPickerDialog(
            initialColor = seedColor.takeIf { it != 0 }?.let(::Color),
            onDismissRequest = { showColorPicker = false },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.colorize),
                    contentDescription = null
                )
            },
            title = { Text(stringResource(R.string.color_picker)) },
            dismissButton = {
                TextButton(
                    onClick = { showColorPicker = false },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = { newColor ->
                TextButton(
                    onClick = {
                        seedColor = newColor.toArgb()
                        showColorPicker = false
                    },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.save))
                }
            }
        )
    }

    SettingsGroup(title = stringResource(R.string.appearance)) {
        SettingsPicker(title = stringResource(R.string.theme)) {
            items(themes, key = { it.value }, contentType = { "theme" }) { option ->
                SelectableTile(
                    selected = theme == option.value,
                    onClick = { theme = option.value },
                    label = stringResource(option.label),
                    containerColor = option.background
                ) {
                    Icon(
                        painter = painterResource(option.icon),
                        contentDescription = null,
                        tint = option.iconColor
                    )
                }
            }
        }
        SettingsPicker(title = stringResource(R.string.palette)) {
            items(palettes, key = { it }, contentType = { "palette" }) { palette ->
                PaletteTile(
                    paletteStyle = palette,
                    selected = palette == paletteStyle,
                    onClick = { paletteStyle = palette }
                )
            }
        }
        // The color the whole theme is generated from
        SettingsPicker(title = stringResource(R.string.app_color)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                item(key = "wallpaper", contentType = "seed") {
                    SelectableTile(
                        selected = seedColor == 0,
                        onClick = { seedColor = 0 },
                        label = stringResource(R.string.wallpaper),
                        containerColor = rememberSeedColor(isDark = isSystemDark)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.palette),
                            contentDescription = null,
                            tint = Color.White
                        )
                    }
                }
            }
            items(PresetSeedColors, key = { it.toArgb() }, contentType = { "seed" }) { color ->
                SelectableTile(
                    selected = seedColor == color.toArgb() ||
                            (seedColor == 0 && color == CinnamonBlue && Build.VERSION.SDK_INT < Build.VERSION_CODES.S),
                    onClick = { seedColor = color.toArgb() },
                    label = "",
                    containerColor = color
                ) {}
            }
            item(key = "custom", contentType = "seed") {
                val isCustom = seedColor != 0 && PresetSeedColors.none { it.toArgb() == seedColor }
                SelectableTile(
                    selected = isCustom,
                    onClick = { showColorPicker = true },
                    label = stringResource(R.string.custom_label),
                    containerColor = if (isCustom) Color(seedColor) else MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Icon(
                        painter = painterResource(R.drawable.colorize),
                        contentDescription = null,
                        tint = if (isCustom) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        SettingsPicker(title = stringResource(R.string.contrast)) {
            items(ContrastLevels, key = { it.first }, contentType = { "contrast" }) { (level, label) ->
                SelectableTile(
                    selected = contrastLevel == level,
                    onClick = { contrastLevel = level },
                    label = stringResource(label)
                ) {
                    // The higher the contrast, the bolder the sample
                    Text(
                        text = "Aa",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight(400 + (level * 400).toInt()),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        SettingsPicker(title = stringResource(R.string.font)) {
            item {
                FontTile(
                    selected = !useSystemFont,
                    onClick = { useSystemFont = false },
                    icon = R.drawable.match_case,
                    label = R.string.default_text
                )
            }
            item {
                FontTile(
                    selected = useSystemFont,
                    onClick = { useSystemFont = true },
                    icon = R.drawable.system_font,
                    label = R.string.system_font_option
                )
            }
        }
        SettingsItem(onClick = onNavigateToGlobalChatTheme) {
            SettingsRow(
                title = stringResource(R.string.global_chat_theme),
                description = stringResource(R.string.global_chat_theme_desc),
                icon = R.drawable.palette
            )
        }
    }

    SettingsGroup(title = stringResource(R.string.calls)) {
        SettingsSwitch(
            title = stringResource(R.string.incoming_call_fullscreen),
            description = stringResource(R.string.incoming_call_fullscreen_desc),
            checked = incomingFullscreen,
            onCheckedChange = { incomingFullscreen = !incomingFullscreen }
        )
        SettingsSwitch(
            title = stringResource(R.string.swipe_to_respond),
            checked = swipeToRespond,
            onCheckedChange = { swipeToRespond = !swipeToRespond }
        )
    }
}

@Composable
private fun FontTile(
    selected: Boolean,
    onClick: () -> Unit,
    @DrawableRes icon: Int,
    @StringRes label: Int
) {
    SelectableTile(
        selected = selected,
        onClick = onClick,
        label = stringResource(label)
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(26.dp)
        )
    }
}

private data class ThemeOption(
    val value: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    val background: Color,
    val iconColor: Color
)

/** Contrast level -> label, as in Android's settings */
private val ContrastLevels = listOf(
    0f to R.string.contrast_standard,
    0.5f to R.string.contrast_medium,
    1f to R.string.contrast_high
)
