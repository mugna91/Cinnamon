package com.sosauce.cinnamon.features.phone.data.recordings

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * What a call recorder's file name says about the call.
 *
 * BCR and ShizuCallRecorder share their default file name:
 * `{date}_{direction}[_sim{slot}]_{phone_number}[_{name}]`, the date written like
 * `20261223_150912.345+0100`, e.g. `20261223_150912.345+0100_in_+393331234567.ogg`
 */
internal data class RecordingFileName(
    val timestamp: Long?,
    val direction: RecordingDirection?,
    val number: String?
) {
    companion object {
        private val DATE = Regex("""^(\d{8})_(\d{6})(?:\.(\d{1,3}))?([+-]\d{4}|Z)?""")
        private val NUMBER = Regex("""^\+?[\d\-() ]{3,}$""")
        private val SIM = Regex("""^sim\d+$""", RegexOption.IGNORE_CASE)
        private val LOCAL_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
        private val OFFSET = DateTimeFormatter.ofPattern("xx")

        fun parse(baseName: String): RecordingFileName {
            val date = DATE.find(baseName)
            val timestamp = date?.let { parseDate(it) }
            val rest = if (date != null) baseName.substring(date.range.last + 1) else baseName

            var direction: RecordingDirection? = null
            var number: String? = null
            rest.split('_').filter { it.isNotBlank() }.forEach { token ->
                when {
                    direction == null && token.equals("in", ignoreCase = true) -> direction = RecordingDirection.IN
                    direction == null && token.equals("out", ignoreCase = true) -> direction = RecordingDirection.OUT
                    direction == null && token.equals("conference", ignoreCase = true) ->
                        direction = RecordingDirection.CONFERENCE

                    SIM.matches(token) -> Unit
                    number == null && NUMBER.matches(token) && token.count(Char::isDigit) >= 3 -> number = token
                }
            }
            return RecordingFileName(timestamp, direction, number)
        }

        private fun parseDate(match: MatchResult): Long? = try {
            val (day, time, millis, offset) = match.destructured
            val local = LocalDateTime.parse(day + time, LOCAL_DATE)
            val zone = when {
                offset.isEmpty() -> ZoneId.systemDefault()
                offset == "Z" -> ZoneOffset.UTC
                else -> ZoneOffset.from(OFFSET.parse(offset))
            }
            local.atZone(zone).toInstant().toEpochMilli() + millis.padEnd(3, '0').ifEmpty { "0" }.toLong()
        } catch (_: Exception) {
            null
        }
    }
}
