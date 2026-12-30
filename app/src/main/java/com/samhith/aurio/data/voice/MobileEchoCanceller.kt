package com.samhith.aurio.data.voice

import android.util.Log

/**
 * MobileEchoCanceller: Hardware-independent native Acoustic Echo Cancellation (AEC).
 * 
 * Intercepts digital audio played through mobile speakers (via ExoPlayer)
 * and subtracts it from microphone recordings in real-time, outputting clean,
 * echo-free human speech.
 */
class MobileEchoCanceller private constructor(
    sampleRate: Int = 16000,
    frameSize: Int = 160,
    filterLengthMs: Int = 250
) {
    private var nativeHandle: Long = 0

    init {
        if (isNativeLoaded) {
            try {
                nativeHandle = nativeCreate(sampleRate, frameSize, filterLengthMs)
                Log.i(TAG, "MobileEchoCanceller native engine initialized (handle=$nativeHandle)")
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to create native EchoCanceller instance", e)
            }
        } else {
            Log.w(TAG, "Native library voice_canceller not loaded, AEC operating in passthrough mode")
        }
    }

    /**
     * Feeds raw PCM samples being sent to the phone's speakers (from ExoPlayer).
     */
    fun feedPlaybackReference(renderPcm: ShortArray, offset: Int = 0, length: Int = renderPcm.size) {
        if (nativeHandle != 0L) {
            nativeFeedRender(nativeHandle, renderPcm, offset, length)
        }
    }

    /**
     * Takes raw microphone input, mathematically subtracts the speaker music,
     * and outputs echo-free speech into cleanOut.
     */
    fun processCapture(
        capturePcm: ShortArray,
        capOffset: Int = 0,
        cleanOut: ShortArray,
        outOffset: Int = 0,
        length: Int = capturePcm.size
    ) {
        if (nativeHandle != 0L) {
            nativeProcessCapture(nativeHandle, capturePcm, capOffset, cleanOut, outOffset, length)
        } else {
            // Fallback: copy without modification if native handle is invalid
            System.arraycopy(capturePcm, capOffset, cleanOut, outOffset, length)
        }
    }

    /** The player's own volume (0..1), so ducking the music does not confuse the echo model. */
    fun setPlaybackGain(gain: Float) {
        if (nativeHandle != 0L) nativeSetPlaybackGain(nativeHandle, gain)
    }

    fun reset() {
        if (nativeHandle != 0L) {
            nativeReset(nativeHandle)
        }
    }

    fun release() {
        if (nativeHandle != 0L) {
            nativeRelease(nativeHandle)
            nativeHandle = 0L
            Log.i(TAG, "MobileEchoCanceller released")
        }
    }

    protected fun finalize() {
        release()
    }

    private external fun nativeCreate(sampleRate: Int, frameSize: Int, filterLengthMs: Int): Long
    private external fun nativeFeedRender(handle: Long, renderPcm: ShortArray, offset: Int, length: Int)
    private external fun nativeProcessCapture(
        handle: Long,
        capturePcm: ShortArray, capOffset: Int,
        cleanOut: ShortArray, outOffset: Int,
        length: Int
    )
    private external fun nativeSetPlaybackGain(handle: Long, gain: Float)
    private external fun nativeReset(handle: Long)
    private external fun nativeRelease(handle: Long)

    companion object {
        private const val TAG = "MobileEchoCanceller"
        private var isNativeLoaded = false

        init {
            try {
                System.loadLibrary("voice_canceller")
                isNativeLoaded = true
                Log.d(TAG, "Native voice_canceller library loaded successfully")
            } catch (e: Throwable) {
                Log.w(TAG, "Could not load native voice_canceller library: ${e.message}")
            }
        }

        @Volatile
        private var instance: MobileEchoCanceller? = null

        fun getInstance(): MobileEchoCanceller {
            return instance ?: synchronized(this) {
                instance ?: MobileEchoCanceller().also { instance = it }
            }
        }
    }
}
