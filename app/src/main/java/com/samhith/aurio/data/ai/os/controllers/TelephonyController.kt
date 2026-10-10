package com.samhith.aurio.data.ai.os.controllers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.samhith.aurio.data.ai.os.OsActionResult
import java.net.URLEncoder

/**
 * Handles phone calls, SMS composing, and direct WhatsApp messaging.
 */
class TelephonyController(private val context: Context) {

    private val TAG = "TelephonyController"

    fun makeCall(target: String): OsActionResult {
        return try {
            val cleanTarget = target.trim()
            if (cleanTarget.isBlank()) {
                return OsActionResult(false, "Please specify a name or number to call.")
            }

            // Using ACTION_DIAL opens the phone dialer with the number pre-filled.
            // This never requires dangerous CALL_PHONE permission and lets the user review and tap call.
            val uri = Uri.parse("tel:${Uri.encode(cleanTarget)}")
            val intent = Intent(Intent.ACTION_DIAL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)

            OsActionResult(
                success = true,
                spokenFeedback = "Calling $cleanTarget...",
                bannerFeedback = "📞 Calling $cleanTarget"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error making call: ${e.message}", e)
            OsActionResult(
                success = false,
                spokenFeedback = "Couldn't initiate call: ${e.message}",
                bannerFeedback = "Call error"
            )
        }
    }

    fun sendSms(recipient: String, message: String): OsActionResult {
        return try {
            val uri = Uri.parse("smsto:${Uri.encode(recipient)}")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)

            OsActionResult(
                success = true,
                spokenFeedback = "Composing SMS to $recipient...",
                bannerFeedback = "💬 SMS to $recipient"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error sending SMS: ${e.message}", e)
            OsActionResult(
                success = false,
                spokenFeedback = "Couldn't open SMS composer: ${e.message}",
                bannerFeedback = "SMS error"
            )
        }
    }

    fun openWhatsApp(recipient: String? = null, message: String? = null): OsActionResult {
        return try {
            if (recipient.isNullOrBlank() && message.isNullOrBlank()) {
                val launchIntent = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    return OsActionResult(
                        success = true,
                        spokenFeedback = "Opening WhatsApp...",
                        bannerFeedback = "💬 Opening WhatsApp"
                    )
                }
            }

            val encodedMessage = if (!message.isNullOrBlank()) {
                "&text=" + URLEncoder.encode(message, "UTF-8")
            } else ""

            val cleanNumber = recipient?.filter { it.isDigit() }.orEmpty()
            val uri = if (cleanNumber.isNotBlank()) {
                Uri.parse("https://api.whatsapp.com/send?phone=$cleanNumber$encodedMessage")
            } else {
                Uri.parse("https://api.whatsapp.com/send?$encodedMessage")
            }

            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                OsActionResult(
                    success = true,
                    spokenFeedback = "Opening WhatsApp...",
                    bannerFeedback = "💬 Opening WhatsApp"
                )
            } else {
                // Fallback to browser WhatsApp
                val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browserIntent)
                OsActionResult(
                    success = true,
                    spokenFeedback = "Opening WhatsApp Web...",
                    bannerFeedback = "💬 WhatsApp Web"
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error opening WhatsApp: ${e.message}", e)
            OsActionResult(
                success = false,
                spokenFeedback = "Couldn't open WhatsApp: ${e.message}",
                bannerFeedback = "WhatsApp error"
            )
        }
    }
}
