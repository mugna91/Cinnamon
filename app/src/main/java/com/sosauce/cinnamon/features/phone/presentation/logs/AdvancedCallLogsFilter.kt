package com.sosauce.cinnamon.features.phone.presentation.logs

import android.provider.CallLog
import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Filters picked in the advanced filter sheet, on top of the quick search and the call type filter.
 */
@Immutable
data class AdvancedCallLogsFilter(
    val name: String = "",
    val period: PeriodFilter = PeriodFilter.ANY,
    // Custom period, as returned by the date range picker (UTC midnight of each day), both included
    val customStartUtcMillis: Long? = null,
    val customEndUtcMillis: Long? = null,
    val duration: DurationFilter = DurationFilter.ANY
) {
    val isActive: Boolean
        get() = name.isNotBlank() || period != PeriodFilter.ANY || duration != DurationFilter.ANY

    /**
     * SQL selection for the period and duration (the name goes through the search, see the ViewModel),
     * null when they don't restrict anything
     */
    fun toSelection(today: LocalDate = LocalDate.now()): String? = listOfNotNull(
        periodMillis(today)?.let { (from, until) ->
            "${CallLog.Calls.DATE} >= $from AND ${CallLog.Calls.DATE} < $until"
        },
        duration.minSeconds?.let { "${CallLog.Calls.DURATION} >= $it" },
        duration.maxSeconds?.let { "${CallLog.Calls.DURATION} <= $it" }
    ).joinToString(" AND ").ifEmpty { null }

    /**
     * The period as milliseconds, from (included) until (excluded), null when it's any time
     */
    fun periodMillis(today: LocalDate = LocalDate.now()): Pair<Long, Long>? {
        val zone = ZoneId.systemDefault()
        fun LocalDate.startMillis() = atStartOfDay(zone).toInstant().toEpochMilli()

        val days: Pair<LocalDate, LocalDate> = when (period) {
            PeriodFilter.ANY -> null
            PeriodFilter.TODAY -> today to today
            PeriodFilter.LAST_7_DAYS -> today.minusDays(6) to today
            PeriodFilter.LAST_30_DAYS -> today.minusDays(29) to today
            PeriodFilter.CUSTOM -> {
                val start = customStartUtcMillis?.toUtcDate()
                val end = customEndUtcMillis?.toUtcDate() ?: start
                if (start != null && end != null) start to end else null
            }
        } ?: return null
        return days.first.startMillis() to days.second.plusDays(1).startMillis()
    }

    /** Within the duration filter */
    fun acceptsDuration(seconds: Long): Boolean =
        (duration.minSeconds?.let { seconds >= it } ?: true) && (duration.maxSeconds?.let { seconds <= it } ?: true)
}

enum class PeriodFilter { ANY, TODAY, LAST_7_DAYS, LAST_30_DAYS, CUSTOM }

enum class DurationFilter(val minSeconds: Long?, val maxSeconds: Long?) {
    ANY(null, null),
    UNDER_1_MIN(null, 59),
    FROM_1_TO_5_MIN(60, 299),
    FROM_5_TO_15_MIN(300, 899),
    OVER_15_MIN(900, null)
}

fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
