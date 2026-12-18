package com.sosauce.cinnamon.core.telephony.blocking

import android.content.Context
import android.provider.BlockedNumberContract
import android.telephony.PhoneNumberUtils

/**
 * Reads Android's blocked numbers once and matches like [BlockedNumberContract.isBlocked] does
 * (original number or E.164 form), instead of one isBlocked IPC per number.
 * Falls back to isBlocked if the list can't be read.
 */
fun Context.blockedNumberMatcher(countryIso: String = currentCountryIso()): (String) -> Boolean {
    if (!BlockedNumberContract.canCurrentUserBlockNumbers(this)) return { false }

    val originals = mutableSetOf<String>()
    val e164s = mutableSetOf<String>()
    runCatching {
        contentResolver.query(
            BlockedNumberContract.BlockedNumbers.CONTENT_URI,
            arrayOf(
                BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER,
                BlockedNumberContract.BlockedNumbers.COLUMN_E164_NUMBER
            ),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                cursor.getString(0)?.let(originals::add)
                cursor.getString(1)?.takeIf { it.isNotEmpty() }?.let(e164s::add)
            }
        }
    }.onFailure {
        return { number -> number.isNotEmpty() && BlockedNumberContract.isBlocked(this, number) }
    }

    if (originals.isEmpty() && e164s.isEmpty()) return { false }

    return { number ->
        number in originals ||
                PhoneNumberUtils.formatNumberToE164(number, countryIso)?.let { it in e164s } == true
    }
}
