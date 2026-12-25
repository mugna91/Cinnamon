@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.sosauce.cinnamon.features.contacts.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import coil3.compose.AsyncImage
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.skydoves.cloudy.cloudy
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.app.navigation.Screen
import com.sosauce.cinnamon.core.telephony.whatsapp.WhatsAppNumber
import com.sosauce.cinnamon.core.ui.components.DefaultContactIcon
import com.sosauce.cinnamon.core.ui.components.buttons.CuteNavigationButtonSurface
import com.sosauce.cinnamon.core.ui.components.dialogs.BlockUnblockDialog
import com.sosauce.cinnamon.core.ui.components.items.CuteListItem
import com.sosauce.cinnamon.core.ui.components.items.CuteListItemDefaults
import com.sosauce.cinnamon.core.ui.components.text.HeaderText
import com.sosauce.cinnamon.core.utils.SharedTransitionKeys
import com.sosauce.cinnamon.core.utils.beautifyNumber
import com.sosauce.cinnamon.features.contacts.presentation.components.ContactActionsRow
import com.sosauce.cinnamon.features.contacts.presentation.components.ContactInfos
import com.sosauce.cinnamon.features.contacts.presentation.components.WhatsAppSection
import com.sosauce.cinnamon.features.contacts.presentation.components.dialogs.AccountPickerDialog
import com.sosauce.cinnamon.features.contacts.presentation.components.dialogs.DeleteContactDialog
import com.sosauce.cinnamon.features.phone.data.recordings.CallRecording
import com.sosauce.cinnamon.features.phone.presentation.recordings.CallRecordingSheet
import com.sosauce.cinnamon.features.phone.presentation.recordings.recordingDescription
import com.sosauce.nekobites.components.LoadingBox
import kotlinx.coroutines.launch

