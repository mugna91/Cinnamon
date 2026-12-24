@file:OptIn(ExperimentalCoroutinesApi::class)

package com.sosauce.cinnamon.features.phone.data.repository

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.runtime.Immutable
import com.sosauce.cinnamon.core.datastore.UserPreferences
import com.sosauce.cinnamon.core.utils.observe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext

/**
 * Numbers and contacts whose calls the call log doesn't show (privacy settings). Nothing is
 * deleted: showing them again brings every call back.
 *
 * Stored as "number:<number>" or "contact:<lookup key>": a contact is hidden with all of its
 * numbers, even ones added later.
 */
class HiddenCallsRepository(
    private val context: Context,
    private val userPreferences: UserPreferences
) {

    /** What's hidden, with a name to show and the numbers it stands for */
    val entries: Flow<List<HiddenCallEntry>> = combine(
        userPreferences.hiddenCallLogEntries,
        context.contentResolver.observe(ContactsContract.Contacts.CONTENT_URI).onStart { emit(false) }
    ) { keys, _ -> keys }
        .map { keys -> keys.mapNotNull(::resolve).sortedBy { it.label.lowercase() } }
        .flowOn(Dispatchers.IO)

    /** Every hidden number, the ones of the hidden contacts included */
    val hiddenNumbers: Flow<List<String>> = entries
        .map { entries -> entries.flatMap { it.numbers }.distinct() }
        .distinctUntilChanged()

    suspend fun hideNumber(number: String) = userPreferences.addHiddenCallLogEntry(NUMBER + number.trim())

    /**
     * Hides the contact behind [contactUri], e.g. one picked with ACTION_PICK
     */
    suspend fun hideContact(contactUri: Uri) {
        val lookupKey = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.query(
                    contactUri,
                    arrayOf(ContactsContract.Contacts.LOOKUP_KEY),
                    null,
                    null,
                    null
                )?.use { if (it.moveToFirst()) it.getString(0) else null }
            } catch (_: Exception) {
                null
            }
        } ?: return
        userPreferences.addHiddenCallLogEntry(CONTACT + lookupKey)
    }

    suspend fun show(entry: HiddenCallEntry) = userPreferences.removeHiddenCallLogEntry(entry.key)

    private fun resolve(key: String): HiddenCallEntry? = when {
        key.startsWith(NUMBER) -> {
            val number = key.removePrefix(NUMBER)
            HiddenCallEntry(key = key, label = number, numbers = listOf(number), isContact = false)
        }

        key.startsWith(CONTACT) -> {
            val lookupKey = key.removePrefix(CONTACT)
            var name: String? = null
            val numbers = mutableListOf<String>()
            try {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                    ),
                    "${ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY} = ?",
                    arrayOf(lookupKey),
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        if (name == null) name = cursor.getString(0)
                        cursor.getString(1)?.let(numbers::add)
                    }
                }
            } catch (_: Exception) {
            }
            // A deleted contact stays listed, to be shown again
            HiddenCallEntry(
                key = key,
                label = name ?: lookupKey,
                numbers = numbers,
                isContact = true
            )
        }

        else -> null
    }

    private companion object {
        const val NUMBER = "number:"
        const val CONTACT = "contact:"
    }
}

@Immutable
data class HiddenCallEntry(
    val key: String,
    val label: String,
    val numbers: List<String>,
    val isContact: Boolean
)
