package com.samhith.aurio.data.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.samhith.aurio.data.voice.MobileEchoCanceller
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Custom ExoPlayer AudioProcessor that intercepts raw decoded 16-bit PCM audio frames
 * right before they reach the phone's speakers / AudioTrack DAC.
 * 
 * Downmixes multichannel audio to mono, resamples to 16,000 Hz with continuous phase tracking,
 * and streams the reference signal into MobileEchoCanceller for real-time barge-in cancellation.
 * 
 * Speaker audio output is passed through 100% bit-exact and unaffected.
 */
class PlaybackReferenceAudioProcessor(
    private val echoCanceller: MobileEchoCanceller = MobileEchoCanceller.getInstance()
) : BaseAudioProcessor() {

    private var inputSampleRate = 44100
    private var inputChannelCount = 2
    private var resamplePhase = 0.0
    private var lastMonoSample = 0.0f
    private var hasLastSample = false

    // Reusable buffers to avoid GC allocations during high-frequency playback callbacks
    private var monoBuffer = ShortArray(4096)
    private var resampled16kBuffer = ShortArray(4096)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        inputSampleRate = inputAudioFormat.sampleRate
        inputChannelCount = inputAudioFormat.channelCount
        resamplePhase = 0.0
        lastMonoSample = 0.0f
        hasLastSample = false
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val remaining = inputBuffer.remaining()

        val duplicate = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val totalShorts = duplicate.remaining() / 2

        if (totalShorts > 0 && inputChannelCount > 0) {
            val frames = totalShorts / inputChannelCount
            if (monoBuffer.size < frames + 1) {
                monoBuffer = ShortArray((frames + 1) * 2)
            }

            // Index 0 holds the last sample from the previous buffer for seamless boundary interpolation
            val startIdx = if (hasLastSample) 1 else 0
            if (!hasLastSample) {
                monoBuffer[0] = 0
            } else {
                monoBuffer[0] = lastMonoSample.toInt().toShort()
            }

            // 1. Downmix multichannel to mono into monoBuffer starting at index 1
            if (inputChannelCount >= 2) {
                var frameIdx = startIdx
                while (frameIdx < frames + startIdx && duplicate.remaining() >= inputChannelCount * 2) {
                    val left = duplicate.short.toInt()
                    val right = duplicate.short.toInt()
                    // Skip any additional surround channels if present
                    for (c in 2 until inputChannelCount) {
                        duplicate.short
                    }
                    monoBuffer[frameIdx++] = ((left + right) shr 1).toShort()
                }
            } else {
                for (i in 0 until frames) {
                    monoBuffer[startIdx + i] = duplicate.short
                }
            }

            // 2. Continuous-phase streaming resampler to 16,000 Hz
            val targetRate = 16000.0
            val step = inputSampleRate.toDouble() / targetRate
            val expected16kCount = (frames / step).toInt() + 4
            if (resampled16kBuffer.size < expected16kCount) {
                resampled16kBuffer = ShortArray(expected16kCount * 2)
            }

            var outIdx = 0
            val totalAvailable = frames.toDouble()
            if (hasLastSample) {
                while (resamplePhase < totalAvailable) {
                    val idx = resamplePhase.toInt()
                    val frac = (resamplePhase - idx).toFloat()
                    val s0 = monoBuffer[idx].toFloat()
                    val s1 = monoBuffer[idx + 1].toFloat()
                    val interpolated = s0 + frac * (s1 - s0)
                    resampled16kBuffer[outIdx++] = interpolated.toInt().coerceIn(
                        Short.MIN_VALUE.toInt(),
                        Short.MAX_VALUE.toInt()
                    ).toShort()
                    resamplePhase += step
                }
                lastMonoSample = monoBuffer[frames].toFloat()
            } else {
                while (resamplePhase < totalAvailable) {
                    val idx = resamplePhase.toInt()
                    val frac = (resamplePhase - idx).toFloat()
                    val s0 = monoBuffer[idx].toFloat()
                    val nextIdx = (idx + 1).coerceAtMost(frames - 1)
                    val s1 = monoBuffer[nextIdx].toFloat()
                    val interpolated = s0 + frac * (s1 - s0)
                    resampled16kBuffer[outIdx++] = interpolated.toInt().coerceIn(
                        Short.MIN_VALUE.toInt(),
                        Short.MAX_VALUE.toInt()
                    ).toShort()
                    resamplePhase += step
                }
                lastMonoSample = monoBuffer[frames - 1].toFloat()
                hasLastSample = true
            }
            resamplePhase -= totalAvailable

            // 3. Feed 16kHz mono reference to Echo Canceller
            if (outIdx > 0) {
                echoCanceller.feedPlaybackReference(resampled16kBuffer, 0, outIdx)
            }
        }

        // 4. Pass through unchanged PCM audio to the DAC output buffer
        val outputBuffer = replaceOutputBuffer(remaining)
        outputBuffer.put(inputBuffer)
        outputBuffer.flip()
    }

    override fun onFlush() {
        resamplePhase = 0.0
        lastMonoSample = 0.0f
        hasLastSample = false
        echoCanceller.reset()
    }

    override fun onReset() {
        resamplePhase = 0.0
        lastMonoSample = 0.0f
        hasLastSample = false
        echoCanceller.reset()
    }
}
