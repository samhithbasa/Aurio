package com.samhith.aurio.data.room

import kotlin.math.abs

/**
 * The server's clock, as seen from this phone. Phone clocks can be minutes wrong, so every phone in a
 * room measures how far its own timer is from the server and uses that one shared time.
 */
class RoomClock {
    private class Sample(val roundTrip: Long, val offset: Long, val takenAt: Long)

    private val samples = ArrayDeque<Sample>()

    @Volatile
    private var offset: Long? = null
    val isReady: Boolean get() = offset != null

    /** [sentAt] and [receivedAt] come from this phone's timer, [serverTime] from the server in between. */
    fun add(sentAt: Long, receivedAt: Long, serverTime: Long) {
        val roundTrip = (receivedAt - sentAt).coerceAtLeast(0)
        samples.addLast(Sample(roundTrip, serverTime + roundTrip / 2 - receivedAt, receivedAt))
        while (samples.size > 24 || receivedAt - samples.first().takenAt > 180_000) samples.removeFirst()
        // The quickest answers had the least time to be delayed, so they are the most exact
        val quickest = samples.minOf { it.roundTrip }
        val best = samples.filter { it.roundTrip <= quickest + 10 }
        offset = best.sumOf { it.offset } / best.size
    }

    fun reset() {
        samples.clear()
        offset = null
    }

    fun toServer(phoneTime: Long): Long = phoneTime + (offset ?: 0)
}

/** What a guest's phone should do right now to stay with the host. */
sealed interface SyncStep {
    data object Fine : SyncStep
    data class Seek(val positionMs: Long) : SyncStep
    data class Speed(val speed: Float) : SyncStep
}

/**
 * Keeps a guest on the host's exact spot in the song. A big gap is closed with one jump. A small one is
 * closed by playing 1 to 4 percent faster or slower for a moment, which nobody hears.
 */
class DriftCorrector {
    /** How much a jump itself costs on this phone. Learned from earlier jumps. */
    var seekCostMs = 120L
        private set
    private var speed = 1f
    private var smooth = 0f
    private var seen = 0
    private var quietUntil = 0L
    private var learning = false
    private var jumps = 0

    fun songChanged() {
        jumps = 0
        seen = 0
        speed = 1f
        learning = false
        quietUntil = 0
    }

    fun step(now: Long, positionMs: Long, expectedMs: Long): SyncStep {
        if (now < quietUntil) return SyncStep.Fine
        val drift = (positionMs - expectedMs).toFloat() // above zero: this phone is ahead
        if (learning) {
            learning = false
            if (abs(drift) < 1500) seekCostMs = (seekCostMs - (drift * 0.7f).toLong()).coerceIn(0, 1500)
        }
        // At the start of a song a small jump is not noticed and is quicker than catching up slowly
        if (abs(drift) > (if (jumps < 2) EARLY_JUMP_ABOVE_MS else JUMP_ABOVE_MS)) {
            jumps++
            learning = true
            seen = 0
            quietUntil = now + 1200
            speed = 1f
            return SyncStep.Seek((expectedMs + seekCostMs).coerceAtLeast(0))
        }
        smooth = if (seen == 0) drift else smooth * 0.6f + drift * 0.4f
        seen++
        if (seen < 3) return SyncStep.Fine
        val wanted = when {
            speed == 1f && abs(smooth) < START_ABOVE_MS -> 1f
            speed != 1f && (abs(smooth) < STOP_BELOW_MS || (smooth > 0) != (speed < 1f)) -> 1f
            else -> {
                val change = (abs(smooth) / 3000f).coerceIn(0.01f, 0.04f)
                val steps = Math.round(change * 100) / 100f
                if (smooth > 0) 1f - steps else 1f + steps
            }
        }
        if (wanted == speed) return SyncStep.Fine
        speed = wanted
        // The new speed is heard only after the sound already waiting in the phone has played
        quietUntil = now + 500
        seen = 0
        return SyncStep.Speed(wanted)
    }

    companion object {
        const val JUMP_ABOVE_MS = 350
        const val EARLY_JUMP_ABOVE_MS = 90
        const val START_ABOVE_MS = 25
        const val STOP_BELOW_MS = 10
    }
}
