package com.samhith.aurio

import com.samhith.aurio.data.voice.VoiceCommand
import com.samhith.aurio.data.voice.VoiceCommand.*
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandTest {
    private fun check(vararg cases: Pair<String, VoiceCommand?>) =
        cases.forEach { (said, meant) -> assertEquals("\"$said\"", meant, VoiceCommand.parse(said)) }

    @Test
    fun songNames() = check(
        "play arijit" to Play("arijit"),
        "Play Arijit Singh" to Play("arijit singh"),
        "play a sky full of stars" to Play("a sky full of stars"),
        "play the weeknd" to Play("the weeknd"),
        "play don't stop" to Play("don't stop"),
        "play back in black" to Play("back in black"),
        "play next to me" to Play("next to me"),
        "play songs by anirudh" to Play("anirudh"),
        "hey melo play some music by adele please" to Play("adele"),
        "can you play the song called believer" to Play("believer"),
        "play Butta Bomma" to Play("butta bomma"),
        "play నాటు నాటు" to Play("నాటు నాటు"),
    )

    @Test
    fun controls() = check(
        "play" to Resume, "play music" to Resume, "resume the song" to Resume,
        "play the next song" to Next, "next" to Next, "skip this" to Next,
        "pause" to Pause, "stop the music" to Pause, "stopwatch" to null,
        "go back" to Previous, "previous song" to Previous, "background" to null,
        "start over" to Restart, "shuffle" to Shuffle(null), "turn off shuffle" to Shuffle(false),
        "volume 60 percent" to Volume(60), "set volume to 80" to Volume(80), "volume up" to VolumeStep(true),
        "turn it down please" to VolumeStep(false), "like this song" to Like(true), "unlike this song" to Like(false),
        "what song is this" to WhatSong, "" to null, "tell me a joke" to null,
    )
}
