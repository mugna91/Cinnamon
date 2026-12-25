@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.features.contacts.presentation.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
 * The contact's numbers on WhatsApp, each opening its chat
 */
@Composable
fun WhatsAppSection(numbers: List<WhatsAppNumber>) {
    val context = LocalContext.current
    val green = whatsAppGreen()
    Column {
        HeaderText(
            text = stringResource(R.string.whatsapp),
            color = green
        )
        numbers.forEachIndexed { index, whatsAppNumber ->
            CuteListItem(
                onClick = { context.openWhatsApp(whatsAppNumber, WhatsAppAction.MESSAGE) },
                shape = CuteListItemDefaults.getItemShape(index, numbers.size),
                backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
                leadingContent = {
                    Icon(
                        painter = painterResource(R.drawable.message_rounded),
                        contentDescription = null,
                        tint = green,
                        modifier = Modifier.padding(start = 10.dp)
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

/**
 * WhatsApp's green whatever the theme, darker on light backgrounds to stay readable
 */
@Composable
fun whatsAppGreen(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) WHATSAPP_GREEN_DARK_THEME else WHATSAPP_GREEN_LIGHT_THEME

private val WHATSAPP_GREEN_DARK_THEME = Color(0xFF25D366)
private val WHATSAPP_GREEN_LIGHT_THEME = Color(0xFF1A9E4B)

@Composable
private fun WhatsAppNumber.appName(): String =
    stringResource(if (isBusiness) R.string.whatsapp_business else R.string.whatsapp)
