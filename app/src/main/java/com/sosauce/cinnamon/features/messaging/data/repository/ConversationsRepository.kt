@file:OptIn(ExperimentalCoroutinesApi::class)

package com.sosauce.cinnamon.features.messaging.data.repository

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.BlockedNumberContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import android.provider.Telephony
import android.provider.Telephony.Mms
import android.provider.Telephony.MmsSms
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.compose.ui.util.fastMap
import androidx.core.content.contentValuesOf
import androidx.core.net.toUri
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.utils.beautifyNumber
import com.sosauce.cinnamon.core.utils.PermissionUtils
import com.sosauce.cinnamon.core.utils.observe
import com.sosauce.cinnamon.features.messaging.data.model.CuteConversationEntity
import com.sosauce.cinnamon.features.messaging.data.model.MessagesPage
import com.sosauce.cinnamon.features.messaging.domain.Participant
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext


class ConversationsRepository(private val context: Context) {


    fun fetchLatestParticipantsForThreadId(threadId: Long) =
        context.contentResolver.observe(Telephony.Threads.CONTENT_URI)
            .mapLatest { fetchParticipantsForThreadId(threadId) }
            .flowOn(Dispatchers.IO)


    private fun fetchParticipantsForThreadId(threadId: Long): List<Participant> {

        val uri = Telephony.Threads.CONTENT_URI
            .buildUpon()
            .appendQueryParameter("simple", "true")
            .build()

        val projection = arrayOf(Telephony.Threads.RECIPIENT_IDS)


        context.contentResolver.query(
            uri,
            projection,
            "${Telephony.Threads._ID} = ?",
            arrayOf(threadId.toString()),
            null,
        )?.use { cursor ->
            val recipientIdColumn = cursor.getColumnIndexOrThrow(Telephony.Threads.RECIPIENT_IDS)

            if (cursor.moveToFirst()) {

                val participants = cursor.getString(recipientIdColumn)
                    .split(" ")
                    .fastMap { it.getNumberForId() }
                    .fastMap { getParticipantDetails(it) }

                return participants
            }
        }

        return emptyList()
    }

    fun fetchLatestConversations(
        extraSelection: String? = null,
        extraSelectionArgs: Array<String> = emptyArray()
    ): Flow<List<CuteConversationEntity>> {
        return context.contentResolver.observe(Telephony.Threads.CONTENT_URI).mapLatest {
            fetchConversations(extraSelection, extraSelectionArgs)
        }.flowOn(Dispatchers.IO)
    }


    fun fetchConversations(
        extraSelection: String?,
        extraSelectionArgs: Array<String>
    ): List<CuteConversationEntity> {
        if (!PermissionUtils.isDefaultSmsApp(context)) return emptyList()

        val rows = mutableListOf<ThreadRow>()

        queryThreads(extraSelection, extraSelectionArgs)?.use { cursor ->
            while (cursor.moveToNext()) {
                rows.add(cursor.readThreadRow())
            }
        }

        return buildConversations(rows)
    }

    fun observeConversationChanges(): Flow<Boolean> =
        context.contentResolver.observe(Telephony.Threads.CONTENT_URI)


    /**
     * One page of conversations (newest first), starting at [offset].
     * Used by [ConversationsPagingSource].
     */
    suspend fun getConversationsPage(
        extraSelection: String?,
        offset: Int,
        limit: Int
    ): MessagesPage<CuteConversationEntity> = withContext(Dispatchers.IO) {
        val rows = mutableListOf<ThreadRow>()
        var totalCount = 0

        queryThreads(extraSelection, emptyArray())?.use { cursor ->
            totalCount = cursor.count
            if (limit > 0 && cursor.moveToPosition(offset)) {
                do {
                    rows.add(cursor.readThreadRow())
                } while (rows.size < limit && cursor.moveToNext())
            }
        }

        MessagesPage(messages = buildConversations(rows), totalCount = totalCount)
    }

    /**
     * Finds the conversations matching [query], either through a participant (contact name or number),
     * or through their content: every message when [searchMessages] is true, otherwise only the snippet.
     *
     * @return threadId -> amount of matching messages (0 when matched by participant/snippet only)
     */
    suspend fun searchThreads(
        query: String,
        searchMessages: Boolean
    ): Map<Long, Int> = withContext(Dispatchers.IO) {
        val results = mutableMapOf<Long, Int>()
        val like = "%${query.escapeLike()}%"

        // participants
        val threadRecipients = mutableMapOf<Long, List<String>>()
        context.contentResolver.query(
            "${Telephony.Threads.CONTENT_URI}?simple=true".toUri(),
            arrayOf(Telephony.Threads._ID, Telephony.Threads.RECIPIENT_IDS),
            "${Telephony.Threads.MESSAGE_COUNT} > 0",
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                threadRecipients[cursor.getLong(0)] = cursor.getString(1).orEmpty().split(" ")
            }
        }

