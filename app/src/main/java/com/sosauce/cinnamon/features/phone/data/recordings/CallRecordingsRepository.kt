@file:OptIn(ExperimentalCoroutinesApi::class)

package com.sosauce.cinnamon.features.phone.data.recordings

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.sosauce.cinnamon.core.datastore.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import org.json.JSONObject

/**
 * The recordings that call recorders (BCR, ShizuCallRecorder) save in the folders the user chose,
 * read through the folder permissions they gave, without any storage permission
 */
class CallRecordingsRepository(
    private val context: Context,
    userPreferences: UserPreferences,
    scope: CoroutineScope
) {

    private val refreshes = MutableStateFlow(0)
    private var lastScan = 0L

    val index: StateFlow<CallRecordingIndex> = combine(
        userPreferences.callRecordingFolders,
        refreshes
    ) { folders, _ -> folders }
        .mapLatest { folders ->
            lastScan = SystemClock.elapsedRealtime()
            CallRecordingIndex(folders.flatMap { scanFolder(it.toUri()) }.sortedBy { it.timestamp })
        }
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), CallRecordingIndex.EMPTY)

    /**
     * Reads the folders again, for the recordings made since (at most every few seconds)
     */
    fun refresh() {
        if (SystemClock.elapsedRealtime() - lastScan < MIN_REFRESH_INTERVAL_MS) return
        refreshes.value++
    }

    private fun scanFolder(treeUri: Uri): List<CallRecording> {
        val rootId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: IllegalArgumentException) {
            return emptyList()
        }
        val recordings = mutableListOf<CallRecording>()
        scanDocument(treeUri, rootId, depth = 0, into = recordings)
        return recordings
    }

    /**
     * Recorders can sort recordings into sub folders (by year, month…), so a few levels are read
     */
    private fun scanDocument(treeUri: Uri, documentId: String, depth: Int, into: MutableList<CallRecording>) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val entries = mutableListOf<Entry>()
        try {
            context.contentResolver.query(children, COLUMNS, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    entries += Entry(
                        id = cursor.getString(0) ?: continue,
                        name = cursor.getString(1) ?: continue,
                        mimeType = cursor.getString(2).orEmpty(),
                        lastModified = cursor.getLong(3)
                    )
                }
            }
        } catch (_: Exception) {
            // Folder gone or permission revoked
            return
        }

        val jsonIds = entries
            .filter { it.name.endsWith(".json", ignoreCase = true) }
            .associate { it.name.substringBeforeLast('.') to it.id }

        entries.forEach { entry ->
            when {
                entry.mimeType == DocumentsContract.Document.MIME_TYPE_DIR -> {
                    if (depth < MAX_DEPTH) scanDocument(treeUri, entry.id, depth + 1, into)
                }

                entry.isAudio() -> {
                    val baseName = entry.name.substringBeforeLast('.')
                    val parsed = RecordingFileName.parse(baseName)
                    // BCR's metadata file, when the name lacks what's needed
                    val metadata = if (parsed.timestamp == null || parsed.number == null) {
                        jsonIds[baseName]?.let { readMetadata(treeUri, it) }
                    } else {
                        null
                    }
                    val timestamp = parsed.timestamp ?: metadata?.timestamp
                    into += CallRecording(
                        uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.id),
                        fileName = entry.name,
                        mimeType = entry.mimeType.ifBlank { "audio/*" },
                        timestamp = timestamp ?: entry.lastModified,
                        isEndTime = timestamp == null,
                        number = parsed.number ?: metadata?.number,
                        direction = parsed.direction ?: metadata?.direction
                    )
                }
            }
        }
    }

    private fun readMetadata(treeUri: Uri, documentId: String): RecordingFileName? = try {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
        val text = context.contentResolver.openInputStream(uri)?.use { it.reader().readText() }
        text?.let {
            val json = JSONObject(it)
            val call = json.optJSONArray("calls")?.optJSONObject(0)
            RecordingFileName(
                timestamp = json.optLong("timestamp_unix_ms").takeIf { ms -> ms > 0 },
                direction = when (json.optString("direction")) {
                    "in" -> RecordingDirection.IN
                    "out" -> RecordingDirection.OUT
                    "conference" -> RecordingDirection.CONFERENCE
                    else -> null
                },
                number = call?.let { c ->
                    c.optString("phone_number_e164").ifBlank { c.optString("phone_number") }
                        .takeIf { n -> n.isNotBlank() && n != "null" }
                }
            )
        }
    } catch (_: Exception) {
        null
    }

    private class Entry(val id: String, val name: String, val mimeType: String, val lastModified: Long) {
        fun isAudio() = mimeType.startsWith("audio/") ||
                name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS
    }

    companion object {
        private const val MAX_DEPTH = 3
        private const val MIN_REFRESH_INTERVAL_MS = 3_000L
        private val AUDIO_EXTENSIONS = setOf("oga", "ogg", "opus", "m4a", "aac", "flac", "wav", "amr", "mp3", "3gp")
        private val COLUMNS = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        /**
         * "Recordings" for a folder of the internal storage, the provider's own id otherwise
         */
        fun folderLabel(treeUri: Uri): String {
            val id = try {
                DocumentsContract.getTreeDocumentId(treeUri)
            } catch (_: IllegalArgumentException) {
                return treeUri.toString()
            }
            return id.substringAfter(':').ifBlank { id }
        }
    }
}
