package com.sosauce.cinnamon.features.incall

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.OutcomeReceiver
import android.os.PowerManager
import android.os.SystemClock
import android.provider.CallLog
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.telecom.TelecomManager
import androidx.annotation.RequiresApi
import androidx.core.content.contentValuesOf
import com.sosauce.cinnamon.core.datastore.PreferencesKeys.INCOMING_CALL_FULLSCREEN
import com.sosauce.cinnamon.core.datastore.UserPreferences
import com.sosauce.cinnamon.core.datastore.dataStore
import com.sosauce.cinnamon.core.telephony.blocking.currentCountryIso
import com.sosauce.cinnamon.core.telephony.blocking.findRuleFor
import com.sosauce.cinnamon.core.utils.safeStartActivity
import com.sosauce.cinnamon.features.incall.presentation.CallActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.core.component.KoinComponent

/**
 * Telecom's entry point: feeds calls to [InCallRepository], keeps the call notification (and
 * foreground state) up to date, shows the call UI and runs the audio commands.
 */
class CallService : InCallService(), KoinComponent, CallAudioController {

    private val inCallRepository by inject<InCallRepository>()
    private val callNotificationManager by inject<CallNotificationManager>()
    private val userPreferences by inject<UserPreferences>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationJob: Job? = null
    private val proximity by lazy {
        ProximityWakeLockController(applicationContext, inCallRepository.inCallState, inCallRepository.callAudio)
    }
    private val callStateVibrator by lazy {
        CallStateVibrator(applicationContext, inCallRepository.inCallState)
    }

    // What the last posted notification shows, so we don't re-post on every update
    private var notifiedKey: NotificationKey? = null

    // Call whose UI should be launched once its first notification is posted
    private var launchUiFor: String? = null

    // A call answered from the heads-up notification keeps it on screen a few seconds,
    // to open the call screen or use its buttons right away
    private var headsUpUntil = 0L
    private var headsUpJob: Job? = null

    // A14+, needed to switch to one of them
    private var callEndpoints: List<CallEndpoint> = emptyList()

    private val callCallback = object : Call.Callback() {

        override fun onDetailsChanged(call: Call?, details: Call.Details?) {
            super.onDetailsChanged(call, details)
            if (call == null) return
            inCallRepository.onCallUpdated(call)
        }

        override fun onStateChanged(call: Call?, state: Int) {
            super.onStateChanged(call, state)
            if (call == null) return
            inCallRepository.onCallUpdated(call)
        }
    }

    override fun onCreate() {
        super.onCreate()
        inCallRepository.setAudioController(this)
        proximity.start(scope)
        callStateVibrator.start(scope)
        scope.launch {
            combine(inCallRepository.inCallState, inCallRepository.callAudio) { state, audio -> state to audio }
                .collect { (state, audio) ->
                    if (state is InCallState.Active) postNotificationFor(state.primaryCall, audio)
                }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        inCallRepository.setAudioController(null)
        proximity.stop()
        scope.cancel()
    }

    override fun onBringToForeground(showDialpad: Boolean) {
        super.onBringToForeground(showDialpad)
        launchCallActivity()
    }

    override fun onCallAdded(call: Call?) {
        super.onCallAdded(call)
        if (call == null) return
        call.registerCallback(callCallback)

        val state = call.compatState
        if (state == Call.STATE_SELECT_PHONE_ACCOUNT) selectFallbackPhoneAccount(call)

        // The call screening service never sees calls from contacts, so blocked prefixes are
        // also checked here, before the call shows up anywhere
        val number = call.details?.handle?.schemeSpecificPart
        if (state == Call.STATE_RINGING && !number.isNullOrBlank()) {
            scope.launch {
                val rule = userPreferences.blockedPrefixes.first().findRuleFor(number, currentCountryIso())
                if (rule?.calls == true) blockRingingCall(call, number) else showCall(call, state)
            }
            return
        }
        showCall(call, state)
    }

    private fun showCall(call: Call, state: Int) {
        val launchUi = when (state) {
            Call.STATE_ACTIVE, Call.STATE_HOLDING, Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> false
            else -> true // ringing, or an outgoing call that's still being set up
        }
        // Read by the notification job after its first suspension, so it's set in time
        val id = inCallRepository.onCallAdded(call)
        if (launchUi) launchUiFor = id
    }

    private fun blockRingingCall(call: Call, number: String) {
        try {
            getSystemService(TelecomManager::class.java)?.silenceRinger()
        } catch (_: SecurityException) {
        }
        call.reject(false, null)

        // Telecom logs it as rejected or missed: mark it as blocked once it's written
        val since = call.details.creationTimeMillis - 1000
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            repeat(10) {
                delay(500)
                val updated = try {
                    contentResolver.update(
                        CallLog.Calls.CONTENT_URI,
                        contentValuesOf(CallLog.Calls.TYPE to CallLog.Calls.BLOCKED_TYPE),
                        "${CallLog.Calls.NUMBER} = ? AND ${CallLog.Calls.DATE} >= ? AND " +
                                "${CallLog.Calls.TYPE} IN (${CallLog.Calls.MISSED_TYPE}, ${CallLog.Calls.REJECTED_TYPE})",
                        arrayOf(number, since.toString())
                    )
                } catch (_: Exception) {
                    0
                }
                if (updated > 0) return@launch
            }
        }
    }

