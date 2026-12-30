package com.traininghub.app.data.voice

import com.traininghub.app.data.workout.WorkoutCommand

enum class VoiceTriggerMode(
    val key: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    TAP_TO_TALK(
        key = "TAP_TO_TALK",
        label = "Tap-to-Talk",
        shortLabel = "Tap",
        description = "Tap the mic button to speak a set. Zero battery overhead when idle."
    ),
    BLUETOOTH_BUTTON(
        key = "BLUETOOTH_BUTTON",
        label = "Bluetooth Earbud",
        shortLabel = "BT Earbud",
        description = "Press play/pause or headset button on your earbuds during a workout to trigger voice logging (or tap the mic)."
    ),
    CONTINUOUS_HANDS_FREE(
        key = "CONTINUOUS_HANDS_FREE",
        label = "Hands-Free Continuous",
        shortLabel = "Hands-Free",
        description = "Keeps listening hands-free while toggled on, pausing automatically during spoken readback."
    );

    companion object {
        fun fromKey(raw: String?): VoiceTriggerMode =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: TAP_TO_TALK
    }
}

sealed interface VoiceIntent {
    data class LogSet(
        val exerciseIndex: Int? = null,
        val setIndex: Int? = null,
        val weightLb: Double? = null,
        val reps: Int? = null,
        val rpe: Double? = null,
        val durationSeconds: Int? = null,
        val side: String? = null, // "L" or "R"
        val setType: String? = null, // "warmup", "normal", "dropset", "failure"
        val useSameWeight: Boolean = false,
        val perHandSpoken: Boolean = false,
        val noteAppend: String? = null
    ) : VoiceIntent

    data object Undo : VoiceIntent
    data class StartRestTimer(val seconds: Int) : VoiceIntent
    data class AdjustRestTimer(val deltaSec: Int) : VoiceIntent
    data object SkipRestTimer : VoiceIntent
    data class FocusExercise(val exerciseIndex: Int) : VoiceIntent
    data class AddExerciseNote(val exerciseIndex: Int?, val note: String) : VoiceIntent
    data class Unrecognized(val rawTranscript: String) : VoiceIntent
}

data class VoiceExecutionResult(
    val handled: Boolean,
    val commands: List<WorkoutCommand>,
    val displaySummary: String,
    val spokenSummary: String,
    val usedGeminiFallback: Boolean = false,
    val isUndoable: Boolean = false
)

data class VoiceSessionState(
    val triggerMode: VoiceTriggerMode = VoiceTriggerMode.TAP_TO_TALK,
    val isSpeechAvailable: Boolean = true,
    val isListening: Boolean = false,
    val isContinuousRunning: Boolean = false,
    val isBluetoothSessionActive: Boolean = false,
    val isProcessingFallback: Boolean = false,
    val isSpeaking: Boolean = false,
    val partialTranscript: String = "",
    val lastTranscript: String? = null,
    val lastActionSummary: String? = null,
    val lastActionFromGemini: Boolean = false,
    val lastError: String? = null,
    val canUndoLastVoiceAction: Boolean = false,
    val readbackEnabled: Boolean = true,
    val geminiFallbackEnabled: Boolean = true,
    val requireWakeWordInContinuous: Boolean = false
)
