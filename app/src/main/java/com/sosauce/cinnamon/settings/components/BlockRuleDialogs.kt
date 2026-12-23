@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.telephony.blocking.BlockRule
import com.sosauce.cinnamon.core.telephony.blocking.COUNTRY_CALLING_CODES
import com.sosauce.cinnamon.core.ui.components.items.CuteListItem
import com.sosauce.cinnamon.core.ui.components.items.CuteListItemDefaults
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Adds a rule, or edits [editing] (which can then also be removed).
 */
@Composable
fun BlockRuleDialog(
    initialPrefix: String,
    editing: BlockRule?,
    onDismissRequest: () -> Unit,
    onSave: (BlockRule) -> Unit,
    onRemove: (BlockRule) -> Unit
) {
    var input by rememberSaveable { mutableStateOf(editing?.prefix ?: initialPrefix) }
    var calls by rememberSaveable { mutableStateOf(editing?.calls ?: true) }
    var sms by rememberSaveable { mutableStateOf(editing?.sms ?: true) }
    val prefix = BlockRule.normalizePrefix(input)

    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(
                painter = painterResource(R.drawable.block),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text(stringResource(if (editing == null) R.string.block_prefix else R.string.block)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.block_prefix_hint))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(stringResource(R.string.prefix)) },
                    singleLine = true,
                    readOnly = editing != null,
                    isError = input.isNotBlank() && prefix == null,
                    suffix = { Text("*") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                CheckRow(text = stringResource(R.string.calls), checked = calls, onCheckedChange = { calls = it })
                CheckRow(text = stringResource(R.string.block_sms), checked = sms, onCheckedChange = { sms = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = { prefix?.let { onSave(BlockRule(it, calls, sms)) } },
                enabled = prefix != null && (calls || sms),
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(if (editing == null) R.string.block else R.string.save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (editing != null) onRemove(editing) else onDismissRequest() },
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(if (editing != null) R.string.unblock else R.string.cancel))
            }
        }
    )
}

/**
 * Blocks every number starting like [number], picking with a slider how many of its digits count
 */
@Composable
fun BlockPrefixDialog(
    number: String,
    onDismissRequest: () -> Unit,
    onSave: (BlockRule) -> Unit
) {
    val bounds = remember(number) { prefixBounds(number) } ?: return
    var length by rememberSaveable(number) { mutableIntStateOf(bounds.default) }
    var calls by rememberSaveable { mutableStateOf(true) }
    var sms by rememberSaveable { mutableStateOf(true) }
    val prefix = bounds.full.take(length)
    val country = BlockRule(prefix, calls, sms).country

    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(
                painter = painterResource(R.drawable.block),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text(stringResource(R.string.block_prefix)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.block_prefix_length_hint))
                Text(
                    text = "$prefix*",
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                // The prefix is a country's whole calling code: every number from there
                country?.let {
                    Text(
                        text = "${it.flagEmoji()} ${it.countryName()}",
                        style = MaterialTheme.typography.bodyMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Slider(
                    value = length.toFloat(),
                    onValueChange = { length = it.roundToInt() },
                    valueRange = bounds.min.toFloat()..bounds.max.toFloat(),
                    steps = (bounds.max - bounds.min - 1).coerceAtLeast(0)
                )
                CheckRow(text = stringResource(R.string.calls), checked = calls, onCheckedChange = { calls = it })
                CheckRow(text = stringResource(R.string.block_sms), checked = sms, onCheckedChange = { sms = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(BlockRule(prefix, calls, sms)) },
                enabled = calls || sms,
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.block))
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

private class PrefixBounds(val full: String, val min: Int, val max: Int, val default: Int)

/**
 * From the shortest usable prefix of [number] to all of it but the last digit; by default the
 * country code and 3 more digits ("+39 331"), 4 digits for a national number
 */
private fun prefixBounds(number: String): PrefixBounds? {
    val full = BlockRule.normalizePrefix(number) ?: return null
    val min = 2 // "+3" or "05"
    val max = full.length - 1
    if (max < min) return null
    val default = if (full.startsWith("+")) {
        val code = COUNTRY_CALLING_CODES.values
            .map { "+$it" }
            .filter { full.startsWith(it) }
            .maxByOrNull { it.length }
        (code?.length ?: 3) + 3
    } else {
        4
    }
    return PrefixBounds(full, min, max, default.coerceIn(min, max))
}

@Composable
fun BlockNumberDialog(
    onDismissRequest: () -> Unit,
    onBlock: (String) -> Unit
) {
    var number by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(
                painter = painterResource(R.drawable.block),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text(stringResource(R.string.block_a_number)) },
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
                onClick = { onBlock(number.trim()) },
                enabled = number.any(Char::isDigit),
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.block))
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

@Composable
private fun CheckRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(text)
    }
}

/**
 * Picks a country, returning its ISO code.
 */
@Composable
fun CountryPickerDialog(
    onDismissRequest: () -> Unit,
    onPickCountry: (String) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val countries = remember {
        COUNTRY_CALLING_CODES.keys.sortedBy { it.countryName() }
    }
    val filtered = countries.filter { iso ->
        query.isBlank() ||
                iso.countryName().contains(query.trim(), ignoreCase = true) ||
                "+${COUNTRY_CALLING_CODES[iso]}".startsWith(query.trim())
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(
                painter = painterResource(R.drawable.public_globe),
                contentDescription = null
            )
        },
        title = { Text(stringResource(R.string.block_country)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_country)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    itemsIndexed(filtered, key = { _, iso -> iso }) { index, iso ->
                        CuteListItem(
                            onClick = { onPickCountry(iso) },
                            shape = CuteListItemDefaults.getItemShape(index, filtered.size),
                            backgroundColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            leadingContent = {
                                Text(
                                    text = iso.flagEmoji(),
                                    modifier = Modifier.padding(start = 10.dp)
                                )
                            },
                            trailingContent = {
                                Text(
                                    text = "+${COUNTRY_CALLING_CODES[iso]}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 10.dp)
                                )
                            }
                        ) {
                            Text(iso.countryName())
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismissRequest,
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

fun String.countryName(): String = Locale.Builder().setRegion(this).build().displayCountry

fun String.flagEmoji(): String = buildString {
    this@flagEmoji.uppercase(Locale.ROOT).forEach { appendCodePoint(0x1F1E6 + (it - 'A')) }
}
