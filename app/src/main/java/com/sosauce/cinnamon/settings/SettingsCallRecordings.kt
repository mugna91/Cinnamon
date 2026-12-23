@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.sosauce.cinnamon.settings

import android.text.format.DateUtils
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.ui.components.menus.MoreOptionsMenu
import com.sosauce.cinnamon.core.utils.beautifyNumber
import com.sosauce.cinnamon.features.messaging.presentation.conversation.components.bottombar.MoreOptions
import com.sosauce.cinnamon.features.phone.data.recordings.RecordedCall
import com.sosauce.cinnamon.features.phone.presentation.logs.AdvancedCallLogsFilter
import com.sosauce.cinnamon.features.phone.presentation.logs.AdvancedFilterSheet
import com.sosauce.cinnamon.features.phone.presentation.recordings.CallRecordingSheet
import com.sosauce.cinnamon.features.phone.presentation.recordings.shareRecording
import com.sosauce.cinnamon.settings.components.CallRecordingsSettings
import com.sosauce.nekobites.components.settings.SettingsEmptyState
import com.sosauce.nekobites.components.settings.SettingsGroup
import com.sosauce.nekobites.components.settings.SettingsItem
import com.sosauce.nekobites.components.settings.SettingsRow

/**
 * The folders of the call recorders, then every recording in them, by day, to listen to,
 * search and filter like the call log, and tie to a call by hand when the file name says nothing
 */
@Composable
fun SettingsCallRecordings(
    state: CallRecordingsState,
    contentPadding: PaddingValues,
    onAction: (CallRecordingsAction) -> Unit
) {
    var playing by remember { mutableStateOf<RecordingListItem?>(null) }
    var showAdvancedFilter by remember { mutableStateOf(false) }
    val filters = state.filters

    // For the recordings made since the page was last shown
    LifecycleResumeEffect(Unit) {
        onAction(CallRecordingsAction.Refresh)
        onPauseOrDispose { }
    }

    playing?.let { item ->
        CallRecordingSheet(
            recording = item.recording,
            title = item.title,
            onDismissRequest = { playing = null }
        )
    }

    if (showAdvancedFilter) {
        AdvancedFilterSheet(
            initialFilter = filters.advanced,
            onApply = {
                onAction(CallRecordingsAction.SetAdvancedFilter(it))
                showAdvancedFilter = false
            },
            onDismissRequest = { showAdvancedFilter = false }
        )
    }

    state.linking?.let { linking ->
        LinkRecordingDialog(
            calls = linking.calls,
            onPick = { onAction(CallRecordingsAction.Link(linking.recording, it)) },
            onDismissRequest = { onAction(CallRecordingsAction.DismissLinking) }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        ),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "folders") {
            CallRecordingsSettings()
        }

        if (state.totalCount > 0) {
            item(key = "filters") {
                RecordingFiltersBar(
                    state = state,
                    onAction = onAction,
                    onShowAdvancedFilter = { showAdvancedFilter = true }
                )
            }
        } else if (!state.isLoading) {
            item(key = "empty") {
                SettingsGroup {
                    SettingsEmptyState(
                        icon = R.drawable.graphic_eq,
                        text = stringResource(R.string.no_recordings)
                    )
                }
            }
        }

        if (state.totalCount > 0 && state.shownCount == 0) {
            item(key = "no_match") {
                SettingsGroup {
                    SettingsEmptyState(
                        icon = R.drawable.search,
                        text = stringResource(R.string.no_matching_recordings)
                    )
                }
            }
        }

        items(state.days, key = { it.key }, contentType = { "day" }) { day ->
            SettingsGroup(
                title = day.label,
                modifier = Modifier.animateItem()
            ) {
                day.items.forEach { item ->
                    RecordingRow(
                        item = item,
                        onPlay = { playing = item },
                        onAction = onAction
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingFiltersBar(
    state: CallRecordingsState,
    onAction: (CallRecordingsAction) -> Unit,
    onShowAdvancedFilter: () -> Unit
) {
    val filters = state.filters
    // Typed into its own state: going through the ViewModel and back took long enough that
    // the field got an older text while typing, moving the cursor back
    val queryState = rememberTextFieldState(filters.query)
    LaunchedEffect(queryState) {
        snapshotFlow { queryState.text.toString() }
            .collect { onAction(CallRecordingsAction.SetQuery(it)) }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp)
    ) {
        OutlinedTextField(
            state = queryState,
            placeholder = { Text(stringResource(R.string.search_recordings)) },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.search),
                    contentDescription = null
                )
            },
            trailingIcon = {
                if (queryState.text.isNotEmpty()) {
                    IconButton(
                        onClick = { queryState.clearText() },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.close),
                            contentDescription = null
                        )
                    }
                }
            },
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RecordingQuickFilter.entries.forEach { quick ->
                FilterChip(
                    selected = filters.quick == quick,
                    onClick = { onAction(CallRecordingsAction.SetQuickFilter(quick)) },
                    label = {
                        Text(
                            when (quick) {
                                RecordingQuickFilter.ALL -> stringResource(R.string.all)
                                RecordingQuickFilter.INCOMING -> stringResource(R.string.incoming)
                                RecordingQuickFilter.OUTGOING -> stringResource(R.string.outgoing)
                                RecordingQuickFilter.UNMATCHED ->
                                    stringResource(R.string.unmatched_recordings, state.unmatchedCount)
                            }
                        )
                    }
                )
            }
        }
        // Like the call log: filled while some advanced filter is on
        Box(modifier = Modifier.fillMaxWidth()) {
            if (filters.advanced.isActive) {
                Button(
                    onClick = onShowAdvancedFilter,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.align(Alignment.CenterStart)
                ) { Text(stringResource(R.string.filters_active)) }
                TextButton(
                    onClick = { onAction(CallRecordingsAction.SetAdvancedFilter(AdvancedCallLogsFilter())) },
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) { Text(stringResource(R.string.clear_filters)) }
            } else {
                FilledTonalButton(
                    onClick = onShowAdvancedFilter,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.align(Alignment.CenterStart)
                ) { Text(stringResource(R.string.advanced_filter)) }
            }
        }
    }
}

