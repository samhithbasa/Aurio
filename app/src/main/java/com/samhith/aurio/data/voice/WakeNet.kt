package com.samhith.aurio.data.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Knows "Hey Melo". Give it 80 ms of sound at a time and it says how sure it is, from 0 to 1.
 *
 * It was trained on the phrase in many voices, slow and fast, with fresh traffic, TV speech, music and
 * the phone's own playback mixed in every time. It remembers what it needs from earlier sound, so each
 * step only works on what is new, which keeps it light on the battery.
 */
class WakeNet(file: ByteBuffer) {
    private val data = file.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
    private fun take(n: Int) = FloatArray(n).also { data.get(it) }

    private val width = data.get().toInt()
    private val blockCount = data.get().toInt()
    private val kernel = data.get().toInt()
    private val dilations = IntArray(blockCount) { data.get().toInt() }

    private val inScale = take(BANDS)
    private val inShift = take(BANDS)
    private val firstWeights = take(width * BANDS * FIRST_KERNEL) // [out][band][time]
    private val firstBias = take(width)
    private val blocks = Array(blockCount) { Block(dilations[it]) }
    private val outWeights = take(width)
    private val outBias = data.get()

    private val sound = FloatArray(WINDOW - HOP + CHUNK)
    private val bands = SoundBands()
    private val frames = Array(FIRST_KERNEL) { FloatArray(BANDS) } // the newest five, oldest first
    private var x = FloatArray(width)

    fun reset() {
        sound.fill(0f)
        frames.forEach { it.fill(0f) }
        blocks.forEach { it.reset() }
    }

    fun score(chunk: ShortArray): Float {
        System.arraycopy(sound, CHUNK, sound, 0, WINDOW - HOP)
        for (i in 0 until CHUNK) sound[WINDOW - HOP + i] = chunk[i] / 32768f
        var sum = 0f
        for (f in 0 until FRAMES) {
            val oldest = frames[0]
            for (i in 1 until FIRST_KERNEL) frames[i - 1] = frames[i]
            frames[FIRST_KERNEL - 1] = oldest
            bands.compute(sound, f * HOP, oldest)
            for (b in 0 until BANDS) oldest[b] = oldest[b] * inScale[b] + inShift[b]
            if (f % 2 == 1) sum += step()
        }
        return 1f / (1f + exp(-sum / (FRAMES / 2)))
    }

    private fun step(): Float {
        for (o in 0 until width) {
            var sum = firstBias[o]
            for (t in 0 until FIRST_KERNEL) {
                val frame = frames[t]
                for (b in 0 until BANDS) sum += frame[b] * firstWeights[(o * BANDS + b) * FIRST_KERNEL + t]
            }
            x[o] = max(0f, sum)
        }
        for (block in blocks) block.run(x)
        var out = outBias
        for (i in 0 until width) out += x[i] * outWeights[i]
        return out
    }

    /** Looks back over time in each channel, then mixes the channels, and adds the result to what came in. */
    private inner class Block(private val dilation: Int) {
        private val timeWeights = take(width * kernel)
        private val timeBias = take(width)
        private val mixWeights = take(width * width)
        private val mixBias = take(width)
        private val past = Array((kernel - 1) * dilation + 1) { FloatArray(width) }
        private var at = 0
        private val middle = FloatArray(width)

        fun reset() = past.forEach { it.fill(0f) }

        fun run(x: FloatArray) {
            at = (at + 1) % past.size
            System.arraycopy(x, 0, past[at], 0, width)
            System.arraycopy(timeBias, 0, middle, 0, width)
            for (k in 0 until kernel) {
                val row = past[(at - (kernel - 1 - k) * dilation + past.size) % past.size]
                for (c in 0 until width) middle[c] += row[c] * timeWeights[c * kernel + k]
            }
            for (c in 0 until width) middle[c] = max(0f, middle[c])
            for (o in 0 until width) {
                var sum = mixBias[o]
                val from = o * width
                for (i in 0 until width) sum += middle[i] * mixWeights[from + i]
                x[o] = max(0f, x[o] + sum)
            }
        }
    }

    /** How loud each of 40 pitch bands is in 25 ms of sound, as a logarithm, like hearing. */
    private class SoundBands {
        private val curve = FloatArray(WINDOW) { (0.5 - 0.5 * cos(2 * PI * it / WINDOW)).toFloat() }
        private val cosines = FloatArray(FFT / 2) { cos(2 * PI * it / FFT).toFloat() }
        private val sines = FloatArray(FFT / 2) { -sin(2 * PI * it / FFT).toFloat() }
        private val re = FloatArray(FFT)
        private val im = FloatArray(FFT)
        private val from = IntArray(BANDS)
        private val weights: Array<FloatArray>

        init {
            fun mel(hz: Double) = 2595 * log10(1 + hz / 700)
            val edges = DoubleArray(BANDS + 2) {
                700 * (10.0.pow((mel(60.0) + (mel(7600.0) - mel(60.0)) * it / (BANDS + 1)) / 2595) - 1)
            }
            weights = Array(BANDS) { b ->
                val all = FloatArray(FFT / 2 + 1) { i ->
                    val hz = i * 16000.0 / FFT
                    max(0.0, min((hz - edges[b]) / (edges[b + 1] - edges[b]), (edges[b + 2] - hz) / (edges[b + 2] - edges[b + 1]))).toFloat()
                }
                val first = all.indexOfFirst { it > 0 }
                if (first < 0) FloatArray(0) else {
                    from[b] = first
                    all.copyOfRange(first, all.indexOfLast { it > 0 } + 1)
                }
            }
        }

        fun compute(sound: FloatArray, offset: Int, out: FloatArray) {
            for (i in 0 until FFT) {
                val j = Integer.reverse(i) ushr (32 - FFT_BITS)
                re[j] = if (i < WINDOW) sound[offset + i] * curve[i] else 0f
                im[j] = 0f
            }
            var half = 1
            while (half < FFT) {
                val jump = FFT / (2 * half)
                for (start in 0 until FFT step 2 * half) for (k in 0 until half) {
                    val a = start + k
                    val b = a + half
                    val c = cosines[k * jump]
                    val s = sines[k * jump]
                    val r = re[b] * c - im[b] * s
                    val i = re[b] * s + im[b] * c
                    re[b] = re[a] - r
                    im[b] = im[a] - i
                    re[a] += r
                    im[a] += i
                }
                half *= 2
            }
            for (b in 0 until BANDS) {
                var sum = 0f
                for (i in weights[b].indices) {
                    val at = from[b] + i
                    sum += weights[b][i] * (re[at] * re[at] + im[at] * im[at])
                }
                out[b] = ln(sum + 1e-6f)
            }
        }
    }

    companion object {
        const val CHUNK = 1280 // 80 ms at 16 kHz
        private const val HOP = 160
        private const val FRAMES = CHUNK / HOP
        private const val WINDOW = 400
        private const val FFT = 512
        private const val FFT_BITS = 9
        private const val BANDS = 40
        private const val FIRST_KERNEL = 5
    }
}
