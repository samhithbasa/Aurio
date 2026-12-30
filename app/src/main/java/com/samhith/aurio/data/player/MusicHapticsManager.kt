package com.samhith.aurio.data.player

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class HapticIntensity(val displayName: String, val pulseDurationMs: Long, val amplitude: Int) {
    GENTLE("Gentle", 22L, 140),
    MEDIUM("Standard", 32L, 205),
    STRONG("Strong", 48L, 255)
}

/**
 * "Music Haptics": one short buzz per beat. [BeatAudioSink] finds the beats and says when each one is heard;
 * this class only owns the settings and the vibration motor.
 */
class MusicHapticsManager private constructor(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("aurio_haptics_prefs", Context.MODE_PRIVATE)
    private val handler = Handler(
        HandlerThread("Aurio-Haptics", Process.THREAD_PRIORITY_URGENT_AUDIO).apply { start() }.looper
    )

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }?.takeIf { it.hasVibrator() }

    private val _isEnabled = MutableStateFlow(prefs.getBoolean("haptics_enabled", false))
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _intensity = MutableStateFlow(
        runCatching { HapticIntensity.valueOf(prefs.getString("haptics_intensity", null)!!) }
            .getOrDefault(HapticIntensity.MEDIUM)
    )
    val intensity: StateFlow<HapticIntensity> = _intensity.asStateFlow()

    /** True for a moment on every beat, for the pulse on screen. */
    private val _isBeatActive = MutableStateFlow(false)
    val isBeatActive: StateFlow<Boolean> = _isBeatActive.asStateFlow()

    private val endPulse = Runnable { _isBeatActive.value = false }

    fun toggleEnabled() = setEnabled(!_isEnabled.value)

    fun setEnabled(enabled: Boolean) {
        _isEnabled.value = enabled
        prefs.edit().putBoolean("haptics_enabled", enabled).apply()
        if (enabled) testVibration() else cancelPending()
    }

    fun setIntensity(newIntensity: HapticIntensity) {
        _intensity.value = newIntensity
        prefs.edit().putString("haptics_intensity", newIntensity.name).apply()
        testVibration()
    }

    /** Two taps, so the listener can feel the chosen strength. */
    fun testVibration() {
        handler.post { buzz(1f) }
        handler.postDelayed({ buzz(1f) }, 180)
    }

    /** Buzz [delayMs] from now. [strength] is 0..1: a soft hit feels softer than a big drum. */
    fun beatAt(delayMs: Long, strength: Float) {
        if (_isEnabled.value) handler.postDelayed({ buzz(0.55f + 0.45f * strength) }, delayMs)
    }

    /** Forget beats that were still to come, for example on pause or a skip. */
    fun cancelPending() {
        handler.removeCallbacksAndMessages(null)
        _isBeatActive.value = false
    }

    private fun buzz(strength: Float) {
        _isBeatActive.value = true
        handler.removeCallbacks(endPulse)
        handler.postDelayed(endPulse, 90)

        val motor = vibrator ?: return
        val level = _intensity.value
        try {
            val effect = if (motor.hasAmplitudeControl()) {
                VibrationEffect.createOneShot(level.pulseDurationMs, (level.amplitude * strength).toInt().coerceIn(1, 255))
            } else {
                // Simple motors only know on and off, so a softer beat is a shorter one
                VibrationEffect.createOneShot(
                    (level.pulseDurationMs * strength).toLong().coerceAtLeast(12), VibrationEffect.DEFAULT_AMPLITUDE
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
            } else {
                motor.vibrate(
                    effect,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
            }
        } catch (e: Exception) {
            Log.w("MusicHaptics", "Vibration failed: ${e.message}")
        }
    }

    companion object {
        @Volatile
        private var instance: MusicHapticsManager? = null

        fun getInstance(context: Context): MusicHapticsManager = instance ?: synchronized(this) {
            instance ?: MusicHapticsManager(context.applicationContext).also { instance = it }
        }
    }
}
