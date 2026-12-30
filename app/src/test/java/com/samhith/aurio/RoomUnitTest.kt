package com.samhith.aurio

import com.samhith.aurio.data.room.Room
import com.samhith.aurio.data.room.RoomMessage
import com.samhith.aurio.data.music.SongItem
import com.samhith.aurio.data.room.RoomParticipant
import com.samhith.aurio.data.room.SongRequest
import com.samhith.aurio.data.room.SongRequestStatus
import com.samhith.aurio.data.room.SongRequestType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The room data that travels between phones.
 */
class RoomUnitTest {

    @Test
    fun testRoomJsonSerialization() {
        val room = Room(
            id = "room_test_123",
            name = "Late Night Vibes",
            isPublic = true,
            hostName = "Samhith",
            hostId = "user_456",
            listenerCount = 5,
            tags = listOf("Chill", "Lo-fi"),
            code = "9876",
            currentSongId = "song_yt_001",
            currentSongTitle = "Die With A Smile",
            currentSongArtist = "Lady Gaga & Bruno Mars",
            isPlaying = true,
            playbackPositionMs = 45000L
        )

        val json = room.toJson()
        val deserialized = Room.fromJson(json)

        assertEquals("room_test_123", deserialized.id)
        assertEquals("Late Night Vibes", deserialized.name)
        assertTrue(deserialized.isPublic)
        assertEquals("Samhith", deserialized.hostName)
        assertEquals("user_456", deserialized.hostId)
        assertEquals(5, deserialized.listenerCount)
        assertEquals(listOf("Chill", "Lo-fi"), deserialized.tags)
        assertEquals("9876", deserialized.code)
        assertEquals("song_yt_001", deserialized.currentSongId)
        assertEquals("Die With A Smile", deserialized.currentSongTitle)
        assertEquals("Lady Gaga & Bruno Mars", deserialized.currentSongArtist)
        assertTrue(deserialized.isPlaying)
        assertEquals(45000L, deserialized.playbackPositionMs)
    }

    @Test
    fun testRoomParticipantSerialization() {
        val participant = RoomParticipant(
            id = "room1_user2",
            roomId = "room1",
            userId = "user2",
            name = "Aarav",
            avatarUrl = "https://example.com/avatar.jpg",
            isHost = true,
            isOnline = true
        )

        val json = participant.toJson()
        val deserialized = RoomParticipant.fromJson(json)

        assertEquals("room1", deserialized.roomId)
        assertEquals("user2", deserialized.userId)
        assertEquals("Aarav", deserialized.name)
        assertTrue(deserialized.isHost)
        assertTrue(deserialized.isOnline)
    }

    @Test
    fun testRoomMessageSerialization() {
        val message = RoomMessage(
            id = "msg_001",
            roomId = "room1",
            senderId = "user_1",
            senderName = "Sneha",
            text = "Awesome song! 🔥"
        )

        val json = message.toJson()
        val deserialized = RoomMessage.fromJson(json)

        assertEquals("room1", deserialized.roomId)
        assertEquals("user_1", deserialized.senderId)
        assertEquals("Sneha", deserialized.senderName)
        assertEquals("Awesome song! 🔥", deserialized.text)
    }

    @Test
    fun songTitlesWithBracketsSurviveARequest() {
        val song = SongItem(id = "s1", title = "Tum Hi Ho [From \"Aashiqui 2\"]", artist = "Arijit Singh")
        val request = SongRequest("r1", "room1", song, "u2", "Sneha", SongRequestType.PLAY_NEXT)
        val read = SongRequest.fromMessageText(request.toMessageText())
        assertEquals(song.title, read?.song?.title)
        assertEquals(SongRequestType.PLAY_NEXT, read?.requestType)
        val answer = "✅ Host accepted '${song.title}' [STATUS_UPDATE:ACCEPTED:r1]"
        assertEquals("r1" to SongRequestStatus.ACCEPTED, SongRequest.parseStatusUpdate(answer))
    }
}
