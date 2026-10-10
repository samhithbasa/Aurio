package com.samhith.aurio.data.ai.os.controllers

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.samhith.aurio.data.ai.os.OsActionIntent
import com.samhith.aurio.data.ai.os.OsActionResult

/**
 * Opens system settings panels (Bluetooth, Wi-Fi, Do Not Disturb, Display, etc.).
 */
class DeviceSettingsController(private val context: Context) {

    private val TAG = "DeviceSettingsController"

    fun openSetting(type: OsActionIntent.SystemSettingType): OsActionResult {
        return try {
            val (intentAction, label) = when (type) {
                OsActionIntent.SystemSettingType.BLUETOOTH -> {
                    Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth"
                }
                OsActionIntent.SystemSettingType.WIFI -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Settings.Panel.ACTION_WIFI to "Wi-Fi"
                    } else {
                        Settings.ACTION_WIFI_SETTINGS to "Wi-Fi"
                    }
                }
                OsActionIntent.SystemSettingType.INTERNET -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Settings.Panel.ACTION_INTERNET_CONNECTIVITY to "Internet"
                    } else {
                        Settings.ACTION_WIRELESS_SETTINGS to "Internet"
                    }
                }
                OsActionIntent.SystemSettingType.DO_NOT_DISTURB -> {
                    Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS to "Do Not Disturb"
                }
                OsActionIntent.SystemSettingType.DISPLAY_BRIGHTNESS -> {
                    Settings.ACTION_DISPLAY_SETTINGS to "Display"
                }
                OsActionIntent.SystemSettingType.SOUND_SETTINGS -> {
                    Settings.ACTION_SOUND_SETTINGS to "Sound"
                }
                OsActionIntent.SystemSettingType.ACCESSIBILITY -> {
                    Settings.ACTION_ACCESSIBILITY_SETTINGS to "Accessibility"
                }
                OsActionIntent.SystemSettingType.GENERAL_SETTINGS -> {
                    Settings.ACTION_SETTINGS to "Settings"
                }
            }

            val intent = Intent(intentAction).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)

            OsActionResult(
                success = true,
                spokenFeedback = "Opening $label settings...",
                bannerFeedback = "⚙️ Opening $label"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error opening settings: ${e.message}", e)
            OsActionResult(
                success = false,
                spokenFeedback = "Couldn't open settings: ${e.message}",
                bannerFeedback = "Settings error"
            )
        }
    }
}
