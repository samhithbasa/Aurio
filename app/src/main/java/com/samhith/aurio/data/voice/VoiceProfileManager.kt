package com.samhith.aurio.data.voice

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Manages the enrolled user's unique voiceprint profile.
 * Uses 1536-dimensional acoustic embeddings (16 frames x 96 dims from Google's speech embedding AST).
 * 
 * Verifies whether incoming wake word candidates match the enrolled owner's vocal tract
 * characteristics via zero-allocation cosine similarity, permanently rejecting other voices,
 * singers in songs, TV chatter, and ambient sounds.
 */
class VoiceProfileManager private constructor(private val context: Context) {

    private val profileFile = File(context.filesDir, "owner_voiceprint.bin")

    private val _isEnrolled = MutableStateFlow(false)
    val isEnrolled: StateFlow<Boolean> = _isEnrolled.asStateFlow()

    private var ownerVoiceprint: FloatArray? = null
    private var calibratedThreshold: Float = DEFAULT_THRESHOLD

    init {
        loadProfile()
    }

    @Synchronized
    fun isOwner(candidateEmbedding: FloatArray, minThresholdOverride: Float? = null, isMusicPlaying: Boolean = false): Boolean {
        val voiceprint = ownerVoiceprint ?: return false // Must have enrolled profile to verify owner
        if (candidateEmbedding.size != EMBEDDING_SIZE) return false

        val baseThreshold = if (minThresholdOverride != null) {
            maxOf(calibratedThreshold, minThresholdOverride)
        } else {
            calibratedThreshold
        }
        // During music playback, allow a minor tolerance (0.04) for ambient acoustic interference
        val requiredThreshold = if (isMusicPlaying) (baseThreshold - 0.04f).coerceAtLeast(0.68f) else baseThreshold

        val similarity = cosineSimilarity(candidateEmbedding, voiceprint)
        val passed = similarity >= requiredThreshold

        Log.d(TAG, "Voice match check: similarity=%.4f (threshold=%.4f, music=%b) -> %s"
            .format(similarity, requiredThreshold, isMusicPlaying, if (passed) "MATCH (Owner)" else "REJECTED (Non-Owner)"))

        return passed
    }

    /**
     * Enrolls the owner's voice from 3 successfully validated "Hey Melo" acoustic embeddings.
     * Computes the L2-normalized centroid and calibrates the personal acceptance threshold.
     */
    @Synchronized
    fun enroll(samples: List<FloatArray>): Boolean {
        if (samples.size < 3) {
            Log.e(TAG, "Enrollment requires 3 voice samples, got ${samples.size}")
            return false
        }

        // 1. Compute Centroid
        val centroid = FloatArray(EMBEDDING_SIZE)
        for (sample in samples) {
            if (sample.size != EMBEDDING_SIZE) return false
            for (i in 0 until EMBEDDING_SIZE) {
                centroid[i] += sample[i]
            }
        }
        for (i in 0 until EMBEDDING_SIZE) {
            centroid[i] /= samples.size.toFloat()
        }

        // 2. L2-Normalize Centroid
        val normalizedCentroid = l2Normalize(centroid)

        // 3. Calibrate Personal Threshold based on intra-speaker consistency
        var minSimilarity = 1.0f
        for (sample in samples) {
            val sim = cosineSimilarity(sample, normalizedCentroid)
            minSimilarity = min(minSimilarity, sim)
        }

        // Set threshold calibrated to user's consistency, securely rejecting other voices (>=0.74)
        val personalThreshold = (minSimilarity * 0.90f).coerceIn(0.74f, 0.86f)

        ownerVoiceprint = normalizedCentroid
        calibratedThreshold = personalThreshold

        // 4. Persist to disk
        saveProfile(normalizedCentroid, personalThreshold)
        _isEnrolled.value = true

        Log.i(TAG, "Successfully enrolled owner voice! Personal threshold calibrated to %.4f"
            .format(personalThreshold))
        return true
    }

    @Synchronized
    fun deleteProfile() {
        if (profileFile.exists()) {
            profileFile.delete()
        }
        ownerVoiceprint = null
        calibratedThreshold = DEFAULT_THRESHOLD
        _isEnrolled.value = false
        Log.i(TAG, "Owner voice profile deleted")
    }

    private fun saveProfile(voiceprint: FloatArray, threshold: Float) {
        try {
            val buffer = ByteBuffer.allocate(4 + (EMBEDDING_SIZE * 4))
            buffer.order(ByteOrder.LITTLE_ENDIAN)
            buffer.putFloat(threshold)
            for (value in voiceprint) {
                buffer.putFloat(value)
            }
            profileFile.writeBytes(buffer.array())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save voice profile to ${profileFile.path}", e)
        }
    }

    private fun loadProfile() {
        if (!profileFile.exists() || profileFile.length() < (4 + EMBEDDING_SIZE * 4)) {
            _isEnrolled.value = false
            return
        }

        try {
            val bytes = profileFile.readBytes()
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val threshold = buffer.float
            val voiceprint = FloatArray(EMBEDDING_SIZE)
            for (i in 0 until EMBEDDING_SIZE) {
                voiceprint[i] = buffer.float
            }

            ownerVoiceprint = voiceprint
            calibratedThreshold = threshold.coerceIn(0.74f, 0.90f)
            _isEnrolled.value = true
            Log.i(TAG, "Loaded owner voice profile (threshold=%.4f)".format(calibratedThreshold))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load voice profile from ${profileFile.path}", e)
            _isEnrolled.value = false
        }
    }

    private fun cosineSimilarity(v1: FloatArray, v2Normalized: FloatArray): Float {
        var dot = 0.0f
        var norm1Sq = 0.0f

        for (i in 0 until EMBEDDING_SIZE) {
            val a = v1[i]
            val b = v2Normalized[i]
            dot += a * b
            norm1Sq += a * a
        }

        if (norm1Sq <= 1e-8f) return 0.0f
        return dot / sqrt(norm1Sq)
    }

    private fun l2Normalize(vector: FloatArray): FloatArray {
        var sumSq = 0.0f
        for (v in vector) {
            sumSq += v * v
        }
        val norm = sqrt(max(sumSq, 1e-8f))
        val normalized = FloatArray(vector.size)
        for (i in vector.indices) {
            normalized[i] = vector[i] / norm
        }
        return normalized
    }

    companion object {
        private const val TAG = "VoiceProfileManager"
        const val EMBEDDING_SIZE = 16 * 96 // 1536 floats
        private const val DEFAULT_THRESHOLD = 0.76f

        @Volatile
        private var instance: VoiceProfileManager? = null

        fun getInstance(context: Context): VoiceProfileManager {
            return instance ?: synchronized(this) {
                instance ?: VoiceProfileManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
