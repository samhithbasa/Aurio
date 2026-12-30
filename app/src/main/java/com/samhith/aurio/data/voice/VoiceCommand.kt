package com.samhith.aurio.data.voice

/** What the listener asked for. */
sealed interface VoiceCommand {
    data class Play(val query: String) : VoiceCommand
    data object Resume : VoiceCommand
    data object Pause : VoiceCommand
    data object Next : VoiceCommand
    data object Previous : VoiceCommand
    data object Restart : VoiceCommand
    data class Shuffle(val on: Boolean?) : VoiceCommand
    data class Volume(val percent: Int) : VoiceCommand
    data class VolumeStep(val up: Boolean) : VoiceCommand
    data class Like(val liked: Boolean) : VoiceCommand
    data object WhatSong : VoiceCommand

    companion object {
        /**
         * Understands one sentence. "play ..." always means a song, so "play Don't Stop" and "play Back in
         * Black" are searched for. The other commands must be whole words: "stopwatch" is not "stop".
         */
        fun parse(spoken: String): VoiceCommand? {
            var text = spoken.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}%' ]"), " ").replace(Regex("\\s+"), " ").trim()
            text = text.replace(Regex("^(hey |hay |hi )?(melo|mellow|mello|melow|milo) "), "")
            text = text.replace(Regex("^(please |can you |could you |will you |i want to |i want you to |let's )+"), "")
                .replace(Regex("( please| for me| now)+$"), "").trim()
            if (text.isEmpty()) return null

            Regex("^(?:play|listen to|put on)\\b(.*)").find(text)?.let { match ->
                val rest = match.groupValues[1].trim()
                when (rest) {
                    "", "it", "music", "the music", "song", "the song", "this", "this song", "again", "some music" -> return Resume
                    "next", "next song", "the next song", "next one", "the next one" -> return Next
                    "previous", "previous song", "the previous song", "last song", "the last song" -> return Previous
                }
                val query = rest.replace(Regex("^(?:me )?(?:(?:a|the|some) )?(?:songs?|music|track|tracks) (?:called|named|by|from|of) "), "")
                    .replace(Regex("^(?:the )?song "), "").trim()
                return Play(query)
            }

            fun says(vararg phrases: String) = phrases.any { Regex("(^| )${Regex.escape(it)}( |$)").containsMatchIn(text) }

            Regex("volume (?:to |at )?(\\d{1,3})|(\\d{1,3}) ?(?:percent|%)(?: volume)?").find(text)?.let { match ->
                val number = match.groupValues[1].ifEmpty { match.groupValues[2] }.toInt()
                return Volume(number.coerceIn(0, 100))
            }
            return when {
                says("what song", "which song", "what's playing", "what is playing", "what's this", "who is this", "who sings", "current song", "song name") -> WhatSong
                says("volume up", "louder", "increase volume", "increase the volume", "turn it up", "turn up", "raise the volume") -> VolumeStep(true)
                says("volume down", "quieter", "softer", "lower the volume", "lower volume", "decrease volume", "decrease the volume", "turn it down", "turn down", "reduce the volume", "reduce volume") -> VolumeStep(false)
                says("unlike", "remove from favorites", "remove from liked", "don't like") -> Like(false)
                says("like this", "like it", "like the song", "like song", "love this", "favorite", "favourite", "add to liked", "save this") || text == "like" -> Like(true)
                says("shuffle off", "stop shuffle", "stop shuffling", "turn off shuffle") -> Shuffle(false)
                says("shuffle on", "turn on shuffle") -> Shuffle(true)
                says("shuffle") -> Shuffle(null)
                says("replay", "start over", "from the beginning", "restart", "from the start", "repeat this song") -> Restart
                says("next", "skip", "change the song", "change song") -> Next
                says("previous", "go back", "last song", "back") -> Previous
                says("resume", "unpause", "continue", "start music", "start the music") -> Resume
                says("pause", "stop", "hold on", "be quiet", "shut up") -> Pause
                else -> null
            }
        }
    }
}
