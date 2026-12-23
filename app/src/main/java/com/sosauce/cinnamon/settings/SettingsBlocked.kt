package com.sosauce.cinnamon.settings

import android.content.ActivityNotFoundException
import android.provider.BlockedNumberContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.telephony.blocking.BlockRule
import com.sosauce.cinnamon.core.telephony.blocking.COUNTRY_CALLING_CODES
import com.sosauce.cinnamon.core.ui.components.DefaultContactIcon
import com.sosauce.cinnamon.core.ui.components.dialogs.BlockUnblockDialog
import com.sosauce.cinnamon.core.utils.PermissionUtils
import com.sosauce.cinnamon.core.utils.beautifyNumber
import com.sosauce.cinnamon.settings.components.BlockNumberDialog
import com.sosauce.cinnamon.settings.components.BlockRuleDialog
import com.sosauce.cinnamon.settings.components.CountryPickerDialog
import com.sosauce.cinnamon.settings.components.countryName
import com.sosauce.cinnamon.settings.components.flagEmoji
import com.sosauce.nekobites.components.settings.SettingsClickable
import com.sosauce.nekobites.components.settings.SettingsDefaults
import com.sosauce.nekobites.components.settings.SettingsEmptyState
import com.sosauce.nekobites.components.settings.SettingsGroup
import com.sosauce.nekobites.components.settings.SettingsItem
import com.sosauce.nekobites.components.settings.SettingsRow
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingsBlocked() {
    val context = LocalContext.current
    val isDefaultSms by PermissionUtils.observeHasDefaultApp(PermissionUtils.SMS)
    val isDefaultDialer by PermissionUtils.observeHasDefaultApp(PermissionUtils.DIALER)
    val canUserBlock = remember { BlockedNumberContract.canCurrentUserBlockNumbers(context) }

    // Android only lets the default phone or SMS app read and change the blocked numbers
    if ((isDefaultSms || isDefaultDialer) && canUserBlock) {
        SettingsBlockedContent()
    } else {
        SettingsGroup(title = stringResource(R.string.call_blocking)) {
            SettingsEmptyState(
                icon = R.drawable.block,
                text = stringResource(R.string.call_blocking_unavailable)
            )
        }
    }
}