    override fun onCallRemoved(call: Call?) {
        super.onCallRemoved(call)
        if (call == null) return
        call.unregisterCallback(callCallback)
        inCallRepository.onCallRemoved(call)

        if (calls.none { it != call }) tearDown()
    }

    private fun tearDown() {
        notificationJob?.cancel()
        notificationJob = null
        headsUpJob?.cancel()
        headsUpJob = null
        headsUpUntil = 0L
        notifiedKey = null
        launchUiFor = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * Fallback if Telecom still asks to select a SIM: pick the first one and proceed.
     * This prevents the system SIM chooser from opening the default dialer
     */
    @SuppressLint("MissingPermission")
    private fun selectFallbackPhoneAccount(call: Call) {
        try {
            val firstHandle = getSystemService(TelecomManager::class.java)
                .callCapablePhoneAccounts
                ?.firstOrNull()
            if (firstHandle != null) {
                call.phoneAccountSelected(firstHandle, false)
            } else {
                call.disconnect()
            }
        } catch (_: Exception) {
            call.disconnect()
        }
    }

    private fun postNotificationFor(primary: CallInfo, audio: CallAudio) {
        val type = when (primary.state) {
            CallState.RINGING -> NotificationType.INCOMING
            CallState.DIALING, CallState.CONNECTING -> NotificationType.OUTGOING
            CallState.ACTIVE, CallState.HOLDING -> NotificationType.ONGOING
            else -> return
        }
        val previous = notifiedKey
        val answered = type == NotificationType.ONGOING &&
                previous?.type == NotificationType.INCOMING && previous.callId == primary.id
        // Locked, the call screen opens anyway
        if (answered && !isLockedOrScreenOff()) {
            headsUpUntil = SystemClock.elapsedRealtime() + ANSWERED_HEADS_UP_MILLIS
            headsUpJob?.cancel()
            headsUpJob = scope.launch {
                delay(ANSWERED_HEADS_UP_MILLIS)
                headsUpUntil = 0L
                // Posted again silently, which takes it off the screen
                val state = inCallRepository.inCallState.value
                if (state is InCallState.Active) postNotificationFor(state.primaryCall, inCallRepository.callAudio.value)
            }
        }
        val keepHeadsUp = type == NotificationType.ONGOING && SystemClock.elapsedRealtime() < headsUpUntil

        val key = NotificationKey(
            callId = primary.id,
            type = type,
            // Only matters for the speaker/mute buttons of outgoing/ongoing calls
            onSpeaker = type != NotificationType.INCOMING && audio.currentRoute.type == CallAudioState.ROUTE_SPEAKER,
            muted = type != NotificationType.INCOMING && audio.isMuted,
            headsUp = keepHeadsUp
        )
        if (key == notifiedKey) return
        val details = inCallRepository.callFor(primary.id)?.details ?: return
        notifiedKey = key

        notificationJob?.cancel()
        notificationJob = scope.launch {
            // If the incoming call popup is disabled, show the notification only, not the full screen UI
            val useFullScreen = type != NotificationType.INCOMING || try {
                applicationContext.dataStore.data.first()[INCOMING_CALL_FULLSCREEN] ?: true
            } catch (_: Exception) {
                true
            }

            val notification = when (type) {
                NotificationType.INCOMING -> callNotificationManager.createIncomingNotification(details, useFullScreen)
                NotificationType.OUTGOING -> callNotificationManager.createOutgoingNotification(details, audio)
                NotificationType.ONGOING -> callNotificationManager.createOngoingNotification(
                    details,
                    audio,
                    keepHeadsUp = keepHeadsUp
                )
            }
            ensureActive()
            // Notification first, to ensure foreground priority on Android 10+ before launching the UI
            startForeground(CallNotificationManager.CALL_NOTIF_ID, notification)

            if (launchUiFor == primary.id) {
                launchUiFor = null
                // An incoming call only takes the whole screen when the phone isn't being used,
                // otherwise the heads-up notification is enough (that's what Android does too)
                val takeScreen = type != NotificationType.INCOMING || isLockedOrScreenOff()
                if (useFullScreen && takeScreen) launchCallActivity()
            }
        }
    }

    private fun isLockedOrScreenOff(): Boolean =
        getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
                !getSystemService(PowerManager::class.java).isInteractive

    private fun launchCallActivity() {
        val intent = Intent(this, CallActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_USER_ACTION
            )
        }
        safeStartActivity(intent)
    }


