package com.sosauce.cinnamon.core.telephony.message

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SmsMessage
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import androidx.compose.ui.util.fastMap
import androidx.core.content.contentValuesOf
import com.klinker.android.send_message.Message
import com.klinker.android.send_message.Settings
import com.klinker.android.send_message.Transaction
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.core.datastore.UserPreferences
import com.sosauce.cinnamon.core.system.receivers.CuteMmsSentReceiver
import com.sosauce.cinnamon.core.system.receivers.DeliveryReportsReceiver
import com.sosauce.cinnamon.core.system.receivers.SmsSentReceiver
import com.sosauce.cinnamon.core.telephony.PhoneNumberNormalizer
import com.sosauce.cinnamon.core.utils.PermissionUtils
import com.sosauce.cinnamon.core.utils.blockNumbers
import com.sosauce.cinnamon.core.utils.getFileName
import com.sosauce.cinnamon.core.utils.getThreadIdOrCreate
import com.sosauce.cinnamon.features.messaging.domain.CuteMessage
import com.sosauce.cinnamon.features.messaging.domain.MessageType
import java.io.ByteArrayInputStream
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

class CuteTelephonyManager(
    private val context: Context,
    private val userPreferences: UserPreferences,
    private val phoneNumberNormalizer: PhoneNumberNormalizer
) {

    private val pendingIntentRequestCodes = AtomicInteger(System.currentTimeMillis().toInt())


    private fun getSmsManager(subId: Int): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
        } else SmsManager.getSmsManagerForSubscriptionId(subId)
    }


    /**
     * Send an SMS or MMS depending on which is more appropriate. Also takes into account user preferences before switching to the right protocol
     *
     * @return false when the message couldn't be sent because Cinnamon isn't the default SMS app
     * (only the default SMS app can write to the SMS provider, and sending without the role's
     * permissions throws a [SecurityException])
     */
    suspend fun sendMessage(
        addresses: List<String>,
        message: String,
        attachments: List<Uri>
    ): Boolean {
        if (!PermissionUtils.isDefaultSmsApp(context)) return false

        return try {
            sendSmsOrMms(addresses, message, attachments)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * An SMS reuses its provider row, flipped back to outbox,
     * while an MMS is sent again with its parts before the failed row is removed.
     *
     * @return false when the message couldn't be sent because Cinnamon isn't the default SMS
     * app
     */
    suspend fun retryMessage(
        message: CuteMessage,
        addresses: List<String>
    ): Boolean {
        if (message.type != MessageType.FAILED) return true
        if (!PermissionUtils.isDefaultSmsApp(context)) return false

        return try {
            if (message.isMms) {
                sendSmsOrMms(
                    addresses = addresses,
                    message = message.body,
                    attachments = message.attachment?.attachmentDetails.orEmpty().fastMap { it.uri }
                )
                // parts are gone with the row, so only now can the failed one be removed
                context.contentResolver.delete(
                    ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, message.id),
                    null,
                    null
                )
            } else {
                retrySms(message)
            }
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private suspend fun retrySms(message: CuteMessage) = withContext(Dispatchers.IO) {
        val uri = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, message.id)
        val address = context.contentResolver.query(
            uri,
            arrayOf(Telephony.Sms.ADDRESS),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: return@withContext

        context.contentResolver.update(
            uri,
            contentValuesOf(Telephony.Sms.TYPE to Telephony.Sms.MESSAGE_TYPE_OUTBOX),
            null,
            null
        )
        sendSms(address, message.body, existingUri = uri)
    }

    private suspend fun sendSmsOrMms(
        addresses: List<String>,
        message: String,
        attachments: List<Uri>
    ) {

        val normalizedAddresses = addresses.fastMap {
            phoneNumberNormalizer.formatToE164(it)
        }

        val smsPartCount = SmsMessage.calculateLength(message, false)[0]
        val isMms =
            attachments.isNotEmpty() || (normalizedAddresses.size > 1 && userPreferences.groupAsMms.first()) || (smsPartCount > 1 && userPreferences.longAsMms.first())

        if (isMms) {
            if (attachments.isNotEmpty()) {
                // one by one to limit risks of reaching carrier size limit
                attachments.fastForEachIndexed { index, attachment ->
                    sendMms(
                        addresses = normalizedAddresses,
                        message = if (index == attachments.lastIndex) message else "",
                        attachment = attachment
                    )
                }
            } else {
                sendMms(
                    addresses = normalizedAddresses,
                    message = message,
                    attachment = null
                )
            }
        } else {
            normalizedAddresses.fastForEach { address ->
                sendSms(address, message)
            }
        }
    }

    private suspend fun getMaxMessageSize(): Int {
        return runCatching {
            getSmsManager(userPreferences.defaultMessagesSim.first())
                .carrierConfigValues
                .getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE)
        }.getOrDefault(300_000).coerceAtLeast(100_000)
    }

    // 5 kb is just a safety net here, technically not needed but better saf than sorry
    private fun getMaxAttachmentSize(maxMessageSize: Int, bodyText: String): Int {
        return (maxMessageSize - bodyText.toByteArray().size - 5_000).coerceAtLeast(maxMessageSize / 2)
    }

    /**
     * Whether this file exceeds the carrier's MMS size limit
     */
    suspend fun isTooLargeForMms(file: Uri): Boolean = withContext(Dispatchers.IO) {
        val mimeType = context.contentResolver.getType(file)

        // images other than GIFs get compressed before being sent
        if (mimeType != "image/gif" && mimeType?.startsWith("image/") == true) return@withContext false

        val size = runCatching {
            context.contentResolver.openAssetFileDescriptor(file, "r")?.use { it.length }
        }.getOrNull()?.takeIf { it >= 0 } ?: return@withContext false

        size > getMaxAttachmentSize(getMaxMessageSize(), "")
    }

    // TODO, check if saved default sim is still active, if not, set back to default device sim?
    private suspend fun sendSms(
        address: String,
        message: String,
        existingUri: Uri? = null
    ) = withContext(Dispatchers.IO) {
        val smsManager = getSmsManager(userPreferences.defaultMessagesSim.first())
        val messageUri = existingUri
            ?: saveSmsToDevice(address, message, Telephony.Sms.MESSAGE_TYPE_OUTBOX, read = 1)
            ?: return@withContext

        val parts = smsManager.divideMessage(message)
        val sentIntents = List(parts.size) { index ->
            val sentIntent = Intent(context, SmsSentReceiver::class.java).apply {
                data = Uri.withAppendedPath(messageUri, "sent/$index")
                putExtra(SmsSentReceiver.MESSAGE_URI, messageUri.toString())
            }
            PendingIntent.getBroadcast(
                context,
                0,
                sentIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val deliveryReportPendings = if (userPreferences.enableDeliveryReports.first()) {
            parts.map {
                val deliveryReportIntent =
                    Intent(context, DeliveryReportsReceiver::class.java).apply {
                        data = messageUri
                    }
                PendingIntent.getBroadcast(
                    context,
                    pendingIntentRequestCodes.getAndIncrement(),
                    deliveryReportIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }.toCollection(ArrayList())
        } else null

        if (parts.size == 1) {
            smsManager.sendTextMessage(
                address,
                null,
                message,
                sentIntents.first(),
                deliveryReportPendings?.firstOrNull()
            )
        } else {
            smsManager.sendMultipartTextMessage(
                address,
                null,
                parts,
                sentIntents.toCollection(ArrayList()),
                deliveryReportPendings
            )
        }
    }

    // TODO: messageId is for resending failed mms, so move that logic elsewhere
    private suspend fun sendMms(
        addresses: List<String>,
        message: String,
        attachment: Uri?
    ) = withContext(Dispatchers.IO) {

        val maxMessageSize = getMaxMessageSize()

        val settings = Settings().apply {
            subscriptionId = userPreferences.defaultMessagesSim.first()
            useSystemSending = true
            deliveryReports = userPreferences.enableDeliveryReports.first()
            sendLongAsMms = true
            sendLongAsMmsAfter = 1
            group = addresses.size > 1
        }
        val transaction = Transaction(context, settings)
        val bodyText = message
        val message = Message(message, addresses.toTypedArray())

        if (attachment != null) {
            context.contentResolver.openInputStream(attachment)?.use {
                val mimeType = context.contentResolver.getType(attachment)
                val name = attachment.getFileName(context) ?: context.getString(R.string.unknown)
                val compressionThreshold = getMaxAttachmentSize(maxMessageSize, bodyText)
                val image = when {
                    mimeType == "image/gif" -> null
                    mimeType?.startsWith("image/") == true -> {
                        compressImage(
                            image = attachment,
                            compressionThreshold = compressionThreshold
                        )
                    }

                    else -> null
                }
                val bytes = image?.bytes ?: it.readBytes()

                message.addMedia(bytes, image?.mimeType ?: mimeType, name)
            }
        }

        val mmsSentIntent = Intent(context, CuteMmsSentReceiver::class.java)
        transaction.setExplicitBroadcastForSentMms(mmsSentIntent)
        //transaction.sendNewMessage(message, addresses.getThreadIdOrCreate(context))
        transaction.sendNewMessage(message)
    }

    class CompressedImage(val bytes: ByteArray, val mimeType: String)

    /**
     * Makes [image] fit in [compressionThreshold] bytes for an MMS: upright (EXIF rotation applied),
     * at most [MMS_IMAGE_MAX_SIDE] px, as JPEG (PNG if it has transparency), lowering the quality
     * then the size until it fits. Small JPEG/PNG/WebP images are sent as they are.
     */
    suspend fun compressImage(
        image: Uri,
        compressionThreshold: Int
    ): CompressedImage? {
        return withContext(Dispatchers.IO) {
            val mimeType = context.contentResolver.getType(image) ?: "image/jpeg"
            val inputBytes = context
                .contentResolver
                .openInputStream(image)
                ?.use { inputStream ->
                    inputStream.readBytes()
                } ?: return@withContext null

            if (inputBytes.size < compressionThreshold && mimeType in MMS_SAFE_IMAGE_TYPES) {
                return@withContext CompressedImage(inputBytes, mimeType)
            }

            ensureActive()

            withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(inputBytes, 0, inputBytes.size, bounds)
                // Decoding a 12+ MP photo at full size only to shrink it wastes a lot of memory
                var sampleSize = 1
                while (max(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= MMS_IMAGE_MAX_SIDE) {
                    sampleSize *= 2
                }
                val decoded = BitmapFactory.decodeByteArray(
                    inputBytes,
                    0,
                    inputBytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sampleSize }
                ) ?: return@withContext CompressedImage(inputBytes, mimeType)

                // Re-encoding drops the EXIF orientation, so photos would arrive sideways
                var bitmap = decoded.rotatedLike(inputBytes)
                val keepPng = mimeType == "image/png" && bitmap.hasAlpha()
                val format = if (keepPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                var quality = 90
                var outputBytes = inputBytes

                while (true) {
                    outputBytes = ByteArrayOutputStream().use { outputStream ->
                        bitmap.compress(format, quality, outputStream)
                        outputStream.toByteArray()
                    }
                    if (outputBytes.size <= compressionThreshold || !isActive) break
                    if (!keepPng && quality > 50) {
                        quality -= 10
                        continue
                    }
                    if (max(bitmap.width, bitmap.height) <= MMS_IMAGE_MIN_SIDE) break
                    bitmap = Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * 0.75f).toInt(),
                        (bitmap.height * 0.75f).toInt(),
                        true
                    )
                }

                CompressedImage(outputBytes, if (keepPng) "image/png" else "image/jpeg")
            }
        }
    }

    private fun Bitmap.rotatedLike(imageBytes: ByteArray): Bitmap {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(imageBytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return this
        }
        return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    }

    suspend fun saveSmsToDevice(
        address: String,
        message: String,
        messageType: Int,
        read: Int,
        subscriptionId: Int? = null,
        dateSent: Long? = null
    ): Uri? = withContext(Dispatchers.IO) {

        val values = contentValuesOf(
            Telephony.Sms.ADDRESS to address,
            Telephony.Sms.THREAD_ID to address.getThreadIdOrCreate(context),
            Telephony.Sms.DATE to System.currentTimeMillis(),
            Telephony.Sms.BODY to message,
            Telephony.Sms.TYPE to messageType,
            Telephony.Sms.READ to read
        ).apply {
            if (subscriptionId != null) {
                put(Telephony.Sms.SUBSCRIPTION_ID, subscriptionId)
            }
            if (dateSent != null && dateSent > 0) {
                put(Telephony.Sms.DATE_SENT, dateSent)
            }
        }

        context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values)
    }

    /**
     * It can also take emails
     * @return Whether blocking was successful
     */
    suspend fun blockNumbers(numbers: List<String>): Boolean = context.blockNumbers(numbers)

    private companion object {
        const val MMS_IMAGE_MAX_SIDE = 1600
        const val MMS_IMAGE_MIN_SIDE = 320
        // Sent untouched when small enough, other types (HEIC...) aren't shown by every phone
        val MMS_SAFE_IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/webp")
    }
}
