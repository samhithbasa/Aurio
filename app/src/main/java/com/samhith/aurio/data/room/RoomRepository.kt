package com.samhith.aurio.data.room

import com.samhith.aurio.data.net.AurioApi
import org.json.JSONArray
import org.json.JSONObject

/**
 * Finds, creates and ends rooms on the Aurio server. Everything that happens inside a room is live and
 * belongs to [RoomSessionManager].
 */
class RoomRepository private constructor() {

    /** Public rooms whose host is there right now, fullest first. */
    suspend fun getPublicRooms(): Result<List<Room>> =
        AurioApi.list("/rooms").map { rows -> rows.map(Room::fromJson) }

    /** The room this user hosts, if it is still open. */
    suspend fun getMyRooms(): Result<List<Room>> =
        AurioApi.list("/rooms/mine").map { rows -> rows.map(Room::fromJson) }

    /** Fails with [com.samhith.aurio.data.net.ApiException] code 404 when no room has this code. */
    suspend fun getRoomByCode(code: String): Result<Room> =
        AurioApi.get("/rooms/code/${code.filter(Char::isDigit)}").map(Room::fromJson)

    suspend fun createRoom(name: String, isPublic: Boolean, tags: List<String> = emptyList()): Result<Room> =
        AurioApi.post("/rooms", JSONObject().apply {
            put("name", name.trim())
            put("is_public", isPublic)
            put("tags", JSONArray(tags))
        }).map(Room::fromJson)

    suspend fun deleteRoom(roomId: String): Result<Unit> = AurioApi.delete("/rooms/$roomId").map { }

    companion object {
        private val instance = RoomRepository()
        fun getInstance(): RoomRepository = instance
    }
}
