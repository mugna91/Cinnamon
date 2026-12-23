package com.sosauce.cinnamon.features.phone.domain

import android.net.Uri
import androidx.compose.runtime.Stable

/**
 * @param sim Will be null if user only has one active sim
 */
@Stable
data class CuteCallLog(
    val id: Long,
    val number: String,
    val displayName: String,
    val hasCarrierName: Boolean,
    val callType: CallType,
    val date: String,
    val time: String,
    val duration: String?,
    val location: String?,
    val presentation: CallPresentation,
    val photo: Uri?,
    val sim: CuteSimCard?,
    val note: String? = null,
    val timestamp: Long = 0, // when the call started, in milliseconds
    val durationSeconds: Long = 0
) {
    // in most case this should do it
    val hasContactAssociated: Boolean
        get() = displayName.any { it.isLetter() } && !hasCarrierName
}


enum class CallPresentation {
    ALLOWED,
    UNAVAILABLE,
    UNKNOWN,
    RESTRICTED,
    PAYPHONE
}

enum class CallType {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED,
    BLOCKED
}