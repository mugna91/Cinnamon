@file:OptIn(ExperimentalCoroutinesApi::class)

package com.sosauce.cinnamon.features.phone.data.repository

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastMap
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.NumberLookup
import com.sosauce.cinnamon.core.repository.SimsRepository
import com.sosauce.cinnamon.core.utils.PermissionUtils
import com.sosauce.cinnamon.core.utils.observe
import com.sosauce.cinnamon.features.phone.data.local.callLogs.CallLogDetailsDao
import com.sosauce.cinnamon.features.phone.data.model.CallLogsPage
import com.sosauce.cinnamon.features.phone.data.model.CuteCallLogEntity
import com.sosauce.cinnamon.features.phone.data.model.GroupedCallLog
import com.sosauce.cinnamon.features.phone.data.model.toDomain
import com.sosauce.cinnamon.features.phone.domain.CuteCallLog
import com.sosauce.cinnamon.features.phone.domain.CuteSimCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds


class CallLogsRepository(
    private val context: Context,
    private val numberLookup: NumberLookup,
    private val simsRepository: SimsRepository,
    private val callLogDetailsDao: CallLogDetailsDao
) {

    fun fetchLatestCallLog(): Flow<List<CuteCallLog>> {
        return context.contentResolver.observe(CallLog.Calls.CONTENT_URI).mapLatest {
            fetchCallLogs().fastMap { it.toDomain(context) }
        }.flowOn(Dispatchers.IO)
    }


    suspend fun fetchCallLogs(): List<CuteCallLogEntity> {

        val logs = mutableListOf<CuteCallLogEntity>()

        // key = raw number, value = pair of display name to photo uri
        val lookupCache = mutableMapOf<String, Pair<String?, String?>>()


        val projection = CALL_LOG_PROJECTION

        val shouldBotherWithSims = simsRepository.hasMultipleSims()


        val sims = if (shouldBotherWithSims) {
            simsRepository.simLookup()
        } else emptyMap()
        val accountSubIds =
            if (shouldBotherWithSims) simsRepository.accountIdToSubId() else emptyMap()

        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            null,
            null,
            "${CallLog.Calls.DATE} DESC"
        )?.use { cursor ->

            val columns = CallLogColumns(cursor)

            while (cursor.moveToNext()) {
                val callLog = readCallLog(cursor, columns, sims, accountSubIds, lookupCache)

                logs.add(callLog)
            }
        }
        return logs
    }


    private class CallLogColumns(cursor: Cursor) {
        val id = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
        val number = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
        val callType = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
        val date = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
        val duration = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
        val presentation = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER_PRESENTATION)
        val cachedName = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
        val location = cursor.getColumnIndexOrThrow(CallLog.Calls.GEOCODED_LOCATION)
        val photo = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_PHOTO_URI)
        val subId = cursor.getColumnIndexOrThrow(CallLog.Calls.PHONE_ACCOUNT_ID)
    }

    /**
     * Reads the call log at the cursor's current position
     *
     * @param lookupCache key = raw number, value = pair of display name to photo uri
     */
    private suspend fun readCallLog(
        cursor: Cursor,
        columns: CallLogColumns,
        sims: Map<Int, CuteSimCard>,
        accountSubIds: Map<String, Int>,
        lookupCache: MutableMap<String, Pair<String?, String?>>
    ): CuteCallLogEntity {
        val id = cursor.getLong(columns.id)
        val number = cursor.getString(columns.number).orEmpty()
        val callType = cursor.getInt(columns.callType)
        val date = cursor.getLong(columns.date)
        val duration = cursor.getLong(columns.duration)
        val presentation = cursor.getInt(columns.presentation)
        val cachedName = cursor.getString(columns.cachedName).orEmpty()
        val location = cursor.getString(columns.location)
        val photo = cursor.getString(columns.photo)
        val subId =
            cursor.getString(columns.subId)?.let { accountSubIds[it] ?: it.toIntOrNull() } ?: 0

        val needsName = cachedName.isEmpty()

        var resolvedName: String? = null
        var resolvedPhoto: String? = null
        var isContact = false
        val fetchContactInfo = number.isNotEmpty()

        if (fetchContactInfo) {
            val cached = lookupCache.getOrPut(number) {
                numberLookup.fetchContactInfo(
                    number = number,
                    fullQuality = false
                )
            }

            val (lookupName, lookupPhoto) = cached
            isContact = lookupName != null

            if (needsName) resolvedName = lookupName
            // The call log's cached photo is often missing or outdated, the contact's is right
            resolvedPhoto = lookupPhoto
        }
        val sim = sims[subId]

        return CuteCallLogEntity(
            id = id,
            number = number.ifEmpty { context.getString(R.string.private_number) },
            cachedName = cachedName.ifEmpty { resolvedName },
            hasCarrierName = cachedName.isNotEmpty() && !isContact,
            date = date,
            duration = duration,
            location = location,
            presentation = presentation,
            type = callType,
            photo = resolvedPhoto ?: photo?.takeIf { it.isNotEmpty() },
            sim = sim
        )
    }


    fun observeCallLogChanges() = context.contentResolver.observe(CallLog.Calls.CONTENT_URI)

    /**
     * Ids of the saved contacts called or calling the most over the last [days], the most likely
     * first: like the Phone app's suggestions, a call counts more the more recent it is.
     */
    suspend fun getSuggestedContactIds(
        limit: Int = 6,
        days: Int = 30,
        hiddenNumbers: List<String> = emptyList() // hidden from the call log, see HiddenCallsRepository
    ): List<Long> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val scores = mutableMapOf<String, Double>()

            try {
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE),
                    "${CallLog.Calls.DATE} >= ?",
                    arrayOf((now - days * DAY_MILLIS).toString()),
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val number = PhoneNumberUtils.normalizeNumber(cursor.getString(0).orEmpty())
                        if (number.isEmpty()) continue
                        if (hiddenNumbers.any { PhoneNumberUtils.compare(it, number) }) continue
                        val daysAgo = (now - cursor.getLong(1)).coerceAtLeast(0) / DAY_MILLIS.toDouble()
                        // Today 1, a week ago 0.5, a month ago 0.2
                        scores[number] = (scores[number] ?: 0.0) + 1.0 / (1.0 + daysAgo / 7.0)
                    }
                }
            } catch (_: SecurityException) {
                return@withContext emptyList()
            }

            // Looked up by number: the call log's own contact columns are only filled in lazily
            scores.entries
                .sortedByDescending { it.value }
                .asSequence()
                .mapNotNull { (number, _) -> contactIdFor(number) }
                .distinct()
                .take(limit)
                .toList()
        }

    private fun contactIdFor(number: String): Long? = try {
        context.contentResolver.query(
            Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
            arrayOf(ContactsContract.PhoneLookup._ID),
            null,
            null,
            null
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }
    } catch (_: Exception) {
        null
    }

    /**
     * Loads up to [limit] call logs (or runs of subsequent calls with the same number when
     * [groupSubsequent] is enabled) matching [selection].
     *
     * @param fromRow cursor position to load from. Loads forward from it, or backward (rows before it)
     * when [backwards] is true. When [alignToGroup] is true, starts at the beginning of the run [fromRow] is in.
     */
    suspend fun getCallLogsPage(
        selection: String?,
        newestFirst: Boolean,
        groupSubsequent: Boolean,
        fromRow: Int,
        limit: Int,
        backwards: Boolean = false,
        alignToGroup: Boolean = false
    ): CallLogsPage = withContext(Dispatchers.IO) {

        if (!PermissionUtils.isDefaultDialerApp(context)) return@withContext CallLogsPage(
            logs = emptyList(),
            startRow = 0,
            endRow = 0,
            totalRows = 0
        )

        val lookupCache = mutableMapOf<String, Pair<String?, String?>>()
        val sims = if (simsRepository.hasMultipleSims()) simsRepository.simLookup() else emptyMap()
        val accountSubIds = if (sims.isNotEmpty()) simsRepository.accountIdToSubId() else emptyMap()

        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            CALL_LOG_PROJECTION,
            selection,
            null,
            "${CallLog.Calls.DATE} ${if (newestFirst) "DESC" else "ASC"}"
        )?.use { cursor ->
            val total = cursor.count
            if (total == 0 || limit <= 0) return@use CallLogsPage(emptyList(), 0, 0, total)

            val columns = CallLogColumns(cursor)
            fun numberAt(row: Int): String {
                cursor.moveToPosition(row)
                return cursor.getString(columns.number).orEmpty()
            }

            fun sameGroup(a: Int, b: Int) = groupSubsequent && numberAt(a) == numberAt(b)

            // row ranges of each group, in display order
            val groups = ArrayDeque<IntRange>()

            if (backwards) {
                var end = fromRow.coerceIn(0, total)
                while (groups.size < limit && end > 0) {
                    var start = end - 1
                    while (start > 0 && sameGroup(start - 1, start)) start--
                    groups.addFirst(start until end)
                    end = start
                }
            } else {
                var row = fromRow.coerceIn(0, total - 1)
                if (alignToGroup) {
                    while (row > 0 && sameGroup(row - 1, row)) row--
                }
                while (groups.size < limit && row < total) {
                    var end = row + 1
                    while (end < total && sameGroup(row, end)) end++
                    groups.addLast(row until end)
                    row = end
                }
            }

            // Contacts of the whole page in one query, readCallLog looks up only the rest
            lookupCache.putAll(numberLookup.fetchContactInfos(groups.map { numberAt(it.first) }.toSet()))

            val entities = groups.map { rows ->
                cursor.moveToPosition(rows.first)
                readCallLog(cursor, columns, sims, accountSubIds, lookupCache) to rows
            }
            val details = entities.takeIf { it.isNotEmpty() }?.let {
                val dates = it.map { (entity, _) -> entity.date }
                callLogDetailsDao.getCallLogDetailsBetween(
                    dates.min() - DETAILS_MATCH_TOLERANCE_MS,
                    dates.max() + DETAILS_MATCH_TOLERANCE_MS
                )
            }.orEmpty()

            val logs = entities.map { (entity, rows) ->
                GroupedCallLog(
                    log = entity.toDomain(context).copy(
                        note = details.firstOrNull { abs(it.callStartMillis - entity.date) <= DETAILS_MATCH_TOLERANCE_MS }?.note
                    ),
                    count = rows.last - rows.first + 1,
                    startRow = rows.first
                )
            }

            CallLogsPage(
                logs = logs,
                startRow = groups.firstOrNull()?.first ?: fromRow,
                endRow = groups.lastOrNull()?.let { it.last + 1 } ?: fromRow,
                totalRows = total
            )
        } ?: CallLogsPage(emptyList(), 0, 0, 0)
    }

    /**
     * Ids of the call logs whose name or number matches [query]
     */
    /**
     * Ids of the call logs with one of [numbers], however they're written
     */
    suspend fun callLogIdsOf(numbers: List<String>): Set<Long> = withContext(Dispatchers.IO) {
        if (numbers.isEmpty()) return@withContext emptySet()
        val ids = mutableSetOf<Long>()
        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER),
                null,
                null,
                null
            )?.use { cursor ->
                // Compared once per distinct number of the call log, not once per call
                val matches = mutableMapOf<String, Boolean>()
                while (cursor.moveToNext()) {
                    val number = cursor.getString(1).orEmpty()
                    if (number.isEmpty()) continue
                    val hidden = matches.getOrPut(number) { numbers.any { PhoneNumberUtils.compare(it, number) } }
                    if (hidden) ids.add(cursor.getLong(0))
                }
            }
        } catch (_: SecurityException) {
        }
        ids
    }

    suspend fun searchCallLogIds(query: String): Set<Long> = withContext(Dispatchers.IO) {
        val like = "%${query.escapeLike()}%"
        val ids = mutableSetOf<Long>()

        // cached names & raw numbers
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls._ID),
            "${CallLog.Calls.CACHED_NAME} LIKE ? ESCAPE '\\' OR ${CallLog.Calls.NUMBER} LIKE ? ESCAPE '\\'",
            arrayOf(like, like),
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) ids.add(cursor.getLong(0))
        }

        // numbers of contacts whose name matches, for logs without a cached name
        val contactNumbers = mutableListOf<String>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? ESCAPE '\\'",
            arrayOf(like),
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) cursor.getString(0)?.let(contactNumbers::add)
        }

        // "06 12 34" should match "+33612345678"-like numbers, so compare digits only for number-like queries
        val queryDigits = query.filter(Char::isDigit)
        val isNumberQuery = queryDigits.length >= 3 && query.all { it.isDigit() || it in " +-()." }

        if (contactNumbers.isNotEmpty() || isNumberQuery) {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls._ID,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NORMALIZED_NUMBER
                ),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    if (id in ids) continue
                    val number = cursor.getString(1).orEmpty()
                    if (number.isEmpty()) continue

                    val matchesDigits = isNumberQuery && (
                            queryDigits in number.filter(Char::isDigit) ||
                                    queryDigits in cursor.getString(2).orEmpty()
                                .filter(Char::isDigit)
                            )

                    if (matchesDigits || contactNumbers.any {
                            PhoneNumberUtils.compare(
                                it,
                                number
                            )
                        }) {
                        ids.add(id)
                    }
                }
            }
        }

        ids
    }

    private fun String.escapeLike(): String = this
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")

    /**
     * Marks the missed calls as seen, like Google's dialer does when its call log is opened.
     * Telecom reposts its missed call notification after a reboot for every missed call still flagged new.
     */
    suspend fun markMissedCallsSeen() = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.update(
                CallLog.Calls.CONTENT_URI,
                ContentValues().apply {
                    put(CallLog.Calls.NEW, 0)
                    put(CallLog.Calls.IS_READ, 1)
                },
                "${CallLog.Calls.TYPE} = ${CallLog.Calls.MISSED_TYPE} AND " +
                        "(${CallLog.Calls.NEW} = 1 OR ${CallLog.Calls.IS_READ} = 0 OR ${CallLog.Calls.IS_READ} IS NULL)",
                null
            )
            // Only the default dialer may clear it
            context.getSystemService(TelecomManager::class.java)?.cancelMissedCallsNotification()
        } catch (_: Exception) {
        }
    }

    suspend fun deleteCallLog(ids: List<Long>) = withContext(Dispatchers.IO) {


        val ops = ArrayList<ContentProviderOperation>()

        ids.fastForEach { id ->
            ops.add(
                ContentProviderOperation
                    .newDelete(CallLog.Calls.CONTENT_URI)
                    .withSelection("${CallLog.Calls._ID} = ?", arrayOf(id.toString()))
                    .build()
            )
        }

        context.contentResolver.applyBatch(CallLog.AUTHORITY, ops)
    }

    suspend fun setCarrierName(number: String, callStartMillis: Long, name: String) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply { put(CallLog.Calls.CACHED_NAME, name) }
        val selection = "${CallLog.Calls.NUMBER} = ? AND ${CallLog.Calls.DATE} BETWEEN ? AND ? " +
                "AND (${CallLog.Calls.CACHED_NAME} IS NULL OR ${CallLog.Calls.CACHED_NAME} = '')"
        val args = arrayOf(
            number,
            (callStartMillis - DETAILS_MATCH_TOLERANCE_MS).toString(),
            (callStartMillis + DETAILS_MATCH_TOLERANCE_MS).toString()
        )
        try {
            context.contentResolver.update(CallLog.Calls.CONTENT_URI, values, selection, args)
        } catch (_: SecurityException) {
            return@withContext
        }
    }

    companion object {
        private const val DETAILS_MATCH_TOLERANCE_MS = 2000L
        private val CALL_LOG_PROJECTION = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.TYPE, // Incoming, outgoing, missed
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.NUMBER_PRESENTATION,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.GEOCODED_LOCATION,
            CallLog.Calls.CACHED_PHOTO_URI,
            CallLog.Calls.PHONE_ACCOUNT_ID
        )
    }
}

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
