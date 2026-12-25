@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.features.contacts.presentation.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.telephony.whatsapp.WhatsAppAction
import com.sosauce.cinnamon.core.telephony.whatsapp.WhatsAppNumber
import com.sosauce.cinnamon.core.telephony.whatsapp.openWhatsApp
import com.sosauce.cinnamon.core.ui.components.items.CuteListItem
import com.sosauce.cinnamon.core.ui.components.items.CuteListItemDefaults
import com.sosauce.cinnamon.core.ui.components.text.HeaderText
import com.sosauce.cinnamon.core.utils.beautifyNumber

/**
 * The contact's numbers on WhatsApp, each with a message, a voice call and a video call
 */
@Composable
fun WhatsAppSection(numbers: List<WhatsAppNumber>) {
    val context = LocalContext.current
    Column {
        HeaderText(stringResource(R.string.whatsapp))
        numbers.forEachIndexed { index, whatsAppNumber ->
            CuteListItem(
                onClick = { context.openWhatsApp(whatsAppNumber, WhatsAppAction.MESSAGE) },
                shape = CuteListItemDefaults.getItemShape(index, numbers.size),
                backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
                leadingContent = {
                    Icon(
                        painter = painterResource(R.drawable.message_rounded),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                },
                trailingContent = {
                    WhatsAppActions(
                        whatsAppNumber = whatsAppNumber,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            ) {
                Text(
                    text = whatsAppNumber.number.beautifyNumber(),
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
                Text(
                    text = whatsAppNumber.appName(),
                    style = MaterialTheme.typography.bodyMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WhatsAppActions(
    whatsAppNumber: WhatsAppNumber,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Row(modifier = modifier) {
        WHATSAPP_ACTIONS.forEach { (action, icon, label) ->
            if (action in whatsAppNumber.dataIds) {
                FilledTonalIconButton(
                    onClick = { context.openWhatsApp(whatsAppNumber, action) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        painter = painterResource(icon),
                        contentDescription = stringResource(label),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Message, voice call or video call on WhatsApp, for a call of the call log
 */
@Composable
fun WhatsAppDialog(
    name: String,
    numbers: List<WhatsAppNumber>,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(R.string.whatsapp_with, name)) },
        text = {
            Column {
                numbers.forEach { whatsAppNumber ->
                    if (numbers.size > 1) {
                        Text(
                            text = "${whatsAppNumber.number.beautifyNumber()} · ${whatsAppNumber.appName()}",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                    }
                    WHATSAPP_ACTIONS.forEach { (action, icon, label) ->
                        if (action in whatsAppNumber.dataIds) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        context.openWhatsApp(whatsAppNumber, action)
                                        onDismissRequest()
                                    }
                                    .padding(vertical = 12.dp)
                            ) {
                                Icon(
                                    painter = painterResource(icon),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(label),
                                    style = MaterialTheme.typography.bodyLargeEmphasized,
                                    modifier = Modifier.padding(start = 16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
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
private fun WhatsAppNumber.appName(): String =
    stringResource(if (isBusiness) R.string.whatsapp_business else R.string.whatsapp)

private data class WhatsAppActionItem(
    val action: WhatsAppAction,
    @param:DrawableRes val icon: Int,
    @param:StringRes val label: Int
)

private val WHATSAPP_ACTIONS = listOf(
    WhatsAppActionItem(WhatsAppAction.MESSAGE, R.drawable.message_rounded, R.string.whatsapp_message),
    WhatsAppActionItem(WhatsAppAction.VOICE_CALL, R.drawable.call, R.string.whatsapp_voice_call),
    WhatsAppActionItem(WhatsAppAction.VIDEO_CALL, R.drawable.videocam, R.string.whatsapp_video_call)
)
