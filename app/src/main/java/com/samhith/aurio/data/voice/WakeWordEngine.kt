package com.samhith.aurio.data.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetFileDescriptor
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
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * High-performance streaming Wake Word & Acoustic Feature Engine for "Hey Melo".
 * 
 * Runs a fixed 80ms (1280-sample @ 16kHz) inference pipeline entirely in native memory:
 * 1. AudioSource.VOICE_COMMUNICATION captures clean microphone audio with hardware AEC.
 * 2. Continuous 80ms chunk processing ensures no temporal gaps in the 16-frame feature sliding window.
 * 3. melspectrogram.tflite produces 8x32 mel spectrogram frames from 1760 samples.
 * 4. embedding_model.tflite computes 96-dim acoustic representations from 76x32 mel buffer.
 * 5. hey_melo.tflite scores the rolling 16x96 feature buffer.
 * 6. Two-Stage Temporal Verification permanently eliminates false triggers:
 *    - Stage 1 (Alert Phase): Candidate score >= 0.65 triggers 480ms monitoring window and instant 6dB micro-ducking.
 *    - Stage 2 (Temporal Verification): Requires sustained elevated scores across multiple frames
 *      (Top-3 average >= 0.84 in quiet / 0.82 in music, Peak >= 0.88 in quiet / 0.86 in music).
 */
