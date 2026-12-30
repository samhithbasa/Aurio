package com.samhith.aurio.data.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Listens to the song on its way to the speaker. ExoPlayer decodes up to a second ahead, so a beat found here
 * is still in the future. Each beat is kept until the speaker is about to play it, then handed over for a buzz.
 */
@OptIn(UnstableApi::class)
class BeatAudioSink(sink: AudioSink, private val haptics: MusicHapticsManager) : ForwardingAudioSink(sink) {

    private class Beat(val timeUs: Long, val strength: Float)

    private val upcoming = ArrayDeque<Beat>()
    private val tracker = BeatTracker { timeUs, strength -> upcoming.addLast(Beat(timeUs, strength)) }
    private var channels = 2
    private var sampleRate = 0
    private var readable = false
    private var lastBufferUs = C.TIME_UNSET
    private var expectedUs = C.TIME_UNSET

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        readable = inputFormat.pcmEncoding == C.ENCODING_PCM_16BIT && inputFormat.sampleRate > 0
        if (readable && inputFormat.sampleRate != sampleRate) {
            sampleRate = inputFormat.sampleRate
            tracker.configure(sampleRate)
        }
        channels = inputFormat.channelCount.coerceAtLeast(1)
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // A full speaker buffer makes ExoPlayer offer the same block again: only listen the first time
        if (readable && haptics.isEnabled.value && presentationTimeUs != lastBufferUs) {
            lastBufferUs = presentationTimeUs
            if (expectedUs != C.TIME_UNSET && kotlin.math.abs(presentationTimeUs - expectedUs) > 200_000) {
                tracker.reset() // a jump inside the song
                upcoming.clear()
            }
            val view = buffer.duplicate().order(ByteOrder.nativeOrder())
            val frames = view.remaining() / (2 * channels)
            for (i in 0 until frames) {
                var sum = 0
                for (c in 0 until channels) sum += view.short
                tracker.add(sum / (32768f * channels), presentationTimeUs + i * 1_000_000L / sampleRate)
            }
            expectedUs = presentationTimeUs + frames * 1_000_000L / sampleRate
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    /** ExoPlayer asks for this about every 10 ms while playing. It is the moment the listener hears now. */
    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val heardUs = super.getCurrentPositionUs(sourceEnded)
        if (heardUs != AudioSink.CURRENT_POSITION_NOT_SET) {
            while (upcoming.isNotEmpty()) {
                val waitMs = (upcoming.first().timeUs - heardUs) / 1000 - MOTOR_START_MS
                if (waitMs > 30) break
                val beat = upcoming.removeFirst()
                if (waitMs > -60) haptics.beatAt(waitMs.coerceAtLeast(0), beat.strength)
            }
        }
        return heardUs
    }

    override fun pause() {
        haptics.cancelPending()
        super.pause()
    }

    override fun flush() {
        clear()
        super.flush()
    }

    override fun reset() {
        clear()
        super.reset()
    }

    private fun clear() {
        upcoming.clear()
        tracker.reset()
        lastBufferUs = C.TIME_UNSET
        expectedUs = C.TIME_UNSET
        haptics.cancelPending()
    }

    private companion object {
        /** A phone's vibration motor needs about this long before you feel it. */
        const val MOTOR_START_MS = 25L
    }
}
