package com.sosauce.cinnamon.features.phone.presentation.dialer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.app.navigation.Screen
import com.sosauce.cinnamon.core.ui.components.dialogs.CallConfirmationDialog
import com.sosauce.cinnamon.core.ui.components.dialogs.SimPickerDialog
import com.sosauce.nekobites.animations.AnimatedFab
import com.sosauce.nekobites.helpers.ObserveAsEvents
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Button shown next to a main tab's own one (see MainSearchbar), when the tab has a [DialpadOverlay]
 */
val LocalDialpadButton = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/**
 * Lets a main tab open the dialpad from its button, on top of [content]: it grows out of the button
 * and shrinks back into it on back or when the list is scrolled, like in the Dialer tab
 */
@Composable
fun SharedTransitionScope.DialpadOverlay(
    onNavigate: (Screen) -> Unit,
    requestDefaultDialer: () -> Unit,
    content: @Composable () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val morph = remember { DialpadMorph(startExpanded = false) }
    LaunchedEffect(expanded) { morph.animateTo(expanded) }
    val isDialpadShown by remember { derivedStateOf { expanded || !morph.isCollapsed } }

    BackHandler(enabled = expanded) { expanded = false }
    val collapseOnScroll = rememberCollapseOnScroll { expanded = false }

    // The dialpad ends where the button row ends, right above the search bar and the tabs
    var screenBottom by remember { mutableFloatStateOf(0f) }
    val buttonBottom = morph.buttonBounds?.bottom
    val bottomGap = with(LocalDensity.current) {
        if (buttonBottom == null) 0.dp else (screenBottom - buttonBottom).coerceAtLeast(0f).toDp()
    }

    val button = remember(morph) {
        @Composable {
            Box(modifier = morph.buttonModifier) {
                AnimatedFab(
                    onClick = { expanded = true },
                    icon = R.drawable.dialpad
                )
            }
        }
    }

    CompositionLocalProvider(LocalDialpadButton provides button) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { screenBottom = it.boundsInRoot().bottom }
        ) {
            Box(modifier = Modifier.nestedScroll(collapseOnScroll)) { content() }

            // Only composed once opened: the tabs don't pay for a dialpad they may never show
            if (isDialpadShown) {
                OverlayDialer(
                    expanded = expanded,
                    bottomGap = bottomGap,
                    dialpadModifier = morph.dialpadModifier,
                    onHide = { expanded = false },
                    onNavigate = onNavigate,
                    requestDefaultDialer = requestDefaultDialer
                )
            }
        }
    }
}

@Composable
private fun SharedTransitionScope.OverlayDialer(
    expanded: Boolean,
    bottomGap: Dp,
    dialpadModifier: Modifier,
    onHide: () -> Unit,
    onNavigate: (Screen) -> Unit,
    requestDefaultDialer: () -> Unit
) {
    val viewModel = koinViewModel<DialerViewModel>(
        key = DIALPAD_OVERLAY_KEY,
        parameters = { parametersOf("") }
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    var dialpadHeight by remember { mutableIntStateOf(0) }

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            is DialerEvent.RequestDefaultDialer -> requestDefaultDialer()
        }
    }
    CallConfirmationDialog(viewModel.callConfirmation)
    val simPicker by viewModel.simPicker.collectAsStateWithLifecycle()
    simPicker?.let { picker ->
        SimPickerDialog(
            state = picker,
            onPickSim = { viewModel.handleDialerAction(DialerAction.PickSim(it)) },
            onDismissRequest = { viewModel.handleDialerAction(DialerAction.DismissSimPicker) }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Typing a number shows the matching contacts above the dialpad
        if (expanded && viewModel.textFieldState.text.isNotEmpty()) {
            // Same colors as a screen's (a Scaffold's), for the text to read like everywhere else
            Surface(
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomGap)
            ) {
                DialerResults(
                    state = state,
                    contacts = viewModel.contacts.collectAsLazyPagingItems(),
                    textFieldState = viewModel.textFieldState,
                    contentPadding = PaddingValues(
                        top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                        bottom = with(LocalDensity.current) { dialpadHeight.toDp() }
                    ),
                    onNavigate = onNavigate,
                    onHandleDialerAction = viewModel::handleDialerAction,
                    showSuggestions = false
                )
            }
        }

        DialpadPanel(
            state = state,
            textFieldState = viewModel.textFieldState,
            onHide = onHide,
            onHandleDialerAction = viewModel::handleDialerAction,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomGap)
                .onSizeChanged { dialpadHeight = it.height }
                .then(dialpadModifier),
            // The search bar and tabs below handle the navigation bar
            applyNavigationBarsPadding = false
        )
    }
}

private const val DIALPAD_OVERLAY_KEY = "dialpad_overlay"
