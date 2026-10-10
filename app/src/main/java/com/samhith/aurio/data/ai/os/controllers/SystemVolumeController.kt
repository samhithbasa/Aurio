package com.samhith.aurio.data.ai.os.controllers

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.samhith.aurio.data.ai.os.OsActionIntent
import com.samhith.aurio.data.ai.os.OsActionResult
import com.samhith.aurio.data.player.AudioPlayerManager

/**
 * Controls system-wide audio streams: Media, Ringtone, Alarm, Notification.
 * Synchronizes with Aurio's AudioPlayerManager for media playback.
 */
class SystemVolumeController(
    private val context: Context,
    private val playerManager: AudioPlayerManager = AudioPlayerManager.getInstance(context)
) {

    private val TAG = "SystemVolumeController"
    private val audioManager: AudioManager by lazy {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    fun adjustVolume(
        stream: OsActionIntent.VolumeStream,
        action: OsActionIntent.VolumeAction,
        percent: Int? = null
    ): OsActionResult {
        return try {
            val audioStreamType = when (stream) {
                OsActionIntent.VolumeStream.MEDIA -> AudioManager.STREAM_MUSIC
                OsActionIntent.VolumeStream.RING -> AudioManager.STREAM_RING
                OsActionIntent.VolumeStream.ALARM -> AudioManager.STREAM_ALARM
                OsActionIntent.VolumeStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
            }

            val maxVol = audioManager.getStreamMaxVolume(audioStreamType)
            val currentVol = audioManager.getStreamVolume(audioStreamType)
            val streamName = when (stream) {
                OsActionIntent.VolumeStream.MEDIA -> "Media"
                OsActionIntent.VolumeStream.RING -> "Ringtone"
                OsActionIntent.VolumeStream.ALARM -> "Alarm"
                OsActionIntent.VolumeStream.NOTIFICATION -> "Notification"
            }

            val targetVol: Int = when (action) {
                OsActionIntent.VolumeAction.UP -> {
                    (currentVol + (maxVol * 0.15f).toInt().coerceAtLeast(1)).coerceAtMost(maxVol)
                }
                OsActionIntent.VolumeAction.DOWN -> {
                    (currentVol - (maxVol * 0.15f).toInt().coerceAtLeast(1)).coerceAtLeast(0)
                }
                OsActionIntent.VolumeAction.MUTE -> 0
                OsActionIntent.VolumeAction.UNMUTE -> {
                    (maxVol * 0.5f).toInt().coerceAtLeast(1)
                }
                OsActionIntent.VolumeAction.SET_PERCENT -> {
                    val targetPercent = (percent ?: 50).coerceIn(0, 100)
                    (maxVol * (targetPercent / 100f)).toInt().coerceIn(0, maxVol)
                }
            }

            audioManager.setStreamVolume(audioStreamType, targetVol, AudioManager.FLAG_SHOW_UI)

            // Synchronize with Aurio internal player if media volume changed
            if (stream == OsActionIntent.VolumeStream.MEDIA && maxVol > 0) {
                val floatVol = (targetVol / maxVol.toFloat()).coerceIn(0f, 1f)
                playerManager.setVolume(floatVol)
            }

            val resultPercent = if (maxVol > 0) (targetVol * 100) / maxVol else 0
            val spoken = when (action) {
                OsActionIntent.VolumeAction.MUTE -> "$streamName volume muted."
                OsActionIntent.VolumeAction.UNMUTE -> "$streamName volume unmuted to $resultPercent%."
                OsActionIntent.VolumeAction.UP -> "Turned $streamName volume up to $resultPercent%."
                OsActionIntent.VolumeAction.DOWN -> "Turned $streamName volume down to $resultPercent%."
                OsActionIntent.VolumeAction.SET_PERCENT -> "Set $streamName volume to $resultPercent%."
            }

            OsActionResult(
                success = true,
                spokenFeedback = spoken,
                bannerFeedback = "🔊 $streamName: $resultPercent%"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error adjusting volume: ${e.message}", e)
            OsActionResult(
                success = false,
                spokenFeedback = "Couldn't adjust volume: ${e.message}",
                bannerFeedback = "Volume error"
            )
        }
    }
}
