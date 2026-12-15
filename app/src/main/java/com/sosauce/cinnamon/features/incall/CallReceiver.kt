package com.sosauce.cinnamon.features.incall

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.CallAudioState
import com.sosauce.cinnamon.core.utils.ACCEPT_INCOMING_CALL
import com.sosauce.cinnamon.core.utils.DECLINE_INCOMING_CALL
import com.sosauce.cinnamon.core.utils.HANGUP_ONGOING_CALL
import com.sosauce.cinnamon.core.utils.TOGGLE_CALL_MUTE
import com.sosauce.cinnamon.core.utils.TOGGLE_CALL_SPEAKER
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Handles the call notification's actions
 */
class CallReceiver : BroadcastReceiver(), KoinComponent {

    override fun onReceive(context: Context, intent: Intent?) {

        val inCallRepository by inject<InCallRepository>()
        val state = inCallRepository.inCallState.value as? InCallState.Active ?: return

        when (intent?.action) {
            // Telecom holds the current active call itself when answering a waiting call
            ACCEPT_INCOMING_CALL -> state.ringingCall?.let { inCallRepository.answer(it.id) }
            DECLINE_INCOMING_CALL -> state.ringingCall?.let { inCallRepository.reject(it.id) }
            HANGUP_ONGOING_CALL -> inCallRepository.disconnect(state.primaryCall.id)
            TOGGLE_CALL_MUTE -> inCallRepository.setMuted(!inCallRepository.callAudio.value.isMuted)
            TOGGLE_CALL_SPEAKER -> toggleSpeaker(inCallRepository)
        }
    }

    private fun toggleSpeaker(inCallRepository: InCallRepository) {
        val audio = inCallRepository.callAudio.value
        val target = if (audio.currentRoute.type == CallAudioState.ROUTE_SPEAKER) {
            // Back to the private route: headset/bluetooth if connected, else the earpiece
            NON_SPEAKER_ROUTES.firstNotNullOfOrNull { type -> audio.availableRoutes.firstOrNull { it.type == type } }
                ?: AudioRoute(type = CallAudioState.ROUTE_EARPIECE)
        } else {
            audio.availableRoutes.firstOrNull { it.type == CallAudioState.ROUTE_SPEAKER }
                ?: AudioRoute(type = CallAudioState.ROUTE_SPEAKER)
        }
        inCallRepository.setAudioRoute(target)
    }

    private companion object {
        val NON_SPEAKER_ROUTES = listOf(
            CallAudioState.ROUTE_WIRED_HEADSET,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_EARPIECE
        )
    }
}
