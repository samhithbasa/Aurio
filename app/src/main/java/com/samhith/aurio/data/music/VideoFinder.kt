package com.samhith.aurio.data.music

import kotlin.math.log10

/** A video as YouTube's search lists it. */
data class FoundVideo(
    val id: String,
    val title: String,
    val channel: String,
    val views: Long = 0L,
    val seconds: Long = 0L
)

/** Finds the music video that belongs to a song: the artist's or the label's own upload before anyone else's. */
object VideoFinder {

    private val otherVersions = listOf(
        "karaoke", "cover", "reaction", "slowed", "reverb", "8d", "instrumental", "remix", "mashup", "status",
        "teaser", "trailer", "promo", "tutorial", "ringtone", "live", "nightcore", "lofi", "performance", "performed",
        "played", "lesson", "drum", "piano", "guitar", "dance", "choreography", "behind the scenes", "making of"
    )
    private val stillPicture = listOf("lyric", "lyrics", "lyrical", "audio", "jukebox", "visualizer", "visualiser")
    private val official = listOf("official video", "official music video", "full video", "video song", "music video")
    private val labels = listOf(
        "t series", "sony music", "aditya music", "zee music", "tips", "saregama", "yrf", "lahari", "mango music",
        "vevo", "eros now music", "think music", "speed records", "sun tv", "madhura audio", "times music",
        "venus", "desi music factory", "junglee music", "divo"
    )

    /** The best match first. The others are there for when a video may not be played outside YouTube. */
    suspend fun find(song: SongItem): List<String> {
        val query = "${plainTitle(song.title)} ${firstArtist(song.artist)} official video song"
        return rank(song, InnertubeClient.getInstance().searchYoutubeVideos(query)).map { it.id }
    }

    fun rank(song: SongItem, videos: List<FoundVideo>): List<FoundVideo> =
        videos.distinctBy { it.id }
            .mapIndexedNotNull { index, video -> score(song, video)?.let { video to it - index * 0.03 } }
            .sortedByDescending { it.second }
            .map { it.first }
            .take(5)

    /** Null when the video is about something else. */
    private fun score(song: SongItem, video: FoundVideo): Double? {
        val wanted = spaced(plainTitle(song.title))
        val title = spaced(video.title)
        val channel = spaced(video.channel)
        val everything = "$title $channel"
        if (wanted.isBlank()) return null

        var score = when {
            has(everything, wanted) -> 3.0
            wanted.split(" ").all { has(everything, it) } -> 1.5
            else -> return null
        }
        // From 10 thousand views on, every ten times more counts
        score += (log10(video.views + 1.0) - 4).coerceIn(0.0, 5.0) * 0.6

        val artistWords = spaced(song.artist).split(" ").filter { it.length > 2 }
        val byArtist = artistWords.any { has(channel, it) }
        val byLabel = !byArtist && labels.any { has(channel, it) }
        // Who uploaded it counts most: anybody can write "official video" in a title
        score += when {
            byArtist -> 3.0
            artistWords.any { has(title, it) } -> 1.0
            else -> -1.5
        }
        if (byLabel) score += 2.5
        if (spaced(plainTitle(video.title)) == wanted) score += 1.0
        if (official.any { has(title, it) }) score += if (byArtist || byLabel) 1.0 else 0.5

        val songTitle = spaced(song.title)
        if (otherVersions.any { has(title, it) && !has(songTitle, it) }) score -= 2.5
        if (stillPicture.any { has(title, it) && !has(songTitle, it) }) score -= 1.0
        if (song.durationSeconds > 0 && video.seconds > 0 &&
            (video.seconds < song.durationSeconds * 0.6 || video.seconds > song.durationSeconds * 1.7)
        ) score -= 2.5
        return score
    }

    /** "Tum Hi Ho (From \"Aashiqui 2\")" is searched as "Tum Hi Ho". */
    fun plainTitle(title: String): String =
        title.replace(Regex("\\(.*?\\)|\\[.*?]"), " ").substringBefore(" - ").replace(Regex("\\s+"), " ").trim()
            .ifBlank { title.trim() }

    private fun firstArtist(artist: String) = artist.split(",", "&", " feat").first().trim()

    /** Lower case words with one space between them, in any alphabet. */
    private fun spaced(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotBlank() }.joinToString(" ")

    /** Whole words only: "live" is not in "alive". */
    private fun has(text: String, words: String) = " $text ".contains(" $words ")
}
