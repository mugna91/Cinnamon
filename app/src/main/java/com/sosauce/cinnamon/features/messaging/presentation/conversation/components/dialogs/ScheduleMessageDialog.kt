@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.features.messaging.presentation.conversation.components.dialogs

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.sosauce.cinnamon.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

@Composable
fun ScheduleMessageDialog(
    onDismissRequest: () -> Unit,
    onSetScheduledTime: (Long) -> Unit
) {
    val localTime = remember { LocalTime.now() }
    val datePickerState = rememberDatePickerState(
        // the date picker works with UTC midnights
        initialSelectedDateMillis = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = FutureOrPresentSelectableDates
    )
    val timePickerState = rememberTimePickerState(
        initialHour = localTime.hour,
        initialMinute = localTime.minute,
        is24Hour = true
    )
    var step by remember { mutableStateOf(ScheduleStep.DATE) }


    when (step) {
        ScheduleStep.DATE -> {

            DatePickerDialog(
                onDismissRequest = onDismissRequest,
                confirmButton = {
                    TextButton(
                        onClick = {
                            step = ScheduleStep.TIME
                        }
                    ) { Text(stringResource(R.string.next)) }
                }
            ) { DatePicker(datePickerState) }
        }

        ScheduleStep.TIME -> {
            TimePickerDialog(
                onDismissRequest = { step = ScheduleStep.DATE },
                confirmButton = {
                    // The picked day (UTC midnight from the date picker) at the picked local time
                    val scheduledTime = datePickerState.selectedDateMillis?.let { dateMillis ->
                        Instant.ofEpochMilli(dateMillis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                            .atTime(timePickerState.hour, timePickerState.minute)
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                    }
                    TextButton(
                        onClick = {
                            onSetScheduledTime(scheduledTime ?: return@TextButton)
                            onDismissRequest()
                        },
                        shapes = ButtonDefaults.shapes(),
                        // Only the time has to be in the future: an earlier hour is fine on a later day
                        enabled = scheduledTime != null && scheduledTime > System.currentTimeMillis()
                    ) { Text(stringResource(R.string.set)) }
                },
                title = { Text(stringResource(R.string.select_time)) }
            ) { TimePicker(timePickerState) }
        }
    }
}

private enum class ScheduleStep {
    DATE,
    TIME
}

object FutureOrPresentSelectableDates : SelectableDates {
    // Not stored, the app may stay open past midnight
    private val today get() = LocalDate.now()

    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
        // The date picker's days are UTC midnights, read in the local zone they could be the day before
        val date = Instant.ofEpochMilli(utcTimeMillis)
            .atZone(ZoneOffset.UTC)
            .toLocalDate()
        return !date.isBefore(today)
    }

    override fun isSelectableYear(year: Int): Boolean {
        return year >= today.year
    }
}