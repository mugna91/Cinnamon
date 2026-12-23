@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.features.phone.presentation.logs

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sosauce.cinnamon.app.navigation.Screen
import com.sosauce.cinnamon.features.phone.data.recordings.CallRecording
import com.sosauce.cinnamon.features.phone.data.recordings.CallRecordingIndex
import com.sosauce.cinnamon.features.phone.domain.CallPresentation
import com.sosauce.cinnamon.features.phone.domain.CallTrigger
import com.sosauce.cinnamon.features.phone.domain.CuteCallLog

/**
 * Every call of a group of subsequent calls, shown like in the list, with their own details and actions
 */
@Composable
fun GroupedCallsSheet(
    calls: List<CuteCallLog>,
    swipeRight: String,
    swipeLeft: String,
    onNavigate: (Screen) -> Unit,
    onHandleCallLogsActions: (CallLogsAction) -> Unit,
    onDismissRequest: () -> Unit,
    recordings: CallRecordingIndex = CallRecordingIndex.EMPTY,
    onPlayRecording: (CallRecording, CuteCallLog) -> Unit = { _, _ -> }
) {
    ModalBottomSheet(onDismissRequest = onDismissRequest) {
        Text(
            text = calls.first().displayName,
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.padding(horizontal = 20.dp)
        )

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier.navigationBarsPadding()
        ) {
            itemsIndexed(calls, key = { _, call -> call.id }) { index, call ->
                // A group can spread over several days
                if (index == 0 || calls[index - 1].date != call.date) {
                    Text(
                        text = call.date,
                        style = MaterialTheme.typography.bodyLargeEmphasized.copy(
                            color = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                    )
                }
                val recording = remember(recordings, call) {
                    recordings.find(call.number, call.timestamp, call.durationSeconds)
                }
                CallLogItem(
                    modifier = Modifier.animateItem(),
                    callLog = call,
                    isSelected = false,
                    isInSelectionMode = false,
                    numberOfAppearance = 1,
                    onClick = {
                        if (call.presentation == CallPresentation.ALLOWED) {
                            onHandleCallLogsActions(CallLogsAction.CallNumber(call.number, CallTrigger.IMPLICIT))
                        }
                    },
                    onLongClick = {},
                    onCallLogsAction = onHandleCallLogsActions,
                    onNavigate = onNavigate,
                    onDeleteCallLog = { onHandleCallLogsActions(CallLogsAction.DeleteLogs(listOf(call.id))) },
                    swipeRight = swipeRight,
                    swipeLeft = swipeLeft,
                    onPlayRecording = recording?.let { { onPlayRecording(it, call) } }
                )
            }
        }
    }
}
