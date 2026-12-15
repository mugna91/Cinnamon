package com.sosauce.cinnamon.features.incall

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.sosauce.cinnamon.core.datastore.PreferencesKeys.CALL_STATE_VIBRATION
import com.sosauce.cinnamon.core.datastore.PreferencesKeys.CALL_VIBRATION_HAPTIC
import com.sosauce.cinnamon.core.datastore.PreferencesKeys.CALL_VIBRATION_MILLIS
import com.sosauce.cinnamon.core.datastore.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Vibrates when a call connects (the other side answers, or we do) and when a connected call ends,
 * if enabled in the settings
 */
class CallStateVibrator(
    private val context: Context,
    private val inCallState: StateFlow<InCallState>
) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        context.getSystemService(Vibrator::class.java)
    }

    // Calls that got connected, to only vibrate once for each and know which ones end
    private val connected = mutableSetOf<String>()

    fun start(scope: CoroutineScope) {
        scope.launch {
            inCallState.collect { state ->
                val calls = (state as? InCallState.Active)?.calls.orEmpty()

                val justConnected = calls.filter { it.state == CallState.ACTIVE && it.id !in connected }
                // Disconnecting calls aren't in the list anymore
                val justEnded = connected.filter { id -> calls.none { it.id == id } }

                connected += justConnected.map { it.id }
                connected -= justEnded.toSet()

                // Once, even if several calls change at the same time
                when {
                    justEnded.isNotEmpty() -> vibrate(ended = true)
                    justConnected.isNotEmpty() -> vibrate(ended = false)
                }
            }
        }
    }

    @Suppress("DEPRECATION") // VibrationAttributes are API 33+, this works on every version
    private suspend fun vibrate(ended: Boolean) {
        val vibrator = vibrator?.takeIf { it.hasVibrator() } ?: return
        val prefs = try {
            context.dataStore.data.first()
        } catch (_: Exception) {
            return
        }
        if (prefs[CALL_STATE_VIBRATION] != true) return

        val haptic = prefs[CALL_VIBRATION_HAPTIC] ?: true
        // Connected: one pulse. Ended: two, "tu-tu", like the busy tone
        val effect = if (haptic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
        ) {
            // The same crisp tick as the keyboard's
            VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .apply { if (ended) addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f, ENDED_GAP_MILLIS) }
                .compose()
        } else {
            val millis = if (haptic) HAPTIC_FALLBACK_MILLIS else {
                (prefs[CALL_VIBRATION_MILLIS] ?: DEFAULT_CALL_VIBRATION_MILLIS).toLong()
            }
            if (ended) {
                VibrationEffect.createWaveform(longArrayOf(0, millis, ENDED_GAP_MILLIS.toLong(), millis), -1)
            } else {
                VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE)
            }
        }
        // Never worth taking the call service down (Telecom would fall back to another dialer)
        try {
            vibrator.vibrate(effect, CALL_SIGNALLING)
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val ENDED_GAP_MILLIS = 100
        // Short enough to feel like a tick where haptic primitives aren't available
        const val HAPTIC_FALLBACK_MILLIS = 25L

        // Call progress signal, which Android lets through during a call
        val CALL_SIGNALLING: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}

const val DEFAULT_CALL_VIBRATION_MILLIS = 80