@Composable
private fun SettingsBlockedContent() {

    val viewModel = koinViewModel<BlockedViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val blockRules by viewModel.blockRules.collectAsStateWithLifecycle()
    var pendingUnblock by remember { mutableStateOf<PendingUnblock?>(null) }
    // Prefix being added ("" for a new one, "+44" from the country picker) or rule being edited
    var newRulePrefix by remember { mutableStateOf<String?>(null) }
    var editingRule by remember { mutableStateOf<BlockRule?>(null) }
    var showCountryPicker by remember { mutableStateOf(false) }
    var showBlockNumber by remember { mutableStateOf(false) }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        uri?.let(viewModel::blockContact)
    }

    if (showBlockNumber) {
        BlockNumberDialog(
            onDismissRequest = { showBlockNumber = false },
            onBlock = {
                viewModel.blockNumber(it)
                showBlockNumber = false
            }
        )
    }

    if (newRulePrefix != null || editingRule != null) {
        BlockRuleDialog(
            initialPrefix = newRulePrefix.orEmpty(),
            editing = editingRule,
            onDismissRequest = {
                newRulePrefix = null
                editingRule = null
            },
            onSave = {
                viewModel.saveBlockRule(it)
                newRulePrefix = null
                editingRule = null
            },
            onRemove = {
                viewModel.removeBlockRule(it)
                editingRule = null
            }
        )
    }

    if (showCountryPicker) {
        CountryPickerDialog(
            onDismissRequest = { showCountryPicker = false },
            onPickCountry = { iso ->
                showCountryPicker = false
                newRulePrefix = "+${COUNTRY_CALLING_CODES[iso]}"
            }
        )
    }

    pendingUnblock?.let { pending ->
        BlockUnblockDialog(
            displayName = pending.displayName,
            isBlocked = true,
            onDismissRequest = { pendingUnblock = null },
            onConfirm = {
                viewModel.unblock(pending.values)
                pendingUnblock = null
            }
        )
    }

    val blocked = state ?: return
    // Android's blocked list always blocks both calls and SMS
    val blocksBoth = listOf(stringResource(R.string.calls), stringResource(R.string.block_sms)).joinToString(" · ")

    SettingsGroup(title = stringResource(R.string.blocked_contacts)) {
        if (blocked.contacts.isEmpty()) {
            SettingsEmptyState(
                icon = R.drawable.person_filled,
                text = stringResource(R.string.no_blocked_contacts)
            )
        }
        blocked.contacts.fastForEach { contact ->
            SettingsItem(
                onClick = { pendingUnblock = PendingUnblock(contact.displayName, contact.blockedValues) }
            ) {
                SettingsRow(
                    title = {
                        Text(
                            text = contact.displayName,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    description = {
                        Text(
                            text = "$blocksBoth · " + contact.blockedValues.joinToString { it.toDisplayValue() },
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    icon = {
                        DefaultContactIcon(
                            firstLetter = contact.displayName.firstOrNull(),
                            contactPfp = contact.thumbnail,
                            size = SettingsDefaults.IconBadgeSize
                        )
                    }
                )
            }
        }
        SettingsClickable(
            title = stringResource(R.string.block_a_contact),
            icon = R.drawable.add,
            onClick = {
                // No contacts app to pick from: nothing to do
                try {
                    contactPicker.launch(null)
                } catch (_: ActivityNotFoundException) {
                }
            }
        )
    }
    BlockedNote(stringResource(R.string.blocked_contacts_note))

    SettingsGroup(title = stringResource(R.string.blocked_numbers)) {
        if (blocked.others.isEmpty()) {
            SettingsEmptyState(
                icon = R.drawable.block,
                text = stringResource(R.string.no_blocked_numbers)
            )
        }
        blocked.others.fastForEach { value ->
            val displayValue = value.toDisplayValue()
            SettingsClickable(
                title = displayValue,
                description = blocksBoth.takeUnless { value.isEmail() },
                icon = if (value.isEmail()) R.drawable.email else R.drawable.phone,
                onClick = { pendingUnblock = PendingUnblock(displayValue, listOf(value)) }
            )
        }
        SettingsClickable(
            title = stringResource(R.string.block_a_number),
            icon = R.drawable.add,
            onClick = { showBlockNumber = true }
        )
    }
    BlockedNote(stringResource(R.string.blocked_numbers_note))

    SettingsGroup(title = stringResource(R.string.blocked_prefixes)) {
        if (blockRules.isEmpty()) {
            SettingsEmptyState(
                icon = R.drawable.public_globe,
                text = stringResource(R.string.no_blocked_prefixes)
            )
        }
        blockRules.fastForEach { rule ->
            val country = rule.country
            SettingsClickable(
                title = country?.let { "${it.flagEmoji()} ${it.countryName()} (${rule.prefix})" } ?: "${rule.prefix}*",
                description = listOfNotNull(
                    stringResource(R.string.calls).takeIf { rule.calls },
                    stringResource(R.string.block_sms).takeIf { rule.sms }
                ).joinToString(" · "),
                icon = if (country != null) R.drawable.public_globe else R.drawable.dialpad,
                onClick = { editingRule = rule }
            )
        }
        SettingsClickable(
            title = stringResource(R.string.block_prefix),
            icon = R.drawable.add,
            onClick = { newRulePrefix = "" }
        )
        SettingsClickable(
            title = stringResource(R.string.block_country),
            icon = R.drawable.public_globe,
            onClick = { showCountryPicker = true }
        )
    }
    BlockedNote(stringResource(R.string.blocked_prefixes_note))
}

private data class PendingUnblock(
    val displayName: String,
    val values: List<String>
)

private fun String.isEmail() = '@' in this

private fun String.toDisplayValue() = if (isEmail()) this else beautifyNumber()

/** Explains under a group what it blocks and how */
@Composable
private fun BlockedNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
    )
}
