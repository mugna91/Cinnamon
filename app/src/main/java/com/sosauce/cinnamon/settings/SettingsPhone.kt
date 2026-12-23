@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.datastore.rememberCallLogSwipeLeft
import com.sosauce.cinnamon.core.datastore.rememberCallLogSwipeRight
import com.sosauce.cinnamon.core.datastore.rememberCallStateVibration
import com.sosauce.cinnamon.core.datastore.rememberCallVibrationHaptic
import com.sosauce.cinnamon.core.datastore.rememberCallVibrationMillis
import com.sosauce.cinnamon.core.datastore.rememberEnableT9Dialing
import com.sosauce.cinnamon.core.datastore.rememberGroupSubsequentCalls
import com.sosauce.cinnamon.core.datastore.rememberProximitySensorInCall
import com.sosauce.cinnamon.core.ui.components.buttons.WavySlider
import com.sosauce.cinnamon.core.utils.SwipeAction
import com.sosauce.cinnamon.settings.components.AskEveryTimeSelector
import com.sosauce.cinnamon.settings.components.CallConfirmationSetting
import com.sosauce.cinnamon.settings.components.CallRecordingsSettings
import com.sosauce.cinnamon.settings.components.PhoneAccountHandleSelector
import com.sosauce.cinnamon.settings.components.NoSwipeAction
import com.sosauce.cinnamon.settings.components.SpeedDialDialog
import com.sosauce.cinnamon.settings.components.SwipeActionOption
import com.sosauce.cinnamon.settings.components.SwipeActionsSettings
import com.sosauce.nekobites.components.settings.SelectableTile
import com.sosauce.nekobites.components.settings.SettingsClickable
import com.sosauce.nekobites.components.settings.SettingsEmptyState
import com.sosauce.nekobites.components.settings.SettingsGroup
import com.sosauce.nekobites.components.settings.SettingsItem
import com.sosauce.nekobites.components.settings.SettingsPicker
import com.sosauce.nekobites.components.settings.SettingsRow
import com.sosauce.nekobites.components.settings.SettingsSwitch
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingsPhone() {

    var groupSubCalls by rememberGroupSubsequentCalls()
    var t9Dialing by rememberEnableT9Dialing()
    var proximitySensor by rememberProximitySensorInCall()
    var callVibration by rememberCallStateVibration()
    var callVibrationHaptic by rememberCallVibrationHaptic()
    var callVibrationMillis by rememberCallVibrationMillis()
    var swipeRight by rememberCallLogSwipeRight()
    var swipeLeft by rememberCallLogSwipeLeft()
    var showSpeedDial by remember { mutableStateOf(false) }
    val simsViewModel = koinViewModel<SimsViewModel>()
    val allHandles = remember(simsViewModel) {
        try {
            simsViewModel.fetchPhoneHandles()
        } catch (_: Exception) {
            emptyMap()
        }
    }
    // wrapped in a list so "not loaded yet" (null) and "Ask every time" (null handle) aren't the same
    val defaultPhoneHandleState by remember(simsViewModel) {
        simsViewModel.fetchLatestDefaultPhoneHandle().map { listOf(it) }
    }.collectAsStateWithLifecycle(null)
    val defaultPhoneHandle = defaultPhoneHandleState?.firstOrNull()

    SettingsGroup(title = stringResource(R.string.sim_card)) {
        if (allHandles.isEmpty()) {
            SettingsEmptyState(
                icon = R.drawable.sim_card,
                text = stringResource(R.string.no_sim_phone_permission)
            )
        } else {
            SettingsPicker(
                title = stringResource(R.string.default_sim),
                description = stringResource(R.string.default_sim_phone)
            ) {
                items(
                    items = allHandles.keys.toList(),
                    key = { it.accountHandle },
                    contentType = { "account" }
                ) { account ->
                    val handle = allHandles[account] ?: return@items
                    PhoneAccountHandleSelector(
                        account = account,
                        isDefaultHandle = handle == defaultPhoneHandle,
                        onClick = { simsViewModel.saveDefaultPhoneHandle(handle) }
                    )
                }
                if (allHandles.size > 1) {
                    item(key = "ask_every_time") {
                        AskEveryTimeSelector(
                            isSelected = defaultPhoneHandleState != null && defaultPhoneHandle == null,
                            onClick = simsViewModel::saveAskEveryTimePhoneHandle
                        )
                    }
                }
            }
        }
    }

    if (showSpeedDial) {
        SpeedDialDialog(onDismissRequest = { showSpeedDial = false })
    }

    SettingsGroup(title = stringResource(R.string.phone)) {
        CallConfirmationSetting()
        SettingsClickable(
            title = stringResource(R.string.speed_dial),
            description = stringResource(R.string.speed_dial_desc),
            icon = R.drawable.dialpad,
            onClick = { showSpeedDial = true }
        )
        SettingsSwitch(
            title = stringResource(R.string.enable_t9_dialing),
            checked = t9Dialing,
            onCheckedChange = { t9Dialing = !t9Dialing }
        )
        SettingsSwitch(
            title = stringResource(R.string.group_sub_calls),
            checked = groupSubCalls,
            onCheckedChange = { groupSubCalls = !groupSubCalls }
        )
        SettingsSwitch(
            title = stringResource(R.string.proximity_sensor),
            description = stringResource(R.string.proximity_sensor_desc),
            checked = proximitySensor,
            onCheckedChange = { proximitySensor = !proximitySensor }
        )
        SettingsSwitch(
            title = stringResource(R.string.call_vibration),
            description = stringResource(R.string.call_vibration_desc),
            checked = callVibration,
            onCheckedChange = { callVibration = !callVibration }
        )
        AnimatedVisibility(visible = callVibration) {
            CallVibrationSettings(
                haptic = callVibrationHaptic,
                onHapticChange = { callVibrationHaptic = it },
                millis = callVibrationMillis,
                onMillisChange = { callVibrationMillis = it }
            )
        }
    }

    CallRecordingsSettings()

    SwipeActionsSettings(
        options = listOf(
            NoSwipeAction,
            SwipeActionOption(SwipeAction.DELETE, R.drawable.delete_filled, R.string.delete),
            SwipeActionOption(SwipeAction.CALL, R.drawable.phone_filled, R.string.call),
            SwipeActionOption(SwipeAction.MESSAGE, R.drawable.messages_filled, R.string.message),
            SwipeActionOption(SwipeAction.BLOCK, R.drawable.block, R.string.block),
            SwipeActionOption(SwipeAction.COPY_NUMBER, R.drawable.copy_filled, R.string.copy)
        ),
        swipeRight = swipeRight,
        swipeLeft = swipeLeft,
        onSwipeRightChange = { swipeRight = it },
        onSwipeLeftChange = { swipeLeft = it }
    )
}

