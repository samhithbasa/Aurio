package com.samhith.aurio.data.player

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.samhith.aurio.data.download.DownloadManager
import com.samhith.aurio.data.library.LibraryRepository
import com.samhith.aurio.data.music.MusicRepository
import com.samhith.aurio.data.music.SongItem
import com.samhith.aurio.data.network.NetworkMonitor
import com.samhith.aurio.data.settings.AppSettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import com.samhith.aurio.ui.components.highResArtworkUrl
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

/**
 * Singleton Audio Player Manager handling ExoPlayer lifecycle, playlist queue,
 * reactive playback states, dynamic recently played tracking, shuffle & repeat modes,
 * sleep timer, equalizer integration, and taste-based queue auto-enrichment.
 */
class AudioPlayerManager private constructor(private val appContext: Context) {

    private val TAG = "AurioPlayer"
    private val repository = MusicRepository.getInstance().apply { initialize(appContext) }
    private val downloadManager = DownloadManager.getInstance().apply { initialize(appContext) }
    private val libraryRepository = LibraryRepository.getInstance().apply { initialize(appContext) }
    val equalizerManager = EqualizerManager.getInstance(appContext)
    val musicHapticsManager = MusicHapticsManager.getInstance(appContext)
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private val prefs: SharedPreferences = appContext.getSharedPreferences("aurio_player_prefs", Context.MODE_PRIVATE)

    /** "8D audio": makes the song orbit the listener. Reads its settings from this manager. */
    val spatialAudioManager = SpatialAudioManager.getInstance(appContext)
    private val spatialAudioProcessor = SpatialAudioProcessor(spatialAudioManager)

    /** Reference signal tap for MobileEchoCanceller to cancel loudspeaker audio from microphone */
    private val playbackReferenceAudioProcessor = PlaybackReferenceAudioProcessor()

