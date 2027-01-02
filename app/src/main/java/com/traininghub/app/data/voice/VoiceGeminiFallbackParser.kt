package com.traininghub.app.data.voice

import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.gemini.GeminiApiService
import com.traininghub.app.data.remote.gemini.GeminiContent
import com.traininghub.app.data.remote.gemini.GeminiGenerateRequest
import com.traininghub.app.data.remote.gemini.GeminiGenerationConfig
import com.traininghub.app.data.remote.gemini.GeminiPart
import com.traininghub.app.data.workout.ActiveWorkoutState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class GeminiVoiceIntentDto(
    val action: String = "unknown", // log_set, undo, start_rest, skip_rest, adjust_rest, focus_exercise, add_note, unknown
    @SerialName("exercise_index") val exerciseIndex: Int? = null, // 0-based
    @SerialName("set_index") val setIndex: Int? = null, // 0-based
    @SerialName("weight_lb") val weightLb: Double? = null,
    val reps: Int? = null,
    val rpe: Double? = null,
    @SerialName("duration_seconds") val durationSeconds: Int? = null,
    val side: String? = null, // "L" or "R"
    @SerialName("set_type") val setType: String? = null, // warmup, normal, dropset, failure
    @SerialName("use_same_weight") val useSameWeight: Boolean = false,
    @SerialName("rest_seconds") val restSeconds: Int? = null,
    @SerialName("rest_delta_sec") val restDeltaSec: Int? = null,
    val note: String? = null
)

/**
 * Optional Stage 2 Gemini fallback parser invoked ONLY when the 0 ms offline
 * [VoiceCommandParser] cannot parse a free-form natural utterance (e.g.
 * "did 175 for 6 on incline, felt like RPE 8.5, elbows felt great").
 */
class VoiceGeminiFallbackParser(
    private val geminiApi: GeminiApiService,
    private val credentials: SecureCredentialStore
) {
    private val json = NetworkModule.json

    suspend fun parseIfEnabled(
        rawTranscript: String,
        state: ActiveWorkoutState
    ): VoiceIntent? = withContext(Dispatchers.IO) {
        val apiKey = credentials.geminiApiKey.trim()
        if (apiKey.isBlank() || !credentials.voiceGeminiFallbackEnabled) return@withContext null

        runCatching {
            val exercisesContext = state.exercises.mapIndexed { idx, ex ->
                val focusTag = if (idx == state.focusedExerciseIndex) " [FOCUSED]" else ""
                val nextSetIdx = ex.sets.indexOfFirst { !it.isCompleted }.takeIf { it >= 0 } ?: ex.sets.size
                "  $idx: ${ex.title} (${ex.equipmentBadge}, ${ex.loadBasis.key}, nextSetIndex=$nextSetIdx)$focusTag"
            }.joinToString("\n")

            val prompt = buildString {
                appendLine("Convert the athlete's spoken gym voice command into ONE strict JSON object with NO markdown fences or commentary.")
                appendLine("Active workout exercises (0-based index):")
                appendLine(exercisesContext.ifBlank { "  (none)" })
                appendLine("Spoken transcript: \"$rawTranscript\"")
                appendLine()
                appendLine("JSON schema:")
                appendLine("""{"action":"log_set|undo|start_rest|skip_rest|adjust_rest|focus_exercise|add_note|unknown","exercise_index":null,"set_index":null,"weight_lb":null,"reps":null,"rpe":null,"duration_seconds":null,"side":null,"set_type":null,"use_same_weight":false,"rest_seconds":null,"rest_delta_sec":null,"note":null}""")
                appendLine("Rules:")
                appendLine("- Use 0-based exercise_index and set_index only if clearly referenced; otherwise null.")
                appendLine("- side must be \"L\", \"R\", or null.")
                appendLine("- set_type must be \"warmup\", \"normal\", \"dropset\", \"failure\", \"recovery\", or null.")
                appendLine("- If the utterance is unrelated chatter, return {\"action\":\"unknown\"}.")
            }

            val req = GeminiGenerateRequest(
                contents = listOf(
                    GeminiContent(
                        role = "user",
                        parts = listOf(GeminiPart(text = prompt))
                    )
                ),
                generationConfig = GeminiGenerationConfig(
                    temperature = 0.0,
                    maxOutputTokens = 256
                )
            )

            val response = geminiApi.generateContent(
                model = credentials.geminiModel,
                apiKey = apiKey,
                request = req
            )
            val text = response.candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.filter { it.thought != true }
                ?.mapNotNull { it.text }
                ?.joinToString("")
                ?.trim()
                ?: return@runCatching null

            parseJsonResponse(text, state)
        }.getOrNull()
    }

    internal fun parseJsonResponse(rawJson: String, state: ActiveWorkoutState): VoiceIntent? {
        val cleaned = rawJson
            .replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*```$"), "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null

        val dto = runCatching {
            json.decodeFromString<GeminiVoiceIntentDto>(cleaned.substring(start, end + 1))
        }.getOrNull() ?: return null

        val validExIdx = dto.exerciseIndex?.takeIf { it in state.exercises.indices }
        val validSetIdx = dto.setIndex?.takeIf { it in 0..19 }
        val validSide = dto.side?.uppercase()?.takeIf { it == "L" || it == "R" }
        val validType = dto.setType?.lowercase()?.takeIf { it in setOf("warmup", "normal", "dropset", "failure", "recovery") }

        return when (dto.action.lowercase()) {
            "log_set" -> VoiceIntent.LogSet(
                exerciseIndex = validExIdx,
                setIndex = validSetIdx,
                weightLb = dto.weightLb?.takeIf { it >= 0.0 && it <= 2000.0 },
                reps = dto.reps?.takeIf { it in 1..200 },
                rpe = dto.rpe?.takeIf { it in 5.0..10.0 },
                durationSeconds = dto.durationSeconds?.takeIf { it in 3..3600 },
                side = validSide,
                setType = validType,
                useSameWeight = dto.useSameWeight,
                noteAppend = dto.note?.trim()?.takeIf { it.isNotBlank() }
            )
            "undo" -> VoiceIntent.Undo
            "skip_rest" -> VoiceIntent.SkipRestTimer
            "start_rest" -> dto.restSeconds?.takeIf { it in 5..600 }?.let { VoiceIntent.StartRestTimer(it) }
            "adjust_rest" -> dto.restDeltaSec?.takeIf { it in -300..300 && it != 0 }?.let { VoiceIntent.AdjustRestTimer(it) }
            "focus_exercise" -> validExIdx?.let { VoiceIntent.FocusExercise(it) }
            "add_note" -> dto.note?.trim()?.takeIf { it.isNotBlank() }?.let { VoiceIntent.AddExerciseNote(validExIdx, it) }
            else -> null
        }
    }
}
