package com.traininghub.app.data.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.workout.ActiveWorkoutController
import com.traininghub.app.data.workout.WorkoutCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/**
 * Manages hands-free voice set logging during active workouts:
 * - Native Android [SpeechRecognizer] (offline-preferred with graceful online fallback)
 * - 3 trigger modes: Tap-to-Talk, Bluetooth Earbud [MediaSession] button, and Continuous Hands-Free
 * - Concise [TextToSpeech] spoken confirmation with automatic anti-echo pause/resume in continuous mode
 * - Two-stage intent parsing (0 ms offline [VoiceCommandParser] + optional [VoiceGeminiFallbackParser])
 */
class VoiceSessionController(
    context: Context,
    private val credentials: SecureCredentialStore,
    private val activeWorkoutController: ActiveWorkoutController,
    private val geminiFallbackParser: VoiceGeminiFallbackParser
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaSession: MediaSession? = null
    private var continuousRestartJob: Job? = null
    private var preferOffline = true

    private val _state = MutableStateFlow(
        VoiceSessionState(
            triggerMode = VoiceTriggerMode.fromKey(credentials.voiceTriggerMode),
            isSpeechAvailable = runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(true),
            readbackEnabled = credentials.voiceReadbackEnabled,
            geminiFallbackEnabled = credentials.voiceGeminiFallbackEnabled,
            requireWakeWordInContinuous = credentials.voiceRequireWakeWordInContinuous
        )
    )
    val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

    init {
        initTextToSpeech()
        observeWorkoutLifecycle()
    }

    private fun observeWorkoutLifecycle() {
        scope.launch {
            activeWorkoutController.state.collect { wk ->
                val liveWorkout = wk.isActive && !wk.isEditingCompleted
                if (!liveWorkout) {
                    stopAllVoiceActivity()
                } else {
                    syncBluetoothTriggerSession()
                }
            }
        }
    }

    private fun initTextToSpeech() {
        mainHandler.post {
            runCatching {
                tts = TextToSpeech(appContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        val engine = tts ?: return@TextToSpeech
                        engine.language = Locale.US
                        engine.setSpeechRate(1.08f)
                        engine.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                _state.update { it.copy(isSpeaking = true) }
                            }

                            override fun onDone(utteranceId: String?) {
                                _state.update { it.copy(isSpeaking = false) }
                                if (_state.value.isContinuousRunning) {
                                    scheduleContinuousRestart(delayMs = 350L)
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                _state.update { it.copy(isSpeaking = false) }
                                if (_state.value.isContinuousRunning) {
                                    scheduleContinuousRestart(delayMs = 500L)
                                }
                            }
                        })
                        ttsReady = true
                    }
                }
            }
        }
    }

    fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun setTriggerMode(mode: VoiceTriggerMode) {
        credentials.voiceTriggerMode = mode.key
        _state.update { it.copy(triggerMode = mode, lastError = null) }
        if (mode != VoiceTriggerMode.CONTINUOUS_HANDS_FREE && _state.value.isContinuousRunning) {
            stopContinuousMode()
        }
        syncBluetoothTriggerSession()
    }

    fun setReadbackEnabled(enabled: Boolean) {
        credentials.voiceReadbackEnabled = enabled
        _state.update { it.copy(readbackEnabled = enabled) }
    }

    fun setGeminiFallbackEnabled(enabled: Boolean) {
        credentials.voiceGeminiFallbackEnabled = enabled
        _state.update { it.copy(geminiFallbackEnabled = enabled) }
    }

    fun setRequireWakeWordInContinuous(enabled: Boolean) {
        credentials.voiceRequireWakeWordInContinuous = enabled
        _state.update { it.copy(requireWakeWordInContinuous = enabled) }
    }

    fun clearFeedbackBanner() {
        _state.update {
            it.copy(
                lastActionSummary = null,
                lastError = null,
                canUndoLastVoiceAction = false
            )
        }
    }

    /**
     * Primary mic button action inside ActiveWorkoutScreen:
     * - In Continuous Hands-Free mode: toggles continuous listening ON / OFF.
     * - In Tap-to-Talk or Bluetooth Earbud mode: starts or cancels one voice utterance.
     */
    fun onMicButtonTapped() {
        if (!hasAudioPermission()) {
            _state.update { it.copy(lastError = "Microphone permission is required for voice logging.") }
            return
        }
        val wk = activeWorkoutController.state.value
        if (!wk.isActive || wk.isEditingCompleted) return

        val cur = _state.value
        if (cur.triggerMode == VoiceTriggerMode.CONTINUOUS_HANDS_FREE) {
            if (cur.isContinuousRunning) {
                stopContinuousMode()
            } else {
                startContinuousMode()
            }
        } else {
            if (cur.isListening) {
                stopListeningInternal()
            } else {
                startListeningInternal(playChime = true)
            }
        }
    }

    fun startContinuousMode() {
        if (!hasAudioPermission()) {
            _state.update { it.copy(lastError = "Microphone permission is required for hands-free mode.") }
            return
        }
        val wk = activeWorkoutController.state.value
        if (!wk.isActive || wk.isEditingCompleted) return
        _state.update { it.copy(isContinuousRunning = true, lastError = null) }
        startListeningInternal(playChime = true)
    }

    fun stopContinuousMode() {
        continuousRestartJob?.cancel()
        continuousRestartJob = null
        _state.update { it.copy(isContinuousRunning = false, partialTranscript = "") }
        stopListeningInternal()
    }

    fun undoLastVoiceAction() {
        if (!activeWorkoutController.state.value.canUndo) return
        activeWorkoutController.dispatch(WorkoutCommand.Undo)
        _state.update {
            it.copy(
                lastActionSummary = "Undid last voice action",
                canUndoLastVoiceAction = false
            )
        }
        speakConfirmation("Undid last change")
    }

    fun stopAllVoiceActivity() {
        continuousRestartJob?.cancel()
        continuousRestartJob = null
        releaseBluetoothTriggerSession()
        stopListeningInternal()
        _state.update {
            it.copy(
                isListening = false,
                isContinuousRunning = false,
                isBluetoothSessionActive = false,
                isProcessingFallback = false,
                partialTranscript = ""
            )
        }
    }

    private fun syncBluetoothTriggerSession() {
        val wk = activeWorkoutController.state.value
        val shouldBeActive = wk.isActive &&
            !wk.isEditingCompleted &&
            _state.value.triggerMode == VoiceTriggerMode.BLUETOOTH_BUTTON &&
            hasAudioPermission()

        if (shouldBeActive) {
            activateBluetoothTriggerSession()
        } else {
            releaseBluetoothTriggerSession()
        }
    }

    private fun activateBluetoothTriggerSession() {
        mainHandler.post {
            if (mediaSession != null) {
                _state.update { it.copy(isBluetoothSessionActive = true) }
                return@post
            }
            runCatching {
                val session = MediaSession(appContext, "TrainingHubVoiceTrigger")
                val pbState = PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY_PAUSE or
                            PlaybackState.ACTION_PLAY or
                            PlaybackState.ACTION_PAUSE
                    )
                    .setState(PlaybackState.STATE_PLAYING, 0L, 1.0f)
                    .build()
                session.setPlaybackState(pbState)
                session.setCallback(object : MediaSession.Callback() {
                    override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                        val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                        }
                        if (keyEvent != null &&
                            keyEvent.action == KeyEvent.ACTION_DOWN &&
                            keyEvent.repeatCount == 0
                        ) {
                            when (keyEvent.keyCode) {
                                KeyEvent.KEYCODE_HEADSETHOOK,
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                KeyEvent.KEYCODE_MEDIA_PLAY,
                                KeyEvent.KEYCODE_MEDIA_PAUSE,
                                KeyEvent.KEYCODE_VOICE_ASSIST -> {
                                    handleBluetoothButtonPress()
                                    return true
                                }
                            }
                        }
                        return super.onMediaButtonEvent(mediaButtonIntent)
                    }

                    override fun onPlay() {
                        handleBluetoothButtonPress()
                    }

                    override fun onPause() {
                        handleBluetoothButtonPress()
                    }
                })
                session.isActive = true
                mediaSession = session
                _state.update { it.copy(isBluetoothSessionActive = true) }
            }.onFailure {
                _state.update { it.copy(isBluetoothSessionActive = false) }
            }
        }
    }

    private fun releaseBluetoothTriggerSession() {
        mainHandler.post {
            runCatching {
                mediaSession?.isActive = false
                mediaSession?.release()
            }
            mediaSession = null
            _state.update { it.copy(isBluetoothSessionActive = false) }
        }
    }

    private fun handleBluetoothButtonPress() {
        if (!hasAudioPermission()) return
        if (_state.value.isListening) {
            stopListeningInternal()
        } else {
            startListeningInternal(playChime = true)
        }
    }

    private fun startListeningInternal(playChime: Boolean) {
        if (_state.value.isSpeaking) return
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _state.update {
                    it.copy(
                        isSpeechAvailable = false,
                        isListening = false,
                        isContinuousRunning = false,
                        lastError = "Speech recognition service is not available on this device."
                    )
                }
                return@post
            }

            if (playChime) playListenChime()

            runCatching {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).also { sr ->
                    sr.setRecognitionListener(createRecognitionListener())
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                        if (preferOffline) {
                            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        }
                    }
                    _state.update {
                        it.copy(
                            isListening = true,
                            partialTranscript = "",
                            lastError = null
                        )
                    }
                    sr.startListening(intent)
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isListening = false,
                        lastError = "Could not start voice listener: ${err.message}"
                    )
                }
            }
        }
    }

    private fun stopListeningInternal() {
        mainHandler.post {
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            }
            speechRecognizer = null
            _state.update { it.copy(isListening = false, partialTranscript = "") }
        }
    }

    private fun createRecognitionListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.update { it.copy(isListening = true, lastError = null) }
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _state.update { it.copy(isListening = false) }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            if (partial.isNotBlank()) {
                _state.update { it.copy(partialTranscript = partial) }
            }
        }

        override fun onResults(results: Bundle?) {
            _state.update { it.copy(isListening = false, partialTranscript = "") }
            val candidates = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                .orEmpty()
                .filter { it.isNotBlank() }

            if (candidates.isEmpty()) {
                if (_state.value.isContinuousRunning) scheduleContinuousRestart(650L)
                return
            }

            processRecognizedCandidates(candidates)
        }

        override fun onError(error: Int) {
            _state.update { it.copy(isListening = false, partialTranscript = "") }

            // If offline pack isn't installed on this phone, fall back transparently to online STT
            if (preferOffline && (error == SpeechRecognizer.ERROR_NETWORK ||
                    error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED)
            ) {
                preferOffline = false
                startListeningInternal(playChime = false)
                return
            }

            val isContinuous = _state.value.isContinuousRunning
            val isExpectedSilence = error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

            if (isContinuous && (isExpectedSilence || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY)) {
                scheduleContinuousRestart(delayMs = if (isExpectedSilence) 650L else 1_100L)
                return
            }

            val readable = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error — check mic or Bluetooth headset."
                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't hear a command — tap mic and try again."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech service network error."
                else -> "Voice listener error ($error)."
            }
            _state.update { it.copy(lastError = readable) }
            if (isContinuous) {
                scheduleContinuousRestart(delayMs = 1_200L)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun processRecognizedCandidates(candidates: List<String>) {
        val wkState = activeWorkoutController.state.value
        if (!wkState.isActive || wkState.isEditingCompleted) return

        val curVoice = _state.value
        val requireWake = curVoice.isContinuousRunning && curVoice.requireWakeWordInContinuous

        // Stage 1: Try fast 0 ms offline parser across STT N-best hypotheses
        var bestPreparedTranscript: String? = null
        var matchedIntent: VoiceIntent? = null
        for (candidate in candidates) {
            val prepared = VoiceCommandParser.stripWakeWordIfNeeded(candidate, requireWakeWord = requireWake)
                ?: continue
            if (bestPreparedTranscript == null) bestPreparedTranscript = prepared
            val parsed = VoiceCommandParser.parse(prepared, wkState)
            if (parsed !is VoiceIntent.Unrecognized) {
                matchedIntent = parsed
                bestPreparedTranscript = prepared
                break
            }
        }

        // In continuous wake-word mode, silently ignore ambient chatter without the wake word
        if (bestPreparedTranscript == null) {
            if (curVoice.isContinuousRunning) scheduleContinuousRestart(450L)
            return
        }

        val finalTranscript = bestPreparedTranscript
        _state.update { it.copy(lastTranscript = finalTranscript, lastError = null) }

        if (matchedIntent != null) {
            executeVoiceIntent(matchedIntent, wkState, usedGemini = false)
            return
        }

        // Stage 2: Optional Gemini fallback for complex natural phrasing
        if (curVoice.geminiFallbackEnabled && credentials.geminiApiKey.isNotBlank()) {
            scope.launch {
                _state.update { it.copy(isProcessingFallback = true) }
                val fallbackIntent = geminiFallbackParser.parseIfEnabled(finalTranscript, wkState)
                _state.update { it.copy(isProcessingFallback = false) }
                val latestState = activeWorkoutController.state.value
                if (fallbackIntent != null && latestState.isActive && !latestState.isEditingCompleted) {
                    executeVoiceIntent(fallbackIntent, latestState, usedGemini = true)
                } else {
                    handleUnrecognized(finalTranscript)
                }
            }
        } else {
            handleUnrecognized(finalTranscript)
        }
    }

    private fun executeVoiceIntent(
        intent: VoiceIntent,
        wkState: com.traininghub.app.data.workout.ActiveWorkoutState,
        usedGemini: Boolean
    ) {
        val result = VoiceCommandParser.toExecutionResult(
            intent = intent,
            state = wkState,
            usedGeminiFallback = usedGemini
        )
        if (!result.handled) {
            handleUnrecognized(result.displaySummary)
            return
        }

        result.commands.forEach { cmd ->
            activeWorkoutController.dispatch(cmd)
        }

        _state.update {
            it.copy(
                lastActionSummary = result.displaySummary,
                lastActionFromGemini = usedGemini,
                lastError = null,
                canUndoLastVoiceAction = result.isUndoable
            )
        }

        if (_state.value.readbackEnabled && result.spokenSummary.isNotBlank()) {
            speakConfirmation(result.spokenSummary)
        } else {
            playConfirmChime()
            if (_state.value.isContinuousRunning) {
                scheduleContinuousRestart(delayMs = 500L)
            }
        }
    }

    private fun handleUnrecognized(transcriptOrMessage: String) {
        val isContinuous = _state.value.isContinuousRunning
        _state.update {
            it.copy(
                lastError = "Couldn't parse \"$transcriptOrMessage\" — try \"215 for 6\" or \"done\".",
                canUndoLastVoiceAction = false
            )
        }
        if (isContinuous) {
            scheduleContinuousRestart(delayMs = 700L)
        }
    }

    private fun speakConfirmation(text: String) {
        if (!_state.value.readbackEnabled || !ttsReady) {
            if (_state.value.isContinuousRunning) scheduleContinuousRestart(delayMs = 450L)
            return
        }
        // Pause active recognizer so continuous mode never transcribes its own TTS readback
        stopListeningInternal()
        mainHandler.post {
            val engine = tts
            if (engine == null) {
                if (_state.value.isContinuousRunning) scheduleContinuousRestart(delayMs = 450L)
                return@post
            }
            _state.update { it.copy(isSpeaking = true) }
            val utteranceId = "th_voice_${UUID.randomUUID()}"
            val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (res != TextToSpeech.SUCCESS) {
                _state.update { it.copy(isSpeaking = false) }
                if (_state.value.isContinuousRunning) scheduleContinuousRestart(delayMs = 450L)
            }
        }
    }

    private fun scheduleContinuousRestart(delayMs: Long) {
        continuousRestartJob?.cancel()
        continuousRestartJob = scope.launch {
            delay(delayMs)
            val cur = _state.value
            val wk = activeWorkoutController.state.value
            if (cur.isContinuousRunning && !cur.isSpeaking && !cur.isProcessingFallback &&
                wk.isActive && !wk.isEditingCompleted && hasAudioPermission()
            ) {
                startListeningInternal(playChime = false)
            }
        }
    }

    private fun playListenChime() {
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
        }
    }

    private fun playConfirmChime() {
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
            tg.startTone(ToneGenerator.TONE_PROP_ACK, 160)
        }
    }
}
