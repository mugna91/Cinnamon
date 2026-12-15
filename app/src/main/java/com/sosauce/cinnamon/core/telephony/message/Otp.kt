package com.sosauce.cinnamon.core.telephony.message

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import com.sosauce.cinnamon.R

// A one time code needs one of these words around it ("codice" for Italian senders)
private val otpKeyword =
    Regex("\\b(code|codice|otp|verif\\w*|pass(word|code)?|pin)\\b", RegexOption.IGNORE_CASE)
private val otpCode = Regex("\\b\\d{4,8}\\b")

/**
 * The one time code in [message], null when it doesn't look like it holds one
 */
fun extractOtp(message: String): String? =
    if (otpKeyword.containsMatchIn(message)) otpCode.find(message)?.value else null

/**
 * Copies [otp], marked as sensitive so Android doesn't show it in the clipboard preview
 */
fun copyOtp(context: Context, otp: String) {
    val clip = ClipData.newPlainText("OTP", otp).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    // Android 13+ confirms copies itself
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, R.string.code_copied, Toast.LENGTH_SHORT).show()
    }
}
