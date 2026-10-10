package com.samhith.aurio.data.ai.os

/**
 * Cleanly models all Android Operating System operations that the AI assistant can execute.
 */
sealed class OsActionIntent {

    /** Flashlight / Torch control: null means toggle current state */
    data class ToggleFlashlight(val enable: Boolean? = null) : OsActionIntent()

    /** Volume control across Android system audio streams */
    enum class VolumeStream { MEDIA, RING, ALARM, NOTIFICATION }
    enum class VolumeAction { UP, DOWN, MUTE, UNMUTE, SET_PERCENT }
    data class AdjustVolume(
        val stream: VolumeStream = VolumeStream.MEDIA,
        val action: VolumeAction,
        val percent: Int? = null
    ) : OsActionIntent()

    /** Launch any app installed on the device by name */
    data class LaunchApp(val appName: String) : OsActionIntent()

    /** Native clock alarm */
    data class SetAlarm(
        val hour: Int,
        val minute: Int,
        val label: String? = null
    ) : OsActionIntent()

    /** Native countdown timer */
    data class SetTimer(
        val durationSeconds: Int,
        val label: String? = null
    ) : OsActionIntent()

    /** Quick settings or system settings panels */
    enum class SystemSettingType {
        BLUETOOTH,
        WIFI,
        INTERNET,
        DO_NOT_DISTURB,
        DISPLAY_BRIGHTNESS,
        SOUND_SETTINGS,
        ACCESSIBILITY,
        GENERAL_SETTINGS
    }
    data class OpenSetting(val type: SystemSettingType) : OsActionIntent()

    /** Telephony: Phone call dialer */
    data class MakeCall(val target: String) : OsActionIntent()

    /** Messaging: Direct SMS compose */
    data class SendSms(val recipient: String, val message: String) : OsActionIntent()

    /** Messaging: Direct WhatsApp chat */
    data class OpenWhatsApp(val recipient: String? = null, val message: String? = null) : OsActionIntent()
}

data class OsActionResult(
    val success: Boolean,
    val spokenFeedback: String,
    val bannerFeedback: String? = null
)