    override fun mute(muted: Boolean) = setMuted(muted)

    override fun switchAudioRoute(route: AudioRoute) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val endpoint = callEndpoints.firstOrNull { it.toAudioRoute() == route }
                ?: callEndpoints.firstOrNull { it.toAudioRoute().type == route.type }
            if (endpoint != null) {
                requestCallEndpointChange(
                    endpoint,
                    mainExecutor,
                    object : OutcomeReceiver<Void?, CallEndpointException> {
                        override fun onResult(result: Void?) = Unit
                        override fun onError(error: CallEndpointException) = Unit
                    }
                )
                return
            }
        }
        @Suppress("DEPRECATION")
        setAudioRoute(route.type)
    }

    // A14+
    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            callEndpoints = availableEndpoints
            inCallRepository.onAudioChanged(
                inCallRepository.callAudio.value.copy(availableRoutes = availableEndpoints.map { it.toAudioRoute() })
            )
        }
    }

    // A14+
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            inCallRepository.onAudioChanged(
                inCallRepository.callAudio.value.copy(currentRoute = callEndpoint.toAudioRoute())
            )
        }
    }

    // A14+
    override fun onMuteStateChanged(isMuted: Boolean) {
        super.onMuteStateChanged(isMuted)
        inCallRepository.onAudioChanged(inCallRepository.callAudio.value.copy(isMuted = isMuted))
    }

    // A13 and below, A14+ uses the endpoint/mute callbacks above
    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        @Suppress("DEPRECATION")
        super.onCallAudioStateChanged(audioState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE || audioState == null) return

        val availableRoutes = listOf(
            CallAudioState.ROUTE_EARPIECE,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_WIRED_HEADSET,
            CallAudioState.ROUTE_SPEAKER
        )
            .filter { audioState.supportedRouteMask and it != 0 }
            .map { AudioRoute(name = CallAudioState.audioRouteToString(it), type = it) }

        inCallRepository.onAudioChanged(
            CallAudio(
                isMuted = audioState.isMuted,
                currentRoute = AudioRoute(
                    name = CallAudioState.audioRouteToString(audioState.route),
                    type = audioState.route
                ),
                availableRoutes = availableRoutes
            )
        )
    }

    private enum class NotificationType { INCOMING, OUTGOING, ONGOING }

    private data class NotificationKey(
        val callId: String,
        val type: NotificationType,
        val onSpeaker: Boolean,
        val muted: Boolean,
        val headsUp: Boolean = false
    )
}

// How long the notification of a call answered from it stays on screen
private const val ANSWERED_HEADS_UP_MILLIS = 3_000L

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun CallEndpoint.toAudioRoute(): AudioRoute = AudioRoute(
    name = endpointName.toString(),
    type = when (endpointType) {
        CallEndpoint.TYPE_EARPIECE -> CallAudioState.ROUTE_EARPIECE
        CallEndpoint.TYPE_BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
        CallEndpoint.TYPE_WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
        else -> CallAudioState.ROUTE_SPEAKER // speaker, streaming
    }
)
