package com.sosauce.cinnamon.core.system.receivers

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import androidx.core.content.contentValuesOf

class DeliveryReportsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val uri = intent?.data ?: return

        val status = reportStatus(intent) ?: if (resultCode == Activity.RESULT_OK) {
            Telephony.Sms.STATUS_COMPLETE
        } else Telephony.Sms.STATUS_FAILED

        val values = contentValuesOf(
            Telephony.Sms.STATUS to status
        )

        context.contentResolver.update(uri, values, null, null)
    }

    /**
     * The delivery outcome is in the status report itself: the broadcast's result code is OK as
     * long as a report came back, even one saying the message couldn't be delivered.
     * GSM TP-Status: below 0x20 delivered, below 0x40 still trying, else failed.
     */
    private fun reportStatus(intent: Intent?): Int? {
        if (intent == null) return null
        val pdu = intent.getByteArrayExtra("pdu") ?: return null
        val format = intent.getStringExtra("format") ?: return null
        if (format != SmsMessage.FORMAT_3GPP) return null
        val tpStatus = SmsMessage.createFromPdu(pdu, format)?.status ?: return null
        return when {
            tpStatus < 0x20 -> Telephony.Sms.STATUS_COMPLETE
            tpStatus < 0x40 -> Telephony.Sms.STATUS_PENDING
            else -> Telephony.Sms.STATUS_FAILED
        }
    }
}