@Composable
fun SharedTransitionScope.ContactDetailsScreen(
    state: ContactDetailsState,
    onNavigateBack: () -> Unit,
    onNavigate: (Screen) -> Unit,
    onHandleContactDetailsAction: (ContactDetailsAction) -> Unit,
    recordings: List<CallRecording> = emptyList(),
    whatsAppNumbers: List<WhatsAppNumber> = emptyList()
) {

    var playingRecording by remember { mutableStateOf<CallRecording?>(null) }
    playingRecording?.let { recording ->
        CallRecordingSheet(
            recording = recording,
            title = state.contact.displayName,
            onDismissRequest = { playingRecording = null }
        )
    }
    var showBlockDialog by remember { mutableStateOf(false) }
    var showSimulateCall by remember { mutableStateOf(false) }
    if (showSimulateCall) {
        SimulateCallDialog(
            name = state.contact.displayName,
            onPick = { delaySeconds ->
                showSimulateCall = false
                onHandleContactDetailsAction(ContactDetailsAction.SimulateCall(delaySeconds))
            },
            onDismissRequest = { showSimulateCall = false }
        )
    }
    var blockEmailsToo by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    var playFavoriteAnimation by remember { mutableStateOf(false) }
    var showAccountPicker by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shortcutBackground = MaterialTheme.colorScheme.primary.toArgb()
    val shortcutForeground = MaterialTheme.colorScheme.onPrimary.toArgb()

    if (showDeleteDialog) {
        DeleteContactDialog(
            displayName = state.contact.displayName,
            onDismissRequest = { showDeleteDialog = false },
            onDelete = {
                onHandleContactDetailsAction(ContactDetailsAction.DeleteContact)
                showDeleteDialog = false
            }
        )
    }

    if (showAccountPicker) {
        AccountPickerDialog(
            rawContacts = state.rawContacts,
            onDismissRequest = { showAccountPicker = false },
            onPickRawContact = { rawContactId ->
                showAccountPicker = false
                onNavigate(Screen.ContactEditor(rawContactId = rawContactId))
            }
        )
    }


    if (showBlockDialog) {
        BlockUnblockDialog(
            displayName = state.contact.displayName,
            isBlocked = false,
            onDismissRequest = {
                showBlockDialog = false
                blockEmailsToo = false
            },
            onConfirm = {
                onHandleContactDetailsAction(
                    ContactDetailsAction.BlockContact(blockEmailsToo)
                )
                showBlockDialog = false
                blockEmailsToo = false
            },
            confirmationText = stringResource(
                R.string.block_contact_u_sure,
                state.contact.displayName
            ),
            additionalContent = {
                val corners by animateDpAsState(if (blockEmailsToo) 50.dp else 12.dp)
                val color by animateColorAsState(
                    if (blockEmailsToo) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                )

                Button(
                    onClick = { blockEmailsToo = !blockEmailsToo },
                    modifier = Modifier.align(Alignment.End),
                    shape = RoundedCornerShape(corners),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = color,
                        contentColor = contentColorFor(color)
                    )
                ) {
                    AnimatedVisibility(
                        visible = blockEmailsToo,
                        modifier = Modifier.padding(end = 5.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.check),
                            contentDescription = null
                        )
                    }
                    Text(stringResource(R.string.block_emails))
                }
            }
        )
    }
    AnimatedVisibility(
        visible = playFavoriteAnimation,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.zIndex(999f)
    ) {
        val raw = if (state.contact.isFavorite) R.raw.heart else R.raw.broken_heart

        val composition by rememberLottieComposition(
            LottieCompositionSpec.RawRes(raw)
        )
        val progress by animateLottieCompositionAsState(
            composition = composition
        )

        Box(
            modifier = Modifier
                .fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            LottieAnimation(
                composition = composition,
                progress = { progress },
                modifier = Modifier.size(120.dp)
            )
        }

        LaunchedEffect(progress) {
            if (progress == 1f) playFavoriteAnimation = false
        }
    }


    LoadingBox(
        isLoading = state.isLoading
    ) {
        Scaffold(
            bottomBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 15.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CuteNavigationButtonSurface(onNavigateUp = onNavigateBack)
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row {
                            IconButton(
                                onClick = {
                                    if (state.rawContacts.size > 1) {
                                        showAccountPicker = true
                                    } else {
                                        onNavigate(
                                            Screen.ContactEditor(
                                                rawContactId = state.rawContacts.firstOrNull()?.id
                                            )
                                        )
                                    }
                                },
                                shapes = IconButtonDefaults.shapes()
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.edit_filled),
                                    contentDescription = stringResource(R.string.edit_contact)
                                )
                            }
                        }
                    }
                }
            }
        ) { pv ->
            val posterHeight = 280.dp
            val iconSize = 170.dp
            val cardOverlap = 25.dp
            val seamY = posterHeight - cardOverlap
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .verticalScroll(scrollState)
                    .padding(PaddingValues(bottom = pv.calculateBottomPadding()))
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(posterHeight + 20.dp) // keep the 20.dp pls
                            .align(Alignment.TopCenter)
                            .sharedElement(
                                sharedContentState = rememberSharedContentState(SharedTransitionKeys.CONTACT_POSTER),
                                animatedVisibilityScope = LocalNavAnimatedContentScope.current
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                        )
                        AsyncImage(
                            model = state.settings.poster,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .cloudy(5),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(top = seamY)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .padding(top = iconSize / 2 + 12.dp)
                                .padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = state.contact.displayName,
                                modifier = Modifier
                                    .sharedBounds(
                                        sharedContentState = rememberSharedContentState(
                                            SharedTransitionKeys.CONTACT_NAME + state.contact.id
                                        ),
                                        animatedVisibilityScope = LocalNavAnimatedContentScope.current
                                    )
                                    .basicMarquee(),
                                style = MaterialTheme.typography.headlineLargeEmphasized
                            )
                            if (state.details.company != null || state.labels.isNotEmpty()) {
                                Spacer(Modifier.height(5.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically
                                ) {
                                    state.details.company?.let { company ->
                                        DetailsChip(
                                            icon = R.drawable.company,
                                            text = company
                                        )
                                    }
                                    state.labels.forEach { label ->
                                        DetailsChip(
                                            icon = R.drawable.label,
                                            text = label
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(15.dp))
                            ContactActionsRow(
                                state = state,
                                onNavigate = onNavigate,
                                onHandleContactDetailsAction = onHandleContactDetailsAction,
                                onPlayFavoriteAnimation = { playFavoriteAnimation = true }
                            )
                            Spacer(Modifier.height(25.dp))
                            ContactInfos(
                                state = state,
                                onHandleContactDetailsAction = onHandleContactDetailsAction,
                                onNavigate = onNavigate
                            )
                            if (whatsAppNumbers.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                WhatsAppSection(numbers = whatsAppNumbers)
                            }
                            if (recordings.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                ContactRecordings(
                                    recordings = recordings,
                                    onPlay = { playingRecording = it }
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Column {
                                ContactSettingItem(
                                    icon = R.drawable.share,
                                    text = R.string.share_contact,
                                    shape = CuteListItemDefaults.getItemShape(0, 6),
                                    onClick = { onHandleContactDetailsAction(ContactDetailsAction.ShareContact) }
                                )
                                ContactSettingItem(
                                    icon = R.drawable.add_to_home_screen,
                                    text = R.string.add_to_home_screen,
                                    shape = CuteListItemDefaults.getItemShape(1, 6),
                                    onClick = {
                                        scope.launch {
                                            val pinned = pinContactShortcut(
                                                context = context,
                                                contact = state.contact,
                                                photo = state.details.photo,
                                                background = shortcutBackground,
                                                foreground = shortcutForeground
                                            )
                                            if (!pinned) {
                                                Toast.makeText(context, R.string.pin_shortcut_unsupported, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                                val haptics = LocalHapticFeedback.current
                                ContactSettingItem(
                                    icon = R.drawable.call,
                                    text = R.string.simulate_call,
                                    shape = CuteListItemDefaults.getItemShape(2, 6),
                                    onClick = { showSimulateCall = true }
                                )
                                CuteListItem(
                                    onClick = {
                                        onHandleContactDetailsAction(
                                            ContactDetailsAction.SetSendToVoicemail(!state.details.sendToVoicemail)
                                        )
                                    },
                                    shape = CuteListItemDefaults.getItemShape(3, 6),
                                    backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
                                    leadingContent = {
                                        Icon(
                                            painter = painterResource(R.drawable.voicemail),
                                            contentDescription = null,
                                            modifier = Modifier.padding(start = 10.dp)
                                        )
                                    },
                                    trailingContent = {
                                        Switch(
                                            checked = state.details.sendToVoicemail,
                                            onCheckedChange = {
                                                haptics.performHapticFeedback(
                                                    if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff
                                                )
                                                onHandleContactDetailsAction(ContactDetailsAction.SetSendToVoicemail(it))
                                            },
                                            modifier = Modifier.padding(end = 10.dp)
                                        )
                                    }
                                ) {
                                    Text(stringResource(R.string.send_to_voicemail))
                                }
                                ContactSettingItem(
                                    icon = R.drawable.block,
                                    text = R.string.block,
                                    shape = CuteListItemDefaults.getItemShape(4, 6),
                                    tint = MaterialTheme.colorScheme.error,
                                    onClick = { showBlockDialog = true }
                                )
                                ContactSettingItem(
                                    icon = R.drawable.delete,
                                    text = R.string.delete,
                                    shape = CuteListItemDefaults.getItemShape(5, 6),
                                    tint = MaterialTheme.colorScheme.error,
                                    onClick = { showDeleteDialog = true }
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = seamY - iconSize / 2)
                    ) {
                        DefaultContactIcon(
                            firstLetter = state.contact.displayName.firstOrNull(),
                            modifier = Modifier
                                .sharedElement(
                                    sharedContentState = rememberSharedContentState(
                                        SharedTransitionKeys.CONTACT_PFP
                                    ),
                                    animatedVisibilityScope = LocalNavAnimatedContentScope.current
                                ),
                            size = iconSize,
                            contactPfp = state.details.photo,
                            shape = MaterialShapes.Cookie9Sided.toShape()
                        )

                    }

                }

            }

            // Once the name scrolls away it moves to a bar at the top
            val density = LocalDensity.current
            val showTopName by remember(density) {
                derivedStateOf {
                    scrollState.value > with(density) { (seamY + iconSize / 2 + 32.dp).toPx() }
                }
            }
            AnimatedVisibility(
                visible = showTopName,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.contact.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 14.dp)
                            .basicMarquee()
                    )
                }
            }
        }
    }


}

/**
 * The recordings of calls with the contact, the latest ones first, all of them on request
 */
@Composable
private fun ContactRecordings(
    recordings: List<CallRecording>,
    onPlay: (CallRecording) -> Unit
) {
    val context = LocalContext.current
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = if (showAll) recordings else recordings.take(RECORDINGS_SHOWN)
    val hasMore = recordings.size > shown.size
    val count = shown.size + if (hasMore) 1 else 0

    Column {
        HeaderText(stringResource(R.string.call_recordings))
        shown.forEachIndexed { index, recording ->
            CuteListItem(
                onClick = { onPlay(recording) },
                shape = CuteListItemDefaults.getItemShape(index, count),
                backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
                leadingContent = {
                    Icon(
                        painter = painterResource(R.drawable.graphic_eq),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                },
                trailingContent = {
                    Icon(
                        painter = painterResource(R.drawable.play),
                        contentDescription = stringResource(R.string.listen_recording),
                        modifier = Modifier.padding(end = 10.dp)
                    )
                }
            ) {
                Text(
                    text = recordingDescription(context, recording),
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
                recording.number?.let { number ->
                    Text(
                        text = number.beautifyNumber(),
                        style = MaterialTheme.typography.bodyMediumEmphasized.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
        if (hasMore) {
            CuteListItem(
                onClick = { showAll = true },
                shape = CuteListItemDefaults.getItemShape(count - 1, count),
                backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
                leadingContent = {
                    Icon(
                        painter = painterResource(R.drawable.call_log),
                        contentDescription = null,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                }
            ) {
                Text(stringResource(R.string.show_all_recordings, recordings.size))
            }
        }
    }
}

private const val RECORDINGS_SHOWN = 3

/**
 * When the simulated call from the contact rings
 */
@Composable
private fun SimulateCallDialog(
    name: String,
    onPick: (delaySeconds: Int) -> Unit,
    onDismissRequest: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(
                painter = painterResource(R.drawable.call),
                contentDescription = null
            )
        },
        title = { Text(stringResource(R.string.simulate_call)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.simulate_call_desc, name),
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                SIMULATED_CALL_DELAYS.forEach { (seconds, label) ->
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.bodyLargeEmphasized,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(seconds) }
                            .padding(vertical = 12.dp)
                    )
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

private val SIMULATED_CALL_DELAYS = listOf(
    0 to R.string.ring_now,
    10 to R.string.ring_in_10_seconds,
    30 to R.string.ring_in_30_seconds,
    60 to R.string.ring_in_1_minute,
    300 to R.string.ring_in_5_minutes
)

@Composable
private fun ContactSettingItem(
    @DrawableRes icon: Int,
    @StringRes text: Int,
    shape: Shape,
    tint: Color = LocalContentColor.current,
    onClick: () -> Unit
) {
    CuteListItem(
        onClick = onClick,
        shape = shape,
        backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
        leadingContent = {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
    ) {
        Text(
            text = stringResource(text),
            color = tint
        )
    }
}

@Composable
private fun DetailsChip(
    @DrawableRes icon: Int,
    text: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .background(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = CircleShape
            )
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMediumEmphasized.copy(
                color = MaterialTheme.colorScheme.onSecondaryContainer
            ),
            maxLines = 1,
            modifier = Modifier.basicMarquee()
        )
    }
}
