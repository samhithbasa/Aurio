package com.samhith.aurio.data.room

import org.json.JSONArray
import org.json.JSONObject

/**
 * Represents a listening room for the Listen Together feature.
 */
data class Room(
    val id: String,
    val name: String,
    val isPublic: Boolean = true,
    val hostName: String = "",
    val hostId: String = "",
    val listenerCount: Int = 1,
    val tags: List<String> = emptyList(),
    val imageUrl: String = "",
    val code: String = "",
    val tagline: String = "Same Music More Vibes",
    val currentSongId: String = "",
    val currentSongTitle: String = "",
    val currentSongArtist: String = "",
    val currentSongThumbnail: String = "",
    val isPlaying: Boolean = false,
    val playbackPositionMs: Long = 0L,
    val lastSyncTimestamp: Long = 0L,
    val createdAt: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("is_public", isPublic)
        put("host_name", hostName)
        put("host_id", hostId)
        put("listener_count", listenerCount)
        put("tags", JSONArray(tags))
        put("image_url", imageUrl)
        put("code", code)
        put("tagline", tagline)
        put("current_song_id", currentSongId)
        put("current_song_title", currentSongTitle)
        put("current_song_artist", currentSongArtist)
        put("current_song_thumbnail", currentSongThumbnail)
        put("is_playing", isPlaying)
        put("playback_position_ms", playbackPositionMs)
        put("last_sync_timestamp", lastSyncTimestamp)
    }

    companion object {
        fun fromJson(json: JSONObject): Room {
            val tagsList = mutableListOf<String>()
            val tagsArr = json.optJSONArray("tags")
            if (tagsArr != null) {
                for (i in 0 until tagsArr.length()) {
                    tagsList.add(tagsArr.optString(i, ""))
                }
            }
            return Room(
                id = json.optString("id", ""),
                name = json.optString("name", "Aurio Room"),
                isPublic = json.optBoolean("is_public", true),
                hostName = json.optString("host_name", "Host"),
                hostId = json.optString("host_id", ""),
                listenerCount = json.optInt("listener_count", 0),
                tags = tagsList,
                imageUrl = json.optString("image_url", ""),
                code = json.optString("code", ""),
                tagline = json.optString("tagline", "Same Music More Vibes"),
                currentSongId = json.optString("current_song_id", ""),
                currentSongTitle = json.optString("current_song_title", ""),
                currentSongArtist = json.optString("current_song_artist", ""),
                currentSongThumbnail = json.optString("current_song_thumbnail", ""),
                isPlaying = json.optBoolean("is_playing", false),
                playbackPositionMs = json.optLong("playback_position_ms", 0L),
                lastSyncTimestamp = json.optLong("last_sync_timestamp", 0L),
                createdAt = json.optString("created_at", "")
            )
        }
    }
}

/**
 * Represents a participant in a listening room.
 */
data class RoomParticipant(
    val id: String = "",
    val roomId: String = "",
    val userId: String = "",
    val name: String,
    val avatarUrl: String = "",
    val isHost: Boolean = false,
    val isOnline: Boolean = true,
    val isAudioEnabled: Boolean = true,
    val isMicEnabled: Boolean = false,
    val lastSeen: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        if (id.isNotBlank()) put("id", id)
        put("room_id", roomId)
        put("user_id", userId)
        put("user_name", name)
        put("avatar_url", avatarUrl)
        put("is_host", isHost)
        put("is_online", isOnline)
        put("is_audio_enabled", isAudioEnabled)
        put("is_mic_enabled", isMicEnabled)
    }

    companion object {
        fun fromJson(json: JSONObject): RoomParticipant {
            return RoomParticipant(
                id = json.optString("id", ""),
                roomId = json.optString("room_id", ""),
                userId = json.optString("user_id", ""),
                name = json.optString("user_name", json.optString("name", "User")),
                avatarUrl = json.optString("avatar_url", ""),
                isHost = json.optBoolean("is_host", false),
                isOnline = json.optBoolean("is_online", true),
                isAudioEnabled = json.optBoolean("is_audio_enabled", true),
                isMicEnabled = json.optBoolean("is_mic_enabled", false),
                lastSeen = json.optString("last_seen", "")
            )
        }
    }
}

/**
 * Represents a chat message in a listening room.
 */
data class RoomMessage(
    val id: String = "",
    val roomId: String = "",
    val senderId: String = "",
    val senderName: String,
    val avatarUrl: String = "",
    val text: String,
    val timestamp: String = "",
    val createdAt: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        if (id.isNotBlank()) put("id", id)
        put("room_id", roomId)
        put("sender_id", senderId)
        put("sender_name", senderName)
        put("avatar_url", avatarUrl)
        put("text", text)
    }

    companion object {
        fun fromJson(json: JSONObject): RoomMessage {
            val created = json.optString("created_at", "")
            // The server sends world time; show it in this phone's own time
            val formattedTime = runCatching {
                java.time.OffsetDateTime.parse(created).atZoneSameInstant(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
            }.getOrDefault("Just now")
            return RoomMessage(
                id = json.optString("id", ""),
                roomId = json.optString("room_id", ""),
                senderId = json.optString("sender_id", ""),
                senderName = json.optString("sender_name", "User"),
                avatarUrl = json.optString("avatar_url", ""),
                text = json.optString("text", ""),
                timestamp = formattedTime,
                createdAt = created
            )
        }
    }
}
