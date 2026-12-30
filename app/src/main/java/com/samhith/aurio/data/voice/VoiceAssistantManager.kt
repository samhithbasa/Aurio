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
                    if (utteranceId?.startsWith("preview") == true) return
                    mainHandler.post { finishInteraction(delayMs = 250L) }
                }
                override fun onError(utteranceId: String?) {
                    if (utteranceId?.startsWith("preview") == true) return
                    mainHandler.post { finishInteraction(delayMs = 250L) }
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
        interaction++
        wakeWordEngine.stop()
        cancelCommandRecognition()
        _phase.value = AssistantPhase.IDLE
        playerManager.restoreVolume()
    }

    private fun onWakeWordTriggered() {
        if (_phase.value != AssistantPhase.IDLE) return

        Log.i(TAG, "Hey Melo detected! Ducking audio and listening for speech command...")
        interaction++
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
            val mine = interaction
            mainHandler.postDelayed({
                if (mine == interaction && _phase.value == AssistantPhase.LISTENING) {
                    Log.d(TAG, "Command listen timed out")
                    finishInteraction(delayMs = 200L)
                }
            }, 8000L)

        } catch (e: Exception) {
            Log.e(TAG, "Error starting SpeechRecognizer", e)
            finishInteraction(delayMs = 400L)
        }
    }

    /** The shortest commands act at once, without waiting for the end of the sentence. */
    private fun checkInstantCommand(text: String) {
        if (!isListeningForCommand) return
        if (text.lowercase().trim() in setOf("pause", "stop", "next", "skip")) {
            cancelCommandRecognition()
            handleCommand(text)
        }
    }

    private fun reply(text: String, spoken: String = text, action: () -> Unit = {}) {
        _statusText.value = text
        executeVoiceResponse(spoken, action)
    }

    private fun handleCommand(rawText: String) {
        isListeningForCommand = false
        _phase.value = AssistantPhase.THINKING
        if (rawText.isBlank()) {
            _statusText.value = "I didn't hear anything"
            finishInteraction(delayMs = 700L)
            return
        }
        val steers = { playerManager.isFollowingHost.value }
        when (val command = VoiceCommand.parse(rawText)) {
            is VoiceCommand.Play -> if (steers()) reply("The host chooses the music in this room") else playByName(command.query)
            VoiceCommand.Resume -> reply("Resuming") { playerManager.resume() }
            VoiceCommand.Pause -> reply("Paused") { playerManager.pause() }
            VoiceCommand.Next -> reply("Next song") { playerManager.playNext() }
            VoiceCommand.Previous -> reply("Previous song") { playerManager.playPrevious(forcePreviousTrack = true) }
            VoiceCommand.Restart -> reply("Starting over") {
                playerManager.seekTo(0L)
                playerManager.resume()
            }
            is VoiceCommand.Shuffle -> {
                if (command.on == null || command.on != playerManager.isShuffleEnabled.value) playerManager.toggleShuffle()
                reply(if (playerManager.isShuffleEnabled.value) "Shuffle is on" else "Shuffle is off")
            }
            is VoiceCommand.Volume -> reply("Volume ${command.percent}%", "Volume ${command.percent} percent") {
                playerManager.setVolume(command.percent / 100f)
            }
            is VoiceCommand.VolumeStep -> reply(if (command.up) "Volume up" else "Volume down") {
                playerManager.setVolume((playerManager.getVolume() + if (command.up) 0.2f else -0.2f).coerceIn(0.05f, 1f))
            }
            is VoiceCommand.Like -> {
                val song = playerManager.currentSong.value
                if (song == null) reply("No song is playing") else {
                    if (command.liked != (song.id in playerManager.likedSongIds.value)) playerManager.toggleLikeSong(song)
                    reply(if (command.liked) "Added to your liked songs" else "Removed from your liked songs")
                }
            }
            VoiceCommand.WhatSong -> playerManager.currentSong.value.let {
                reply(if (it == null) "No song is playing" else "This is ${it.title} by ${it.artist}")
            }
            null -> {
                Log.d(TAG, "Command not recognized: $rawText")
                reply("I heard \"$rawText\"", "Sorry, I don't know that command")
            }
        }
    }

    private fun playByName(query: String) {
        _statusText.value = "Searching \"$query\"..."
        interaction++ // the search may take longer than the listening limit
        val mine = interaction
        scope.launch {
            val song = try {
                musicRepository.search(query).firstOrNull()
            } catch (e: Exception) {
                Log.e(TAG, "Voice search failed", e)
                null
            }
            if (mine != interaction) return@launch
            if (song != null) reply("Playing ${song.title}") { playerManager.playSong(song, source = "Hey Melo") }
            else reply("I couldn't find $query")
        }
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

    /** Counts the conversations, so a late timer or voice callback cannot end the next one. */
    private var interaction = 0

    private fun finishInteraction(delayMs: Long) {
        val mine = interaction
        mainHandler.postDelayed({
            if (mine != interaction || _phase.value == AssistantPhase.IDLE) return@postDelayed
            interaction++
            cancelCommandRecognition()
            playerManager.restoreVolume()
            _phase.value = AssistantPhase.IDLE
            _voiceRms.value = 0f
            _statusText.value = "Listening..."
            if (settingsManager.isHeyMeloEnabled.value) wakeWordEngine.start()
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
