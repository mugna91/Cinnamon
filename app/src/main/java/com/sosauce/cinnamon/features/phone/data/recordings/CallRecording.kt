package com.sosauce.cinnamon.features.phone.data.recordings

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.sosauce.cinnamon.features.phone.data.local.callLogs.RecordingLinkEntity

/**
 * A call recording made by another app (BCR, ShizuCallRecorder) in one of the chosen folders
 *
 * @param timestamp when the recording started, or ended when [isEndTime] (only the file date was known)
 * @param number the other party, null when the file name doesn't say
 */
@Stable
data class CallRecording(
    val uri: Uri,
    val fileName: String,
    val mimeType: String,
    val timestamp: Long,
    val isEndTime: Boolean,
    val number: String?,
    val direction: RecordingDirection?
)

enum class RecordingDirection { IN, OUT, CONFERENCE }

/**
 * Every recording of the chosen folders, oldest first, to find the one of a call
 *
 * @param links recordings tied to a call by hand, which win over the file names
 */
@Immutable
class CallRecordingIndex(
    val recordings: List<CallRecording>,
    links: List<RecordingLinkEntity> = emptyList()
) {
    private val byUri = recordings.associateBy { it.uri.toString() }
    private val linkByUri = links.filter { it.recordingUri in byUri }.associateBy { it.recordingUri }
    private val linkByCallStart = linkByUri.values.associateBy { it.callStartMillis }

    /** Tied to a call by hand */
    fun isLinked(recording: CallRecording) = recording.uri.toString() in linkByUri

    /**
     * The recording of a call that started at [callStart] and lasted [durationSeconds], with [number]
     */
    fun find(number: String, callStart: Long, durationSeconds: Long): CallRecording? {
        linkByCallStart[callStart]?.let { link -> return byUri[link.recordingUri] }
        if (recordings.isEmpty() || callStart <= 0 || durationSeconds <= 0) return null
        val callEnd = callStart + durationSeconds * 1000
        // A recording starts between the call being placed and its end (it waits for the answer),
        // and its file is written for the last time when the call ends
        val from = callStart - TOLERANCE_MS
        val until = callEnd + END_TOLERANCE_MS
        val first = lowerBound(from)
        var best: CallRecording? = null
        var bestDistance = Long.MAX_VALUE
        var candidatesWithoutNumber = 0
        for (i in first until recordings.size) {
            val recording = recordings[i]
            if (recording.timestamp > until) break
            // Tied to another call by hand
            if (recording.uri.toString() in linkByUri) continue
            val inWindow = if (recording.isEndTime) {
                recording.timestamp >= callStart && recording.timestamp <= until
            } else {
                // The call's duration counts from the answer, the call log's date from the ringing:
                // a recording started on answering a short call can come after "start + duration"
                recording.timestamp <= callEnd + RING_TOLERANCE_MS
            }
            if (!inWindow) continue
            val recordingNumber = recording.number
            if (recordingNumber != null) {
                if (!sameNumber(recordingNumber, number)) continue
            } else {
                candidatesWithoutNumber++
            }
            val reference = if (recording.isEndTime) callEnd else callStart
            val distance = kotlin.math.abs(recording.timestamp - reference)
            if (distance < bestDistance) {
                best = recording
                bestDistance = distance
            }
        }
        // Without a number in the name, only a single recording at that time is certain
        if (best?.number == null && candidatesWithoutNumber > 1) return null
        return best
    }

    /**
     * Recordings with one of [numbers], newest first
     */
    fun forNumbers(numbers: Collection<String>): List<CallRecording> {
        if (numbers.isEmpty()) return emptyList()
        return recordings
            .filter { recording ->
                val number = linkByUri[recording.uri.toString()]?.number ?: recording.number
                number != null && numbers.any { sameNumber(number, it) }
            }
            .asReversed()
    }

    private fun lowerBound(timestamp: Long): Int {
        var low = 0
        var high = recordings.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (recordings[mid].timestamp < timestamp) low = mid + 1 else high = mid
        }
        return low
    }

    companion object {
        val EMPTY = CallRecordingIndex(emptyList())
        private const val TOLERANCE_MS = 15_000L
        private const val END_TOLERANCE_MS = 120_000L
        private const val RING_TOLERANCE_MS = 60_000L
        private const val MIN_SIGNIFICANT_DIGITS = 6
        private const val COMPARED_DIGITS = 9

        /**
         * Same number written differently: +39 333…, 0039333…, 333…
         */
        fun sameNumber(a: String, b: String): Boolean {
            val digitsA = a.filter(Char::isDigit)
            val digitsB = b.filter(Char::isDigit)
            if (digitsA.length < MIN_SIGNIFICANT_DIGITS || digitsB.length < MIN_SIGNIFICANT_DIGITS) {
                return digitsA.isNotEmpty() && digitsA == digitsB
            }
            val length = minOf(COMPARED_DIGITS, digitsA.length, digitsB.length)
            return digitsA.takeLast(length) == digitsB.takeLast(length)
        }
    }
}

/**
 * An answered call, to show who a recording is with and to tie one to it by hand
 */
@Immutable
data class RecordedCall(
    val startMillis: Long,
    val durationSeconds: Long,
    val number: String,
    val name: String?,
    val isIncoming: Boolean
)
