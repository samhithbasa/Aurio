package com.samhith.aurio.data.room

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import com.samhith.aurio.data.auth.UserAccount
import com.samhith.aurio.data.music.MusicRepository
import com.samhith.aurio.data.music.SongItem
import com.samhith.aurio.data.net.AurioApi
import com.samhith.aurio.data.player.AudioPlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

/**
 * One live room. A single open connection to the server carries the host's exact place in the song, the
 * people list and the chat. All state here is touched on the main thread only.
 */
class RoomSessionManager private constructor() {

    private val repository = RoomRepository.getInstance()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val _activeRoom = MutableStateFlow<Room?>(null)
    val activeRoom: StateFlow<Room?> = _activeRoom.asStateFlow()

    private val _participants = MutableStateFlow<List<RoomParticipant>>(emptyList())
    val participants: StateFlow<List<RoomParticipant>> = _participants.asStateFlow()

    private val _messages = MutableStateFlow<List<RoomMessage>>(emptyList())
    val messages: StateFlow<List<RoomMessage>> = _messages.asStateFlow()

    private val _isHost = MutableStateFlow(false)
    val isHost: StateFlow<Boolean> = _isHost.asStateFlow()

    private val _pendingRequests = MutableStateFlow<List<SongRequest>>(emptyList())
    val pendingRequests: StateFlow<List<SongRequest>> = _pendingRequests.asStateFlow()

    private val _requestStatuses = MutableStateFlow<Map<String, SongRequestStatus>>(emptyMap())
    val requestStatuses: StateFlow<Map<String, SongRequestStatus>> = _requestStatuses.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    /** Why the room closed without the user asking for it. Shown once, then cleared. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()
    fun noticeShown() {
        _notice.value = null
    }

    /** How far this guest is from the host, in milliseconds. For testing. */
    var lastDriftMs: Long = 0
        private set

    private var player: AudioPlayerManager? = null
    private var user: UserAccount? = null
    private var socket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var loopJob: Job? = null
    private var pingJob: Job? = null
    private var failures = 0
    private val clock = RoomClock()
    private val drift = DriftCorrector()

    /** Messages the server has not confirmed yet, so none is lost when the connection drops. */
    private val outbox = LinkedHashMap<String, String>()

    private class HostState(
        val song: SongItem, val next: SongItem?, val playing: Boolean, val positionMs: Long, val at: Long
    )

    private var hostState: HostState? = null

    private fun now() = SystemClock.elapsedRealtime()

    /** Joins (or creates the host's side of) a room. Calling it again for the same room changes nothing. */
    fun enterRoom(room: Room, user: UserAccount?, playerManager: AudioPlayerManager) {
        if (_activeRoom.value?.id == room.id && loopJob?.isActive == true) return
        if (_activeRoom.value != null) leaveRoom()
        this.user = user
        player = playerManager
        _activeRoom.value = room
        _isHost.value = room.hostId.isNotBlank() && room.hostId == user?.userId
        failures = 0
        connect(room.id)
        loopJob = scope.launch { if (_isHost.value) hostLoop(playerManager) else guestLoop(playerManager) }
    }

    // ------------------------------------------------------------------ connection

    private fun connect(roomId: String) {
        val listener = object : WebSocketListener() {
            private fun onMain(work: () -> Unit) {
                scope.launch { if (socket === mine) work() }
            }

            lateinit var mine: WebSocket

            override fun onMessage(webSocket: WebSocket, text: String) {
                val arrived = now()
                val json = runCatching { JSONObject(text) }.getOrNull() ?: return
                onMain { receive(json, arrived) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                onMain { lost(roomId, code) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "Room connection lost: ${t.message}")
                onMain { lost(roomId, 0) }
            }
        }
        // The callbacks hop to the main thread, so "mine" is set before any of them runs
        val opened = AurioApi.client.newWebSocket(AurioApi.request("/rooms/$roomId/live").build(), listener)
        listener.mine = opened
        socket = opened
    }

    private fun lost(roomId: String, code: Int) {
        _isConnected.value = false
        socket = null
        pingJob?.cancel()
        when (code) {
            4004 -> return close("The host ended this room")
            4001 -> return close("Please sign in again to use Listen Together")
            4009 -> return close("You joined this room on another phone")
        }
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(1000L shl failures.coerceAtMost(3)) // 1, 2, 4, then every 8 seconds
            failures++
            if (_activeRoom.value?.id == roomId) connect(roomId)
        }
    }

    private fun send(json: JSONObject): Boolean = _isConnected.value && socket?.send(json.toString()) == true

