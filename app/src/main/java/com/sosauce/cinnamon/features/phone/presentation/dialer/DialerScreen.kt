@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.features.phone.presentation.dialer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.insert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastMap
import androidx.paging.compose.LazyPagingItems
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.app.navigation.Screen
import com.sosauce.cinnamon.core.ui.components.ScreenSelection
import com.sosauce.cinnamon.core.ui.components.buttons.LongClickButton
import com.sosauce.cinnamon.core.ui.components.items.CuteListItem
import com.sosauce.cinnamon.core.utils.LazyListKeys
import com.sosauce.cinnamon.core.utils.backspace
import com.sosauce.cinnamon.core.utils.rememberFocusRequester
import com.sosauce.cinnamon.features.contacts.domain.CuteContact
import com.sosauce.cinnamon.features.contacts.presentation.ContactListItem
import com.sosauce.cinnamon.features.contacts.presentation.ContactsListItem
import com.sosauce.cinnamon.features.contacts.presentation.components.FavoriteContact
import com.sosauce.cinnamon.features.contacts.presentation.components.dialogs.NumberPickerDialog
import com.sosauce.cinnamon.features.contacts.presentation.contactsList
import com.sosauce.cinnamon.features.incall.presentation.components.DisableSoftKeyboard
import com.sosauce.cinnamon.features.phone.domain.CallTrigger
import com.sosauce.nekobites.animations.AnimatedFab
import com.sosauce.nekobites.components.LoadingBox
import com.sosauce.nekobites.components.NoXFound

@Composable
fun SharedTransitionScope.DialerScreen(
    state: DialerState,
    contacts: LazyPagingItems<ContactsListItem>,
    textFieldState: TextFieldState,
    onNavigate: (Screen) -> Unit,
    onHandleDialerAction: (DialerAction) -> Unit,
    showTabs: Boolean
) {
    // The dialpad can be collapsed into its button, to see more of the list
    var expanded by remember { mutableStateOf(true) }
    val morph = remember { DialpadMorph() }
    LaunchedEffect(expanded) { morph.animateTo(expanded) }
    val isDialpadShown by remember { derivedStateOf { expanded || !morph.isCollapsed } }

    BackHandler(enabled = expanded) { expanded = false }
    val collapseOnScroll = rememberCollapseOnScroll { expanded = false }

    Scaffold(
        bottomBar = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    contentAlignment = Alignment.BottomEnd,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .padding(16.dp)
                            .then(morph.buttonModifier)
                    ) {
                        AnimatedFab(
                            onClick = { expanded = true },
                            icon = R.drawable.dialpad
                        )
                    }

                    if (isDialpadShown) {
                        DialpadPanel(
                            state = state,
                            textFieldState = textFieldState,
                            onHide = { expanded = false },
                            onHandleDialerAction = onHandleDialerAction,
                            modifier = morph.dialpadModifier,
                            // The tabs below handle the navigation bar
                            applyNavigationBarsPadding = !showTabs
                        )
                    }
                }

                // Switching tab doesn't need the dialpad out of the way. No search bar: the dialpad
                // is the search here.
                if (showTabs) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .navigationBarsPadding()
                            .fillMaxWidth(0.9f)
                    ) {
                        SharedTransitionLayout(modifier = Modifier.padding(8.dp)) {
                            ScreenSelection(
                                onNavigate = onNavigate,
                                dismiss = {}
                            )
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        DialerResults(
            state = state,
            contacts = contacts,
            textFieldState = textFieldState,
            contentPadding = paddingValues,
            onNavigate = onNavigate,
            onHandleDialerAction = onHandleDialerAction,
            modifier = Modifier.nestedScroll(collapseOnScroll)
        )
    }
}

/**
 * Number field, keys and call button
 *
 * @param onHide collapses the dialpad
 * @param applyNavigationBarsPadding false when something below it already handles them
 */