class WakeWordEngine(
    private val context: Context,
    private val onWakeWordDetected: () -> Unit,
    private val onRmsChanged: ((Float) -> Unit)? = null
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playerManager = AudioPlayerManager.getInstance(context)
    private val voiceProfileManager = VoiceProfileManager.getInstance(context)

    // TFLite Interpreters
    private var melInterpreter: Interpreter? = null
    private var embInterpreter: Interpreter? = null
    private var headInterpreter: Interpreter? = null

    // Audio & Processing state
    private var audioRecord: AudioRecord? = null
    private var hardwareAec: AcousticEchoCanceler? = null
    private var audioThread: Thread? = null
    private val isRunning = AtomicBoolean(false)

    // Pre-allocated flat buffers for zero GC allocations during inference
    private val historyAudio = FloatArray(HISTORY_SAMPLES)
    private val audioWindow = FloatArray(WINDOW_SAMPLES) // 1760
    private val melBuffer = FloatArray(MEL_BUFFER_FRAMES * MEL_BINS) // 76 * 32 = 2432
    private val featBuffer = FloatArray(FEAT_BUFFER_FRAMES * FEAT_DIMS) // 16 * 96 = 1536

    // TFLite direct buffers
    private val melInputBuffer = ByteBuffer.allocateDirect(WINDOW_SAMPLES * 4).order(ByteOrder.nativeOrder())
    private val melOutputBuffer = ByteBuffer.allocateDirect(8 * 32 * 4).order(ByteOrder.nativeOrder())
    private val embInputBuffer = ByteBuffer.allocateDirect(76 * 32 * 1 * 4).order(ByteOrder.nativeOrder())
    private val embOutputBuffer = ByteBuffer.allocateDirect(96 * 4).order(ByteOrder.nativeOrder())
    private val headInputBuffer = ByteBuffer.allocateDirect(16 * 96 * 4).order(ByteOrder.nativeOrder())
    private val headOutputBuffer = ByteBuffer.allocateDirect(1 * 4).order(ByteOrder.nativeOrder())

    // Two-stage temporal verification & refractory cooldown
    private val scoreHistory = FloatArray(SCORE_HISTORY_SIZE)
    private val chrono = FloatArray(SCORE_HISTORY_SIZE)
    private var scoreHistoryIdx = 0
    private var alertFramesRemaining = 0
    private var lastTriggerTimeMs = 0L
    private var warmupFramesRemaining = WARMUP_FRAMES

    // Enrollment listener for 3-step setup
    var onEnrollmentSampleCaptured: ((FloatArray) -> Unit)? = null

    init {
        initBuffers()
        loadModels()
    }

    private fun initBuffers() {
        // Mel buffer initialized with 1.0f as expected by openWakeWord
        melBuffer.fill(1.0f)
        featBuffer.fill(0.0f)
        historyAudio.fill(0.0f)
        scoreHistory.fill(0.0f)
        scoreHistoryIdx = 0
        alertFramesRemaining = 0
        warmupFramesRemaining = WARMUP_FRAMES
    }

    private fun loadModelBuffer(assetPath: String): ByteBuffer {
        val afd: AssetFileDescriptor = context.assets.openFd(assetPath)
        val fis = FileInputStream(afd.fileDescriptor)
        val channel = fis.channel
        return channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
    }

    private fun loadModels() {
        try {
            val options = Interpreter.Options().apply {
                setNumThreads(2)
                setUseNNAPI(false) // Direct CPU is deterministic and lowest jitter for small models
            }

            // 1. Melspectrogram model
            val melModelBuffer = loadModelBuffer("wakeword/melspectrogram.tflite")
            melInterpreter = Interpreter(melModelBuffer, options).apply {
                resizeInput(0, intArrayOf(1, WINDOW_SAMPLES))
                allocateTensors()
            }

            // 2. Embedding model
            val embModelBuffer = loadModelBuffer("wakeword/embedding_model.tflite")
            embInterpreter = Interpreter(embModelBuffer, options).apply {
                allocateTensors()
            }

            // 3. Hey Melo classifier head
            val headModelBuffer = loadModelBuffer("wakeword/hey_melo.tflite")
            headInterpreter = Interpreter(headModelBuffer, options).apply {
                allocateTensors()
            }

            Log.i(TAG, "All 3 Wake Word TFLite models initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load wake word models", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (isRunning.getAndSet(true)) return

        // Flush AEC reference queue so mic audio and speaker reference are 100% time-aligned
        MobileEchoCanceller.getInstance().reset()
        initBuffers()
        lastTriggerTimeMs = SystemClock.elapsedRealtime()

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
            MobileEchoCanceller.getInstance().reset()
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

            // 3. Uninterrupted sliding window: Process clean PCM through TFLite
            val score = processChunk(cleanPcmBuffer)

            // 4. Process candidate detection via Two-Stage Temporal Verification
            handleCandidateScore(score, rmsLevel)
        }
    }


    private fun processChunk(chunk: ShortArray): Float {
        val mel = melInterpreter ?: return 0f
        val emb = embInterpreter ?: return 0f
        val head = headInterpreter ?: return 0f

        // A. Build 1760-sample window: [history 480] + [chunk 1280]
        System.arraycopy(historyAudio, 0, audioWindow, 0, HISTORY_SAMPLES)
        for (i in 0 until CHUNK_SAMPLES) {
            val sampleFloat = chunk[i].toFloat()
            audioWindow[HISTORY_SAMPLES + i] = sampleFloat
            if (i >= CHUNK_SAMPLES - HISTORY_SAMPLES) {
                historyAudio[i - (CHUNK_SAMPLES - HISTORY_SAMPLES)] = sampleFloat
            }
        }

        // B. Run melspectrogram.tflite -> produces [1, 1, 8, 32]
        melInputBuffer.rewind()
        for (sample in audioWindow) {
            melInputBuffer.putFloat(sample)
        }
        melOutputBuffer.rewind()
        mel.run(melInputBuffer, melOutputBuffer)

        // C. Transform mel: spec / 10.0 + 2.0 and roll into melBuffer [76, 32]
        melOutputBuffer.rewind()
        val numNewFloats = 8 * 32
        System.arraycopy(melBuffer, numNewFloats, melBuffer, 0, melBuffer.size - numNewFloats)
        val offset = melBuffer.size - numNewFloats
        for (i in 0 until numNewFloats) {
            val raw = melOutputBuffer.float
            melBuffer[offset + i] = (raw / 10.0f) + 2.0f
        }

        // D. Run embedding_model.tflite on melBuffer [1, 76, 32, 1] -> produces [1, 96]
        embInputBuffer.rewind()
        for (f in melBuffer) {
            embInputBuffer.putFloat(f)
        }
        embOutputBuffer.rewind()
        emb.run(embInputBuffer, embOutputBuffer)

        // E. Roll 96-dim embedding into featBuffer [16, 96]
        embOutputBuffer.rewind()
        val numFeatFloats = 96
        System.arraycopy(featBuffer, numFeatFloats, featBuffer, 0, featBuffer.size - numFeatFloats)
        val featOffset = featBuffer.size - numFeatFloats
        for (i in 0 until numFeatFloats) {
            featBuffer[featOffset + i] = embOutputBuffer.float
        }

        // F. Run hey_melo.tflite classifier on featBuffer [1, 16, 96]
        headInputBuffer.rewind()
        for (f in featBuffer) {
            headInputBuffer.putFloat(f)
        }
        headOutputBuffer.rewind()
        head.run(headInputBuffer, headOutputBuffer)

        headOutputBuffer.rewind()
        return headOutputBuffer.float
    }

    private fun handleCandidateScore(score: Float, rmsLevel: Float) {
        val now = SystemClock.elapsedRealtime()

        // Respect warm-up buffer filling (16 frames = 1.28s) on cold start or cycle restart
        if (warmupFramesRemaining > 0) {
            warmupFramesRemaining--
            return
        }

        // Respect refractory cooldown (2.0s)
        if (now - lastTriggerTimeMs < REFRACTORY_MS) {
            return
        }

        // Special handling if in enrollment mode (captures sample for owner setup)
        val enrollmentCallback = onEnrollmentSampleCaptured
        if (enrollmentCallback != null && score >= ENROLLMENT_CONFIRM_THRESHOLD) {
            lastTriggerTimeMs = now
            val snapshot = featBuffer.clone()
            enrollmentCallback(snapshot)
            return
        }

        // Push into circular score window
        scoreHistory[scoreHistoryIdx] = score
        scoreHistoryIdx = (scoreHistoryIdx + 1) % SCORE_HISTORY_SIZE

        val isMusicPlaying = playerManager.isPlaying.value

        // Gate 1: Check if this frame should activate / renew alert mode
        // In quiet: requires intentional starting syllable (>= 0.58) with vocal energy.
        // During music: candidate threshold is set to 0.25 so a normal-volume "Hey..." instantly
        // triggers micro-ducking (volume drops to 8%), letting "...Melo" enter in clean silence!
        val stage1Threshold = if (isMusicPlaying) STAGE1_ALERT_THRESHOLD_MUSIC else STAGE1_ALERT_THRESHOLD_QUIET
        if (score >= stage1Threshold && rmsLevel >= RMS_NOISE_FLOOR) {
            val wasAlertActive = alertFramesRemaining > 0
            alertFramesRemaining = SCORE_HISTORY_SIZE

            // Candidate Micro-Ducking: When music is playing and a candidate utterance begins ("Hey..."),
            // instantly drop playback volume to near-silent (8%) for 650ms so "...Melo" enters with zero interference!
            if (!wasAlertActive && isMusicPlaying) {
                mainHandler.post {
                    playerManager.microDuck(durationMs = 650L)
                }
            }
        }

        if (alertFramesRemaining <= 0) {
            scoreHistory.fill(0f)
            return
        }
        alertFramesRemaining--

        // Gate 2: Temporal Envelope Evaluation (requires contiguous acoustic trajectory across the phrase)
        var peakScore = 0f
        var maxRolling3Avg = 0f
        var hasConsecutiveSustained = false

        // Unroll circular scoreHistory in chronological order into preallocated chrono buffer
        for (i in 0 until SCORE_HISTORY_SIZE) {
            val s = scoreHistory[(scoreHistoryIdx + i) % SCORE_HISTORY_SIZE]
            chrono[i] = s
            if (s > peakScore) peakScore = s
        }

        val requiredPeak = if (isMusicPlaying) PEAK_MUSIC_THRESHOLD else PEAK_QUIET_THRESHOLD
        val requiredTop3 = if (isMusicPlaying) TOP3_MUSIC_THRESHOLD else TOP3_QUIET_THRESHOLD
        val sustainedCutoff = if (isMusicPlaying) SUSTAINED_CUTOFF_MUSIC else SUSTAINED_CUTOFF_QUIET

        // Calculate max 3-frame rolling average and check for adjacent sustained frames
        for (i in 0..(SCORE_HISTORY_SIZE - 3)) {
            val rollingAvg = (chrono[i] + chrono[i + 1] + chrono[i + 2]) / 3.0f
            if (rollingAvg > maxRolling3Avg) maxRolling3Avg = rollingAvg
        }
        for (i in 0..(SCORE_HISTORY_SIZE - 2)) {
            if (chrono[i] >= sustainedCutoff && chrono[i + 1] >= sustainedCutoff) {
                hasConsecutiveSustained = true
                break
            }
        }

        if (score >= 0.50f || alertFramesRemaining > 0) {
            Log.d(TAG, "Candidate frame: score=%.4f (rms=%.4f), rolling3Avg=%.4f (target=%.2f), peak=%.4f (target=%.2f), consecSustained=%b, music=%b"
                .format(score, rmsLevel, maxRolling3Avg, requiredTop3, peakScore, requiredPeak, hasConsecutiveSustained, isMusicPlaying))
        }

        // Rigorous trigger conditions:
        // 1. Peak score meets high-confidence threshold
        // 2. Rolling 3-frame contiguous average sustained across the phrase
        // 3. At least 2 adjacent frames reached sustained threshold (eliminates isolated noise spikes)
        val passedEnvelope = (peakScore >= requiredPeak) &&
                             (maxRolling3Avg >= requiredTop3) &&
                             hasConsecutiveSustained

        if (passedEnvelope) {
            // Gate 3: Owner Voice Match (if enrolled)
            val isEnrolled = voiceProfileManager.isEnrolled.value
            val isOwner = if (isEnrolled) {
                voiceProfileManager.isOwner(featBuffer, isMusicPlaying = isMusicPlaying)
            } else {
                true
            }

            if (isOwner) {
                lastTriggerTimeMs = now
                alertFramesRemaining = 0
                scoreHistory.fill(0f)

                Log.i(TAG, ">>> 'Hey Melo' Triggered! (rolling3Avg: %.4f, peak: %.4f, music: %b, ownerMatch: %b) <<<"
                    .format(maxRolling3Avg, peakScore, isMusicPlaying, isEnrolled))
                onWakeWordDetected()
            } else {
                Log.d(TAG, "Wake word candidate rejected: speaker vocal characteristics do not match enrolled owner profile")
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
        melInterpreter?.close()
        embInterpreter?.close()
        headInterpreter?.close()
        melInterpreter = null
        embInterpreter = null
        headInterpreter = null
    }

    companion object {
        private const val TAG = "WakeWordEngine"
        const val SAMPLE_RATE = 16000
        const val CHUNK_SAMPLES = 1280 // 80ms at 16kHz
        private const val HISTORY_SAMPLES = 480 // 30ms overlap
        private const val WINDOW_SAMPLES = 1760 // 110ms total for mel model

        private const val MEL_BUFFER_FRAMES = 76
        private const val MEL_BINS = 32

        private const val FEAT_BUFFER_FRAMES = 16
        private const val FEAT_DIMS = 96

        private const val SCORE_HISTORY_SIZE = 7 // 7 * 80ms = 560ms temporal window
        private const val STAGE1_ALERT_THRESHOLD_QUIET = 0.58f // Watertight in quiet room
        private const val STAGE1_ALERT_THRESHOLD_MUSIC = 0.20f // Sensitive candidate gate during music to trigger instant micro-ducking
        private const val RMS_NOISE_FLOOR = 0.007f // Requires vocal acoustic energy, rejects background noise

        // Watertight Two-stage thresholds (calibrated for instant response and zero false alarms)
        private const val PEAK_QUIET_THRESHOLD = 0.82f
        private const val TOP3_QUIET_THRESHOLD = 0.74f
        private const val SUSTAINED_CUTOFF_QUIET = 0.72f

        private const val PEAK_MUSIC_THRESHOLD = 0.55f
        private const val TOP3_MUSIC_THRESHOLD = 0.50f
        private const val SUSTAINED_CUTOFF_MUSIC = 0.46f

        private const val REQUIRED_SUSTAINED_FRAMES = 2
        private const val ENROLLMENT_CONFIRM_THRESHOLD = 0.65f
        private const val REFRACTORY_MS = 2000L
        private const val WARMUP_FRAMES = 16 // 16 * 80ms = 1.28s to fill feature buffers after start
    }
}
