package com.samhith.aurio

import com.samhith.aurio.data.player.BeatTracker
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class BeatTrackerTest {
    private fun track(sound: FloatArray, rate: Int): List<Long> {
        val beats = ArrayList<Long>()
        val tracker = BeatTracker { time, _ -> beats += time / 1000 }
        tracker.configure(rate)
        sound.forEachIndexed { i, v -> tracker.add(v, i * 1_000_000L / rate) }
        return beats
    }

    @Test
    fun vibrationsLandOnTheDrums() {
        val rate = 44100
        for (bpm in listOf(75, 90, 104, 120, 128, 140)) {
            val random = Random(bpm)
            val beat = 60.0 / bpm
            val sound = FloatArray(rate * 30) { i ->
                val t = i.toDouble() / rate
                val sinceKick = t % beat
                val sinceHat = t % (beat / 2)
                val kick = sin(2 * PI * (55 + 60 * exp(-sinceKick * 30)) * sinceKick) * exp(-sinceKick * 9) * 0.6
                val hat = random.nextDouble(-1.0, 1.0) * exp(-sinceHat * 60) * 0.12
                val chord = (sin(2 * PI * 220 * t) + sin(2 * PI * 277 * t) + sin(2 * PI * 330 * t)) * 0.08
                (kick + hat + chord).toFloat()
            }
            val beats = track(sound, rate).filter { it > 8000 }
            val errors = beats.map { time ->
                val phase = (time / 1000.0) % beat
                minOf(phase, beat - phase) * 1000
            }
            val good = errors.count { it < 45 }.toDouble() / errors.size
            println("$bpm bpm: ${beats.size} beats in 22 s, ${(good * 100).toInt()}% on the drum, middle error ${errors.sorted()[errors.size / 2].toInt()} ms")
            assertTrue("$bpm bpm: only ${(good * 100).toInt()}% on the drum", good > 0.9)
            val perBeat = beats.size / (22 / beat)
            assertTrue("$bpm bpm gave $perBeat vibrations per beat", listOf(0.5, 1.0, 2.0).any { abs(perBeat - it) < 0.12 * it })
        }
    }

    /** Optional: writes the beats of real songs to a file, to compare with another beat finder. */
    @Test
    fun realSongs() {
        val folder = File(System.getenv("AURIO_SONGS") ?: return)
        folder.listFiles { f -> f.extension == "raw" }?.sorted()?.forEach { file ->
            val shorts = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val sound = FloatArray(shorts.remaining()) { shorts.get(it) / 32768f }
            File(folder, file.nameWithoutExtension + ".beats").writeText(track(sound, 16000).joinToString("\n"))
        }
    }
}
