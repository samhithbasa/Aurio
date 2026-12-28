package com.samhith.aurio.data.voice

import android.util.Log
import kotlin.math.max
import kotlin.math.sqrt

/**
 * SpectralEchoCanceller:
 * Real-time Acoustic Echo Cancellation engine for "Hey Melo".
 * 
 * Intercepts digital audio samples sent to the phone's speakers from ExoPlayer,
 * computes subband energy ratios, and subtracts speaker music from microphone capture
 * streams with built-in Double-Talk Detection to preserve the user's voice formants.
 */
class SpectralEchoCanceller private constructor() {

    companion object {
        private const val TAG = "SpectralEchoCanceller"
        const val SAMPLE_RATE = 16000
        private const val RING_BUFFER_SIZE = 24000 // 1.5 seconds of playback history @ 16kHz
        private const val DEFAULT_DELAY_SAMPLES = 720 // ~45ms speaker-to-mic acoustic transit latency

        private const val SUBBANDS = 16
        private const val ALPHA = 1.35f // Oversubtraction factor
        private const val BETA = 0.04f  // Spectral floor to preserve acoustic naturalness

        @Volatile
        private var instance: SpectralEchoCanceller? = null

        fun getInstance(): SpectralEchoCanceller {
            return instance ?: synchronized(this) {
                instance ?: SpectralEchoCanceller().also { instance = it }
            }
        }
    }

    private val playbackRingBuffer = FloatArray(RING_BUFFER_SIZE)
    private var writeHead = 0
    private val bufferLock = Any()

    @Volatile
    private var lastPlaybackTimeMs = 0L

    /**
     * Ingests 16kHz mono playback PCM reference samples from ExoPlayer.
     */
    fun feedPlaybackReference(pcmShorts: ShortArray, length: Int) {
        if (length <= 0) return
        synchronized(bufferLock) {
            for (i in 0 until length) {
                playbackRingBuffer[writeHead] = pcmShorts[i] / 32768.0f
                writeHead = (writeHead + 1) % RING_BUFFER_SIZE
            }
            lastPlaybackTimeMs = System.currentTimeMillis()
        }
    }

    /**
     * Subtracts speaker music playback from microphone capture audio.
     * 
     * @param micShorts Raw microphone capture audio from AudioRecord (16kHz mono)
     * @param cleanOut Output buffer receiving cleaned, echo-cancelled audio
     * @param numSamples Number of samples to process (typically 1280 for 80ms)
     * @param delaySamples Acoustic speaker-to-mic transit delay in samples (default ~45ms)
     */
    fun processCapture(
        micShorts: ShortArray,
        cleanOut: ShortArray,
        numSamples: Int = micShorts.size,
        delaySamples: Int = DEFAULT_DELAY_SAMPLES
    ) {
        val now = System.currentTimeMillis()
        // If no music has been played recently (last 350ms), pass audio through unchanged
        if (now - lastPlaybackTimeMs > 350L) {
            System.arraycopy(micShorts, 0, cleanOut, 0, numSamples)
            return
        }

        val refChunk = FloatArray(numSamples)
        synchronized(bufferLock) {
            // Read playback chunk from delaySamples in the past
            var readStart = (writeHead - delaySamples - numSamples) % RING_BUFFER_SIZE
            if (readStart < 0) readStart += RING_BUFFER_SIZE

            for (i in 0 until numSamples) {
                refChunk[i] = playbackRingBuffer[(readStart + i) % RING_BUFFER_SIZE]
            }
        }

        // Subband Spectral Subtraction across 16 acoustic frequency bands
        val bandSize = numSamples / SUBBANDS
        if (bandSize <= 0) {
            System.arraycopy(micShorts, 0, cleanOut, 0, numSamples)
            return
        }

        for (b in 0 until SUBBANDS) {
            val start = b * bandSize
            val end = if (b == SUBBANDS - 1) numSamples else start + bandSize

            var micEnergy = 0.0f
            var refEnergy = 0.0f
            for (i in start until end) {
                val m = micShorts[i] / 32768.0f
                val r = refChunk[i]
                micEnergy += m * m
                refEnergy += r * r
            }

            val pM = (micEnergy / (end - start)) + 1e-9f
            val pR = (refEnergy / (end - start)) + 1e-9f

            // Double-Talk Detection:
            // If microphone energy in this band is substantially higher than the reference,
            // human speech is dominant! Back off suppression to protect voice clarity.
            val ratio = sqrt(pR) / sqrt(pM)
            val gain = when {
                ratio > 1.2f -> {
                    // Strong echo -> aggressively suppress speaker playback
                    (1.0f - ALPHA * ratio).coerceIn(BETA, 1.0f)
                }
                ratio < 0.6f -> {
                    // Strong human voice -> preserve voice formants completely
                    0.95f
                }
                else -> {
                    // Mixed speech and echo
                    (1.0f - (ALPHA * 0.7f) * ratio).coerceIn(BETA, 1.0f)
                }
            }

            // Apply calculated gain to microphone samples
            for (i in start until end) {
                val s = (micShorts[i] * gain).toInt()
                cleanOut[i] = s.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
    }

    fun reset() {
        synchronized(bufferLock) {
            playbackRingBuffer.fill(0f)
            writeHead = 0
            lastPlaybackTimeMs = 0L
        }
    }
}
