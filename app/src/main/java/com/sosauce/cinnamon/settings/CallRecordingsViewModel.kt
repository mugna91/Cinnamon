@file:OptIn(ExperimentalCoroutinesApi::class)

package com.sosauce.cinnamon.settings

import android.app.Application
import android.text.format.DateUtils
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sosauce.cinnamon.core.utils.beautifyNumber
import com.sosauce.cinnamon.features.phone.data.recordings.CallRecording
import com.sosauce.cinnamon.features.phone.data.recordings.CallRecordingsRepository
import com.sosauce.cinnamon.features.phone.data.recordings.RecordedCall
import com.sosauce.cinnamon.features.phone.data.recordings.RecordingDirection
import com.sosauce.cinnamon.features.phone.presentation.logs.AdvancedCallLogsFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * Every call recording of the chosen folders, with the call it goes with when it's known,
 * to listen to them, find the ones whose name says nothing and tie those to a call by hand
 */
class CallRecordingsViewModel(
    private val application: Application,
    private val callRecordingsRepository: CallRecordingsRepository
) : AndroidViewModel(application) {

    private val filters = MutableStateFlow(RecordingFilters())
    private val linking = MutableStateFlow<LinkCandidates?>(null)

    private val index = callRecordingsRepository.index

    // The answered calls around the recordings, to know who each one is with
    private val calls = index
        .mapLatest { index ->
            val recordings = index.recordings
            if (recordings.isEmpty()) {
                emptyList()
            } else {
                callRecordingsRepository.answeredCalls(
                    from = recordings.first().timestamp - CALLS_MARGIN_MS,
                    to = recordings.last().timestamp + CALLS_MARGIN_MS
                )
            }
        }

    private val items = combine(index, calls) { index, calls ->
        val callByRecording = HashMap<String, RecordedCall>()
        calls.forEach { call ->
            index.find(call.number, call.startMillis, call.durationSeconds)?.let { recording ->
                callByRecording.putIfAbsent(recording.uri.toString(), call)
            }
        }
        index.recordings.asReversed().map { recording ->
            RecordingListItem(
                recording = recording,
                call = callByRecording[recording.uri.toString()],
                isLinked = index.isLinked(recording)
            )
        }
    }.flowOn(Dispatchers.Default)

    val state = combine(items, filters, linking) { items, filters, linking ->
        val shown = items.filter { filters.accepts(it) }
        CallRecordingsState(
            isLoading = false,
            totalCount = items.size,
            unmatchedCount = items.count { it.call == null },
            days = shown.groupByDay(),
            shownCount = shown.size,
            filters = filters,
            linking = linking
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CallRecordingsState())

    fun handleAction(action: CallRecordingsAction) {
        when (action) {
            is CallRecordingsAction.SetQuery -> filters.update { it.copy(query = action.query) }
            is CallRecordingsAction.SetQuickFilter -> filters.update { it.copy(quick = action.filter) }
            is CallRecordingsAction.SetAdvancedFilter -> filters.update { it.copy(advanced = action.filter) }
            is CallRecordingsAction.StartLinking -> viewModelScope.launch {
                val recording = action.recording
                // The calls of around that time, the closest first
                val candidates = callRecordingsRepository.answeredCalls(
                    from = recording.timestamp - LINK_WINDOW_MS,
                    to = recording.timestamp + LINK_WINDOW_MS
                ).sortedBy { abs(it.startMillis - recording.timestamp) }
                    .take(MAX_LINK_CANDIDATES)
                linking.value = LinkCandidates(recording, candidates)
            }

            is CallRecordingsAction.Link -> viewModelScope.launch {
                callRecordingsRepository.link(action.recording, action.call.startMillis, action.call.number)
                linking.value = null
            }

            is CallRecordingsAction.Unlink -> viewModelScope.launch {
                callRecordingsRepository.unlink(action.recording)
            }

            is CallRecordingsAction.DismissLinking -> linking.value = null
            is CallRecordingsAction.Refresh -> callRecordingsRepository.refresh()
        }
    }

    private fun List<RecordingListItem>.groupByDay(): List<RecordingDay> {
        val zone = ZoneId.systemDefault()
        return groupBy { Instant.ofEpochMilli(it.recording.timestamp).atZone(zone).toLocalDate() }
            .map { (day, items) ->
                RecordingDay(
                    key = day.toEpochDay(),
                    label = DateUtils.formatDateTime(
                        application,
                        items.first().recording.timestamp,
                        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or
                                DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_ABBREV_WEEKDAY
                    ),
                    items = items
                )
            }
    }

    private companion object {
        const val CALLS_MARGIN_MS = 2 * 86_400_000L
        const val LINK_WINDOW_MS = 86_400_000L
        const val MAX_LINK_CANDIDATES = 30
    }
}

@Immutable
data class RecordingListItem(
    val recording: CallRecording,
    val call: RecordedCall?, // null when it couldn't be matched to a call
    val isLinked: Boolean // tied to the call by hand
) {
    val number: String? get() = call?.number?.ifBlank { null } ?: recording.number

    /** Who the call was with, the file name when that's unknown */
    val title: String get() = call?.name ?: number?.beautifyNumber() ?: recording.fileName

    val isIncoming: Boolean?
        get() = when (recording.direction) {
            RecordingDirection.IN -> true
            RecordingDirection.OUT -> false
            else -> call?.isIncoming
        }
}

@Immutable
data class RecordingDay(
    val key: Long,
    val label: String,
    val items: List<RecordingListItem>
)

enum class RecordingQuickFilter { ALL, INCOMING, OUTGOING, UNMATCHED }

@Immutable
data class RecordingFilters(
    val query: String = "",
    val quick: RecordingQuickFilter = RecordingQuickFilter.ALL,
    val advanced: AdvancedCallLogsFilter = AdvancedCallLogsFilter()
) {
    fun accepts(item: RecordingListItem): Boolean {
        val quickOk = when (quick) {
            RecordingQuickFilter.ALL -> true
            RecordingQuickFilter.INCOMING -> item.isIncoming == true
            RecordingQuickFilter.OUTGOING -> item.isIncoming == false
            RecordingQuickFilter.UNMATCHED -> item.call == null
        }
        if (!quickOk) return false
        if (!item.matchesText(query) || !item.matchesText(advanced.name)) return false
        advanced.periodMillis()?.let { (start, end) ->
            if (item.recording.timestamp < start || item.recording.timestamp >= end) return false
        }
        if (advanced.duration.minSeconds != null || advanced.duration.maxSeconds != null) {
            val seconds = item.call?.durationSeconds ?: return false
            if (!advanced.acceptsDuration(seconds)) return false
        }
        return true
    }

    private fun RecordingListItem.matchesText(text: String): Boolean {
        val query = text.trim()
        if (query.isEmpty()) return true
        if (call?.name?.contains(query, ignoreCase = true) == true) return true
        if (recording.fileName.contains(query, ignoreCase = true)) return true
        // A number typed in any form: +39 333…, 333-…
        val digits = query.filterNot { it.isWhitespace() || it == '+' || it == '-' }
        return digits.isNotEmpty() && digits.all(Char::isDigit) &&
                number?.filter(Char::isDigit)?.contains(digits) == true
    }
}

@Immutable
data class LinkCandidates(
    val recording: CallRecording,
    val calls: List<RecordedCall>
)

@Immutable
data class CallRecordingsState(
    val isLoading: Boolean = true,
    val totalCount: Int = 0,
    val unmatchedCount: Int = 0,
    val shownCount: Int = 0,
    val days: List<RecordingDay> = emptyList(),
    val filters: RecordingFilters = RecordingFilters(),
    val linking: LinkCandidates? = null
)

sealed interface CallRecordingsAction {
    data class SetQuery(val query: String) : CallRecordingsAction
    data class SetQuickFilter(val filter: RecordingQuickFilter) : CallRecordingsAction
    data class SetAdvancedFilter(val filter: AdvancedCallLogsFilter) : CallRecordingsAction
    data class StartLinking(val recording: CallRecording) : CallRecordingsAction
    data class Link(val recording: CallRecording, val call: RecordedCall) : CallRecordingsAction
    data class Unlink(val recording: CallRecording) : CallRecordingsAction
    data object DismissLinking : CallRecordingsAction
    data object Refresh : CallRecordingsAction
}
