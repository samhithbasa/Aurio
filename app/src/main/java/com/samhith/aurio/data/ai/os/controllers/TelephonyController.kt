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
            val intent = if (cleanTarget.isNotBlank()) {
                val uri = Uri.parse("tel:${Uri.encode(cleanTarget)}")
                Intent(Intent.ACTION_DIAL, uri)
            } else {
                Intent(Intent.ACTION_DIAL)
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)

            OsActionResult(
                success = true,
                spokenFeedback = if (cleanTarget.isNotBlank()) "Calling $cleanTarget..." else "Opening phone dialer...",
                bannerFeedback = if (cleanTarget.isNotBlank()) "📞 Calling $cleanTarget" else "📞 Phone Dialer"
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
                if (message.isNotBlank()) {
                    putExtra("sms_body", message)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)

            OsActionResult(
                success = true,
                spokenFeedback = if (recipient.isNotBlank()) "Composing SMS to $recipient..." else "Opening Messages...",
                bannerFeedback = if (recipient.isNotBlank()) "💬 SMS: $recipient" else "💬 Messages"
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
            val encodedMessage = if (!message.isNullOrBlank()) {
                URLEncoder.encode(message, "UTF-8")
            } else ""

            val cleanNumber = recipient?.filter { it.isDigit() }.orEmpty()

            // 1. Direct chat if a phone number is provided
            if (cleanNumber.isNotBlank()) {
                val uriStr = if (encodedMessage.isNotBlank()) {
                    "https://api.whatsapp.com/send?phone=$cleanNumber&text=$encodedMessage"
                } else {
                    "https://api.whatsapp.com/send?phone=$cleanNumber"
                }
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return OsActionResult(
                    success = true,
                    spokenFeedback = "Opening WhatsApp chat with $cleanNumber...",
                    bannerFeedback = "💬 WhatsApp: $cleanNumber"
                )
            }

            // 2. Direct message text with contact chooser in WhatsApp
            if (!message.isNullOrBlank()) {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage("com.whatsapp")
                    putExtra(Intent.EXTRA_TEXT, message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (sendIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(sendIntent)
                    return OsActionResult(
                        success = true,
                        spokenFeedback = if (!recipient.isNullOrBlank()) "Opening WhatsApp to message $recipient..." else "Opening WhatsApp...",
                        bannerFeedback = "💬 WhatsApp: $message"
                    )
                }
            }

            // 3. Launch WhatsApp app directly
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

            // 4. Fallback to WhatsApp web
            val webUri = if (encodedMessage.isNotBlank()) {
                Uri.parse("https://api.whatsapp.com/send?text=$encodedMessage")
            } else {
                Uri.parse("https://api.whatsapp.com")
            }
            val browserIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
            OsActionResult(
                success = true,
                spokenFeedback = "Opening WhatsApp Web...",
                bannerFeedback = "💬 WhatsApp Web"
            )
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
