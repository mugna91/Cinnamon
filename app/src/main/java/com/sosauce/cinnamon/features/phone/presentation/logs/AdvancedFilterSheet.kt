@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.sosauce.cinnamon.features.phone.presentation.logs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sosauce.cinnamon.R
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Advanced call log filter: name or number, period and duration.
 *
 * @param onApply called with the new filter, the sheet then closes
 */
@Composable
fun AdvancedFilterSheet(
    initialFilter: AdvancedCallLogsFilter,
    onApply: (AdvancedCallLogsFilter) -> Unit,
    onDismissRequest: () -> Unit
) {
    var draft by remember { mutableStateOf(initialFilter) }
    var showDatePicker by remember { mutableStateOf(false) }

    if (showDatePicker) {
        CustomPeriodDialog(
            initialStartUtcMillis = draft.customStartUtcMillis,
            initialEndUtcMillis = draft.customEndUtcMillis,
            onConfirm = { start, end ->
                draft = draft.copy(
                    period = PeriodFilter.CUSTOM,
                    customStartUtcMillis = start,
                    customEndUtcMillis = end
                )
                showDatePicker = false
            },
            onDismissRequest = { showDatePicker = false }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.advanced_filter),
                style = MaterialTheme.typography.titleLarge
            )

            OutlinedTextField(
                value = draft.name,
                onValueChange = { draft = draft.copy(name = it) },
                label = { Text(stringResource(R.string.filter_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            SectionTitle(R.string.filter_period)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PeriodFilter.entries.forEach { period ->
                    val label = when (period) {
                        PeriodFilter.ANY -> stringResource(R.string.period_any)
                        PeriodFilter.TODAY -> stringResource(R.string.period_today)
                        PeriodFilter.LAST_7_DAYS -> stringResource(R.string.period_7_days)
                        PeriodFilter.LAST_30_DAYS -> stringResource(R.string.period_30_days)
                        PeriodFilter.CUSTOM -> draft.customPeriodLabel() ?: stringResource(R.string.period_custom)
                    }
                    FilterChip(
                        selected = draft.period == period,
                        onClick = {
                            if (period == PeriodFilter.CUSTOM) showDatePicker = true
                            else draft = draft.copy(period = period)
                        },
                        label = { Text(label) }
                    )
                }
            }

            SectionTitle(R.string.filter_duration)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DurationFilter.entries.forEach { duration ->
                    val label = when (duration) {
                        DurationFilter.ANY -> R.string.duration_any
                        DurationFilter.UNDER_1_MIN -> R.string.duration_under_1_min
                        DurationFilter.FROM_1_TO_5_MIN -> R.string.duration_1_to_5_min
                        DurationFilter.FROM_5_TO_15_MIN -> R.string.duration_5_to_15_min
                        DurationFilter.OVER_15_MIN -> R.string.duration_over_15_min
                    }
                    FilterChip(
                        selected = draft.duration == duration,
                        onClick = { draft = draft.copy(duration = duration) },
                        label = { Text(stringResource(label)) }
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 16.dp)
            ) {
                OutlinedButton(
                    onClick = { onApply(AdvancedCallLogsFilter()) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.clear_filters))
                }
                Button(
                    onClick = { onApply(draft.copy(name = draft.name.trim())) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.apply))
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun CustomPeriodDialog(
    initialStartUtcMillis: Long?,
    initialEndUtcMillis: Long?,
    onConfirm: (startUtcMillis: Long, endUtcMillis: Long) -> Unit,
    onDismissRequest: () -> Unit
) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStartUtcMillis,
        initialSelectedEndDateMillis = initialEndUtcMillis
    )

    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(
                onClick = {
                    val start = state.selectedStartDateMillis ?: return@TextButton
                    // A single day picked: the period is that day
                    onConfirm(start, state.selectedEndDateMillis ?: start)
                },
                enabled = state.selectedStartDateMillis != null
            ) {
                Text(stringResource(R.string.okay))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(R.string.cancel))
            }
        }
    ) {
        DateRangePicker(
            state = state,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * "12/03/26 – 15/03/26" for the picked custom period, null when there's none
 */
fun AdvancedCallLogsFilter.customPeriodLabel(): String? {
    val start = customStartUtcMillis?.toUtcDate() ?: return null
    val end = customEndUtcMillis?.toUtcDate() ?: start
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
    return if (start == end) start.format(formatter) else "${start.format(formatter)} – ${end.format(formatter)}"
}
