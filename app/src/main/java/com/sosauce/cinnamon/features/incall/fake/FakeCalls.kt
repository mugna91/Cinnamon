package com.sosauce.cinnamon.features.incall.fake

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.features.incall.CallNotificationManager

/**
 * Who a simulated call comes from
 */
data class FakeCaller(
    val name: String,
    val number: String,
    val photo: String? // the contact's photo URI
)

/**
 * Simulated incoming calls, to get out of a situation: nothing goes through the phone network or
 * the call log, it only rings and shows the call screen like a real call would
 */
object FakeCalls {

    private const val CHANNEL_ID = "fake_calls"
    private const val NOTIFICATION_ID = 7
    private const val RING_TIMEOUT_MILLIS = 45_000L

    private const val EXTRA_NAME = "fake_call_name"
    private const val EXTRA_NUMBER = "fake_call_number"
    private const val EXTRA_PHOTO = "fake_call_photo"
    const val EXTRA_ANSWER = "fake_call_answer"

    const val ACTION_RING = "com.sosauce.cinnamon.FAKE_CALL_RING"
    const val ACTION_DECLINE = "com.sosauce.cinnamon.FAKE_CALL_DECLINE"

    /**
     * Rings in [delaySeconds] (right away for 0). The alarm isn't exact, which would need a
     * permission, but a few seconds late at most while the phone is in use
     */
    fun schedule(context: Context, caller: FakeCaller, delaySeconds: Int) {
        if (delaySeconds <= 0) {
            ring(context, caller)
            return
        }
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val operation = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, FakeCallReceiver::class.java).setAction(ACTION_RING).putCaller(caller),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = SystemClock.elapsedRealtime() + delaySeconds * 1000L
        val canBeExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (canBeExact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, operation)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, operation)
        }
    }

    /**
     * The incoming call: ringing notification, the call screen over the lock screen
     */
    fun ring(context: Context, caller: FakeCaller) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        createChannel(context, notificationManager)

        val screen = PendingIntent.getActivity(
            context,
            10,
            activityIntent(context, caller, answer = false),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val answer = PendingIntent.getActivity(
            context,
            11,
            activityIntent(context, caller, answer = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val decline = PendingIntent.getBroadcast(
            context,
            12,
            Intent(context, FakeCallReceiver::class.java).setAction(ACTION_DECLINE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val person = Person.Builder()
            .setName(caller.name)
            .apply {
                caller.photo?.let { photo ->
                    try {
                        context.contentResolver.openInputStream(photo.toUri())?.use {
                            android.graphics.BitmapFactory.decodeStream(it)
                        }?.let { bitmap -> setIcon(IconCompat.createWithAdaptiveBitmap(bitmap)) }
                    } catch (_: Exception) {
                    }
                }
            }
            .build()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.round_call_received_24)
            .setCategory(Notification.CATEGORY_CALL)
            .setContentTitle(caller.name)
            .setOngoing(true)
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true)
            .setTimeoutAfter(RING_TIMEOUT_MILLIS)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, decline, answer))
            .build()
            .apply { flags = flags or Notification.FLAG_INSISTENT } // rings until answered

        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    /** Stops the ringing */
    fun stopRinging(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    fun callerOf(intent: Intent): FakeCaller? {
        val name = intent.getStringExtra(EXTRA_NAME) ?: return null
        return FakeCaller(
            name = name,
            number = intent.getStringExtra(EXTRA_NUMBER).orEmpty(),
            photo = intent.getStringExtra(EXTRA_PHOTO)
        )
    }

    private fun activityIntent(context: Context, caller: FakeCaller, answer: Boolean) =
        Intent(context, FakeCallActivity::class.java)
            .putCaller(caller)
            .putExtra(EXTRA_ANSWER, answer)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

    private fun Intent.putCaller(caller: FakeCaller) = apply {
        putExtra(EXTRA_NAME, caller.name)
        putExtra(EXTRA_NUMBER, caller.number)
        putExtra(EXTRA_PHOTO, caller.photo)
    }

    /**
     * A channel of its own, ringing with the phone's ringtone like a real call, in the calls group
     */
    private fun createChannel(context: Context, notificationManager: NotificationManager) {
        if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.fake_calls),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            group = CallNotificationManager.CALLS_GROUP
            setSound(
                RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 1000, 1000)
        }
        notificationManager.createNotificationChannel(channel)
    }
}

/**
 * Rings a scheduled simulated call, or declines the ringing one
 */
class FakeCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            FakeCalls.ACTION_RING -> FakeCalls.callerOf(intent)?.let { FakeCalls.ring(context, it) }
            FakeCalls.ACTION_DECLINE -> FakeCalls.stopRinging(context)
        }
    }
}