    private fun receive(json: JSONObject, arrived: Long) {
        when (json.optString("type")) {
            "hello" -> {
                failures = 0
                _isConnected.value = true
                _isHost.value = json.optBoolean("is_host")
                json.optJSONObject("room")?.let { _activeRoom.value = Room.fromJson(it) }
                clock.reset()
                showPeople(json.optJSONArray("people"))
                val past = json.optJSONArray("messages").objects()
                past.forEach { outbox.remove(it.optString("client_id")) }
                _messages.value = past.map(RoomMessage::fromJson)
                outbox.forEach { (id, text) ->
                    showUnsent(id, text)
                    sendChat(id, text)
                }
                readRequests()
                if (!_isHost.value) json.optJSONObject("state")?.let(::readState)
                announced = null // tell everyone the present state again
                startPings()
            }
            "pong" -> clock.add(json.optLong("t"), arrived, json.optLong("now"))
            "people" -> showPeople(json.optJSONArray("people"))
            "state" -> if (!_isHost.value) readState(json)
            "chat" -> json.optJSONObject("message")?.let { row ->
                val clientId = row.optString("client_id")
                outbox.remove(clientId)
                val message = RoomMessage.fromJson(row)
                _messages.value = _messages.value.filter { it.id != message.id && it.id != clientId } + message
                readRequests()
            }
            "ended" -> close("The host ended this room")
        }
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }

    private fun showPeople(rows: JSONArray?) {
        _participants.value = rows.objects().map(RoomParticipant::fromJson)
        _activeRoom.value = _activeRoom.value?.copy(listenerCount = _participants.value.size)
    }

    private fun startPings() {
        pingJob?.cancel()
        pingJob = scope.launch {
            var n = 0
            while (isActive) {
                send(JSONObject().put("type", "ping").put("t", now()))
                delay(if (n++ < 8) 250L else 5000L)
            }
        }
    }

    // ------------------------------------------------------------------ host

    private class Announced(val songId: String, val nextId: String?, val playing: Boolean, val positionMs: Long, val at: Long)

    private var announced: Announced? = null

    /** Tells the room about every play, pause, jump and song change at once, and repeats it every 4 seconds. */
    private suspend fun hostLoop(manager: AudioPlayerManager) {
        while (true) {
            val song = manager.currentSong.value
            if (song != null && _isConnected.value && clock.isReady) {
                val exo = manager.exoPlayer
                // During a song change the player still reports the old song for a moment
                val loaded = exo.currentMediaItem?.mediaId == song.id && exo.playbackState != Player.STATE_IDLE
                val playing = loaded && exo.isPlaying
                val position = if (loaded) exo.currentPosition.coerceAtLeast(0) else manager.playbackPositionMs.value
                val time = now()
                val next = manager.upcomingSong()
                val last = announced
                val expected = last?.let { it.positionMs + if (it.playing) time - it.at else 0 } ?: 0
                if (last == null || last.songId != song.id || last.playing != playing || last.nextId != next?.id ||
                    abs(position - expected) > 60 || time - last.at > 4000
                ) {
                    val sent = send(JSONObject().apply {
                        put("type", "state")
                        put("current_song_id", song.id)
                        put("current_song_title", song.title)
                        put("current_song_artist", song.artist)
                        put("current_song_thumbnail", song.thumbnailUrl)
                        put("current_song_media", song.encryptedMediaUrl.orEmpty())
                        put("is_playing", playing)
                        put("playback_position_ms", position)
                        put("at", clock.toServer(time))
                        if (next != null) put("next_song", JSONObject().apply {
                            put("id", next.id)
                            put("title", next.title)
                            put("artist", next.artist)
                            put("thumbnail", next.thumbnailUrl)
                            put("media", next.encryptedMediaUrl.orEmpty())
                        })
                    })
                    if (sent) announced = Announced(song.id, next?.id, playing, position, time)
                }
            }
            delay(100)
        }
    }

    // ------------------------------------------------------------------ guest

    private fun readState(json: JSONObject) {
        val id = json.optString("current_song_id")
        if (id.isBlank()) return
        val next = json.optJSONObject("next_song")?.let {
            SongItem(
                id = it.optString("id"), title = it.optString("title"), artist = it.optString("artist"),
                thumbnailUrl = it.optString("thumbnail"), encryptedMediaUrl = it.optString("media").ifBlank { null }
            )
        }
        // Finding the next song's address early lets every phone start it together
        if (next != null && next.id != hostState?.next?.id) scope.launch(Dispatchers.IO) {
            runCatching { MusicRepository.getInstance().resolveStreamUrl(next) }
        }
        hostState = HostState(
            song = SongItem(
                id = id,
                title = json.optString("current_song_title"),
                artist = json.optString("current_song_artist"),
                thumbnailUrl = json.optString("current_song_thumbnail"),
                encryptedMediaUrl = json.optString("current_song_media").ifBlank { null }
            ),
            next = next,
            playing = json.optBoolean("is_playing"),
            positionMs = json.optLong("playback_position_ms"),
            at = json.optLong("at")
        )
    }

