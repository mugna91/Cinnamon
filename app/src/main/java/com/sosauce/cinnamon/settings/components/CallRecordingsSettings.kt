@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.settings.components

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.datastore.rememberCallRecordingFolders
import com.sosauce.cinnamon.features.phone.data.recordings.CallRecordingsRepository
import com.sosauce.nekobites.components.settings.SettingsClickable
import com.sosauce.nekobites.components.settings.SettingsEmptyState
import com.sosauce.nekobites.components.settings.SettingsGroup

/**
 * The folders BCR or ShizuCallRecorder save their recordings into, to listen to them from the call log
 * and the contacts. Each folder is read with the permission given when picking it.
 */
@Composable
fun CallRecordingsSettings() {
    val context = LocalContext.current
    var folders by rememberCallRecordingFolders()
    var pendingRemoval by remember { mutableStateOf<String?>(null) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            // Kept after a restart, otherwise the folder can only be read until then
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            folders = folders + uri.toString()
        } catch (_: SecurityException) {
        }
    }

    SettingsGroup(title = stringResource(R.string.call_recordings)) {
        if (folders.isEmpty()) {
            SettingsEmptyState(
                icon = R.drawable.graphic_eq,
                text = stringResource(R.string.no_recording_folders)
            )
        }
        folders.sorted().forEach { folder ->
            SettingsClickable(
                title = CallRecordingsRepository.folderLabel(folder.toUri()),
                icon = R.drawable.folder,
                onClick = { pendingRemoval = folder }
            )
        }
        SettingsClickable(
            title = stringResource(R.string.add_folder),
            icon = R.drawable.add,
            onClick = {
                // No file manager to pick with: nothing to do
                try {
                    folderPicker.launch(null)
                } catch (_: ActivityNotFoundException) {
                }
            }
        )
    }
    Text(
        text = stringResource(R.string.call_recordings_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
    )

    pendingRemoval?.let { folder ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.folder),
                    contentDescription = null
                )
            },
            title = { Text(stringResource(R.string.remove_recording_folder)) },
            text = { Text(CallRecordingsRepository.folderLabel(folder.toUri())) },
            confirmButton = {
                TextButton(
                    onClick = {
                        try {
                            context.contentResolver.releasePersistableUriPermission(
                                folder.toUri(),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        } catch (_: SecurityException) {
                        }
                        folders = folders - folder
                        pendingRemoval = null
                    },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(
                        text = stringResource(R.string.remove),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoval = null },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
