package com.samhith.aurio.data.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.samhith.aurio.data.player.AudioPlayerManager
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Listens for "Hey Melo", 80 ms at a time and only on this phone:
 * microphone -> the phone's own music is removed -> [WakeNet] says how sure it is.
 *
 * Anyone may wake it. An earlier version also compared the voice with three saved samples, which
 * refused the owner's own slow, quiet or sleepy "Hey Melo".
 */
class WakeWordEngine(
    private val context: Context,
    private val onWakeWordDetected: () -> Unit,
    private val onRmsChanged: ((Float) -> Unit)? = null
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playerManager = AudioPlayerManager.getInstance(context)

    private var net: WakeNet? = null

    // Audio & Processing state
    private var audioRecord: AudioRecord? = null
    private var hardwareAec: AcousticEchoCanceler? = null
    private var audioThread: Thread? = null
    private val isRunning = AtomicBoolean(false)

    private val decision = WakeDecision()

    /** While the setup window is open, "Hey Melo" is counted there instead of starting a command. */
    @Volatile
    var onSetupHeard: (() -> Unit)? = null

    init {
        context.deleteFile("owner_voiceprint.bin") // voice samples kept by older versions
        net = runCatching {
            WakeNet(ByteBuffer.wrap(context.assets.open("wakeword/hey_melo.bin").use { it.readBytes() }))
        }.onFailure { Log.e(TAG, "Hey Melo could not be loaded", it) }.getOrNull()
    }

    private fun initBuffers() {
        net?.reset()
        decision.reset()
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (isRunning.getAndSet(true)) return

        // The distance between player and microphone is new after every start
        MobileEchoCanceller.getInstance().reset()
        initBuffers()

        if (!initAudioRecord()) {
            isRunning.set(false)
            return
        }

        audioThread = Thread({ processAudioLoop() }, "Aurio-WakeWordEngine").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }

        Log.i(TAG, "WakeWordEngine started listening")
    }

    @SuppressLint("MissingPermission")
    private fun initAudioRecord(): Boolean {
        val minBufSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBufSize, CHUNK_SAMPLES * 2 * 4)

        try {
            // VOICE_RECOGNITION provides raw, full-gain, unattenuated microphone audio without telephony compression or telecom AGC
            val record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize")
                return false
            }

            audioRecord = record
            enableHardwareAec(record)
            record.startRecording()
            Log.i(TAG, "AudioRecord started recording with VOICE_RECOGNITION (Full Gain Active)")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing AudioRecord", e)
            return false
        }
    }

    private fun enableHardwareAec(record: AudioRecord) {
        try {
            if (!AcousticEchoCanceler.isAvailable()) {
                Log.i(TAG, "Hardware AcousticEchoCanceler unavailable on this device")
                return
            }
            hardwareAec = AcousticEchoCanceler.create(record.audioSessionId)?.apply {
                val result = setEnabled(true)
                Log.i(TAG, "Hardware AcousticEchoCanceler enable result=$result, enabled=$enabled (session=${record.audioSessionId})")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to initialize hardware AcousticEchoCanceler", e)
        }
    }

    private fun releaseHardwareAec() {
        try {
            hardwareAec?.apply {
                if (enabled) {
                    enabled = false
                }
                release()
            }
            hardwareAec = null
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing hardware AcousticEchoCanceler", e)
        }
    }

    fun stop() {
        if (!isRunning.getAndSet(false)) return

        try {
            releaseHardwareAec()
            audioRecord?.apply {
                if (state == AudioRecord.STATE_INITIALIZED) {
                    stop()
                }
                release()
            }
            audioRecord = null

            audioThread?.join(500)
            audioThread = null

            initBuffers()
            Log.i(TAG, "WakeWordEngine stopped")
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping WakeWordEngine", e)
        }
    }

    @SuppressLint("MissingPermission")
    private fun reinitAudioRecord() {
        try {
            releaseHardwareAec()
            audioRecord?.apply {
                if (state == AudioRecord.STATE_INITIALIZED) {
                    stop()
                }
                release()
            }
            audioRecord = null
            initAudioRecord()
        } catch (e: Exception) {
            Log.e(TAG, "Error re-initializing AudioRecord", e)
        }
    }

    private fun processAudioLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val readBuffer = ShortArray(CHUNK_SAMPLES)
        val pcmBuffer = ShortArray(CHUNK_SAMPLES)
        val cleanPcmBuffer = ShortArray(CHUNK_SAMPLES)
        val echoCanceller = MobileEchoCanceller.getInstance()
        var accumulatedSamples = 0
        var lastSuccessReadMs = SystemClock.elapsedRealtime()

        while (isRunning.get()) {
            val record = audioRecord ?: break
            val toRead = CHUNK_SAMPLES - accumulatedSamples
            val readCount = record.read(readBuffer, 0, toRead)
            val now = SystemClock.elapsedRealtime()

            if (readCount < 0) {
                Log.e(TAG, "AudioRecord error: $readCount")
                if (now - lastSuccessReadMs > 2000L && isRunning.get()) {
                    Log.w(TAG, "AudioRecord stalled for >2s, reinitializing...")
                    reinitAudioRecord()
                    accumulatedSamples = 0
                    lastSuccessReadMs = SystemClock.elapsedRealtime()
                }
                Thread.sleep(10)
                continue
            }

            if (readCount > 0) {
                System.arraycopy(readBuffer, 0, pcmBuffer, accumulatedSamples, readCount)
                accumulatedSamples += readCount
                lastSuccessReadMs = now
            }

            if (accumulatedSamples < CHUNK_SAMPLES) {
                continue
            }
            accumulatedSamples = 0

            // 1. Process capture PCM through native AEC using playback reference
            echoCanceller.processCapture(pcmBuffer, 0, cleanPcmBuffer, 0, CHUNK_SAMPLES)

            // 2. Calculate RMS volume on clean audio for speech gating & UI breathing animation
            val rmsLevel = calculateRms(cleanPcmBuffer)
            onRmsChanged?.invoke(rmsLevel)

            // 3. Uninterrupted sliding window: the new 80 ms go to the network
            val score = net?.score(cleanPcmBuffer) ?: 0f

            // 4. Decide
            handleCandidateScore(score)
        }
    }


    private fun handleCandidateScore(score: Float) {
        when (decision.next(score)) {
            WakeDecision.Step.NOTHING -> {}
            // It may be the start of "Hey Melo": dip the music for a moment, so the rest is heard clearly
            WakeDecision.Step.MAYBE -> if (playerManager.isPlaying.value) {
                mainHandler.post { playerManager.microDuck(durationMs = 900L) }
            }
            WakeDecision.Step.HEARD -> {
                Log.i(TAG, "Hey Melo heard (score %.2f, music %b)".format(score, playerManager.isPlaying.value))
                onSetupHeard?.let { heard -> mainHandler.post(heard) } ?: onWakeWordDetected()
            }
        }
    }

    private fun calculateRms(buffer: ShortArray): Float {
        var sumSquares = 0.0
        for (sample in buffer) {
            sumSquares += (sample * sample).toDouble()
        }
        val meanSquare = sumSquares / buffer.size
        val rms = sqrt(meanSquare)
        // Normalize 0..32767 to 0.0..1.0
        return (rms / 32768.0).toFloat().coerceIn(0.0f, 1.0f)
    }

    fun release() {
        stop()
        net = null
    }

    companion object {
        private const val TAG = "WakeWordEngine"
        const val SAMPLE_RATE = 16000
        const val CHUNK_SAMPLES = WakeNet.CHUNK
    }
}
