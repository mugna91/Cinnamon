@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.settings.components

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.utils.beautifyNumber
import com.sosauce.cinnamon.features.phone.data.repository.HiddenCallEntry
import com.sosauce.cinnamon.settings.HiddenCallsViewModel
import com.sosauce.nekobites.components.settings.SettingsClickable
import com.sosauce.nekobites.components.settings.SettingsEmptyState
import com.sosauce.nekobites.components.settings.SettingsGroup
import org.koin.androidx.compose.koinViewModel

/**
 * Numbers and contacts whose calls the call log hides; shown again, their calls come back
 */
@Composable
fun HiddenCallsSettings() {
    val viewModel = koinViewModel<HiddenCallsViewModel>()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var showHideNumber by remember { mutableStateOf(false) }
    var pendingShow by remember { mutableStateOf<HiddenCallEntry?>(null) }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        uri?.let(viewModel::hideContact)
    }

    SettingsGroup(title = stringResource(R.string.hidden_calls)) {
        if (entries.isEmpty()) {
            SettingsEmptyState(
                icon = R.drawable.visibility_off,
                text = stringResource(R.string.no_hidden_calls)
            )
        }
        entries.forEach { entry ->
            SettingsClickable(
                title = if (entry.isContact) entry.label else entry.label.beautifyNumber(),
                icon = if (entry.isContact) R.drawable.contact else R.drawable.dialpad,
                onClick = { pendingShow = entry }
            )
        }
        SettingsClickable(
            title = stringResource(R.string.hide_a_contact),
            icon = R.drawable.add_contact,
            onClick = {
                try {
                    contactPicker.launch(null)
                } catch (_: ActivityNotFoundException) {
                }
            }
        )
        SettingsClickable(
            title = stringResource(R.string.hide_a_number),
            icon = R.drawable.add,
            onClick = { showHideNumber = true }
        )
    }
    Text(
        text = stringResource(R.string.hidden_calls_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
    )

    if (showHideNumber) {
        HideNumberDialog(
            onDismissRequest = { showHideNumber = false },
            onHide = {
                viewModel.hideNumber(it)
                showHideNumber = false
            }
        )
    }

    pendingShow?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingShow = null },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.visibility_off),
                    contentDescription = null
                )
            },
            title = { Text(stringResource(R.string.show_hidden_calls)) },
            text = {
                Text(
                    stringResource(
                        R.string.show_hidden_calls_desc,
                        if (entry.isContact) entry.label else entry.label.beautifyNumber()
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.show(entry)
                        pendingShow = null
                    },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.show_again))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingShow = null },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun HideNumberDialog(
    onDismissRequest: () -> Unit,
    onHide: (String) -> Unit
) {
    var number by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(
                painter = painterResource(R.drawable.visibility_off),
                contentDescription = null
            )
        },
        title = { Text(stringResource(R.string.hide_a_number)) },
        text = {
            OutlinedTextField(
                value = number,
                onValueChange = { number = it },
                placeholder = { Text(stringResource(R.string.enter_number)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onHide(number.trim()) },
                enabled = number.any(Char::isDigit),
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.hide))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
