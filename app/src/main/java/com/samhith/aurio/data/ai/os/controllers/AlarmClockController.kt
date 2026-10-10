package com.samhith.aurio.data.ai.os.controllers

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.util.Log
import com.samhith.aurio.data.ai.os.OsActionResult

/**
 * Sets alarms, countdown timers, and shows clock schedules using native Android AlarmClock intents.
 */
class AlarmClockController(private val context: Context) {

    private val TAG = "AlarmClockController"

    fun setAlarm(hour: Int, minute: Int, label: String? = null): OsActionResult {
        return try {
            val validHour = hour.coerceIn(0, 23)
            val validMinute = minute.coerceIn(0, 59)
            val alarmMessage = label ?: "Aurio Alarm"

            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, validHour)
                putExtra(AlarmClock.EXTRA_MINUTES, validMinute)
                putExtra(AlarmClock.EXTRA_MESSAGE, alarmMessage)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                val timeString = formatTime(validHour, validMinute)
                OsActionResult(
                    success = true,
                    spokenFeedback = "Alarm set for $timeString.",
                    bannerFeedback = "⏰ Alarm set for $timeString"
                )
            } else {
                OsActionResult(
                    success = false,
                    spokenFeedback = "No clock app found to set the alarm.",
                    bannerFeedback = "Clock app missing"
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting alarm: ${e.message}", e)
            OsActionResult(
                success = false,
                spokenFeedback = "Couldn't set alarm: ${e.message}",
                bannerFeedback = "Alarm error"
            )
        }
    }

    fun setTimer(durationSeconds: Int, label: String? = null): OsActionResult {
        return try {
            val seconds = durationSeconds.coerceAtLeast(1)
            val timerMessage = label ?: "Aurio Timer"

            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, timerMessage)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                val durationText = formatDuration(seconds)
                OsActionResult(
                    success = true,
                    spokenFeedback = "Timer set for $durationText.",
                    bannerFeedback = "⏱️ Timer: $durationText"
                )
            } else {
                OsActionResult(
                    success = false,
                    spokenFeedback = "No clock app found to set the timer.",
                    bannerFeedback = "Clock app missing"
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting timer: ${e.message}", e)
            OsActionResult(
                success = false,
                spokenFeedback = "Couldn't set timer: ${e.message}",
                bannerFeedback = "Timer error"
            )
        }
    }

    private fun formatTime(hour: Int, minute: Int): String {
        val amPm = if (hour >= 12) "PM" else "AM"
        val displayHour = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val displayMinute = if (minute < 10) "0$minute" else "$minute"
        return "$displayHour:$displayMinute $amPm"
    }

    private fun formatDuration(seconds: Int): String {
        val mins = seconds / 60
        val secs = seconds % 60
        return when {
            mins > 0 && secs > 0 -> "$mins minutes and $secs seconds"
            mins > 0 -> "$mins minutes"
            else -> "$secs seconds"
        }
    }
}
