package com.samhith.aurio

import com.samhith.aurio.data.room.DriftCorrector
import com.samhith.aurio.data.room.RoomClock
import com.samhith.aurio.data.room.SyncStep
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class RoomSyncTest {

    @Test
    fun clockIsExactDespiteABusyNetwork() {
        for (seed in 0 until 200) {
            val random = Random(seed)
            val clock = RoomClock()
            val truth = random.nextLong(-5_000_000, 5_000_000)
            var now = 100_000L
            repeat(12) {
                val out = 30 + random.nextLong(if (random.nextInt(3) == 0) 400 else 25)
                val back = 30 + random.nextLong(if (random.nextInt(3) == 0) 400 else 25)
                clock.add(now, now + out + back, now + out + truth)
                now += 250
            }
            val error = clock.toServer(0) - truth
            assertTrue("seed $seed is $error ms wrong", abs(error) <= 25)
        }
    }

    /** A pretend phone: jumps cost time, speed changes are heard late, readings shake a little. */
    private class Phone(val random: Random, var position: Double) {
        val seekCost = random.nextLong(40, 600)
        var stalledUntil = 0L
        var speed = 1f
        var nextSpeed = 1f
        var speedAt = 0L

        fun tick(now: Long) {
            if (now >= speedAt) speed = nextSpeed
            if (now >= stalledUntil) position += 10.0 * speed * 1.00005
        }

        fun reading() = position.toLong() + random.nextLong(-4, 5)
    }

    @Test
    fun guestsReachTheHostAndStayThere() {
        val finals = ArrayList<Long>()
        val times = ArrayList<Long>()
        for (seed in 0 until 300) {
            val random = Random(seed)
            val phone = Phone(random, random.nextLong(0, 4000).toDouble())
            val corrector = DriftCorrector()
            val hostStart = 2000L
            var together = -1L
            var jumps = 0
            for (now in 0L..60_000L step 10) {
                phone.tick(now)
                if (now % 100 == 0L && now >= phone.stalledUntil) {
                    when (val step = corrector.step(now, phone.reading(), hostStart + now)) {
                        is SyncStep.Seek -> {
                            jumps++
                            phone.position = step.positionMs.toDouble()
                            phone.stalledUntil = now + phone.seekCost
                        }
                        is SyncStep.Speed -> {
                            phone.nextSpeed = step.speed
                            phone.speedAt = now + 400
                        }
                        SyncStep.Fine -> {}
                    }
                }
                val drift = abs(phone.position - (hostStart + now))
                if (drift < 40) { if (together < 0) together = now } else if (now < 30_000) together = -1
                if (now > 30_000) assertTrue("seed $seed drifted to $drift ms at $now", drift < 60)
            }
            assertTrue("seed $seed jumped $jumps times", jumps <= 4)
            finals += abs(phone.position - (hostStart + 60_000)).toLong()
            times += together
        }
        println("drift after a minute: middle ${finals.sorted()[150]} ms, worst ${finals.max()} ms; together after: middle ${times.sorted()[150]} ms, worst ${times.max()} ms")
    }
}