        val addresses = mutableMapOf<String, String>()
        context.contentResolver.query(
            Uri.withAppendedPath(MmsSms.CONTENT_URI, "canonical-addresses"),
            arrayOf(
                Telephony.CanonicalAddressesColumns._ID,
                Telephony.CanonicalAddressesColumns.ADDRESS
            ),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                addresses[cursor.getString(0)] = cursor.getString(1).orEmpty()
            }
        }

        val contactNumbers = runCatching {
            context.contentResolver.query(
                Phone.CONTENT_URI,
                arrayOf(Phone.NUMBER),
                "${Phone.DISPLAY_NAME} LIKE ? ESCAPE '\\'",
                arrayOf(like),
                null
            )?.use { cursor ->
                buildList { while (cursor.moveToNext()) cursor.getString(0)?.let(::add) }
            }
        }.getOrNull().orEmpty()

        // "06 12 34" should match "+33612345678"-like addresses, so compare digits only for number-like queries
        val queryDigits = query.filter(Char::isDigit)
        val isNumberQuery = queryDigits.length >= 3 && query.all { it.isDigit() || it in " +-()." }

        threadRecipients.forEach { (threadId, recipientIds) ->
            val matches = recipientIds.any { recipientId ->
                val address = addresses[recipientId] ?: return@any false
                address.contains(query, ignoreCase = true) ||
                        (isNumberQuery && address.filter(Char::isDigit).contains(queryDigits)) ||
                        contactNumbers.any { PhoneNumberUtils.compare(it, address) }
            }
            if (matches) results[threadId] = 0
        }

        // content
        if (searchMessages) {
            countMessageMatches(like).forEach { (threadId, count) ->
                results[threadId] = count
            }
        } else {
            context.contentResolver.query(
                "${Telephony.Threads.CONTENT_URI}?simple=true".toUri(),
                arrayOf(Telephony.Threads._ID),
                "${Telephony.Threads.MESSAGE_COUNT} > 0 AND ${Telephony.Threads.SNIPPET} LIKE ? ESCAPE '\\'",
                arrayOf(like),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) results.putIfAbsent(cursor.getLong(0), 0)
            }
        }

        results
    }

    /**
     * threadId -> amount of SMS/MMS whose text matches the LIKE pattern
     */
    private fun countMessageMatches(like: String): Map<Long, Int> {
        val counts = mutableMapOf<Long, Int>()

        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.THREAD_ID),
            "${Telephony.Sms.BODY} LIKE ? ESCAPE '\\'",
            arrayOf(like),
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val threadId = cursor.getLong(0)
                counts[threadId] = (counts[threadId] ?: 0) + 1
            }
        }

        val partsUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Mms.Part.CONTENT_URI
        } else {
            "content://mms/part".toUri()
        }

        val matchingMmsIds = mutableSetOf<Long>()
        context.contentResolver.query(
            partsUri,
            arrayOf(Mms.Part.MSG_ID),
            "${Mms.Part.CONTENT_TYPE} = 'text/plain' AND ${Mms.Part.TEXT} LIKE ? ESCAPE '\\'",
            arrayOf(like),
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) matchingMmsIds.add(cursor.getLong(0))
        }

        if (matchingMmsIds.isNotEmpty()) {
            context.contentResolver.query(
                Mms.CONTENT_URI,
                arrayOf(Mms._ID, Mms.THREAD_ID),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getLong(0) in matchingMmsIds) {
                        val threadId = cursor.getLong(1)
                        counts[threadId] = (counts[threadId] ?: 0) + 1
                    }
                }
            }
        }

        return counts
    }

    private fun String.escapeLike(): String = this
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")

    private fun queryThreads(
        extraSelection: String?,
        extraSelectionArgs: Array<String>
    ): Cursor? {

        val projection = arrayOf(
            Telephony.Threads._ID,
            Telephony.Threads.SNIPPET,
            Telephony.Threads.DATE,
            Telephony.Threads.READ,
            Telephony.Threads.RECIPIENT_IDS
        )

        val selection = buildString {
            append("${Telephony.Threads.MESSAGE_COUNT} > ?")
            extraSelection?.let {
                append(" AND ")
                append(it)
            }
        }

        val selectionArgs = buildList {
            add("0")
            if (extraSelectionArgs.isNotEmpty()) {
                addAll(extraSelectionArgs)
            }
        }.toTypedArray()


        return context.contentResolver.query(
            "${Telephony.Threads.CONTENT_URI}?simple=true".toUri(),
            projection,
            selection,
            selectionArgs,
            "${Telephony.Threads.DATE} DESC",
        )
    }

    private class ThreadRow(
        val threadId: Long,
        val date: Long,
        val read: Boolean,
        val snippet: String?,
        val recipientIds: List<String>
    )

    private fun Cursor.readThreadRow() = ThreadRow(
        threadId = getLong(getColumnIndexOrThrow(Telephony.Threads._ID)),
        date = getLong(getColumnIndexOrThrow(Telephony.Threads.DATE)),
        read = getInt(getColumnIndexOrThrow(Telephony.Threads.READ)) != 0,
        snippet = getString(getColumnIndexOrThrow(Telephony.Threads.SNIPPET)),
        recipientIds = getString(getColumnIndexOrThrow(Telephony.Threads.RECIPIENT_IDS))
            .orEmpty()
            .split(" ")
    )

    /**
     * Resolves addresses, contacts, blocked state and unread counts of all [rows] with a few bulk
     * queries, instead of several queries per conversation.
     */
    private fun buildConversations(rows: List<ThreadRow>): List<CuteConversationEntity> {
        if (rows.isEmpty()) return emptyList()

        val addresses = getAddresses(rows.flatMap { it.recipientIds }.toSet())
        val countryIso = currentCountryIso()
        val isBlocked = blockedNumberMatcher(countryIso)
        val participants = getParticipants(addresses.values.toSet(), countryIso, isBlocked)
        val unreadCounts = getUnreadCounts(rows.filterNot { it.read }.map { it.threadId })

        return rows.fastMap { row ->
            CuteConversationEntity(
                threadId = row.threadId,
                participants = row.recipientIds.fastMap { id ->
                    val number = addresses[id].orEmpty()
                    participants[number] ?: getParticipantDetails(number, isBlocked)
                },
                snippet = if (row.snippet.isNullOrBlank()) getMmsThreadSnippet(row.threadId) else row.snippet,
                date = row.date,
                read = row.read,
                unreadCount = if (row.read) 0 else unreadCounts[row.threadId] ?: 0
            )
        }
    }

    /**
     * recipient id -> address
     */
    private fun getAddresses(ids: Set<String>): Map<String, String> {
        val addresses = mutableMapOf<String, String>()

        ids.filter { it.isNotBlank() }.chunked(MAX_SQL_ARGS).forEach { chunk ->
            context.contentResolver.query(
                Uri.withAppendedPath(MmsSms.CONTENT_URI, "canonical-addresses"),
                arrayOf(
                    Telephony.CanonicalAddressesColumns._ID,
                    Telephony.CanonicalAddressesColumns.ADDRESS
                ),
                "${Telephony.CanonicalAddressesColumns._ID} IN (${chunk.joinToString(",") { "?" }})",
                chunk.toTypedArray(),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    addresses[cursor.getString(0)] = cursor.getString(1).orEmpty()
                }
            }
        }

        return addresses
    }

    /**
     * number -> participant, for the numbers saved in a contact with a normalized number.
     * Numbers missing from the map need a [getParticipantDetails] lookup.
     */
    private fun getParticipants(
        numbers: Set<String>,
        countryIso: String,
        isBlocked: (String) -> Boolean
    ): Map<String, Participant> {
        val byE164 = numbers
            .filter { it.isNotEmpty() }
            .groupBy { PhoneNumberUtils.formatNumberToE164(it, countryIso) }
            .filterKeys { it != null }
        if (byE164.isEmpty()) return emptyMap()

        val participants = mutableMapOf<String, Participant>()

        runCatching {
            byE164.keys.filterNotNull().chunked(MAX_SQL_ARGS).forEach { chunk ->
                context.contentResolver.query(
                    Phone.CONTENT_URI,
                    arrayOf(
                        Phone.NORMALIZED_NUMBER,
                        Phone.DISPLAY_NAME,
                        Phone.PHOTO_THUMBNAIL_URI,
                        Phone.PHOTO_URI,
                        Phone.CONTACT_ID
                    ),
                    "${Phone.NORMALIZED_NUMBER} IN (${chunk.joinToString(",") { "?" }})",
                    chunk.toTypedArray(),
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        byE164[cursor.getString(0)]?.forEach { number ->
                            participants.getOrPut(number) {
                                Participant(
                                    rawNumber = number,
                                    displayName = cursor.getString(1) ?: number.beautifyNumber(),
                                    photoUriString = cursor.getString(2),
                                    hqPhotoUriString = cursor.getString(3),
                                    isBlocked = isBlocked(number),
                                    contactId = cursor.getLong(4)
                                )
                            }
                        }
                    }
                }
            }
        }

        return participants
    }

    /**
     * Reads the blocked numbers once, matching like [BlockedNumberContract.isBlocked] does
     * (original number or E.164 form), and falls back to it if the list can't be read.
     */
    private fun blockedNumberMatcher(countryIso: String): (String) -> Boolean {
        if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) return { false }

        val originals = mutableSetOf<String>()
        val e164s = mutableSetOf<String>()
        runCatching {
            context.contentResolver.query(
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
            return { number -> number.isNotEmpty() && BlockedNumberContract.isBlocked(context, number) }
        }

        if (originals.isEmpty() && e164s.isEmpty()) return { false }

        return { number ->
            number in originals ||
                    PhoneNumberUtils.formatNumberToE164(number, countryIso)?.let { it in e164s } == true
        }
    }

    private fun currentCountryIso(): String {
        val telephonyManager = context.getSystemService(TelephonyManager::class.java)
        return listOfNotNull(
            telephonyManager?.networkCountryIso,
            telephonyManager?.simCountryIso,
            Locale.getDefault().country
        ).firstOrNull { it.isNotBlank() }.orEmpty().uppercase(Locale.ROOT)
    }

    /**
     * threadId -> unread SMS + MMS count
     */
    private fun getUnreadCounts(threadIds: List<Long>): Map<Long, Int> {
        val counts = mutableMapOf<Long, Int>()

        threadIds.chunked(MAX_SQL_ARGS).forEach { chunk ->
            val selection = "${Telephony.TextBasedSmsColumns.READ} = 0 AND " +
                    "${Telephony.TextBasedSmsColumns.THREAD_ID} IN (${chunk.joinToString(",") { "?" }})"
            val args = chunk.fastMap { it.toString() }.toTypedArray()

            listOf(Telephony.Sms.CONTENT_URI, Mms.CONTENT_URI).forEach { uri ->
                context.contentResolver.query(
                    uri,
                    arrayOf(Telephony.TextBasedSmsColumns.THREAD_ID),
                    selection,
                    args,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val threadId = cursor.getLong(0)
                        counts[threadId] = (counts[threadId] ?: 0) + 1
                    }
                }
            }
        }

        return counts
    }

    private fun getParticipantDetails(
        number: String,
        isBlocked: (String) -> Boolean = ::isBlockedNumber
    ): Participant {
        if (number.isEmpty()) return Participant(
            rawNumber = number,
            displayName = context.getString(R.string.unknown),
            photoUriString = null,
            isBlocked = false
        )

        // alphanumeric senders can't be saved in a contact, no need to look them up
        if (number.none(Char::isDigit)) return Participant(
            rawNumber = number,
            displayName = number.beautifyNumber(),
            photoUriString = null,
            isBlocked = isBlocked(number)
        )

        val uri = Uri.withAppendedPath(
            PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(number)
        )

        val projection = arrayOf(
            PhoneLookup.DISPLAY_NAME,
            PhoneLookup.PHOTO_THUMBNAIL_URI,
            PhoneLookup.PHOTO_URI,
            PhoneLookup.CONTACT_ID
        )

        val isBlocked = isBlocked(number)

        context.contentResolver.query(
            uri,
            projection,
            null,
            null
        )?.use { cursor ->

            val displayNameColumn = cursor.getColumnIndexOrThrow(PhoneLookup.DISPLAY_NAME)
            val photoThumbnailColumn = cursor.getColumnIndexOrThrow(PhoneLookup.PHOTO_THUMBNAIL_URI)
            val photoColumn = cursor.getColumnIndexOrThrow(PhoneLookup.PHOTO_URI)

            if (cursor.moveToFirst()) {

                val displayName = cursor.getString(displayNameColumn) ?: number.beautifyNumber()
                val photoThumbnail = cursor.getString(photoThumbnailColumn)
                val contactIdColumn = cursor.getColumnIndexOrThrow(PhoneLookup.CONTACT_ID)

                val participant = Participant(
                    rawNumber = number,
                    displayName = displayName,
                    photoUriString = photoThumbnail,
                    hqPhotoUriString = cursor.getString(photoColumn),
                    isBlocked = isBlocked,
                    contactId = cursor.getLong(contactIdColumn)
                )
                return participant
            }
        }

        return Participant(
            rawNumber = number,
            displayName = number.beautifyNumber(),
            photoUriString = null,
            isBlocked = isBlocked
        )
    }


    private fun isBlockedNumber(number: String) =
        BlockedNumberContract.canCurrentUserBlockNumbers(context) && BlockedNumberContract.isBlocked(
            context,
            number
        )

    private fun String.getNumberForId(): String {

        val uri = Uri.withAppendedPath(MmsSms.CONTENT_URI, "canonical-addresses")

        context.contentResolver.query(
            uri,
            arrayOf(Telephony.CanonicalAddressesColumns.ADDRESS),
            "${Mms._ID} = ?",
            arrayOf(this),
            null
        )?.use { cursor ->
            val addressColumn =
                cursor.getColumnIndexOrThrow(Telephony.CanonicalAddressesColumns.ADDRESS)
            if (cursor.moveToFirst()) {
                val address = cursor.getString(addressColumn)
                return address
            }
        }
        return ""
    }

    private fun getMmsThreadSnippet(threadId: Long): String {
        val latestMmsId = context.contentResolver.query(
            Mms.CONTENT_URI,
            arrayOf(Mms._ID),
            "${Mms.THREAD_ID} = ?",
            arrayOf(threadId.toString()),
            "${Mms.DATE} DESC"
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else null
        } ?: return ""

        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Mms.Part.CONTENT_URI
        } else {
            "content://mms/part".toUri()
        }

        val projection = arrayOf(
            Mms.Part.CONTENT_TYPE,
            Mms.Part.TEXT,
        )
        context.contentResolver.query(
            uri,
            projection,
            "${Mms.Part.MSG_ID} = ?",
            arrayOf(latestMmsId.toString()),
            "${Mms.Part.SEQ} ASC",
        )?.use { cursor ->
            var fallback = ""
            while (cursor.moveToNext()) {
                val mimeType = cursor.getString(cursor.getColumnIndexOrThrow(Mms.Part.CONTENT_TYPE))
                fallback = when {
                    mimeType == "text/plain" -> {
                        return cursor.getString(cursor.getColumnIndexOrThrow(Mms.Part.TEXT)) ?: ""
                    }

                    mimeType.startsWith("image/") -> context.getString(R.string.image)
                    mimeType.startsWith("video/") -> context.getString(R.string.video)
                    else -> context.getString(R.string.attachment)
                }
            }
            return fallback
        }

        return ""
    }

    suspend fun deleteThreads(threadIds: List<Long>) = withContext(Dispatchers.IO) {


        val placeholders = threadIds.joinToString(", ") { "?" }
        val stringThreadIds = threadIds.fastMap { it.toString() }.toTypedArray()

        context.contentResolver.delete(
            Telephony.Sms.CONTENT_URI,
            "${Telephony.Sms.THREAD_ID} IN ($placeholders)",
            stringThreadIds
        )
        context.contentResolver.delete(
            Mms.CONTENT_URI,
            "${Mms.THREAD_ID} IN ($placeholders)",
            stringThreadIds
        )
        context.contentResolver.delete(
            Telephony.Threads.CONTENT_URI,
            "${Telephony.Threads._ID} IN ($placeholders)",
            stringThreadIds
        )
    }

    suspend fun markConversationAsRead(threadId: Long) = withContext(Dispatchers.IO) {
        val smsValues = contentValuesOf(Telephony.Sms.READ to 1)
        context.contentResolver.update(
            Telephony.Sms.CONTENT_URI,
            smsValues,
            "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
            arrayOf(threadId.toString())
        )

        val mmsValues = contentValuesOf(Mms.READ to 1)
        context.contentResolver.update(
            Mms.CONTENT_URI,
            mmsValues,
            "${Mms.THREAD_ID} = ? AND ${Mms.READ} = 0",
            arrayOf(threadId.toString())
        )
    }

    private companion object {
        // stays under SQLite's 999 bound parameters limit
        const val MAX_SQL_ARGS = 500
    }
}
