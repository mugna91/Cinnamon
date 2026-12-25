package com.sosauce.cinnamon.core.telephony.whatsapp

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import androidx.compose.runtime.Immutable
import com.sosauce.cinnamon.core.utils.getContactId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class WhatsAppAction { MESSAGE, VOICE_CALL, VIDEO_CALL }

/**
 * A contact's number on WhatsApp (or WhatsApp Business), with the contacts data rows WhatsApp adds
 * for it when it syncs the contacts: opening one starts that action in WhatsApp
 */
@Immutable
data class WhatsAppNumber(
    val number: String,
    val isBusiness: Boolean,
    val dataIds: Map<WhatsAppAction, DataRow>
)

@Immutable
data class DataRow(val id: Long, val mimeType: String)

private const val WHATSAPP_PACKAGE = "com.whatsapp"
private const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
private const val PREFIX = "vnd.android.cursor.item/vnd.com.whatsapp."
private const val BUSINESS_PREFIX = "vnd.android.cursor.item/vnd.com.whatsapp.w4b."

private fun actionOf(mimeType: String): WhatsAppAction? {
    val kind = mimeType.removePrefix(BUSINESS_PREFIX).removePrefix(PREFIX)
    return when (kind) {
        "profile" -> WhatsAppAction.MESSAGE
        "voip.call" -> WhatsAppAction.VOICE_CALL
        "video.call" -> WhatsAppAction.VIDEO_CALL
        else -> null
    }
}

/**
 * The contact's numbers that are on WhatsApp, empty when none is (or WhatsApp doesn't sync contacts)
 */
suspend fun Context.whatsAppNumbers(contactId: Long): List<WhatsAppNumber> = withContext(Dispatchers.IO) {
    if (contactId < 0) return@withContext emptyList()
    val rows = mutableListOf<Triple<String, Boolean, Pair<WhatsAppAction, DataRow>>>()
    try {
        contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID, ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1),
            "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} LIKE ?",
            arrayOf(contactId.toString(), "$PREFIX%"),
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val mimeType = cursor.getString(1) ?: continue
                val action = actionOf(mimeType) ?: continue
                // "393331234567@s.whatsapp.net"
                val jid = cursor.getString(2) ?: continue
                val digits = jid.substringBefore('@').filter(Char::isDigit)
                if (digits.isEmpty()) continue
                rows += Triple("+$digits", mimeType.startsWith(BUSINESS_PREFIX), action to DataRow(cursor.getLong(0), mimeType))
            }
        }
    } catch (_: Exception) {
        // No contacts permission
    }
    rows.groupBy { it.first to it.second }
        .map { (key, values) ->
            WhatsAppNumber(
                number = key.first,
                isBusiness = key.second,
                dataIds = values.associate { it.third }
            )
        }
        .sortedWith(compareBy({ it.isBusiness }, { it.number }))
}

/**
 * The WhatsApp numbers of the contact with [number], that number first. Kept a little while,
 * as every call of the call log asks while scrolling
 */
suspend fun Context.whatsAppNumbersFor(number: String): List<WhatsAppNumber> {
    val now = SystemClock.elapsedRealtime()
    synchronized(byNumberCache) {
        byNumberCache[number]?.takeIf { now - it.first < CACHE_MILLIS }?.let { return it.second }
    }
    val contactId = withContext(Dispatchers.IO) { number.getContactId(this@whatsAppNumbersFor) }
    val numbers = whatsAppNumbers(contactId).sortedByDescending { PhoneNumberUtils.compare(it.number, number) }
    synchronized(byNumberCache) { byNumberCache[number] = now to numbers }
    return numbers
}

private const val CACHE_MILLIS = 60_000L
private val byNumberCache = object : LinkedHashMap<String, Pair<Long, List<WhatsAppNumber>>>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<WhatsAppNumber>>>) =
        size > 200
}

/**
 * Starts [action] with [whatsAppNumber] in WhatsApp
 */
fun Context.openWhatsApp(whatsAppNumber: WhatsAppNumber, action: WhatsAppAction): Boolean {
    val row = whatsAppNumber.dataIds[action] ?: return false
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, row.id), row.mimeType)
        // Straight to the right app: WhatsApp's call screens crash when reached any other way
        // (resolved by type, or in a new task)
        setPackage(if (whatsAppNumber.isBusiness) WHATSAPP_BUSINESS_PACKAGE else WHATSAPP_PACKAGE)
        if (this@openWhatsApp !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
