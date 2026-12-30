package com.samhith.aurio.data.player

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Finds the beat of a song the way a listener taps along: it learns the tempo, predicts the next beat
 * and keeps the prediction locked to the drums. Plain Kotlin with no Android code, so it can be tested on a PC.
 *
 * Every 10 ms of sound becomes one "how much did something just hit" number. The tempo is the spacing at
 * which those hits repeat. Halfway to the next beat, its exact place is predicted (Stark's "BTrack" method).
 */
class BeatTracker(private val onBeat: (timeUs: Long, strength: Float) -> Unit) {

    private var hop = 441
    private var lowCoef = 0f
    private var highCoef = 0f
    private var low1 = 0f
    private var low2 = 0f
    private var smooth = 0f
    private var lowEnergy = 0.0
    private var highEnergy = 0.0
    private var filled = 0
    private var hopStartUs = 0L

    private val hits = FloatArray(SIZE)   // how hard something hit, per 10 ms
    private val score = FloatArray(SIZE)  // hits that also fit the tempo
    private val prevLow = FloatArray(3)
    private val prevHigh = FloatArray(3)
    private var frame = 0L
    private var hitLevel = 0f

    private var period = 50f              // 10 ms steps between beats: 50 = 120 beats a minute
    private var framesToBeat = 25
    private var framesToPredict = 0
    private var waiting: Float = -1f      // predicted beat still to be reported, as its place in frames

    fun configure(sampleRate: Int) {
        hop = max(1, sampleRate / 100)
        lowCoef = (1.0 - exp(-2.0 * Math.PI * 130.0 / sampleRate)).toFloat()
        highCoef = (1.0 - exp(-2.0 * Math.PI * 2500.0 / sampleRate)).toFloat()
        reset()
    }

    fun reset() {
        low1 = 0f; low2 = 0f; smooth = 0f
        lowEnergy = 0.0; highEnergy = 0.0
        filled = 0
        hits.fill(0f); score.fill(0f); prevLow.fill(0f); prevHigh.fill(0f)
        frame = 0; hitLevel = 0f
        framesToBeat = 25; framesToPredict = 0; waiting = -1f
    }

    /** [timeUs] is the song time of this sample. */
    fun add(sample: Float, timeUs: Long) {
        if (filled == 0) hopStartUs = timeUs
        low1 += (sample - low1) * lowCoef
        low2 += (low1 - low2) * lowCoef
        smooth += (sample - smooth) * highCoef
        val high = sample - smooth
        lowEnergy += low2 * low2
        highEnergy += high * high
        if (++filled == hop) {
            endHop()
            filled = 0; lowEnergy = 0.0; highEnergy = 0.0
        }
    }

    private fun rise(energy: Double, floor: Double, previous: FloatArray): Float {
        val level = ln(energy / hop + floor).toFloat()
        val up = if (frame < 3) 0f else max(0f, level - max(previous[0], max(previous[1], previous[2])))
        previous[(frame % 3).toInt()] = level
        return min(up, 4f)
    }

    private fun at(i: Long) = (i and MASK).toInt()

    private fun endHop() {
        // Quiet parts get a floor, so hiss and room noise never count as a drum
        val hit = rise(lowEnergy, 2e-5, prevLow) + 0.45f * rise(highEnergy, 1e-5, prevHigh)
        hits[at(frame)] = hit
        hitLevel = max(hit, hitLevel * 0.9985f)

        // Best earlier moment, about one beat ago, that this moment follows
        var best = 0f
        val from = (period * 0.6f).roundToInt()
        val to = (period * 1.6f).roundToInt()
        for (lag in from..to) {
            if (lag > frame) break
            best = max(best, score[at(frame - lag)] * fit(lag))
        }
        score[at(frame)] = 0.1f * hit + 0.9f * best

        if (frame >= 200 && frame % 50 == 0L) updateTempo()

        if (framesToPredict-- == 0) predict()
        if (framesToBeat-- == 0) framesToPredict = (period / 2).roundToInt()

        val beat = waiting
        // Looks 50 ms past the prediction, to move onto the real drum hit
        if (beat >= 0 && frame >= beat + REACH) {
            waiting = -1f
            var strongest = 0f
            var place = beat.toLong()
            for (f in (beat.toLong() - REACH)..(beat.toLong() + REACH)) {
                if (f < 0) continue
                val h = hits[at(f)] * (1f - 0.06f * kotlin.math.abs(f - beat.toLong()))
                if (h > strongest) { strongest = h; place = f }
            }
            val strength = if (hitLevel > 0f) strongest / hitLevel else 0f
            if (frame > 200 && hitLevel > 0.5f && strength > 0.16f) {
                onBeat(hopStartUs - (frame - place) * 10_000L, min(1f, strength))
            }
        }
        frame++
    }

    /** How well a gap of [lag] matches the tempo: 1 when equal, falling quickly on both sides. */
    private fun fit(lag: Int): Float {
        val x = 5f * ln(lag / period)
        return exp(-0.5f * x * x)
    }

    private fun predict() {
        // Runs the score forward without new sound and takes its highest point as the next beat
        val span = period.roundToInt()
        val ahead = FloatArray(span + 1)
        var best = -1f
        var place = span / 2
        for (n in 1..span) {
            var v = 0f
            for (lag in (period * 0.6f).roundToInt()..(period * 1.6f).roundToInt()) {
                val back = lag - n
                val s = if (back >= 0) { if (back > frame) 0f else score[at(frame - back)] } else ahead[n - lag]
                v = max(v, s * fit(lag))
            }
            ahead[n] = v
            val x = (n - period / 2) / (period / 2)
            val w = v * exp(-0.5f * x * x)
            if (w > best) { best = w; place = n }
        }
        framesToBeat = place
        waiting = (frame + place).toFloat()
    }

    private fun updateTempo() {
        val length = min(frame, 600L).toInt()
        var mean = 0f
        for (i in 0 until length) mean += hits[at(frame - i)]
        mean /= length
        val same = FloatArray(MAX_LAG * 4 + 1)
        for (lag in MIN_LAG / 2..min(MAX_LAG * 4, length - 50)) {
            var sum = 0f
            for (i in 0 until length - lag) {
                sum += (hits[at(frame - i)] - mean) * (hits[at(frame - i - lag)] - mean)
            }
            same[lag] = max(0f, sum / (length - lag))
        }
        var best = 0f
        var bestLag = period
        for (lag in MIN_LAG..MAX_LAG) {
            // A real beat also repeats after 2, 3 and 4 beats
            var sum = same[lag]
            for (m in 2..4) {
                var peak = 0f
                for (d in -1..1) same.getOrNull(lag * m + d)?.let { peak = max(peak, it) }
                sum += peak / m
            }
            val natural = ln(lag / 52f) / 0.55f            // people tap near 115 beats a minute
            val steady = ln(lag / period) / 0.35f          // and a song rarely changes its tempo
            val w = sum * exp(-0.5f * natural * natural) * (1f + 0.35f * exp(-0.5f * steady * steady * 25f))
            if (w > best) { best = w; bestLag = lag.toFloat() }
        }
        if (best > 0f) {
            period = if (kotlin.math.abs(bestLag - period) < 3f) period * 0.6f + bestLag * 0.4f else bestLag
        }
    }

    private companion object {
        const val SIZE = 1024
        const val MASK = (SIZE - 1).toLong()
        const val MIN_LAG = 33   // 182 beats a minute
        const val MAX_LAG = 92   // 65 beats a minute
        const val REACH = 5L
    }
}