    private suspend fun guestLoop(manager: AudioPlayerManager) {
        val exo = manager.exoPlayer
        manager.setFollowingHost(true)
        var loadedId: String? = null
        while (true) {
            val state = hostState
            if (state != null && clock.isReady && _isConnected.value) {
                val time = now()
                val since = if (state.playing) (clock.toServer(time) - state.at).coerceAtLeast(0) else 0
                val expected = state.positionMs + since
                if (loadedId != state.song.id) {
                    loadedId = state.song.id
                    drift.songChanged()
                    manager.playForRoom(state.song, expected, state.playing && !manager.guestPaused)
                } else {
                    val shouldPlay = state.playing && !manager.guestPaused
                    if (exo.playWhenReady != shouldPlay) manager.playPauseForRoom(shouldPlay)
                    when {
                        // The host went back in a song that has already finished here
                        exo.playbackState == Player.STATE_ENDED && expected < exo.duration - 1500 -> exo.seekTo(expected)
                        exo.playbackState != Player.STATE_READY -> {}
                        shouldPlay && exo.isPlaying -> {
                            lastDriftMs = exo.currentPosition - expected
                            when (val step = drift.step(time, exo.currentPosition, expected)) {
                                is SyncStep.Seek -> exo.seekTo(step.positionMs)
                                is SyncStep.Speed -> exo.setPlaybackSpeed(step.speed)
                                SyncStep.Fine -> {}
                            }
                        }
                        // Paused: wait on the host's exact spot, ready to start
                        !state.playing && abs(exo.currentPosition - state.positionMs) > 40 -> exo.seekTo(state.positionMs)
                    }
                }
            }
            delay(if (loadedId == null) 50 else 100)
        }
    }

    // ------------------------------------------------------------------ chat and requests

    fun sendMessage(text: String) {
        if (_activeRoom.value == null || text.isBlank()) return
        val id = UUID.randomUUID().toString()
        outbox[id] = text
        showUnsent(id, text)
        sendChat(id, text)
        readRequests()
    }

    private fun sendChat(id: String, text: String) {
        send(JSONObject().put("type", "chat").put("text", text).put("client_id", id))
    }

    private fun showUnsent(id: String, text: String) {
        _messages.value = _messages.value + RoomMessage(
            id = id, senderId = user?.userId.orEmpty(), senderName = user?.displayName.orEmpty().ifBlank { "You" },
            avatarUrl = user?.photoUrl.orEmpty(), text = text, timestamp = "Just now"
        )
    }

    /** Song requests travel as chat messages, so everyone sees them and a reconnect brings them back. */
    private fun readRequests() {
        val hostId = _activeRoom.value?.hostId
        val statuses = _messages.value.filter { it.senderId == hostId } // only the host may answer requests
            .mapNotNull { SongRequest.parseStatusUpdate(it.text) }.toMap()
        _requestStatuses.value = statuses
        _pendingRequests.value = if (!_isHost.value) emptyList() else
            _messages.value.mapNotNull { SongRequest.fromMessageText(it.text) }
                .filter { it.id !in statuses && it.id !in dismissed }.distinctBy { it.id }
        if (_pendingRequests.value.isNotEmpty() && player?.allowsSongRequests == false) {
            val declined = _pendingRequests.value
            _pendingRequests.value = emptyList()
            scope.launch { declined.forEach { respondToSongRequest(it, accept = false) } }
        }
    }

    private val dismissed = HashSet<String>()

    fun submitSongRequest(song: SongItem, type: SongRequestType, onComplete: ((Boolean) -> Unit)? = null) {
        val room = _activeRoom.value ?: return
        val request = SongRequest(
            id = UUID.randomUUID().toString(), roomId = room.id, song = song,
            requesterId = user?.userId.orEmpty(), requesterName = user?.displayName.orEmpty().ifBlank { "Listener" },
            requestType = type
        )
        sendMessage(request.toMessageText())
        onComplete?.invoke(true)
    }

    fun respondToSongRequest(request: SongRequest, accept: Boolean) {
        if (!_isHost.value) return
        dismissed.add(request.id)
        val status = if (accept) SongRequestStatus.ACCEPTED else SongRequestStatus.DECLINED
        if (accept) {
            if (request.requestType == SongRequestType.PLAY_NEXT) player?.playNextInQueue(request.song)
            else player?.addToQueue(request.song)
        }
        val answer = if (accept) "✅ Host accepted" else "❌ Host declined"
        sendMessage("$answer '${request.song.title}' requested by ${request.requesterName} [STATUS_UPDATE:${status.name}:${request.id}]")
    }

    // ------------------------------------------------------------------ leaving

    /** Leaves the room. When the host leaves, the room ends for everyone. */
    fun leaveRoom() {
        val room = _activeRoom.value ?: return
        if (_isHost.value) scope.launch { repository.deleteRoom(room.id) }
        close(null)
    }

    private fun close(why: String?) {
        loopJob?.cancel()
        reconnectJob?.cancel()
        pingJob?.cancel()
        val old = socket
        socket = null
        old?.close(1000, null)
        if (!_isHost.value) {
            player?.setFollowingHost(false)
            if (why != null) player?.pause() // the host's music stops with the room
        }
        hostState = null
        announced = null
        outbox.clear()
        dismissed.clear()
        clock.reset()
        _isConnected.value = false
        _activeRoom.value = null
        _participants.value = emptyList()
        _messages.value = emptyList()
        _pendingRequests.value = emptyList()
        _requestStatuses.value = emptyMap()
        _isHost.value = false
        _notice.value = why
        player = null
        user = null
    }

    companion object {
        private const val TAG = "RoomSessionManager"
        private val shared by lazy { RoomSessionManager() }
        fun getInstance(): RoomSessionManager = shared
    }
}
