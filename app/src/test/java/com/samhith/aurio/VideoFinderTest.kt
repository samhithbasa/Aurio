package com.samhith.aurio

import com.samhith.aurio.data.music.FoundVideo
import com.samhith.aurio.data.music.SongItem
import com.samhith.aurio.data.music.VideoFinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFinderTest {
    private fun best(song: SongItem, vararg videos: FoundVideo) = VideoFinder.rank(song, videos.toList()).map { it.id }
    private fun song(title: String, artist: String, seconds: Long = 0) =
        SongItem(id = "s", title = title, artist = artist, durationSeconds = seconds)

    @Test
    fun theArtistsOwnVideoBeatsAnotherBand() {
        val ranked = best(
            song("Yellow", "Coldplay", 269),
            FoundVideo("band", "Yellow-Coldplay | GG Vibes", "Gigi Vibes Band", 3_000_000, 290),
            FoundVideo("live", "Coldplay - Yellow (Live in Madrid 2011)", "Coldplay", 49_235_794, 272),
            FoundVideo("official", "Coldplay - Yellow (Official Video)", "Coldplay", 1_405_200_719, 273)
        )
        assertEquals("official", ranked.first())
    }

    @Test
    fun theLabelsVideoBeatsLyricsAndCopies() {
        val ranked = best(
            song("Tum Hi Ho (From \"Aashiqui 2\")", "Arijit Singh", 262),
            FoundVideo("lyrics", "Tum Hi Ho (Lyrics)|Arijit Singh|Aashiqui 2|@tseries", "Sankalp", 28_936_805, 251),
            FoundVideo("other", "Agar Tum Saath Ho | Arijit Singh | Tamasha", "SR Music", 6_100_000, 342),
            FoundVideo("label", "Aashiqui 2: Tum Hi Ho 8K Full Song | Arijit Singh | Mithoon", "T-Series", 27_160_563, 300)
        )
        assertEquals(listOf("label", "lyrics"), ranked)
    }

    @Test
    fun aWordInsideAnotherWordDoesNotCount() {
        val ranked = best(
            song("Alive", "Sia", 263),
            FoundVideo("live", "Sia - Alive (Live)", "Sia", 5_000_000, 260),
            FoundVideo("video", "Sia - Alive (Official Video)", "Sia", 5_000_000, 301)
        )
        assertEquals("video", ranked.first())
    }

    @Test
    fun anHourLongMixIsNotTheSong() {
        val ranked = best(
            song("Kesariya", "Pritam", 268),
            FoundVideo("mix", "Top 20 Love Songs of Pritam | Kesariya | Nonstop", "Sony Music India", 1_800_000, 5691),
            FoundVideo("song", "Kesariya - Brahmastra | Pritam | Arijit Singh", "Sony Music India", 1_800_000, 173)
        )
        assertEquals("song", ranked.first())
    }

    @Test
    fun songsInOtherAlphabetsAreMatched() {
        assertTrue(best(song("నాటు నాటు", "Rahul Sipligunj"), FoundVideo("a", "నాటు నాటు Full Video Song", "Lahari Music")).isNotEmpty())
    }
}