@Composable
private fun RecordingRow(
    item: RecordingListItem,
    onPlay: () -> Unit,
    onAction: (CallRecordingsAction) -> Unit
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    val recording = item.recording
    val unmatched = stringResource(R.string.unmatched)
    val linkedByHand = stringResource(R.string.linked_by_hand)
    val incoming = stringResource(R.string.incoming)
    val outgoing = stringResource(R.string.outgoing)

    val description = buildList {
        add(DateUtils.formatDateTime(context, recording.timestamp, DateUtils.FORMAT_SHOW_TIME))
        when (item.isIncoming) {
            true -> add(incoming)
            false -> add(outgoing)
            null -> Unit
        }
        item.call?.let { call -> if (call.durationSeconds > 0) add(DateUtils.formatElapsedTime(call.durationSeconds)) }
        when {
            item.call == null -> add(unmatched)
            item.isLinked -> add(linkedByHand)
        }
    }.joinToString(" · ")

    val options = buildList {
        add(MoreOptions(onClick = { context.shareRecording(recording) }, icon = R.drawable.share, text = R.string.share))
        add(
            MoreOptions(
                onClick = { onAction(CallRecordingsAction.StartLinking(recording)) },
                icon = R.drawable.link,
                text = if (item.isLinked) R.string.change_linked_call else R.string.link_to_call
            )
        )
        if (item.isLinked) {
            add(
                MoreOptions(
                    onClick = { onAction(CallRecordingsAction.Unlink(recording)) },
                    icon = R.drawable.close,
                    text = R.string.unlink_recording
                )
            )
        }
    }

    SettingsItem(onClick = onPlay) {
        SettingsRow(
            title = {
                Text(
                    text = item.title,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            },
            description = {
                Column {
                    Text(
                        text = description,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    // The name tells which file it is when it's not known who the call was with
                    if (item.call == null && item.title != recording.fileName) {
                        Text(
                            text = recording.fileName,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    }
                }
            },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.graphic_eq),
                    contentDescription = null,
                    tint = if (item.call == null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            },
            trailing = {
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.more_vert),
                            contentDescription = stringResource(R.string.more_options)
                        )
                    }
                    MoreOptionsMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        options = options
                    )
                }
            }
        )
    }
}

/**
 * The answered calls of around the recording's time, the closest first, to pick the one it goes with
 */
@Composable
private fun LinkRecordingDialog(
    calls: List<RecordedCall>,
    onPick: (RecordedCall) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(
                painter = painterResource(R.drawable.link),
                contentDescription = null
            )
        },
        title = { Text(stringResource(R.string.link_to_call)) },
        text = {
            if (calls.isEmpty()) {
                Text(stringResource(R.string.no_calls_around))
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                    items(calls, key = { it.startMillis }) { call ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(call) }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(
                                text = call.name ?: call.number.beautifyNumber(),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                maxLines = 1
                            )
                            Text(
                                text = listOf(
                                    DateUtils.formatDateTime(
                                        context,
                                        call.startMillis,
                                        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or
                                                DateUtils.FORMAT_ABBREV_MONTH
                                    ),
                                    context.getString(if (call.isIncoming) R.string.incoming else R.string.outgoing),
                                    DateUtils.formatElapsedTime(call.durationSeconds)
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
