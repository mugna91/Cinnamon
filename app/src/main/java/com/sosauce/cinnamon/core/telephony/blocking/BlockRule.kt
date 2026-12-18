package com.sosauce.cinnamon.core.telephony.blocking

import android.content.Context
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import java.util.Locale

/**
 * Blocks every number starting with [prefix]: international ("+44", typed as +44 or 0044)
 * or national ("05566"), for calls, SMS or both.
 */
data class BlockRule(
    val prefix: String,
    val calls: Boolean,
    val sms: Boolean
) {
    /** Stored in DataStore as "prefix|calls|sms" */
    fun encode() = "$prefix|${if (calls) 1 else 0}|${if (sms) 1 else 0}"

    /** The country whose whole calling code this rule blocks, if any */
    val country: String?
        get() = COUNTRY_CALLING_CODES.entries
            .firstOrNull { "+${it.value}" == prefix }
            ?.key

    companion object {
        fun decode(value: String): BlockRule? {
            val parts = value.split("|")
            val prefix = parts.getOrNull(0)?.let(::normalizePrefix) ?: return null
            return BlockRule(
                prefix = prefix,
                calls = parts.getOrNull(1) == "1",
                sms = parts.getOrNull(2) == "1"
            )
        }

        /**
         * "+44", "0044 ", "055-66*" -> "+44", "+44", "05566", null if it isn't a usable prefix
         */
        fun normalizePrefix(input: String): String? {
            val cleaned = input.filterNot { it.isWhitespace() || it in "-().*/" }
            val prefix = if (cleaned.startsWith("00")) "+" + cleaned.drop(2) else cleaned
            val valid = if (prefix.startsWith("+")) {
                prefix.length >= 2 && prefix.drop(1).all(Char::isDigit)
            } else {
                prefix.length >= 2 && prefix.all(Char::isDigit)
            }
            return prefix.takeIf { valid }
        }
    }
}

/**
 * The first rule blocking [number], or null. [countryIso] is the country the number is dialed from,
 * used to tell international and national forms of the same number apart.
 */
fun List<BlockRule>.findRuleFor(number: String, countryIso: String): BlockRule? {
    if (isEmpty()) return null
    val digits = PhoneNumberUtils.normalizeNumber(number)
    if (digits.isEmpty()) return null

    val international = when {
        digits.startsWith("+") -> digits
        digits.startsWith("00") -> "+" + digits.drop(2)
        else -> PhoneNumberUtils.formatNumberToE164(digits, countryIso)
    }
    // National forms: as received, and without our own calling code (with and without trunk 0)
    val national = buildSet {
        if (!digits.startsWith("+") && !digits.startsWith("00")) add(digits)
        val ownCode = COUNTRY_CALLING_CODES[countryIso]
        if (ownCode != null && international?.startsWith("+$ownCode") == true) {
            val rest = international.removePrefix("+$ownCode")
            add(rest)
            add("0$rest")
        }
    }

    return firstOrNull { rule ->
        if (rule.prefix.startsWith("+")) {
            international?.startsWith(rule.prefix) == true
        } else {
            national.any { it.startsWith(rule.prefix) }
        }
    }
}

fun Context.currentCountryIso(): String {
    val telephonyManager = getSystemService(TelephonyManager::class.java)
    return listOfNotNull(
        telephonyManager?.networkCountryIso,
        telephonyManager?.simCountryIso,
        Locale.getDefault().country
    ).firstOrNull { it.isNotBlank() }.orEmpty().uppercase(Locale.ROOT)
}