@Composable
fun DialpadPanel(
    state: DialerState,
    textFieldState: TextFieldState,
    onHide: () -> Unit,
    onHandleDialerAction: (DialerAction) -> Unit,
    modifier: Modifier = Modifier,
    applyNavigationBarsPadding: Boolean = true
) {
    val dialpadLayout = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("*", "0", "#")
    )
    val t9Map = mapOf(
        "2" to "ABC",
        "3" to "DEF",
        "4" to "GHI",
        "5" to "JKL",
        "6" to "MNO",
        "7" to "PQRS",
        "8" to "TUV",
        "9" to "WXYZ",
        "0" to "+"
    )
    val focusRequester = rememberFocusRequester()
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var fieldWidth by remember { mutableIntStateOf(0) }
    val baseStyle = MaterialTheme.typography.headlineMedium
    // Big centered number, shrunk only as much as needed to fit between the icons
    val numberStyle = remember(textFieldState.text, fieldWidth, baseStyle) {
        val available = fieldWidth - with(density) { NUMBER_FIELD_DECORATIONS.roundToPx() }
        val fullWidth = textMeasurer.measure(
            text = textFieldState.text.toString(),
            style = baseStyle.copy(fontSize = NUMBER_MAX_FONT_SIZE.sp),
            maxLines = 1
        ).size.width
        val scale = if (fullWidth <= available || available <= 0) 1f else available / fullWidth.toFloat()
        val fontSize = (NUMBER_MAX_FONT_SIZE * scale).coerceAtLeast(NUMBER_MIN_FONT_SIZE).sp
        baseStyle.copy(fontSize = fontSize, lineHeight = fontSize * 1.2f, textAlign = TextAlign.Center)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            )
            .then(if (applyNavigationBarsPadding) Modifier.navigationBarsPadding() else Modifier)
            // The list scrolls behind the dialpad: being a pointer input target makes touches that
            // miss a key (gaps, rounded corners) stop here instead of reaching the contacts below.
            // Nothing is consumed: that would cancel the keys' own taps.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent()
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DisableSoftKeyboard {
                TextField(
                    state = textFieldState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    shape = RoundedCornerShape(50.dp),
                    textStyle = numberStyle,
                    modifier = Modifier
                        .padding(10.dp)
                        .fillMaxWidth()
                        .onSizeChanged { fieldWidth = it.width }
                        .focusRequester(focusRequester),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.enter_number),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    leadingIcon = {
                        IconButton(
                            onClick = onHide,
                            shapes = IconButtonDefaults.shapes()
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.keyboard_down),
                                contentDescription = stringResource(R.string.hide_dialpad)
                            )
                        }
                    },
                    trailingIcon = {
                        // Tap deletes one digit, long press clears the whole number
                        val canDelete = textFieldState.text.isNotEmpty()
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(40.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    enabled = canDelete,
                                    role = Role.Button,
                                    onClick = { textFieldState.backspace() },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        textFieldState.clearText()
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.backspace),
                                contentDescription = stringResource(R.string.backspace),
                                tint = if (canDelete) LocalContentColor.current
                                else LocalContentColor.current.copy(alpha = 0.38f)
                            )
                        }
                    }
                )
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 5.dp)
            ) {
                dialpadLayout.fastForEach { rowKeys ->
                    Row(
                        modifier = Modifier
                            .padding(vertical = 5.dp)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        rowKeys.fastForEach { number ->
                            val letters = t9Map[number] ?: ""
                            val speedDialNumber = number.toIntOrNull()?.let { state.speedDials[it] }
                            val onLongClick = remember(speedDialNumber) {
                                when {
                                    letters == "+" -> {
                                        { textFieldState.edit { insert(selection.start, "+") } }
                                    }

                                    speedDialNumber != null -> {
                                        {
                                            if (textFieldState.text.isEmpty()) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onHandleDialerAction(DialerAction.CallNumber(speedDialNumber))
                                            } else {
                                                textFieldState.edit {
                                                    insert(textFieldState.text.length, number)
                                                }
                                            }
                                        }
                                    }

                                    else -> null
                                }
                            }

                            LongClickButton(
                                onClick = {
                                    textFieldState.edit {
                                        insert(textFieldState.text.length, number)
                                    }
                                },
                                onLongClick = onLongClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(64.dp),
                                contentPadding = ButtonDefaults.ContentPadding,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = contentColorFor(MaterialTheme.colorScheme.surfaceContainerHighest)
                                )
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = number,
                                        style = MaterialTheme.typography.headlineSmallEmphasized.copy(
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    )
                                    Text(
                                        text = letters,
                                        style = MaterialTheme.typography.labelSmallEmphasized.copy(
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                FilledIconButton(
                    onClick = { onHandleDialerAction(DialerAction.CallNumber(textFieldState.text.toString())) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .fillMaxWidth(0.5f)
                        .align(Alignment.CenterHorizontally)
                        .size(IconButtonDefaults.mediumContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide)),
                    enabled = textFieldState.text.isNotBlank()
                ) {
                    Icon(
                        painter = painterResource(R.drawable.call),
                        contentDescription = stringResource(R.string.call)
                    )
                }
            }
        }
    }
}

/**
 * Contacts matching the typed number (T9), or the suggested ones while nothing is typed
 */
@Composable
fun SharedTransitionScope.DialerResults(
    state: DialerState,
    contacts: LazyPagingItems<ContactsListItem>,
    textFieldState: TextFieldState,
    contentPadding: PaddingValues,
    onNavigate: (Screen) -> Unit,
    onHandleDialerAction: (DialerAction) -> Unit,
    modifier: Modifier = Modifier,
    showSuggestions: Boolean = true
) {
    var numberPickerContact by remember { mutableStateOf<CuteContact?>(null) }

    numberPickerContact?.let { contact ->
        NumberPickerDialog(
            callRecipient = contact.displayName,
            onDismissRequest = { numberPickerContact = null },
            onPickNumber = { number ->
                numberPickerContact = null
                onHandleDialerAction(DialerAction.CallNumber(number, CallTrigger.NUMBER_PICKER))
            },
            phoneNumbers = contact.phoneNumbers.fastMap { it.number }
        )
    }

    LoadingBox(
        isLoading = state.isLoading
    ) {
        LazyColumn(
            contentPadding = contentPadding,
            modifier = modifier.padding(horizontal = 10.dp)
        ) {
            val onContactClick: (CuteContact) -> Unit = { contact ->
                if (contact.phoneNumbers.size > 1) {
                    numberPickerContact = contact
                } else {
                    contact.phoneNumbers.firstOrNull()?.let {
                        onHandleDialerAction(DialerAction.CallNumber(it.number, CallTrigger.IMPLICIT))
                    }
                }
            }
            val onContactLongClick: (CuteContact) -> Unit = { contact ->
                onNavigate(Screen.ContactDetails(contact.id))
            }

            // Nothing typed: suggestions, like the Phone app, instead of the whole address book
            if (showSuggestions && textFieldState.text.isEmpty() && state.suggestions.isNotEmpty()) {
                item(LazyListKeys.SUGGESTIONS) {
                    Text(
                        text = stringResource(R.string.suggested),
                        style = MaterialTheme.typography.bodyLargeEmphasized.copy(
                            color = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                            .animateItem()
                    )
                }
                items(state.suggestions, key = { it.id }) { contact ->
                    ContactListItem(
                        modifier = Modifier.animateItem(),
                        contact = contact,
                        isSelected = false,
                        onClick = { onContactClick(contact) },
                        onLongClick = { onContactLongClick(contact) },
                        showNumber = true
                    )
                }
                return@LazyColumn
            }

            contactsList(
                favorites = state.favorites,
                contacts = contacts,
                emptyState = {
                    if (textFieldState.text.isEmpty()) {
                        NoXFound(
                            headlineText = R.string.no_contacts_found,
                            bodyText = R.string.no_contacts_found_desc,
                            icon = R.drawable.contacts
                        )
                    } else {
                        val number = textFieldState.text.toString()
                        CuteListItem(
                            modifier = Modifier.animateItem(),
                            backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
                            onClick = {
                                onNavigate(
                                    Screen.ContactEditor(
                                        rawContactId = null,
                                        prefilledNumber = number
                                    )
                                )
                            },
                            leadingContent = {
                                Box(
                                    modifier = Modifier
                                        .padding(start = 10.dp)
                                        .size(50.dp)
                                        .background(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = MaterialShapes.Cookie9Sided.toShape()
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.add),
                                        contentDescription = null,
                                        tint = contentColorFor(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                        ) {
                            Text(
                                text = stringResource(R.string.add_contact),
                                style = MaterialTheme.typography.bodyLargeEmphasized
                            )
                            Text(
                                text = number,
                                style = MaterialTheme.typography.bodyMediumEmphasized.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                },
                favoriteContactItem = { contact ->


                    FavoriteContact(
                        modifier = Modifier.animateItem(),
                        contact = contact,
                        isSelected = false,
                        onClick = { onContactClick(contact) },
                        onLongClick = { onContactLongClick(contact) },
                        showNumber = true
                    )
                }
            ) { contact ->
                ContactListItem(
                    modifier = Modifier.animateItem(),
                    contact = contact,
                    isSelected = false,
                    onClick = { onContactClick(contact) },
                    onLongClick = { onContactLongClick(contact) },
                    showNumber = true
                )
            }
        }
    }
}

// sp
private const val NUMBER_MAX_FONT_SIZE = 34f
private const val NUMBER_MIN_FONT_SIZE = 18f

// Leading and trailing icons (48dp each) plus the text field's horizontal padding
private val NUMBER_FIELD_DECORATIONS = 128.dp