/**
 * Haptic like the keyboard, or a vibration of a set length
 */
@Composable
private fun CallVibrationSettings(
    haptic: Boolean,
    onHapticChange: (Boolean) -> Unit,
    millis: Int,
    onMillisChange: (Int) -> Unit
) {
    // Follows the finger, saved when it's lifted
    var sliderMillis by remember(millis) { mutableFloatStateOf(millis.toFloat()) }

    Column {
        SettingsPicker(
            title = stringResource(R.string.call_vibration_type),
            description = stringResource(R.string.call_vibration_type_desc)
        ) {
            items(listOf(true, false)) { option ->
                SelectableTile(
                    selected = haptic == option,
                    onClick = { onHapticChange(option) },
                    label = stringResource(if (option) R.string.call_vibration_haptic else R.string.call_vibration_fixed),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Icon(
                        painter = painterResource(if (option) R.drawable.vibration else R.drawable.timer),
                        contentDescription = null,
                        tint = contentColorFor(MaterialTheme.colorScheme.surfaceContainerHighest)
                    )
                }
            }
        }
        AnimatedVisibility(visible = !haptic) {
            SettingsItem {
                SettingsRow(
                    title = stringResource(R.string.call_vibration_length),
                    icon = R.drawable.timer
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.milliseconds, sliderMillis.roundToInt()),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                WavySlider(
                    value = sliderMillis,
                    onValueChange = { sliderMillis = it },
                    onValueChangeFinished = { onMillisChange(sliderMillis.roundToInt()) },
                    valueRange = 20f..400f,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                )
            }
        }
    }
}
