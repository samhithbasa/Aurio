package com.samhith.aurio

import com.samhith.aurio.data.voice.WakeDecision
import com.samhith.aurio.data.voice.WakeNet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WakeNetTest {
    private val net = WakeNet(ByteBuffer.wrap(File("src/main/assets/wakeword/hey_melo.bin").readBytes()))

    /** Six recordings of 4 seconds over street noise, three with "Hey Melo", each followed by the scores the training program gave. */
    @Test
    fun `gives the same scores as the program that trained it`() {
        val file = ByteBuffer.wrap(javaClass.classLoader!!.getResourceAsStream("wake_reference.bin")!!.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val steps = 4 * 16000 / WakeNet.CHUNK
        repeat(6) { clip ->
            val sound = ShortArray(4 * 16000) { file.short }
            net.reset()
            val decision = WakeDecision()
            var heard = 0
            for (i in 0 until steps) {
                val score = net.score(sound.copyOfRange(i * WakeNet.CHUNK, (i + 1) * WakeNet.CHUNK))
                assertEquals("clip $clip step $i", file.float, score, 0.01f)
                if (decision.next(score) == WakeDecision.Step.HEARD) heard++
            }
            assertEquals("clip $clip", if (clip < 3) 1 else 0, heard)
        }
    }

    @Test
    fun `is quick enough to listen all day`() {
        val chunk = ShortArray(WakeNet.CHUNK) { (it * 37 % 2000 - 1000).toShort() }
        repeat(100) { net.score(chunk) }
        val start = System.nanoTime()
        repeat(125) { net.score(chunk) } // 10 seconds of sound
        val ms = (System.nanoTime() - start) / 1e6
        println("10 seconds of listening takes %.0f ms of work on this computer".format(ms))
        assertTrue("$ms ms", ms < 1000)
    }

    @Test
    fun `one loud click does not wake it but a steady score does, once`() {
        val decision = WakeDecision(heardAt = 0.6f, maybeAt = 0.2f)
        assertEquals(WakeDecision.Step.NOTHING, decision.next(0f))
        assertEquals(WakeDecision.Step.MAYBE, decision.next(1f))
        assertEquals(WakeDecision.Step.NOTHING, decision.next(0f))
        decision.next(0.9f)
        assertEquals(WakeDecision.Step.HEARD, decision.next(0.9f))
        repeat(20) { assertEquals(WakeDecision.Step.NOTHING, decision.next(0.9f)) }
    }
}
