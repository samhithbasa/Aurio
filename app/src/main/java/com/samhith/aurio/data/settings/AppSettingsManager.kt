package com.samhith.aurio.data.settings

import android.content.Context
import android.content.SharedPreferences
import com.samhith.aurio.data.player.MusicHapticsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class AppSettingsManager private constructor(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("aurio_app_settings", Context.MODE_PRIVATE)

    private val _streamingQuality = MutableStateFlow(
        qualityLabel(prefs.getString("streaming_quality", null))
    )
    val streamingQuality: StateFlow<String> = _streamingQuality.asStateFlow()

    private val _downloadQuality = MutableStateFlow(
        qualityLabel(prefs.getString("download_quality", null))
    )
    val downloadQuality: StateFlow<String> = _downloadQuality.asStateFlow()

    private val _isWifiOnlyStreaming = MutableStateFlow(
        prefs.getBoolean("wifi_only_streaming", false)
    )
    val isWifiOnlyStreaming: StateFlow<Boolean> = _isWifiOnlyStreaming.asStateFlow()

    private val _crossfadeSeconds = MutableStateFlow(
        prefs.getInt("crossfade_seconds", 3)
    )
    val crossfadeSeconds: StateFlow<Int> = _crossfadeSeconds.asStateFlow()

    val streamingKbps: Int get() = kbpsOf(_streamingQuality.value)
    val downloadKbps: Int get() = kbpsOf(_downloadQuality.value)

    /** The same switch as in the player's Haptics window. */
    val isBeatHapticsEnabled: StateFlow<Boolean> = MusicHapticsManager.getInstance(context).isEnabled

    private val _allowSongRequests = MutableStateFlow(prefs.getBoolean("allow_song_requests", true))
    val allowSongRequests: StateFlow<Boolean> = _allowSongRequests.asStateFlow()

    fun setAllowSongRequests(allowed: Boolean) {
        prefs.edit().putBoolean("allow_song_requests", allowed).apply()
        _allowSongRequests.value = allowed
    }

    private val _isFloatingPlayerEnabled = MutableStateFlow(prefs.getBoolean("floating_player", false))
    val isFloatingPlayerEnabled: StateFlow<Boolean> = _isFloatingPlayerEnabled.asStateFlow()

    fun setFloatingPlayerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("floating_player", enabled).apply()
        _isFloatingPlayerEnabled.value = enabled
    }

    private val _isHeyMeloEnabled = MutableStateFlow(
        prefs.getBoolean("hey_melo_enabled", false)
    )
    val isHeyMeloEnabled: StateFlow<Boolean> = _isHeyMeloEnabled.asStateFlow()

    private val _hasCompletedVoiceEnrollment = MutableStateFlow(
        prefs.getBoolean("has_completed_voice_enrollment", false)
    )
    val hasCompletedVoiceEnrollment: StateFlow<Boolean> = _hasCompletedVoiceEnrollment.asStateFlow()

    private val _wakeWordThreshold = MutableStateFlow(
        prefs.getFloat("wake_word_threshold", 0.55f).coerceIn(0.40f, 0.90f)
    )
    val wakeWordThreshold: StateFlow<Float> = _wakeWordThreshold.asStateFlow()

    private val _assistantVoicePersona = MutableStateFlow(
        prefs.getString("assistant_voice_persona", "Aria") ?: "Aria"
    )
    val assistantVoicePersona: StateFlow<String> = _assistantVoicePersona.asStateFlow()

    fun setVoiceEnrollmentCompleted(completed: Boolean) {
        prefs.edit().putBoolean("has_completed_voice_enrollment", completed).apply()
        _hasCompletedVoiceEnrollment.value = completed
    }

    fun setAssistantVoicePersona(persona: String) {
        prefs.edit().putString("assistant_voice_persona", persona).apply()
        _assistantVoicePersona.value = persona
    }

    fun setStreamingQuality(quality: String) {
        prefs.edit().putString("streaming_quality", quality).apply()
        _streamingQuality.value = quality
    }

    fun setDownloadQuality(quality: String) {
        prefs.edit().putString("download_quality", quality).apply()
        _downloadQuality.value = quality
    }

    fun setWifiOnlyStreaming(enabled: Boolean) {
        prefs.edit().putBoolean("wifi_only_streaming", enabled).apply()
        _isWifiOnlyStreaming.value = enabled
    }

    fun setCrossfadeSeconds(seconds: Int) {
        prefs.edit().putInt("crossfade_seconds", seconds).apply()
        _crossfadeSeconds.value = seconds
    }

    fun setBeatHapticsEnabled(enabled: Boolean) {
        MusicHapticsManager.getInstance(context).setEnabled(enabled)
    }

    fun setHeyMeloEnabled(enabled: Boolean) {
        if (_isHeyMeloEnabled.value == enabled) return
        prefs.edit().putBoolean("hey_melo_enabled", enabled).apply()
        _isHeyMeloEnabled.value = enabled
        if (enabled) {
            com.samhith.aurio.data.voice.VoiceAssistantManager.getInstance(context).startListening()
        } else {
            com.samhith.aurio.data.voice.VoiceAssistantManager.getInstance(context).stopListening()
        }
    }

    fun updateHeyMeloStateSilently(enabled: Boolean) {
        if (_isHeyMeloEnabled.value == enabled) return
        prefs.edit().putBoolean("hey_melo_enabled", enabled).apply()
        _isHeyMeloEnabled.value = enabled
    }

    fun setWakeWordThreshold(threshold: Float) {
        val clamped = threshold.coerceIn(0.20f, 0.95f)
        prefs.edit().putFloat("wake_word_threshold", clamped).apply()
        _wakeWordThreshold.value = clamped
    }

    fun getCacheSizeBytes(): Long {
        var size = 0L
        try {
            size += getDirSize(context.cacheDir)
            context.externalCacheDir?.let { size += getDirSize(it) }
        } catch (_: Exception) {}
        return size
    }

    fun clearCache(): Long {
        val initialSize = getCacheSizeBytes()
        try {
            deleteDir(context.cacheDir)
            context.externalCacheDir?.let { deleteDir(it) }
        } catch (_: Exception) {}
        return initialSize
    }

    private fun getDirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var bytes = 0L
        val files = dir.listFiles() ?: return 0L
        for (file in files) {
            bytes += if (file.isDirectory) getDirSize(file) else file.length()
        }
        return bytes
    }

    private fun deleteDir(dir: File?): Boolean {
        if (dir == null || !dir.exists()) return true
        val files = dir.listFiles() ?: return true
        for (file in files) {
            if (file.isDirectory) deleteDir(file) else file.delete()
        }
        return true
    }

    companion object {
        val QUALITIES = listOf("Best (320 kbps)", "Normal (160 kbps)", "Data Saver (96 kbps)")

        private fun kbpsOf(label: String): Int = label.filter(Char::isDigit).toIntOrNull() ?: 320

        /** Turns a choice saved by an older version into the nearest one that exists. */
        private fun qualityLabel(saved: String?): String = when (saved?.let(::kbpsOf) ?: 320) {
            in 0..100 -> QUALITIES[2]
            in 101..200 -> QUALITIES[1]
            else -> QUALITIES[0]
        }

        @Volatile
        private var INSTANCE: AppSettingsManager? = null

        fun getInstance(context: Context): AppSettingsManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppSettingsManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
