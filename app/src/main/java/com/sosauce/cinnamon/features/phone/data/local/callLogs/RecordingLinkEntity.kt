package com.sosauce.cinnamon.features.phone.data.local.callLogs

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A call recording the user tied to a call by hand, when its file name didn't say which one
 *
 * @param callStartMillis the call log's date of the call, like [CallLogDetailsEntity]
 * @param number the call's number, to list the recording on the contact too
 */
@Entity
data class RecordingLinkEntity(
    @PrimaryKey
    val recordingUri: String,
    val callStartMillis: Long,
    val number: String
)
