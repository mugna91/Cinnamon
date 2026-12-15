package com.sosauce.cinnamon.features.incall

import android.annotation.SuppressLint
import android.content.Context
import android.os.PowerManager
import android.telecom.CallAudioState
import com.sosauce.cinnamon.core.datastore.PreferencesKeys.PROXIMITY_SENSOR_IN_CALL
import com.sosauce.cinnamon.core.datastore.dataStore
import com.sosauce.cinnamon.core.utils.APP_PACKAGE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Turns the screen off when the phone is near the ear during a call.
 *
 * Lives in [CallService] (alive for the whole call) instead of the call UI, so the wake lock isn't
 * dropped when the activity is recreated (rotation, theme...) or stops collecting while in the background.
 * The lock has no timeout: it's held until the call no longer needs it, then released once the
 * sensor reports "far", so the screen doesn't light up against the user's cheek.
 */
class ProximityWakeLockController(
    private val context: Context,
    private val inCallState: StateFlow<InCallState>,
    private val callAudio: StateFlow<CallAudio>
) {

    private enum class Request { HOLD, RELEASE_SOON, RELEASE_NOW }

    private val powerManager = context.getSystemService(PowerManager::class.java)
    private var wakeLock: PowerManager.WakeLock? = null
    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (job != null) return
        if (powerManager?.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK) != true) return

        val enabled = context.dataStore.data
            .map { it[PROXIMITY_SENSOR_IN_CALL] ?: true }
            .catch { emit(true) }

        job = scope.launch {
            combine(enabled, inCallState, callAudio) { on, state, audio -> requestFor(on, state, audio) }
                .distinctUntilChanged()
                .collectLatest { request ->
                    when (request) {
                        Request.HOLD -> acquire()
                        Request.RELEASE_NOW -> release()
                        Request.RELEASE_SOON -> {
                            // Ignore short blips (route reported twice, state flicker...):
                            // collectLatest cancels this if HOLD comes back in the meantime
                            delay(RELEASE_DEBOUNCE_MS)
                            release()
                        }
                    }
                }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        release()
    }

    private fun requestFor(enabled: Boolean, state: InCallState, audio: CallAudio): Request {
        if (state !is InCallState.Active) return Request.RELEASE_NOW
        if (!enabled) return Request.RELEASE_NOW

        val callNeedsIt = when (state.primaryCall.state) {
            CallState.NEW, CallState.CONNECTING, CallState.DIALING,
            CallState.ACTIVE, CallState.HOLDING -> true
            // Incoming (or call waiting): screen on so it can be answered, like AOSP
            CallState.RINGING, CallState.DISCONNECTING, CallState.DISCONNECTED -> false
        }
        val onEarpiece = audio.currentRoute.type == CallAudioState.ROUTE_EARPIECE

        return if (callNeedsIt && onEarpiece) Request.HOLD else Request.RELEASE_SOON
    }

    @SuppressLint("WakelockTimeout") // released by stop() / when the call no longer needs it
    private fun acquire() {
        val lock = wakeLock ?: powerManager
            ?.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "$APP_PACKAGE:proximity_wake_lock")
            ?.apply { setReferenceCounted(false) }
            ?.also { wakeLock = it }
            ?: return
        if (!lock.isHeld) lock.acquire()
    }

    private fun release() {
        wakeLock?.let { if (it.isHeld) it.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY) }
    }

    private companion object {
        const val RELEASE_DEBOUNCE_MS = 700L
    }
}
