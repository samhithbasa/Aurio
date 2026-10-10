package com.samhith.aurio.data.ai.os

import android.content.Context
import com.samhith.aurio.data.ai.os.controllers.AlarmClockController
import com.samhith.aurio.data.ai.os.controllers.AppLauncherController
import com.samhith.aurio.data.ai.os.controllers.DeviceSettingsController
import com.samhith.aurio.data.ai.os.controllers.FlashlightController
import com.samhith.aurio.data.ai.os.controllers.SystemVolumeController
import com.samhith.aurio.data.ai.os.controllers.TelephonyController
import com.samhith.aurio.data.player.AudioPlayerManager

/**
 * Master Coordinator for all Android Operating System operations.
 * Serves as the single clean integration point between AI engines and native OS hardware/software.
 */
class OsActionCoordinator private constructor(private val appContext: Context) {

    private val flashlightController = FlashlightController(appContext)
    private val volumeController = SystemVolumeController(appContext, AudioPlayerManager.getInstance(appContext))
    private val appLauncherController = AppLauncherController(appContext)
    private val alarmClockController = AlarmClockController(appContext)
    private val settingsController = DeviceSettingsController(appContext)
    private val telephonyController = TelephonyController(appContext)

    fun execute(intent: OsActionIntent): OsActionResult {
        return when (intent) {
            is OsActionIntent.ToggleFlashlight -> {
                flashlightController.toggleFlashlight(intent.enable)
            }
            is OsActionIntent.AdjustVolume -> {
                volumeController.adjustVolume(intent.stream, intent.action, intent.percent)
            }
            is OsActionIntent.LaunchApp -> {
                appLauncherController.launchApp(intent.appName)
            }
            is OsActionIntent.SetAlarm -> {
                alarmClockController.setAlarm(intent.hour, intent.minute, intent.label)
            }
            is OsActionIntent.SetTimer -> {
                alarmClockController.setTimer(intent.durationSeconds, intent.label)
            }
            is OsActionIntent.OpenSetting -> {
                settingsController.openSetting(intent.type)
            }
            is OsActionIntent.MakeCall -> {
                telephonyController.makeCall(intent.target)
            }
            is OsActionIntent.SendSms -> {
                telephonyController.sendSms(intent.recipient, intent.message)
            }
            is OsActionIntent.OpenWhatsApp -> {
                telephonyController.openWhatsApp(intent.recipient, intent.message)
            }
        }
    }

    companion object {
        @Volatile
        private var instance: OsActionCoordinator? = null

        fun getInstance(context: Context): OsActionCoordinator {
            return instance ?: synchronized(this) {
                instance ?: OsActionCoordinator(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
