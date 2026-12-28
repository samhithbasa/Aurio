package com.samhith.aurio.data.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.samhith.aurio.data.music.MusicRepository
import com.samhith.aurio.data.player.AudioPlayerManager
import com.samhith.aurio.data.settings.AppSettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

enum class AssistantPhase {
    IDLE,
    LISTENING,
    THINKING,
    RESPONDING
}

/**
 * Central orchestrator for Aurio's personalized voice assistant.
 * 
 * Features:
 * 1. Far-field wake word engine integration with hardware AEC & AGC.
 * 2. Instant music ducking via AudioPlayerManager.
 * 3. Rich natural language command parsing for edge cases:
 *    - "play [song/artist/genre]" search and auto-play
 *    - Pause, resume, next, previous, replay/restart, shuffle
 *    - Volume up, down, or exact percentage ("volume 60 percent")
 *    - Like/favorite and "what song is this"
 * 4. User-selectable assistant voice personas (Aria, Atlas, Nova, Echo) via TextToSpeech.
 * 5. Reactive status & RMS telemetry for the #2C2C38 modern bottom wave UI.
 */
class VoiceAssistantManager private constructor(private val context: Context) : TextToSpeech.OnInitListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playerManager = AudioPlayerManager.getInstance(context)
    private val musicRepository = MusicRepository.getInstance().apply { initialize(context) }
    private val settingsManager = AppSettingsManager.getInstance(context)

    private val _phase = MutableStateFlow(AssistantPhase.IDLE)
    val phase: StateFlow<AssistantPhase> = _phase.asStateFlow()

    private val _voiceRms = MutableStateFlow(0f)
    val voiceRms: StateFlow<Float> = _voiceRms.asStateFlow()

    private val _statusText = MutableStateFlow("Listening...")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListeningForCommand = false

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to initialize TextToSpeech: ${e.message}")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            tts?.language = Locale.US
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        finishInteraction(delayMs = 250L)
                    }
                }
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        finishInteraction(delayMs = 250L)
                    }
                }
            })
            Log.i(TAG, "TextToSpeech successfully initialized")
        } else {
            Log.w(TAG, "TextToSpeech initialization failed with status $status")
        }
    }

    val wakeWordEngine: WakeWordEngine = WakeWordEngine(
        context = context,
        onWakeWordDetected = {
            mainHandler.post { onWakeWordTriggered() }
        },
        onRmsChanged = { rms ->
            _voiceRms.value = rms
        }
    )

    fun startListening() {
        wakeWordEngine.start()
    }

    fun stopListening() {
        wakeWordEngine.stop()
        cancelCommandRecognition()
        _phase.value = AssistantPhase.IDLE
        playerManager.restoreVolume()
    }

    private fun onWakeWordTriggered() {
        if (_phase.value != AssistantPhase.IDLE) return

        Log.i(TAG, "Hey Melo detected! Ducking audio and listening for speech command...")
        _phase.value = AssistantPhase.LISTENING
        _statusText.value = "Listening..."

        // 1. Duck music immediately so spoken command is clear
        playerManager.duckVolume(targetVolume = 0.05f)

        // 2. Temporarily pause wake engine to free mic for SpeechRecognizer
        wakeWordEngine.stop()

        // 3. Start speech recognition on main thread
        startSpeechRecognition()
    }

    private fun startSpeechRecognition() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.w(TAG, "SpeechRecognizer not available on device")
            finishInteraction(delayMs = 1200L)
            return
        }

        try {
            speechRecognizer?.destroy()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context).also {
                speechRecognizer = it
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    Log.d(TAG, "SpeechRecognizer ready for speech")
                    isListeningForCommand = true
                }

                override fun onBeginningOfSpeech() {
                    Log.d(TAG, "User started speaking")
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _voiceRms.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    Log.d(TAG, "User finished speaking")
                    _phase.value = AssistantPhase.THINKING
                    _statusText.value = "Processing..."
                }

                override fun onError(error: Int) {
                    Log.w(TAG, "SpeechRecognizer error: $error")
                    finishInteraction(delayMs = 400L)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spokenText = matches?.firstOrNull() ?: ""
                    Log.i(TAG, "Recognized command: '$spokenText'")
                    handleCommand(spokenText)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!partial.isNullOrBlank()) {
                        checkInstantCommand(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            recognizer.startListening(intent)

            // Auto-timeout if no speech within 5 seconds
            mainHandler.postDelayed({
                if (isListeningForCommand && _phase.value == AssistantPhase.LISTENING) {
                    Log.d(TAG, "Command listen timed out")
                    finishInteraction(delayMs = 200L)
                }
            }, 5000L)

        } catch (e: Exception) {
            Log.e(TAG, "Error starting SpeechRecognizer", e)
            finishInteraction(delayMs = 400L)
        }
    }

    private fun checkInstantCommand(text: String): Boolean {
        val lower = text.lowercase().trim()
        if (lower == "pause" || lower == "stop" || lower == "hold on") {
            cancelCommandRecognition()
            _statusText.value = "Paused"
            executeVoiceResponse("Paused") { playerManager.pause() }
            return true
        } else if (lower == "next" || lower == "skip") {
            cancelCommandRecognition()
            _statusText.value = "Skipping"
            executeVoiceResponse("Skipping") { playerManager.playNext() }
            return true
        }
        return false
    }

    private fun handleCommand(rawText: String) {
        val text = rawText.lowercase().trim()
        _phase.value = AssistantPhase.THINKING

        if (text.isBlank()) {
            _statusText.value = "No speech detected"
            finishInteraction(delayMs = 400L)
            return
        }

        // 1. "play [X song / artist / genre]" vs bare resume
        if (text.startsWith("play") || text.contains("play ") || text.startsWith("listen to")) {
            val query = text
                .removePrefix("can you play")
                .removePrefix("please play")
                .removePrefix("play a")
                .removePrefix("play the")
                .removePrefix("play")
                .removePrefix("listen to")
                .trim()
                .removePrefix("song")
                .removePrefix("track")
                .removePrefix("music")
                .trim()

            if (query.isBlank() || query in listOf("song", "music", "track", "audio", "it", "again")) {
                // User just said "play" or "play music" -> resume current track
                _statusText.value = "Resuming playback"
                executeVoiceResponse("Resuming playback") {
                    playerManager.resume()
                }
            } else {
                // User specified a song or artist!
                _statusText.value = "Searching \"$query\"..."
                scope.launch {
                    try {
                        val searchResults = musicRepository.search(query)
                        val songToPlay = searchResults.firstOrNull() ?: musicRepository.popularTracks.value.firstOrNull {
                            it.title.contains(query, ignoreCase = true) || it.artist.contains(query, ignoreCase = true)
                        }

                        if (songToPlay != null) {
                            _statusText.value = "Playing ${songToPlay.title}"
                            executeVoiceResponse("Playing ${songToPlay.title}") {
                                playerManager.playSong(songToPlay, source = "Hey Melo Voice")
                            }
                        } else {
                            _statusText.value = "Couldn't find \"$query\""
                            executeVoiceResponse("I couldn't find $query") {}
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error searching for voice song", e)
                        _statusText.value = "Search error"
                        executeVoiceResponse("Unable to find that song") {}
                    }
                }
            }
            return
        }

        // 2. Pause / Stop
        if (text.contains("pause") || text.contains("stop") || text.contains("hold on")) {
            _statusText.value = "Paused"
            executeVoiceResponse("Paused") { playerManager.pause() }
            return
        }

        // 3. Resume / Unpause
        if (text.contains("resume") || text.contains("unpause") || text.contains("continue")) {
            _statusText.value = "Resuming playback"
            executeVoiceResponse("Resuming playback") { playerManager.resume() }
            return
        }

        // 4. Next / Skip
        if (text.contains("next") || text.contains("skip")) {
            _statusText.value = "Skipping"
            executeVoiceResponse("Skipping") { playerManager.playNext() }
            return
        }

        // 5. Previous / Back
        if (text.contains("previous") || text.contains("back") || text.contains("last song")) {
            _statusText.value = "Previous track"
            executeVoiceResponse("Playing previous") { playerManager.playPrevious(forcePreviousTrack = true) }
            return
        }

        // 6. Replay / Start over
        if (text.contains("replay") || text.contains("start over") || text.contains("from the beginning") || text.contains("restart")) {
            _statusText.value = "Restarting song"
            executeVoiceResponse("Starting over") {
                playerManager.seekTo(0L)
                playerManager.resume()
            }
            return
        }

        // 7. Shuffle
        if (text.contains("shuffle") || text.contains("mix")) {
            playerManager.toggleShuffle()
            val isShuffled = playerManager.isShuffleEnabled.value
            val msg = if (isShuffled) "Shuffle turned on" else "Shuffle turned off"
            _statusText.value = msg
            executeVoiceResponse(msg) {}
            return
        }

        // 8. Specific Volume percentage ("volume 50 percent", "set volume to 80")
        val volumeMatch = Regex("""(?:set )?volume (?:to )?(\d{1,3})""").find(text)
        if (volumeMatch != null) {
            val percent = volumeMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: 50
            val volFloat = percent / 100f
            _statusText.value = "Volume $percent%"
            executeVoiceResponse("Volume $percent percent") {
                playerManager.setVolume(volFloat)
            }
            return
        }

        // 9. Volume Up / Down
        if (text.contains("volume up") || text.contains("louder") || text.contains("increase volume")) {
            val current = playerManager.getVolume()
            val nextVol = (current + 0.15f).coerceAtMost(1f)
            playerManager.setVolume(nextVol)
            _statusText.value = "Volume up"
            executeVoiceResponse("Volume up") {}
            return
        }
        if (text.contains("volume down") || text.contains("quieter") || text.contains("lower volume") || text.contains("decrease volume")) {
            val current = playerManager.getVolume()
            val nextVol = (current - 0.15f).coerceAtLeast(0.05f)
            playerManager.setVolume(nextVol)
            _statusText.value = "Volume down"
            executeVoiceResponse("Volume down") {}
            return
        }

        // 10. Like / Favorite
        if (text.contains("like") || text.contains("favorite") || text.contains("heart") || text.contains("love this")) {
            val current = playerManager.currentSong.value
            if (current != null) {
                playerManager.toggleLikeSong(current)
                _statusText.value = "Added to Favorites"
                executeVoiceResponse("Added to your favorites") {}
            } else {
                executeVoiceResponse("No song currently playing") {}
            }
            return
        }

        // 11. "What song is this" / "What's playing"
        if (text.contains("what song") || text.contains("who is this") || text.contains("what's playing") || text.contains("current song")) {
            val current = playerManager.currentSong.value
            if (current != null) {
                val reply = "This is ${current.title} by ${current.artist}"
                _statusText.value = reply
                executeVoiceResponse(reply) {}
            } else {
                executeVoiceResponse("No song is currently playing") {}
            }
            return
        }

        // Fallback unrecognized
        Log.d(TAG, "Command not recognized: $text")
        _statusText.value = "Command not recognized"
        executeVoiceResponse("Sorry, I didn't recognize that command") {}
    }

    private fun executeVoiceResponse(spokenText: String, action: () -> Unit) {
        _phase.value = AssistantPhase.RESPONDING
        try {
            action()
        } catch (e: Exception) {
            Log.e(TAG, "Error executing voice action", e)
        }

        speakWithPersona(spokenText)
    }

    private fun speakWithPersona(speechText: String) {
        val persona = settingsManager.assistantVoicePersona.value
        val activeTts = tts

        if (isTtsReady && activeTts != null) {
            // Configure persona voice acoustics
            when (persona) {
                "Atlas" -> {
                    activeTts.setPitch(0.78f)
                    activeTts.setSpeechRate(0.95f)
                }
                "Nova" -> {
                    activeTts.setPitch(1.25f)
                    activeTts.setSpeechRate(1.08f)
                }
                "Echo" -> {
                    activeTts.setPitch(0.92f)
                    activeTts.setSpeechRate(1.15f)
                }
                else -> { // "Aria" (Default natural warm)
                    activeTts.setPitch(1.05f)
                    activeTts.setSpeechRate(1.00f)
                }
            }

            val utteranceId = "aurio_utterance_${System.currentTimeMillis()}"
            activeTts.speak(speechText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } else {
            // Fallback if TTS not enabled
            finishInteraction(delayMs = 1200L)
        }
    }

    /**
     * Preview an assistant voice persona from Settings.
     */
    fun previewVoicePersona(personaName: String) {
        val activeTts = tts ?: return
        if (!isTtsReady) return

        when (personaName) {
            "Atlas" -> {
                activeTts.setPitch(0.78f)
                activeTts.setSpeechRate(0.95f)
            }
            "Nova" -> {
                activeTts.setPitch(1.25f)
                activeTts.setSpeechRate(1.08f)
            }
            "Echo" -> {
                activeTts.setPitch(0.92f)
                activeTts.setSpeechRate(1.15f)
            }
            else -> { // "Aria"
                activeTts.setPitch(1.05f)
                activeTts.setSpeechRate(1.00f)
            }
        }

        val greeting = when (personaName) {
            "Atlas" -> "Hello, I'm Atlas. Ready to play your music."
            "Nova" -> "Hi there! I'm Nova, excited to vibe with you!"
            "Echo" -> "Echo online. Standing by for audio commands."
            else -> "Hello, I'm Aria. How can I help you today?"
        }

        activeTts.speak(greeting, TextToSpeech.QUEUE_FLUSH, null, "preview_${System.currentTimeMillis()}")
    }

    private fun finishInteraction(delayMs: Long) {
        mainHandler.postDelayed({
            cancelCommandRecognition()
            playerManager.restoreVolume()
            _phase.value = AssistantPhase.IDLE
            _voiceRms.value = 0f
            _statusText.value = "Listening..."

            // Re-arm wake word engine for hands-free listening
            wakeWordEngine.start()
            Log.d(TAG, "Assistant cycle complete, wake engine re-armed")
        }, delayMs)
    }

    private fun cancelCommandRecognition() {
        isListeningForCommand = false
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
    }

    companion object {
        private const val TAG = "VoiceAssistantManager"

        @Volatile
        private var instance: VoiceAssistantManager? = null

        fun getInstance(context: Context): VoiceAssistantManager {
            return instance ?: synchronized(this) {
                instance ?: VoiceAssistantManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
