package com.samhith.aurio.data.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 8D and 16D sound. The work is done in C++ (spatial_engine.cpp) with real ear measurements:
 * - 8D: the whole song circles the head.
 * - 16D: the voice, the instruments and the bright sounds circle separately, some of them the other way.
 */
class SpatialAudioProcessor(
    private val settings: SpatialAudioManager
) : BaseAudioProcessor() {

    private var engine = 0L
    private var engineRate = 0
    private var inputChannels = 2
    private var copy: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private val live = FloatArray(4)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
    }

    override fun onFlush() {
        inputChannels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val rate = inputAudioFormat.sampleRate
        if (rate > 0 && rate != engineRate) {
            release()
            engine = if (isLibraryLoaded) settings.earMeasurements()?.let { nativeCreate(rate, it) } ?: 0L else 0L
            engineRate = rate
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val frames = inputBuffer.remaining() / (2 * inputChannels)
        if (frames == 0) return
        val output = replaceOutputBuffer(frames * 4)
        val mode = settings.mode.value

        if (mode == SpatialMode.OFF || engine == 0L) {
            for (i in 0 until frames) {
                val left = inputBuffer.short
                val right = if (inputChannels > 1) inputBuffer.short else left
                for (extra in 2 until inputChannels) inputBuffer.short
                output.putShort(left)
                output.putShort(right)
            }
        } else {
            val source = if (inputBuffer.isDirect) inputBuffer else copyOf(inputBuffer)
            nativeProcess(
                engine, source, source.position(), inputChannels, frames, output,
                if (mode == SpatialMode.EIGHT_D) 1 else 2,
                settings.rotationSeconds.value, settings.intensity.value, live
            )
            output.position(frames * 4)
            settings.liveAngle = live[0]
            settings.liveBeatAngle = live[1]
            settings.liveAirAngle = live[2]
            if (live[3] > 0f) settings.lastBeatAtNanos = System.nanoTime()
        }
        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }

    private fun copyOf(source: ByteBuffer): ByteBuffer {
        if (copy.capacity() < source.remaining()) {
            copy = ByteBuffer.allocateDirect(source.remaining()).order(ByteOrder.nativeOrder())
        }
        copy.clear()
        copy.put(source.duplicate())
        copy.flip()
        return copy
    }

    override fun onReset() = release()

    private fun release() {
        if (engine != 0L) nativeRelease(engine)
        engine = 0L
        engineRate = 0
    }

    private external fun nativeCreate(sampleRate: Int, ears: ShortArray): Long
    private external fun nativeProcess(
        handle: Long, input: ByteBuffer, inputOffset: Int, channels: Int, frames: Int,
        output: ByteBuffer, mode: Int, secondsPerTurn: Float, depth: Float, live: FloatArray
    )
    private external fun nativeRelease(handle: Long)

    private companion object {
        val isLibraryLoaded = runCatching { System.loadLibrary("voice_canceller") }.isSuccess
    }
}
