package com.sosauce.cinnamon.features.incall.fake

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.telecom.CallAudioState
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.ui.CinnamonTheme
import com.sosauce.cinnamon.core.utils.beautifyNumber
import com.sosauce.cinnamon.features.incall.AudioRoute
import com.sosauce.cinnamon.features.incall.presentation.CallAction
import com.sosauce.cinnamon.features.incall.presentation.CallScreen
import com.sosauce.cinnamon.features.incall.presentation.CallUiState
import com.sosauce.cinnamon.features.incall.presentation.CallingState
import kotlinx.coroutines.delay

/**
 * The call screen of a simulated call, the same as a real call's, which only pretends: answering
 * starts the timer, the buttons change what they show, hanging up closes it
 */
class FakeCallActivity : ComponentActivity() {

    private var answerRequests by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        enableEdgeToEdge()

        val caller = FakeCalls.callerOf(intent)
        if (caller == null) {
            finish()
            return
        }
        if (intent.getBooleanExtra(FakeCalls.EXTRA_ANSWER, false)) answerRequests++

        setContent {
            val earpiece = AudioRoute(stringResource(R.string.phone), CallAudioState.ROUTE_EARPIECE)
            val speaker = AudioRoute(stringResource(R.string.speaker), CallAudioState.ROUTE_SPEAKER)
            var answeredAt by rememberSaveable { mutableStateOf(0L) }
            var muted by rememberSaveable { mutableStateOf(false) }
            var holding by rememberSaveable { mutableStateOf(false) }
            var onSpeaker by rememberSaveable { mutableStateOf(false) }
            var elapsed by rememberSaveable { mutableStateOf(0L) }
            val scratchpad = rememberTextFieldState()

            fun answer() {
                if (answeredAt == 0L) answeredAt = SystemClock.elapsedRealtime()
                FakeCalls.stopRinging(this)
            }

            fun hangUp() {
                FakeCalls.stopRinging(this)
                finishAndRemoveTask()
            }

            LaunchedEffect(answerRequests) { if (answerRequests > 0) answer() }

            // Unanswered, it stops ringing like a missed call
            LaunchedEffect(answeredAt) {
                if (answeredAt == 0L) {
                    delay(RING_TIMEOUT_MILLIS)
                    hangUp()
                } else {
                    while (true) {
                        elapsed = (SystemClock.elapsedRealtime() - answeredAt) / 1000
                        delay(1000)
                    }
                }
            }

            val state = CallingState(
                callState = if (answeredAt == 0L) CallUiState.RINGING else CallUiState.ONGOING,
                number = caller.number.beautifyNumber(),
                displayName = caller.name,
                photo = caller.photo?.toUri(),
                isMuted = muted,
                isHolding = holding,
                timeSpentInCall = elapsed,
                availableAudioRoutes = listOf(earpiece, speaker),
                currentAudioRoute = if (onSpeaker) speaker else earpiece
            )

            CinnamonTheme {
                CallScreen(
                    onCallAction = { action ->
                        when (action) {
                            is CallAction.AnswerCall -> answer()
                            is CallAction.DeclineCall, is CallAction.DeclineWithMessage, is CallAction.HangUp -> hangUp()
                            is CallAction.ToggleMute -> muted = action.mute
                            is CallAction.ToggleHold -> holding = !holding
                            is CallAction.SwitchAudioTarget -> onSpeaker =
                                action.route.type == CallAudioState.ROUTE_SPEAKER

                            else -> Unit
                        }
                    },
                    callUiState = state,
                    scratchpad = scratchpad
                )
            }
        }
    }

    // Answered from the notification while the screen is already showing
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(FakeCalls.EXTRA_ANSWER, false)) answerRequests++
    }

    private companion object {
        const val RING_TIMEOUT_MILLIS = 45_000L
    }
}