    private val renderersFactory = object : DefaultRenderersFactory(appContext) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            val sink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(spatialAudioProcessor, playbackReferenceAudioProcessor))
                .build()
            return BeatAudioSink(sink, musicHapticsManager)
        }
    }

    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15000)
        .setReadTimeoutMs(20000)

    private val defaultDataSourceFactory = DefaultDataSource.Factory(appContext, httpDataSourceFactory)

    /** The song behind each "aurio://song/<id>" address. */
    private val songsById = ConcurrentHashMap<String, SongItem>()

    /**
     * Every online song is handed to ExoPlayer as "aurio://song/<id>" and its real address is looked up
     * while loading. The player therefore says "buffering" during the lookup, the old song is already
     * gone, and Android keeps the playback service alive between songs.
     */
    private val mediaSourceFactory = DefaultMediaSourceFactory(appContext)
        .setDataSourceFactory(
            ResolvingDataSource.Factory(defaultDataSourceFactory) { spec ->
                if (spec.uri.scheme != SONG_SCHEME) return@Factory spec
                val song = songsById[spec.uri.lastPathSegment] ?: throw FileNotFoundException("Unknown song")
                val url = runBlocking { repository.resolveStreamUrl(song) }.streamUrl
                if (url.isNullOrBlank()) throw FileNotFoundException("No stream for '${song.title}'")
                spec.withUri(if (url.startsWith("/")) Uri.fromFile(File(url)) else Uri.parse(url))
            }
        )

    private val networkMonitor = NetworkMonitor.getInstance(appContext)
    private val settings = AppSettingsManager.getInstance(appContext)

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
        .setMediaSourceFactory(mediaSourceFactory)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .setUsage(C.USAGE_MEDIA)
                .build(),
            /* handleAudioFocus = */ true
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private val _currentSong = MutableStateFlow<SongItem?>(null)
    val currentSong: StateFlow<SongItem?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _playbackPositionMs = MutableStateFlow(0L)
    val playbackPositionMs: StateFlow<Long> = _playbackPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _queue = MutableStateFlow<List<SongItem>>(emptyList())
    val queue: StateFlow<List<SongItem>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    // Shuffle & Repeat Modes
    private val _isShuffleEnabled = MutableStateFlow(prefs.getBoolean("player_shuffle", false))
    val isShuffleEnabled: StateFlow<Boolean> = _isShuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(
        try {
            RepeatMode.valueOf(prefs.getString("player_repeat", RepeatMode.OFF.name) ?: RepeatMode.OFF.name)
        } catch (_: Exception) {
            RepeatMode.OFF
        }
    )
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    // Playing from context label (e.g. "Recently Played", "For You", "Popular Right Now")
    private val _playingFrom = MutableStateFlow("Recently Played")
    val playingFrom: StateFlow<String> = _playingFrom.asStateFlow()

    /** The library owns the liked songs. The player only shows them. */
    val likedSongIds: StateFlow<Set<String>> = libraryRepository.likedSongIds

    // Sleep Timer (remaining minutes, null when inactive, -1 when end-of-track mode)
    private val _sleepTimerMinutes = MutableStateFlow<Int?>(null)
    val sleepTimerMinutes: StateFlow<Int?> = _sleepTimerMinutes.asStateFlow()
    private var sleepTimerJob: Job? = null

    // Unlimited Queue Mode — auto-enriches queue when nearing end
    private val _isUnlimitedQueueEnabled = MutableStateFlow(prefs.getBoolean("player_auto", false))
    val isUnlimitedQueueEnabled: StateFlow<Boolean> = _isUnlimitedQueueEnabled.asStateFlow()

    // Volume & Ducking Control
    private var volumeFadeJob: Job? = null
    private var microDuckJob: Job? = null
    private var userTargetVolume: Float = 1.0f
    private val _isDucked = MutableStateFlow(false)
    val isDucked: StateFlow<Boolean> = _isDucked.asStateFlow()

    /** The queue in its un-shuffled order. Same songs as [queue] at all times. */
    private var originalQueue: List<SongItem> = emptyList()
    private var progressJob: Job? = null
    private var recoveryJob: Job? = null
    private var retriedSongId: String? = null
    private var failedInARow = 0

    /** True while this phone is a guest in a room: the host picks the songs. */
    private val _isFollowingHost = MutableStateFlow(false)
    val isFollowingHost: StateFlow<Boolean> = _isFollowingHost.asStateFlow()

    fun setFollowingHost(following: Boolean) {
        _isFollowingHost.value = following
        guestPaused = false
        if (!following) exoPlayer.setPlaybackSpeed(1f)
    }

    /** This guest pressed pause on their own phone. The rest of the room keeps playing. */
    var guestPaused = false
        private set
    private var changedByRoom = false

    fun playPauseForRoom(playing: Boolean) {
        changedByRoom = true
        exoPlayer.playWhenReady = playing
        changedByRoom = false
        if (playing) startService()
    }

    val allowsSongRequests: Boolean get() = settings.allowSongRequests.value

    /** What plays after the current song, or null at the end of the queue. */
    fun upcomingSong(): SongItem? {
        val q = _queue.value
        return when {
            q.isEmpty() || _repeatMode.value == RepeatMode.ONE -> null
            _repeatMode.value == RepeatMode.ALL -> q[(indexOfCurrent(q) + 1) % q.size]
            else -> q.getOrNull(indexOfCurrent(q) + 1)
        }
    }

    /** Returns true (and tells the listener why) when a guest tries to steer the music. */
    private fun blockedByHost(): Boolean {
        if (_isFollowingHost.value) notifyUser("The host chooses the music in this room")
        return _isFollowingHost.value
    }

    private fun notifyUser(message: String) {
        android.widget.Toast.makeText(appContext, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    init {
        setupPlayerListener()
        restorePlaybackState()
        startService()
    }

    private fun setupPlayerListener() {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                Log.d(TAG, "onIsPlayingChanged: $isPlaying")
                _isPlaying.value = isPlaying
                if (isPlaying) {
                    _isBuffering.value = false
                    startProgressTracker()
                    startService()
                    equalizerManager.bindAudioSession(exoPlayer.audioSessionId)
                } else {
                    stopProgressTracker()
                    musicHapticsManager.cancelPending()
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // The reason separates "our code called pause()" from "the system took audio focus"
                val why = when (reason) {
                    Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "USER_REQUEST"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "AUDIO_BECOMING_NOISY"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "REMOTE"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "END_OF_MEDIA_ITEM"
                    else -> "reason=$reason"
                }
                Log.d(TAG, "playWhenReady=$playWhenReady ($why)")
                // Paused by this guest, a phone call or unplugged headphones: do not let the room start it again
                if (_isFollowingHost.value && !changedByRoom) guestPaused = !playWhenReady
            }

            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                val why = when (playbackSuppressionReason) {
                    Player.PLAYBACK_SUPPRESSION_REASON_NONE -> "NONE"
                    Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS -> "TRANSIENT_AUDIO_FOCUS_LOSS"
                    else -> "reason=$playbackSuppressionReason"
                }
                Log.d(TAG, "Playback suppression: $why")
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        Log.d(TAG, "Player STATE_BUFFERING")
                        _isBuffering.value = true
                    }
                    Player.STATE_READY -> {
                        Log.d(TAG, "Player STATE_READY, duration: ${exoPlayer.duration}ms")
                        _isBuffering.value = false
                        _durationMs.value = exoPlayer.duration.coerceAtLeast(0L)
                        failedInARow = 0
                        equalizerManager.bindAudioSession(exoPlayer.audioSessionId)
                    }
                    Player.STATE_ENDED -> {
                        Log.d(TAG, "Player STATE_ENDED -> handling end of track")
                        _isBuffering.value = false
                        handleTrackEnded()
                    }
                    Player.STATE_IDLE -> {
                        Log.d(TAG, "Player STATE_IDLE")
                        _isBuffering.value = false
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "ExoPlayer Error [${error.errorCodeName}]: ${error.message}", error)
                _isPlaying.value = false
                recoverFrom(error)
            }
        })
    }

    private fun recoverFrom(error: PlaybackException) {
        val song = _currentSong.value ?: return
        val position = _playbackPositionMs.value
        recoveryJob?.cancel()
        recoveryJob = scope.launch {
            // 1. No internet: wait for it instead of racing through the queue
            if (!networkMonitor.checkIsOnline() && !downloadManager.isDownloaded(song.id)) {
                _isBuffering.value = false
                notifyUser("No internet. Your song will continue when you are back online.")
                networkMonitor.isOnline.first { !it }
                networkMonitor.isOnline.first { it }
                delay(800)
                playInternal(song, position)
                return@launch
            }
            // 2. The link may simply be old: get a new one and continue from the same second, once
            if (retriedSongId != song.id) {
                retriedSongId = song.id
                repository.forgetStreamUrl(song.id)
                playInternal(song.copy(streamUrl = song.streamUrl?.takeIf { it.startsWith("/") }), position)
                return@launch
            }
            // 3. The song really cannot be played
            _isBuffering.value = false
            failedInARow++
            val q = _queue.value
            if (_isFollowingHost.value || failedInARow > 3 || indexOfCurrent(q) >= q.size - 1) {
                notifyUser("'${song.title}' can't be played right now")
                exoPlayer.stop()
            } else {
                notifyUser("'${song.title}' can't be played, going to the next song")
                delay(1200)
                advance()
            }
        }
    }

    /** Where the current song sits in [q], also when the same song is in the queue twice. */
    private fun indexOfCurrent(q: List<SongItem>): Int {
        val id = _currentSong.value?.id
        val i = _currentIndex.value
        if (id == null || q.getOrNull(i)?.id == id) return i
        return q.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: i.coerceAtMost(q.size - 1)
    }

    private fun handleTrackEnded() {
        if (_isFollowingHost.value) return // the host's next song is on its way
        // Check if sleep timer was set for "End of current track"
        if (_sleepTimerMinutes.value == -1) {
            cancelSleepTimer()
            pause()
            return
        }

        when (_repeatMode.value) {
            RepeatMode.ONE -> {
                seekTo(0)
                resume()
            }
            RepeatMode.ALL -> {
                advance()
            }
            RepeatMode.OFF -> {
                val q = _queue.value
                if (indexOfCurrent(q) < q.size - 1) {
                    advance()
                } else if (_isUnlimitedQueueEnabled.value) {
                    // Unlimited queue: auto-enrich and keep playing
                    scope.launch {
                        autoEnrichQueue(autoPlayNext = true)
                    }
                } else {
                    // No more tracks and unlimited queue is off — stop
                    pause()
                }
            }
        }
    }

    private fun startService() {
        try {
            val intent = Intent(appContext, AurioAudioService::class.java)
            appContext.startService(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Service start error: ${e.message}")
        }
    }

    private fun startProgressTracker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            var lastSavedSec = -1L
            while (isActive) {
                if (exoPlayer.isPlaying) {
                    val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    _playbackPositionMs.value = currentPos
                    applyFade(currentPos, exoPlayer.duration)
                    val dur = exoPlayer.duration
                    if (dur > 0) {
                        _durationMs.value = dur
                    }
                    val currentSec = currentPos / 2000
                    if (currentSec != lastSavedSec) {
                        lastSavedSec = currentSec
                        savePlaybackState()
                    }
                }
                delay(300)
            }
        }
    }

    private fun stopProgressTracker() {
        progressJob?.cancel()
    }

    fun setPlayingFrom(source: String) {
        _playingFrom.value = source
    }

    /**
     * Plays a single track directly, sets it as the active item, and auto-populates
     * the upcoming queue with similar tracks matching the song & user taste.
     */
    fun playSong(song: SongItem, source: String = "Aurio Radio") {
        if (blockedByHost()) return
        Log.d(TAG, "playSong called for: '${song.title}' (${song.id}) from $source")
        _playingFrom.value = source
        _queue.value = listOf(song)
        _currentIndex.value = 0
        originalQueue = listOf(song)
        playInternal(song)

        // Asynchronously populate upcoming queue with similar songs & taste tracks
        scope.launch {
            try {
                val similarTracks = repository.getSimilarAndTasteTracks(
                    seedSong = song,
                    limit = 15,
                    excludeIds = setOf(song.id)
                )
                if (similarTracks.isNotEmpty() && _currentSong.value?.id == song.id) {
                    withContext(Dispatchers.Main) {
                        // Keep anything the listener queued while this was loading
                        val known = _queue.value.map { it.id }.toSet()
                        val fresh = similarTracks.filter { it.id !in known }
                        _queue.value = _queue.value + fresh
                        originalQueue = originalQueue + fresh
                        Log.d(TAG, "Populated smart radio queue with ${similarTracks.size} similar tracks for '${song.title}'")
                        prefetchUpcomingTracks(3)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error generating similar tracks queue: ${e.message}")
            }
        }
    }

    /**
     * Replaces the current queue with a list of songs and starts playing from startIndex.
     */
    fun playQueue(songs: List<SongItem>, startIndex: Int = 0, source: String = "Playlist") {
        if (songs.isEmpty() || blockedByHost()) return
        Log.d(TAG, "playQueue called with ${songs.size} songs, startIndex: $startIndex from $source")
        _playingFrom.value = source
        originalQueue = songs.toList()
        _queue.value = if (_isShuffleEnabled.value) {
            val selected = songs.getOrElse(startIndex) { songs.first() }
            val remaining = songs.toMutableList().apply { remove(selected) }.shuffled()
            listOf(selected) + remaining
        } else {
            songs
        }
        val validIndex = if (_isShuffleEnabled.value) 0 else startIndex.coerceIn(0, songs.size - 1)
        _currentIndex.value = validIndex
        playInternal(_queue.value[validIndex])
    }

    /**
     * Adds a song to the end of the current queue.
     */
    fun addToQueue(song: SongItem) {
        val currentList = _queue.value.toMutableList()
        if (currentList.none { it.id == song.id }) {
            currentList.add(song)
            _queue.value = currentList
            originalQueue = originalQueue + song
            Log.d(TAG, "Added '${song.title}' to queue (Total: ${currentList.size})")
        }
    }

    /**
     * Inserts a song immediately next in line after the current track.
     */
    fun playNextInQueue(song: SongItem) {
        if (song.id == _currentSong.value?.id) return
        fun insert(list: List<SongItem>): List<SongItem> {
            val rest = list.filter { it.id != song.id }
            val after = rest.indexOfFirst { it.id == _currentSong.value?.id } + 1
            return rest.take(after) + song + rest.drop(after)
        }
        _queue.value = insert(_queue.value)
        originalQueue = insert(originalQueue)
        _currentIndex.value = _queue.value.indexOfFirst { it.id == _currentSong.value?.id }.coerceAtLeast(0)
        Log.d(TAG, "Queued '${song.title}' to play next")
    }

    /**
     * Reorders an item in the queue from fromIndex to toIndex in real time.
     */
    fun reorderQueue(fromIndex: Int, toIndex: Int) {
        val current = _queue.value.toMutableList()
        if (fromIndex in current.indices && toIndex in current.indices && fromIndex != toIndex) {
            val currentActiveSong = _currentSong.value
            val item = current.removeAt(fromIndex)
            current.add(toIndex, item)
            _queue.value = current
            if (!_isShuffleEnabled.value) originalQueue = current.toList()
            // Update currentIndex to follow the active song
            val newActiveIndex = current.indexOfFirst { it.id == currentActiveSong?.id }
            if (newActiveIndex != -1) {
                _currentIndex.value = newActiveIndex
            }
        }
    }

    /**
     * Removes an item from the queue at the specified index.
     */
    fun removeFromQueue(index: Int) {
        val current = _queue.value.toMutableList()
        if (index in current.indices) {
            if (index == _currentIndex.value && blockedByHost()) return
            val removingActive = index == _currentIndex.value
            val removed = current.removeAt(index)
            _queue.value = current
            originalQueue = originalQueue.toMutableList().apply {
                indexOfFirst { it.id == removed.id }.takeIf { it >= 0 }?.let { removeAt(it) }
            }
            if (removingActive) {
                if (current.isNotEmpty()) {
                    val nextIdx = index.coerceIn(0, current.size - 1)
                    _currentIndex.value = nextIdx
                    playInternal(current[nextIdx])
                } else {
                    exoPlayer.stop()
                    exoPlayer.clearMediaItems()
                    _currentIndex.value = 0
                    _currentSong.value = null
                    _isPlaying.value = false
                }
            } else if (index < _currentIndex.value) {
                _currentIndex.value = (_currentIndex.value - 1).coerceAtLeast(0)
            }
        }
    }

    /**
     * Jumps directly to a specific track in the queue.
     */
    fun jumpToQueueIndex(index: Int) {
        val q = _queue.value
        if (index in q.indices && !blockedByHost()) {
            _currentIndex.value = index
            playInternal(q[index])
        }
    }

    /**
     * Toggles shuffle mode. Shuffles upcoming tracks while preserving current track.
     */
    fun toggleShuffle() {
        val newShuffle = !_isShuffleEnabled.value
        _isShuffleEnabled.value = newShuffle
        prefs.edit().putBoolean("player_shuffle", newShuffle).apply()

        val q = _queue.value
        val active = _currentSong.value ?: q.getOrNull(_currentIndex.value)
        if (q.isNotEmpty() && active != null) {
            if (newShuffle) {
                originalQueue = q.toList()
                val others = q.toMutableList().apply { removeAt(indexOfCurrent(q)) }.shuffled()
                val shuffled = listOf(active) + others
                _queue.value = shuffled
                _currentIndex.value = 0
            } else {
                if (originalQueue.isNotEmpty()) {
                    val originalIdx = originalQueue.indexOfFirst { it.id == active.id }
                    _queue.value = originalQueue
                    _currentIndex.value = if (originalIdx != -1) originalIdx else 0
                }
            }
        }
    }

    /**
     * Cycles repeat mode: OFF -> ALL -> ONE -> OFF.
     */
    fun toggleRepeat() {
        val nextMode = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _repeatMode.value = nextMode
        prefs.edit().putString("player_repeat", nextMode.name).apply()
    }

    /**
     * Toggles like state for the current song or a given song.
     */
    fun toggleLikeSong(song: SongItem) = libraryRepository.toggleLikeSong(song)

    /**
     * Sets a sleep timer in minutes (e.g. 15, 30, 45, 60, or -1 for end of track).
     */
    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        _sleepTimerMinutes.value = minutes

        if (minutes > 0) {
            sleepTimerJob = scope.launch {
                var remainingSec = minutes * 60
                while (remainingSec > 0 && isActive) {
                    delay(1000)
                    remainingSec--
                    _sleepTimerMinutes.value = (remainingSec / 60) + if (remainingSec % 60 > 0) 1 else 0
                }
                if (isActive) {
                    _sleepTimerMinutes.value = null
                    pause()
                }
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        _sleepTimerMinutes.value = null
    }

    /**
     * Auto-enriches the queue with similar tracks based on active/recent song and listening taste.
     */
    private suspend fun autoEnrichQueue(autoPlayNext: Boolean = false) = withContext(Dispatchers.IO) {
        try {
            val currentQ = _queue.value
            val existingIds = currentQ.map { it.id }.toSet()
            val anchorSong = _currentSong.value ?: currentQ.lastOrNull()

            val newTracks = if (anchorSong != null) {
                repository.getSimilarAndTasteTracks(
                    seedSong = anchorSong,
                    limit = 8,
                    excludeIds = existingIds
                )
            } else {
                repository.getForYouTracks(forceRefresh = false).filter { !existingIds.contains(it.id) }.take(8)
            }

            if (newTracks.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    val updated = _queue.value + newTracks
                    _queue.value = updated
                    originalQueue = originalQueue + newTracks
                    Log.d(TAG, "Auto-enriched queue with ${newTracks.size} new tracks (Total: ${updated.size})")
                    if (autoPlayNext && updated.isNotEmpty()) {
                        val nextIdx = (indexOfCurrent(updated) + 1).coerceIn(0, updated.size - 1)
                        _currentIndex.value = nextIdx
                        playInternal(updated[nextIdx])
                    }
                }
            } else if (autoPlayNext) {
                withContext(Dispatchers.Main) { notifyUser("No more songs to add right now") }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error auto-enriching queue: ${e.message}")
        }
    }

    private var prefetchJob: Job? = null

    /**
     * Prefetches and caches resolved stream URLs for the next [count] songs in the queue,
     * ensuring immediate and seamless transition between tracks.
     */
    private fun prefetchUpcomingTracks(count: Int = 3) {
        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            val q = _queue.value
            if (q.isEmpty()) return@launch
            val currentIdx = indexOfCurrent(q)
            for (track in q.drop(currentIdx + 1).take(count)) {
                try {
                    repository.resolveStreamUrl(track) // remembered by the repository
                } catch (e: Exception) {
                    Log.w(TAG, "Prefetch failed for '${track.title}': ${e.message}")
                }
            }
        }
    }

    private fun playInternal(song: SongItem, initialPositionMs: Long = 0L, startPlaying: Boolean = true) {
        recoveryJob?.cancel()
        if (song.id != _currentSong.value?.id) retriedSongId = null
        _currentSong.value = song
        _isBuffering.value = true
        _playbackPositionMs.value = initialPositionMs
        _durationMs.value = if (song.durationSeconds > 0) song.durationSeconds * 1000L else 0L
        repository.addToRecentlyPlayed(song)

        songsById[song.id] = song
        val localPath = downloadManager.getDownloadedFilePath(song.id)
        val uri = if (localPath != null) {
            Uri.fromFile(File(localPath))
        } else {
            Uri.Builder().scheme(SONG_SCHEME).authority("song").appendPath(song.id).build()
        }

        if (localPath == null && settings.isWifiOnlyStreaming.value && networkMonitor.isOnMobileData()) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            _isBuffering.value = false
            savePlaybackState()
            notifyUser("Wi-Fi only is on. Connect to Wi-Fi, or change it in Settings.")
            return
        }

        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setMediaId(song.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album)
                    .setArtworkUri(if (song.thumbnailUrl.isNotBlank()) Uri.parse(highResArtworkUrl(song.thumbnailUrl)) else null)
                    .build()
            )
            .build()

        // Swapping the item directly silences the old song at once
        exoPlayer.setMediaItem(mediaItem, initialPositionMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = startPlaying
        savePlaybackState()
        startService()
        prefetchUpcomingTracks(3)
    }

    /**
     * Used by a room guest: loads the host's song without touching the guest's own queue choices.
     */
    fun playForRoom(song: SongItem, positionMs: Long, playing: Boolean) {
        _playingFrom.value = "Listen Together"
        _queue.value = listOf(song)
        originalQueue = listOf(song)
        _currentIndex.value = 0
        changedByRoom = true
        playInternal(song, positionMs, playing)
        exoPlayer.setPlaybackSpeed(1f)
        changedByRoom = false
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            savePlaybackState()
        } else {
            if (exoPlayer.playbackState == Player.STATE_IDLE || exoPlayer.mediaItemCount == 0) {
                val current = _currentSong.value
                if (current != null) {
                    playInternal(current, initialPositionMs = _playbackPositionMs.value)
                }
            } else {
                playFromHere()
            }
        }
    }

    /** Play, also when the last song has already finished: then it starts again. */
    private fun playFromHere() {
        if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0)
        exoPlayer.play()
        startService()
        equalizerManager.bindAudioSession(exoPlayer.audioSessionId)
    }

    fun pause() {
        // Record who asked, so an unexpected pause can be traced straight to its caller
        val caller = Throwable().stackTrace.getOrNull(1)
        Log.d(TAG, "pause() requested by ${caller?.className?.substringAfterLast('.')}.${caller?.methodName}")
        exoPlayer.pause()
        savePlaybackState()
    }

    fun resume() {
        if (exoPlayer.playbackState == Player.STATE_IDLE || exoPlayer.mediaItemCount == 0) {
            val current = _currentSong.value
            if (current != null) {
                playInternal(current, initialPositionMs = _playbackPositionMs.value)
                return
            }
        }
        playFromHere()
    }

    private var duckLevel = 1f
    private var fadeLevel = 1f

    private fun applyVolume() {
        exoPlayer.volume = (userTargetVolume * duckLevel * fadeLevel).coerceIn(0f, 1f)
        com.samhith.aurio.data.voice.MobileEchoCanceller.getInstance().setPlaybackGain(exoPlayer.volume)
    }

    private suspend fun moveDuckLevel(target: Float, durationMs: Long) {
        val start = duckLevel
        val steps = (durationMs / 12).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            duckLevel = start + (target - start) * i / steps
            applyVolume()
            if (i < steps) delay(12)
        }
    }

    /**
     * A short dip when the wake word MIGHT have started, so the rest of it is heard clearly.
     * Calling it again while dipped only makes the dip last longer.
     */
    fun microDuck(durationMs: Long = 600L) {
        if (_isDucked.value) return
        microDuckJob?.cancel()
        microDuckJob = scope.launch {
            moveDuckLevel(0.12f, 36)
            delay(durationMs)
            moveDuckLevel(1f, 180)
        }
    }

    /** Lowers the music while the assistant is listening or speaking. */
    fun duckVolume(targetVolume: Float = 0.04f) {
        microDuckJob?.cancel()
        volumeFadeJob?.cancel()
        _isDucked.value = true
        duckLevel = targetVolume.coerceIn(0f, 1f)
        applyVolume()
    }

    fun restoreVolume(durationMs: Long = 200L) {
        microDuckJob?.cancel()
        volumeFadeJob?.cancel()
        _isDucked.value = false
        volumeFadeJob = scope.launch { moveDuckLevel(1f, durationMs) }
    }

    /** Sets the listener's own volume (0..1). Ducking and fades work on top of it. */
    fun setVolume(volume: Float) {
        userTargetVolume = volume.coerceIn(0f, 1f)
        applyVolume()
    }

    fun getVolume(): Float = userTargetVolume

    /** "Fade between songs": the end of a song fades out and the next one fades in. */
    private fun applyFade(positionMs: Long, durationMs: Long) {
        val fadeMs = settings.crossfadeSeconds.value * 1000L
        val level = if (fadeMs <= 0 || durationMs < fadeMs * 4 || _isFollowingHost.value) 1f else {
            val out = (durationMs - positionMs).toFloat() / fadeMs
            val into = (positionMs + 300f) / (fadeMs / 2f)
            minOf(1f, out, into).coerceAtLeast(0f)
        }
        if (level != fadeLevel) {
            fadeLevel = level
            applyVolume()
        }
    }

    fun seekTo(positionMs: Long) {
        if (blockedByHost()) return
        exoPlayer.seekTo(positionMs)
        _playbackPositionMs.value = positionMs
        savePlaybackState()
    }

    fun seekToFraction(fraction: Float) {
        val dur = if (_durationMs.value > 0) _durationMs.value else exoPlayer.duration
        if (dur > 0) {
            val target = (dur * fraction.coerceIn(0f, 1f)).toLong()
            seekTo(target)
        }
    }

    private var savedQueueRef: List<SongItem>? = null
    private var savedOriginalRef: List<SongItem>? = null

    fun savePlaybackState() {
        try {
            val song = _currentSong.value ?: return
            val livePos = if (exoPlayer.playbackState != Player.STATE_IDLE && exoPlayer.currentPosition >= 0) {
                exoPlayer.currentPosition
            } else {
                _playbackPositionMs.value
            }
            val pos = livePos.coerceAtLeast(0L)
            _playbackPositionMs.value = pos

            val liveDur = if (exoPlayer.duration > 0) exoPlayer.duration else _durationMs.value
            val dur = if (liveDur > 0) liveDur else (if (song.durationSeconds > 0) song.durationSeconds * 1000L else 0L)
            _durationMs.value = dur

            val from = _playingFrom.value
            val queueList = _queue.value
            val qIdx = _currentIndex.value

            prefs.edit().apply {
                putString("last_played_song_json", songToJson(song).toString())
                putLong("last_playback_pos_ms", pos)
                putLong("last_duration_ms", dur)
                putString("last_playing_from", from)
                // The queue can be long, so it is only written when it really changed
                if (queueList !== savedQueueRef || originalQueue !== savedOriginalRef) {
                    putString("last_queue_json", JSONArray(queueList.map(::songToJson)).toString())
                    putString("last_original_ids", JSONArray(originalQueue.map { it.id }).toString())
                    savedQueueRef = queueList
                    savedOriginalRef = originalQueue
                }
                putInt("last_queue_index", qIdx)
                apply()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error saving playback state: ${e.message}")
        }
    }

    private fun restorePlaybackState() {
        try {
            val songJsonStr = prefs.getString("last_played_song_json", null)
            if (!songJsonStr.isNullOrBlank()) {
                val songObj = JSONObject(songJsonStr)
                val song = jsonToSong(songObj)
                if (song.id.isNotBlank()) {
                    val savedPos = prefs.getLong("last_playback_pos_ms", 0L)
                    val savedDuration = prefs.getLong(
                        "last_duration_ms",
                        if (song.durationSeconds > 0) song.durationSeconds * 1000L else 0L
                    )
                    val savedFrom = prefs.getString("last_playing_from", "Recently Played") ?: "Recently Played"
                    val queueJsonStr = prefs.getString("last_queue_json", null)
                    val savedQueue = mutableListOf<SongItem>()
                    if (!queueJsonStr.isNullOrBlank()) {
                        val qArr = JSONArray(queueJsonStr)
                        for (i in 0 until qArr.length()) {
                            savedQueue.add(jsonToSong(qArr.getJSONObject(i)))
                        }
                    }
                    val savedIndex = prefs.getInt("last_queue_index", 0)

                    _currentSong.value = song
                    _playbackPositionMs.value = savedPos
                    _durationMs.value = savedDuration
                    _playingFrom.value = savedFrom
                    _queue.value = if (savedQueue.isNotEmpty()) savedQueue else listOf(song)
                    originalQueue = try {
                        val byId = _queue.value.associateBy { it.id }
                        val ids = JSONArray(prefs.getString("last_original_ids", "[]"))
                        List(ids.length()) { byId[ids.getString(it)] }.filterNotNull()
                            .takeIf { it.size == _queue.value.size } ?: _queue.value
                    } catch (_: Exception) {
                        _queue.value
                    }
                    _currentIndex.value = savedIndex.coerceIn(0, (_queue.value.size - 1).coerceAtLeast(0))
                    _isPlaying.value = false
                    _isBuffering.value = false

                    Log.d(TAG, "Restored last song: '${song.title}' at ${savedPos}ms / ${savedDuration}ms")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error restoring playback state: ${e.message}")
        }
    }

    private fun songToJson(song: SongItem): JSONObject {
        return JSONObject().apply {
            put("id", song.id)
            put("title", song.title)
            put("artist", song.artist)
            put("album", song.album)
            put("durationSeconds", song.durationSeconds)
            put("durationText", song.durationText)
            put("thumbnailUrl", song.thumbnailUrl)
            // Internet links stop working after a few hours, so only files on the phone are remembered
            put("streamUrl", song.streamUrl?.takeIf { it.startsWith("/") } ?: "")
            put("encryptedMediaUrl", song.encryptedMediaUrl ?: "")
        }
    }

    private fun jsonToSong(json: JSONObject): SongItem {
        return SongItem(
            id = json.optString("id", ""),
            title = json.optString("title", ""),
            artist = json.optString("artist", ""),
            album = json.optString("album", ""),
            durationSeconds = json.optLong("durationSeconds", 0L),
            durationText = json.optString("durationText", ""),
            thumbnailUrl = json.optString("thumbnailUrl", ""),
            streamUrl = json.optString("streamUrl", "").ifBlank { null },
            encryptedMediaUrl = json.optString("encryptedMediaUrl", "").ifBlank { null }
        )
    }

    /** The listener pressed Next. */
    fun playNext() {
        if (blockedByHost()) return
        val q = _queue.value
        if (q.isNotEmpty() && indexOfCurrent(q) >= q.size - 1 && _repeatMode.value != RepeatMode.ALL) {
            if (_isUnlimitedQueueEnabled.value) {
                scope.launch { autoEnrichQueue(autoPlayNext = true) }
            } else {
                notifyUser("This is the last song in your queue")
            }
            return
        }
        advance()
    }

    private fun advance() {
        val q = _queue.value
        if (q.isEmpty()) return
        val nextIdx = (indexOfCurrent(q) + 1) % q.size
        _currentIndex.value = nextIdx
        playInternal(q[nextIdx])

        // If unlimited queue enabled and queue is nearing end, auto-enrich
        if (_isUnlimitedQueueEnabled.value && nextIdx >= q.size - 3) {
            scope.launch {
                autoEnrichQueue(autoPlayNext = false)
            }
        }
    }

    fun toggleUnlimitedQueue() {
        _isUnlimitedQueueEnabled.value = !_isUnlimitedQueueEnabled.value
        prefs.edit().putBoolean("player_auto", _isUnlimitedQueueEnabled.value).apply()
        Log.d(TAG, "Unlimited queue toggled: ${_isUnlimitedQueueEnabled.value}")
        // If just enabled and we're near end, enrich immediately
        if (_isUnlimitedQueueEnabled.value) {
            val q = _queue.value
            if (indexOfCurrent(q) >= q.size - 3) {
                scope.launch {
                    autoEnrichQueue(autoPlayNext = false)
                }
            }
        }
    }

    fun playPrevious(forcePreviousTrack: Boolean = false) {
        val q = _queue.value
        if (q.isEmpty() || blockedByHost()) return
        if (!forcePreviousTrack && exoPlayer.currentPosition > 3000) {
            exoPlayer.seekTo(0)
            _playbackPositionMs.value = 0L
            return
        }

        val currentIdx = indexOfCurrent(q)
        // Before the first song there is nothing, unless the whole queue repeats
        val prevIdx = if (currentIdx > 0) currentIdx - 1 else if (_repeatMode.value == RepeatMode.ALL) q.size - 1 else 0
        _currentIndex.value = prevIdx
        playInternal(q[prevIdx])
    }

    /**
     * Fully releases native player/effect resources and tears down this singleton instance.
     * Must be called when AurioAudioService is truly being destroyed (not just backgrounded),
     * so decoder/effect resources aren't leaked across repeated service restarts. After calling
     * this, the next getInstance() call creates a brand new AudioPlayerManager + ExoPlayer.
     */
    fun release() {
        Log.d(TAG, "Releasing AudioPlayerManager: ExoPlayer + effects")
        try {
            stopProgressTracker()
            sleepTimerJob?.cancel()
            prefetchJob?.cancel()
            volumeFadeJob?.cancel()
        } catch (_: Exception) {}
        try {
            equalizerManager.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing equalizerManager: ${e.message}")
        }
        musicHapticsManager.cancelPending()
        try {
            exoPlayer.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing exoPlayer: ${e.message}")
        }
        scope.coroutineContext[Job]?.cancel()
        synchronized(this) {
            if (instance === this) instance = null
        }
    }

    companion object {
        private const val SONG_SCHEME = "aurio"

        @Volatile
        private var instance: AudioPlayerManager? = null

        fun getInstance(context: Context): AudioPlayerManager {
            return instance ?: synchronized(this) {
                instance ?: AudioPlayerManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
