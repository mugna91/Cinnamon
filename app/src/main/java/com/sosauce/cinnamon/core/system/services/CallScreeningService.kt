package com.sosauce.cinnamon.core.system.services

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import com.sosauce.cinnamon.core.datastore.UserPreferences
import com.sosauce.cinnamon.core.telephony.blocking.currentCountryIso
import com.sosauce.cinnamon.core.telephony.blocking.findRuleFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class CuteCallScreeningService : CallScreeningService(), KoinComponent {

    private val userPreferences by inject<UserPreferences>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onScreenCall(callDetails: Call.Details) {
        // Before Q only incoming calls are screened
        val isIncoming = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                callDetails.callDirection == Call.Details.DIRECTION_INCOMING
        val number = callDetails.handle?.schemeSpecificPart

        if (!isIncoming || number.isNullOrBlank()) {
            screenCallerVerification(callDetails)
            return
        }

        scope.launch {
            val rule = userPreferences.blockedPrefixes.first()
                .findRuleFor(number, currentCountryIso())
            if (rule?.calls == true) {
                // Rejected before it rings, logged by Telecom as a blocked call
                val response = CallResponse.Builder()
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    .setSkipCallLog(false)
                    .setSkipNotification(true)
                    .build()
                respondToCall(callDetails, response)
            } else {
                screenCallerVerification(callDetails)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun screenCallerVerification(callDetails: Call.Details) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            respondToCall(callDetails, allowCallResponse())
            return
        }

        val isIncoming = callDetails.callDirection == Call.Details.DIRECTION_INCOMING

        if (isIncoming) {
            when (callDetails.callerNumberVerificationStatus) {
                Connection.VERIFICATION_STATUS_FAILED -> {
                    val response = CallResponse.Builder()
                        .setDisallowCall(true)
                        .setRejectCall(true)
                        .setSilenceCall(true)
                        .setSkipCallLog(false)
                        .setSkipNotification(false)
                        .build()

                    respondToCall(callDetails, response)
                }

                Connection.VERIFICATION_STATUS_PASSED -> {
                    val response = allowCallResponse()
                    respondToCall(callDetails, response)
                }

                else -> {
                    val response = allowCallResponse()
                    respondToCall(callDetails, response)
                }
            }
        } else {
            val response = allowCallResponse()
            respondToCall(callDetails, response)
        }
    }

    private fun allowCallResponse(): CallResponse = CallResponse.Builder().build()

}
