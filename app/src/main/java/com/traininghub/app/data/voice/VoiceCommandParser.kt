package com.traininghub.app.data.voice

import com.traininghub.app.data.workout.ActiveExerciseItem
import com.traininghub.app.data.workout.ActiveWorkoutReducer
import com.traininghub.app.data.workout.ActiveWorkoutState
import com.traininghub.app.data.workout.WorkoutCommand
import com.traininghub.app.domain.model.LoadBasis
import kotlin.math.roundToInt

/**
 * Pure-Kotlin, zero-latency offline Stage 1 parser for gym voice commands.
 * Understands natural speech, active exercise context, `LoadBasis` (per-hand, unilateral L/R,
 * bodyweight, duration), rest timer controls, exercise navigation, notes, and Undo.
 */
object VoiceCommandParser {

    private val WAKE_PREFIX_REGEX = Regex(
        "^(?:hey\\s+hub|ok\\s+hub|okay\\s+hub|training\\s+hub|hey\\s+coach|log(?:\\s+set)?|record(?:\\s+set)?)\\b[,:\\s-]*",
        RegexOption.IGNORE_CASE
    )

    private val SMALL_NUMBERS = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4,
        "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
        "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13,
        "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17,
        "eighteen" to 18, "nineteen" to 19
    )

    private val TENS_NUMBERS = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90
    )

    /**
     * In Continuous Hands-Free mode with wake-word filtering enabled, checks for and strips
     * a wake prefix ("hey hub", "log", "training hub", "hey coach").
     * Returns null if a wake prefix was required but not present.
     */
    fun stripWakeWordIfNeeded(transcript: String, requireWakeWord: Boolean): String? {
        val trimmed = transcript.trim()
        if (trimmed.isBlank()) return null
        val match = WAKE_PREFIX_REGEX.find(trimmed)
        if (match != null) {
            val remainder = trimmed.substring(match.range.last + 1).trim()
            return remainder.ifBlank { null }
        }
        // Always allow immediate safety/control phrases even when wake-word is enabled
        val lower = trimmed.lowercase()
        if (lower in setOf("undo", "skip rest", "stop rest", "stop timer")) {
            return trimmed
        }
        return if (requireWakeWord) null else trimmed
    }

    /**
     * Normalizes common SpeechRecognizer number phrasings (e.g. "two fifteen" -> "215",
     * "eight point five" -> "8.5", "eight and a half" -> "8.5", "twenty five" -> "25")
     * while leaving "for" intact as the weight-to-reps separator.
     */
    fun normalizeSpokenNumbers(raw: String): String {
        var text = raw.lowercase()
            .replace("×", " x ")
            .replace("lbs", " pounds ")
            .replace("lb", " pounds ")
            .replace(Regex("(\\d+)\\s+and\\s+a\\s+half\\b"), "$1.5")
            .replace(Regex("\\b([a-z]+)\\s+and\\s+a\\s+half\\b")) { m ->
                val base = SMALL_NUMBERS[m.groupValues[1]] ?: TENS_NUMBERS[m.groupValues[1]]
                if (base != null) "$base.5" else m.value
            }

        val tokens = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        val out = mutableListOf<String>()
        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i].trim(',', '.', '!', '?', ';')
            val suffixPunct = tokens[i].takeLastWhile { it in ",.!?" }

            // Handle "<num> point <digit>" (e.g. "eight point five" or "8 point 5")
            if (i + 2 < tokens.size && tokens[i + 1] == "point") {
                val left = tok.toIntOrNull() ?: SMALL_NUMBERS[tok] ?: TENS_NUMBERS[tok]
                val rightTok = tokens[i + 2].trim(',', '.', '!', '?')
                val right = rightTok.toIntOrNull() ?: SMALL_NUMBERS[rightTok]
                if (left != null && right != null && right in 0..9) {
                    out += "$left.$right"
                    i += 3
                    continue
                }
            }

            // Handle "one hundred eighty five" / "two hundred fifteen"
            val smallVal = SMALL_NUMBERS[tok]
            if (smallVal != null && smallVal in 1..9 && i + 1 < tokens.size) {
                val next1 = tokens[i + 1].trim(',', '.', '!', '?')
                if (next1 == "hundred") {
                    var total = smallVal * 100
                    var step = 2
                    if (i + step < tokens.size && tokens[i + step] == "and") step++
                    if (i + step < tokens.size) {
                        val t2 = tokens[i + step].trim(',', '.', '!', '?')
                        val tens = TENS_NUMBERS[t2]
                        val small2 = SMALL_NUMBERS[t2]
                        if (tens != null) {
                            total += tens
                            step++
                            if (i + step < tokens.size) {
                                val t3 = tokens[i + step].trim(',', '.', '!', '?')
                                val ones = SMALL_NUMBERS[t3]
                                if (ones != null && ones in 1..9) {
                                    total += ones
                                    step++
                                }
                            }
                        } else if (small2 != null) {
                            total += small2
                            step++
                        }
                    }
                    out += total.toString()
                    i += step
                    continue
                }
                // Gym shorthand: "two fifteen" -> 215, "one eighty five" -> 185, "three ten" -> 310
                val nextTens = TENS_NUMBERS[next1]
                val nextTeen = SMALL_NUMBERS[next1]?.takeIf { it in 10..19 }
                if (smallVal in 1..5 && nextTens != null) {
                    var total = smallVal * 100 + nextTens
                    var step = 2
                    if (i + 2 < tokens.size) {
                        val t3 = tokens[i + 2].trim(',', '.', '!', '?')
                        val ones = SMALL_NUMBERS[t3]
                        if (ones != null && ones in 1..9) {
                            total += ones
                            step = 3
                        }
                    }
                    out += total.toString()
                    i += step
                    continue
                } else if (smallVal in 1..5 && nextTeen != null) {
                    out += (smallVal * 100 + nextTeen).toString()
                    i += 2
                    continue
                }
            }

            // Handle "twenty five" -> 25
            val tensVal = TENS_NUMBERS[tok]
            if (tensVal != null) {
                if (i + 1 < tokens.size) {
                    val nextTok = tokens[i + 1].trim(',', '.', '!', '?')
                    val ones = SMALL_NUMBERS[nextTok]
                    if (ones != null && ones in 1..9) {
                        out += "${tensVal + ones}$suffixPunct"
                        i += 2
                        continue
                    }
                }
                out += "$tensVal$suffixPunct"
                i++
                continue
            }

            if (smallVal != null) {
                out += "$smallVal$suffixPunct"
                i++
                continue
            }

            out += tokens[i]
            i++
        }

        return out.joinToString(" ")
    }

    fun parse(rawTranscript: String, state: ActiveWorkoutState): VoiceIntent {
        val cleanedRaw = rawTranscript.trim()
        if (cleanedRaw.isBlank()) return VoiceIntent.Unrecognized(rawTranscript)

        // Strip optional wake words without requiring them here (controller enforces wake-word mode)
        val withoutWake = WAKE_PREFIX_REGEX.replace(cleanedRaw, "").trim().ifBlank { cleanedRaw }
        val norm = normalizeSpokenNumbers(withoutWake)
        val lower = norm.lowercase().trim()

        // 1. Undo
        if (Regex("^(?:undo|undo\\s+last(?:\\s+set)?|cancel\\s+last(?:\\s+set)?|scratch\\s+that|take\\s+that\\s+back)$").matches(lower)) {
            return VoiceIntent.Undo
        }

        // 2. Rest timer controls
        if (Regex("^(?:skip|stop|cancel|end|clear)\\s+(?:rest|timer|rest\\s+timer)$").matches(lower) ||
            lower == "skip rest"
        ) {
            return VoiceIntent.SkipRestTimer
        }

        Regex("^(?:add|plus|\\+)\\s*(\\d+)\\s*(?:sec|secs|seconds|s)?(?:\\s+(?:to\\s+)?(?:rest|timer))?$")
            .find(lower)?.let { m ->
                val sec = m.groupValues[1].toIntOrNull()
                if (sec != null && sec in 5..300) return VoiceIntent.AdjustRestTimer(+sec)
            }
        Regex("^(?:subtract|minus|remove|-)\\s*(\\d+)\\s*(?:sec|secs|seconds|s)?(?:\\s+(?:from\\s+)?(?:rest|timer))?$")
            .find(lower)?.let { m ->
                val sec = m.groupValues[1].toIntOrNull()
                if (sec != null && sec in 5..300) return VoiceIntent.AdjustRestTimer(-sec)
            }
        Regex("^(?:start\\s+)?(?:rest|timer|rest\\s+timer)(?:\\s+for)?\\s+(\\d+(?:\\.5)?)\\s*(minutes?|mins?|m|seconds?|secs?|s)?$")
            .find(lower)?.let { m ->
                val qty = m.groupValues[1].toDoubleOrNull()
                val unit = m.groupValues[2]
                if (qty != null && qty > 0.0) {
                    val sec = if (unit.startsWith("m")) (qty * 60.0).roundToInt() else qty.roundToInt()
                    if (sec in 5..600) return VoiceIntent.StartRestTimer(sec)
                }
            }

        // 3. Exercise note ("note ...", "add note ...")
        Regex("^(?:add\\s+)?note\\s*[:,-]?\\s+(.+)$", RegexOption.IGNORE_CASE).find(withoutWake)?.let { m ->
            val noteText = m.groupValues[1].trim()
            if (noteText.isNotBlank()) {
                return VoiceIntent.AddExerciseNote(exerciseIndex = null, note = noteText)
            }
        }

        // 4. Relative or explicit Exercise navigation ("next exercise", "previous exercise", "switch to bench press")
        if (Regex("^(?:next|move\\s+to\\s+next|go\\s+to\\s+next)\\s+exercise$").matches(lower) || lower == "next exercise") {
            val nextIdx = (state.focusedExerciseIndex + 1).coerceAtMost((state.exercises.lastIndex).coerceAtLeast(0))
            return VoiceIntent.FocusExercise(nextIdx)
        }
        if (Regex("^(?:previous|prev|last|back\\s+to\\s+previous|go\\s+to\\s+previous)\\s+exercise$").matches(lower)) {
            val prevIdx = (state.focusedExerciseIndex - 1).coerceAtLeast(0)
            return VoiceIntent.FocusExercise(prevIdx)
        }
        Regex("^(?:switch\\s+to|go\\s+to|focus|select|open)\\s+(?:exercise\\s+)?(.+)$").find(lower)?.let { m ->
            val targetPhrase = m.groupValues[1].trim()
            val byNum = targetPhrase.toIntOrNull()?.let { n -> (n - 1).takeIf { it in state.exercises.indices } }
            val matched = byNum ?: matchExerciseByName(targetPhrase, state.exercises)
            if (matched != null) return VoiceIntent.FocusExercise(matched)
        }
        // Bare "exercise 2" (with no set/weight/reps following)
        Regex("^exercise\\s+(\\d+)$").find(lower)?.let { m ->
            val idx = m.groupValues[1].toIntOrNull()?.minus(1)
            if (idx != null && idx in state.exercises.indices) {
                return VoiceIntent.FocusExercise(idx)
            }
        }

        // 5. Quick "done" / "complete" / "check" check-off (pre-filled target set)
        if (Regex("^(?:done|complete|completed|check|check\\s+off|got\\s+it|finished\\s+set|log\\s+it|same)$").matches(lower)) {
            return VoiceIntent.LogSet(useSameWeight = lower == "same")
        }

        // 6. Structured & natural set logging extraction
        var working = lower

        // Extract optional inline "exercise N"
        var exerciseIndex: Int? = null
        Regex("\\bexercise\\s+(\\d+)\\b").find(working)?.let { m ->
            val idx = m.groupValues[1].toIntOrNull()?.minus(1)
            if (idx != null && idx in state.exercises.indices) {
                exerciseIndex = idx
                working = working.removeRange(m.range).trim()
            }
        }

        // Extract optional "set N" (1-based -> 0-based)
        var setIndex: Int? = null
        Regex("\\bset\\s+(\\d+)\\b").find(working)?.let { m ->
            val idx = m.groupValues[1].toIntOrNull()?.minus(1)
            if (idx != null && idx in 0..19) {
                setIndex = idx
                working = working.removeRange(m.range).trim()
            }
        }

        // Extract optional RPE ("rpe 8.5", "at 8.5 rpe", "rpe of 9")
        var rpe: Double? = null
        Regex("\\brpe\\s*(?:of\\s+|at\\s+)?(\\d+(?:\\.\\d)?)\\b").find(working)?.let { m ->
            val v = m.groupValues[1].toDoubleOrNull()
            if (v != null && v in 5.0..10.0) {
                rpe = (v * 2.0).roundToInt() / 2.0
                working = working.removeRange(m.range).trim()
            }
        }
        if (rpe == null) {
            Regex("\\b(?:at\\s+)?(\\d+(?:\\.\\d)?)\\s*rpe\\b").find(working)?.let { m ->
                val v = m.groupValues[1].toDoubleOrNull()
                if (v != null && v in 5.0..10.0) {
                    rpe = (v * 2.0).roundToInt() / 2.0
                    working = working.removeRange(m.range).trim()
                }
            }
        }

        // Extract optional set type (warmup, dropset, failure, recovery)
        var setType: String? = null
        when {
            Regex("\\b(?:warm\\s*-?\\s*up)\\b").containsMatchIn(working) -> {
                setType = "warmup"
                working = working.replace(Regex("\\b(?:warm\\s*-?\\s*up)\\b"), " ").trim()
            }
            Regex("\\b(?:drop\\s*-?\\s*set|dropset)\\b").containsMatchIn(working) -> {
                setType = "dropset"
                working = working.replace(Regex("\\b(?:drop\\s*-?\\s*set|dropset)\\b"), " ").trim()
            }
            Regex("\\b(?:to\\s+failure|failure\\s+set|failure)\\b").containsMatchIn(working) -> {
                setType = "failure"
                working = working.replace(Regex("\\b(?:to\\s+failure|failure\\s+set|failure)\\b"), " ").trim()
            }
            Regex("\\b(?:recovery(?:\\s+set)?|deload(?:\\s+set)?)\\b").containsMatchIn(working) -> {
                setType = "recovery"
                working = working.replace(Regex("\\b(?:recovery(?:\\s+set)?|deload(?:\\s+set)?)\\b"), " ").trim()
            }
        }

        // Extract optional unilateral side ("left", "left arm", "left side", "right", "right leg")
        var side: String? = null
        when {
            Regex("\\bleft(?:\\s+(?:arm|hand|side|leg))?\\b").containsMatchIn(working) -> {
                side = "L"
                working = working.replace(Regex("\\bleft(?:\\s+(?:arm|hand|side|leg))?\\b"), " ").trim()
            }
            Regex("\\bright(?:\\s+(?:arm|hand|side|leg))?\\b").containsMatchIn(working) -> {
                side = "R"
                working = working.replace(Regex("\\bright(?:\\s+(?:arm|hand|side|leg))?\\b"), " ").trim()
            }
        }

        // Detect "each hand" / "per hand" / "each arm" / "each side" hint
        val perHandPattern = Regex("\\b(?:each|per)\\s+(?:hand|arm|side|dumbbell)\\b")
        val perHandSpoken = perHandPattern.containsMatchIn(working)
        if (perHandSpoken) {
            working = working.replace(perHandPattern, " ").trim()
        }

        // Detect "same weight"
        val sameWeightPattern = Regex("\\bsame(?:\\s+weight)?\\b")
        val useSameWeight = sameWeightPattern.containsMatchIn(working)
        if (useSameWeight) {
            working = working.replace(sameWeightPattern, " ").trim()
        }

        // Detect explicit bodyweight marker ("bodyweight" / "body weight" / "bw")
        val bwPattern = Regex("\\b(?:body\\s*weight|bw)\\b")
        val mentionsBodyweight = bwPattern.containsMatchIn(working)
        if (mentionsBodyweight) {
            working = working.replace(bwPattern, " ").trim()
        }

        // Try matching an inline exercise name if exerciseIndex wasn't explicitly given
        if (exerciseIndex == null && state.exercises.isNotEmpty()) {
            val inlineMatch = matchExerciseInsideUtterance(working, state.exercises)
            if (inlineMatch != null) {
                exerciseIndex = inlineMatch.first
                working = inlineMatch.second
            }
        }

        val targetExercise = state.exercises.getOrNull(exerciseIndex ?: state.focusedExerciseIndex)

        // Extract duration sets ("60 seconds", "hold for 45 seconds", "1 minute")
        var durationSeconds: Int? = null
        Regex("\\b(?:hold(?:\\s+for)?\\s+)?(\\d+(?:\\.5)?)\\s*(seconds?|secs?|minutes?|mins?)\\b").find(working)?.let { m ->
            val qty = m.groupValues[1].toDoubleOrNull()
            val unit = m.groupValues[2]
            if (qty != null && qty > 0.0) {
                val sec = if (unit.startsWith("m")) (qty * 60.0).roundToInt() else qty.roundToInt()
                if (sec in 3..3600) {
                    durationSeconds = sec
                    working = working.removeRange(m.range).trim()
                }
            }
        }

        // Clean filler words so numeric patterns stand out clearly
        val cleanedNums = working
            .replace(Regex("[,;]"), " ")
            .replace(Regex("\\b(?:did|i\\s+did|got|hit|logged|push|pulled|lifted|with|at|of|on|my|plus|\\+)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        var weightLb: Double? = null
        var reps: Int? = null

        // Pattern A: "<weight> [pounds|s] (for|by|x|times) <reps> [reps]"
        // Also handles SpeechRecognizer writing "215 4 6" when user says "215 for 6" (rare but real!)
        val pairRegex = Regex(
            "(\\d+(?:\\.\\d)?)\\s*(?:pounds?|s)?\\s*(?:for|by|x|times)\\s*(\\d+)\\s*(?:reps?|rep)?\\b"
        )
        pairRegex.find(cleanedNums)?.let { m ->
            val w = m.groupValues[1].toDoubleOrNull()
            val r = m.groupValues[2].toIntOrNull()
            if (w != null && r != null && w in 0.5..2000.0 && r in 1..200) {
                weightLb = ActiveWorkoutReducer.roundHalfLb(w)
                reps = r
            }
        }

        // Pattern B: "<weight> pounds <reps> [reps]" (e.g. "185 pounds 8 reps" or "185 pounds 8")
        if (weightLb == null || reps == null) {
            Regex("(\\d+(?:\\.\\d)?)\\s*pounds?\\s+(\\d+)\\s*(?:reps?|rep)?\\b").find(cleanedNums)?.let { m ->
                val w = m.groupValues[1].toDoubleOrNull()
                val r = m.groupValues[2].toIntOrNull()
                if (w != null && r != null && w in 0.5..2000.0 && r in 1..200) {
                    weightLb = ActiveWorkoutReducer.roundHalfLb(w)
                    reps = r
                }
            }
        }

        // Pattern C: "<reps> reps [at|with] <weight> [pounds]" (reversed order: "8 reps at 185")
        if (weightLb == null || reps == null) {
            Regex("(\\d+)\\s*(?:reps?|rep)\\s+(?:at\\s+|with\\s+)?(\\d+(?:\\.\\d)?)\\s*(?:pounds?)?\\b").find(cleanedNums)?.let { m ->
                val r = m.groupValues[1].toIntOrNull()
                val w = m.groupValues[2].toDoubleOrNull()
                if (w != null && r != null && w in 0.5..2000.0 && r in 1..200) {
                    weightLb = ActiveWorkoutReducer.roundHalfLb(w)
                    reps = r
                }
            }
        }

        // Pattern D: Explicit "<reps> reps" or "for <reps>" (when using same weight or bodyweight)
        if (reps == null) {
            Regex("(?:^|\\s)(?:for\\s+)?(\\d+)\\s*(?:reps?|rep)\\b").find(cleanedNums)?.let { m ->
                val r = m.groupValues[1].toIntOrNull()
                if (r != null && r in 1..200) reps = r
            }
        }
        if (reps == null) {
            Regex("\\bfor\\s+(\\d+)\\b").find(cleanedNums)?.let { m ->
                val r = m.groupValues[1].toIntOrNull()
                if (r != null && r in 1..200) reps = r
            }
        }

        // Pattern E: Explicit "<weight> pounds" alone (e.g. "same reps, 225 pounds" or "185 pounds")
        if (weightLb == null) {
            Regex("(\\d+(?:\\.\\d)?)\\s*pounds?\\b").find(cleanedNums)?.let { m ->
                val w = m.groupValues[1].toDoubleOrNull()
                if (w != null && w in 0.5..2000.0) weightLb = ActiveWorkoutReducer.roundHalfLb(w)
            }
        }

        // Pattern F: Bare two numbers like "215 6" -> weight 215, reps 6
        if (weightLb == null && reps == null && durationSeconds == null) {
            Regex("^(\\d+(?:\\.\\d)?)\\s+(\\d+)$").find(cleanedNums)?.let { m ->
                val w = m.groupValues[1].toDoubleOrNull()
                val r = m.groupValues[2].toIntOrNull()
                if (w != null && r != null && w in 1.0..2000.0 && r in 1..200) {
                    weightLb = ActiveWorkoutReducer.roundHalfLb(w)
                    reps = r
                }
            }
        }

        // Pattern G: Bare single number when "same weight" or bodyweight/reps-only exercise (e.g. "same weight 8" or "12")
        if (weightLb == null && reps == null && durationSeconds == null) {
            Regex("^(\\d+)$").find(cleanedNums)?.let { m ->
                val n = m.groupValues[1].toIntOrNull()
                if (n != null && n in 1..200) {
                    val isBwOrSame = useSameWeight || mentionsBodyweight ||
                        targetExercise?.loadBasis in setOf(LoadBasis.BODYWEIGHT_ONLY, LoadBasis.REPS_ONLY)
                    if (isBwOrSame || n <= 50) {
                        reps = n
                    }
                }
            }
        }

        val hasActionableSetField = weightLb != null || reps != null || durationSeconds != null ||
            rpe != null || useSameWeight || mentionsBodyweight || setIndex != null || setType != null

        if (hasActionableSetField) {
            return VoiceIntent.LogSet(
                exerciseIndex = exerciseIndex,
                setIndex = setIndex,
                weightLb = if (mentionsBodyweight && weightLb == null) 0.0 else weightLb,
                reps = reps,
                rpe = rpe,
                durationSeconds = durationSeconds,
                side = side,
                setType = setType,
                useSameWeight = useSameWeight,
                perHandSpoken = perHandSpoken
            )
        }

        return VoiceIntent.Unrecognized(rawTranscript)
    }

    /**
     * Converts a parsed [VoiceIntent] into concrete [WorkoutCommand]s + concise visual and spoken
     * confirmations tailored to the current [ActiveWorkoutState].
     */
    fun toExecutionResult(
        intent: VoiceIntent,
        state: ActiveWorkoutState,
        usedGeminiFallback: Boolean = false
    ): VoiceExecutionResult {
        return when (intent) {
            is VoiceIntent.Undo -> {
                if (!state.canUndo) {
                    VoiceExecutionResult(
                        handled = true,
                        commands = emptyList(),
                        displaySummary = "Nothing to undo",
                        spokenSummary = "Nothing to undo",
                        usedGeminiFallback = usedGeminiFallback
                    )
                } else {
                    VoiceExecutionResult(
                        handled = true,
                        commands = listOf(WorkoutCommand.Undo),
                        displaySummary = "Undid: ${state.lastUndoDescription ?: "last action"}",
                        spokenSummary = "Undid last change",
                        usedGeminiFallback = usedGeminiFallback
                    )
                }
            }

            is VoiceIntent.SkipRestTimer -> VoiceExecutionResult(
                handled = true,
                commands = listOf(WorkoutCommand.SkipRestTimer),
                displaySummary = "Rest timer skipped",
                spokenSummary = "Rest skipped",
                usedGeminiFallback = usedGeminiFallback
            )

            is VoiceIntent.AdjustRestTimer -> {
                val sign = if (intent.deltaSec >= 0) "+" else ""
                VoiceExecutionResult(
                    handled = true,
                    commands = listOf(WorkoutCommand.AdjustRestTimer(intent.deltaSec)),
                    displaySummary = "Rest timer ${sign}${intent.deltaSec}s",
                    spokenSummary = if (intent.deltaSec >= 0) "Added ${intent.deltaSec} seconds" else "Subtracted ${-intent.deltaSec} seconds",
                    usedGeminiFallback = usedGeminiFallback
                )
            }

            is VoiceIntent.StartRestTimer -> {
                val exTitle = state.exercises.getOrNull(state.focusedExerciseIndex)?.title.orEmpty()
                VoiceExecutionResult(
                    handled = true,
                    commands = listOf(WorkoutCommand.StartRestTimer(intent.seconds, exTitle)),
                    displaySummary = "Rest timer: ${intent.seconds}s",
                    spokenSummary = "Rest ${formatSpokenDuration(intent.seconds)}",
                    usedGeminiFallback = usedGeminiFallback
                )
            }

            is VoiceIntent.FocusExercise -> {
                val ex = state.exercises.getOrNull(intent.exerciseIndex)
                if (ex == null) {
                    VoiceExecutionResult(
                        handled = false,
                        commands = emptyList(),
                        displaySummary = "No exercise found to focus",
                        spokenSummary = "Exercise not found",
                        usedGeminiFallback = usedGeminiFallback
                    )
                } else {
                    VoiceExecutionResult(
                        handled = true,
                        commands = listOf(WorkoutCommand.FocusExercise(intent.exerciseIndex)),
                        displaySummary = "Focused: ${ex.title}",
                        spokenSummary = ex.title,
                        usedGeminiFallback = usedGeminiFallback
                    )
                }
            }

            is VoiceIntent.AddExerciseNote -> {
                val idx = (intent.exerciseIndex ?: state.focusedExerciseIndex)
                    .coerceIn(0, (state.exercises.lastIndex).coerceAtLeast(0))
                val ex = state.exercises.getOrNull(idx)
                if (ex == null) {
                    VoiceExecutionResult(
                        handled = false,
                        commands = emptyList(),
                        displaySummary = "Add an exercise first before saving a note",
                        spokenSummary = "No exercise selected",
                        usedGeminiFallback = usedGeminiFallback
                    )
                } else {
                    val combined = listOf(ex.sessionNote.trim(), intent.note.trim())
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    VoiceExecutionResult(
                        handled = true,
                        commands = listOf(WorkoutCommand.UpdateExerciseSessionNote(idx, combined)),
                        displaySummary = "Note on ${ex.title}: ${intent.note}",
                        spokenSummary = "Note saved",
                        usedGeminiFallback = usedGeminiFallback
                    )
                }
            }

            is VoiceIntent.LogSet -> {
                if (state.exercises.isEmpty()) {
                    return VoiceExecutionResult(
                        handled = false,
                        commands = emptyList(),
                        displaySummary = "Add an exercise before logging sets",
                        spokenSummary = "Add an exercise first",
                        usedGeminiFallback = usedGeminiFallback
                    )
                }
                val exIdx = (intent.exerciseIndex ?: state.focusedExerciseIndex)
                    .coerceIn(0, state.exercises.lastIndex)
                val ex = state.exercises[exIdx]
                val targetSet = intent.setIndex?.let { ex.sets.getOrNull(it) }
                    ?: ex.sets.firstOrNull { !it.isCompleted }
                    ?: ex.sets.lastOrNull()
                val lastCompletedWeight = ex.sets.lastOrNull { it.isCompleted && it.weightLb != null }?.weightLb
                val effectiveWeight = when {
                    intent.weightLb != null -> intent.weightLb
                    intent.useSameWeight -> lastCompletedWeight ?: targetSet?.weightLb ?: targetSet?.previousWeightLb
                    else -> targetSet?.weightLb ?: targetSet?.previousWeightLb ?: lastCompletedWeight
                }
                val effectiveReps = intent.reps ?: targetSet?.reps ?: targetSet?.previousReps
                val effectiveDur = intent.durationSeconds ?: targetSet?.durationSeconds
                val effectiveSide = intent.side ?: targetSet?.side

                val commands = mutableListOf<WorkoutCommand>(
                    WorkoutCommand.LogNextSet(
                        weightLb = intent.weightLb,
                        reps = intent.reps,
                        rpe = intent.rpe,
                        side = intent.side,
                        durationSeconds = intent.durationSeconds,
                        setType = intent.setType,
                        exerciseIndex = exIdx,
                        setIndex = intent.setIndex,
                        useSameWeight = intent.useSameWeight
                    )
                )
                if (!intent.noteAppend.isNullOrBlank()) {
                    val combinedNote = listOf(ex.sessionNote.trim(), intent.noteAppend.trim())
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    commands += WorkoutCommand.UpdateExerciseSessionNote(exIdx, combinedNote)
                }

                val summaryPart = buildSetConfirmationText(
                    exercise = ex,
                    weightLb = effectiveWeight,
                    reps = effectiveReps,
                    durationSeconds = effectiveDur,
                    rpe = intent.rpe,
                    side = effectiveSide,
                    setType = intent.setType,
                    perHandSpoken = intent.perHandSpoken
                )
                val spokenPart = buildSpokenSetConfirmation(
                    exercise = ex,
                    weightLb = effectiveWeight,
                    reps = effectiveReps,
                    durationSeconds = effectiveDur,
                    rpe = intent.rpe,
                    side = effectiveSide,
                    includeExerciseName = intent.exerciseIndex != null && intent.exerciseIndex != state.focusedExerciseIndex
                )

                VoiceExecutionResult(
                    handled = true,
                    commands = commands,
                    displaySummary = "${ex.title}: $summaryPart",
                    spokenSummary = "Logged $spokenPart",
                    usedGeminiFallback = usedGeminiFallback,
                    isUndoable = true
                )
            }

            is VoiceIntent.Unrecognized -> VoiceExecutionResult(
                handled = false,
                commands = emptyList(),
                displaySummary = "Didn't catch a set command in \"${intent.rawTranscript}\"",
                spokenSummary = "Didn't catch that",
                usedGeminiFallback = usedGeminiFallback
            )
        }
    }

    private fun buildSetConfirmationText(
        exercise: ActiveExerciseItem,
        weightLb: Double?,
        reps: Int?,
        durationSeconds: Int?,
        rpe: Double?,
        side: String?,
        setType: String?,
        perHandSpoken: Boolean
    ): String = buildString {
        if (!setType.isNullOrBlank() && setType != "normal") {
            append("${setType.replaceFirstChar { it.uppercase() }} ")
        }
        if (!side.isNullOrBlank()) append("[$side] ")
        if (weightLb != null && weightLb > 0.0) {
            append(formatCompactWeight(weightLb))
            append(if (perHandSpoken || exercise.loadBasis == LoadBasis.PER_HAND_BILATERAL) " lb/hand" else " lb")
        } else if (reps != null && reps > 0) {
            append("BW")
        }
        if (reps != null && reps > 0) {
            append(" × $reps")
        } else if (durationSeconds != null && durationSeconds > 0) {
            if (isNotEmpty()) append(" · ")
            append("${durationSeconds}s")
        }
        if (rpe != null) {
            append(" @ RPE ${formatCompactWeight(rpe)}")
        }
    }.ifBlank { "Set completed" }

    private fun buildSpokenSetConfirmation(
        exercise: ActiveExerciseItem,
        weightLb: Double?,
        reps: Int?,
        durationSeconds: Int?,
        rpe: Double?,
        side: String?,
        includeExerciseName: Boolean
    ): String = buildString {
        if (includeExerciseName) append("${exercise.title}, ")
        if (side == "L") append("left ") else if (side == "R") append("right ")
        if (weightLb != null && weightLb > 0.0) {
            append(formatCompactWeight(weightLb))
            if (exercise.loadBasis == LoadBasis.PER_HAND_BILATERAL) append(" each hand")
            if (reps != null && reps > 0) append(" by $reps")
        } else if (reps != null && reps > 0) {
            append("$reps reps")
        } else if (durationSeconds != null && durationSeconds > 0) {
            append(formatSpokenDuration(durationSeconds))
        } else {
            append("set")
        }
        if (rpe != null) append(", R P E ${formatCompactWeight(rpe)}")
    }

    private fun formatCompactWeight(v: Double): String =
        if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v)

    private fun formatSpokenDuration(seconds: Int): String = when {
        seconds >= 60 && seconds % 60 == 0 -> {
            val mins = seconds / 60
            if (mins == 1) "1 minute" else "$mins minutes"
        }
        else -> "$seconds seconds"
    }

    private fun matchExerciseByName(query: String, exercises: List<ActiveExerciseItem>): Int? {
        val qTokens = tokenize(query)
        if (qTokens.isEmpty()) return null
        var bestIdx: Int? = null
        var bestScore = 0.0
        exercises.forEachIndexed { idx, ex ->
            val exTokens = tokenize(ex.title)
            val overlap = qTokens.count { qt -> exTokens.any { et -> et == qt || (qt.length >= 4 && et.startsWith(qt)) } }
            if (overlap > 0) {
                val score = overlap.toDouble() / qTokens.size.toDouble() + overlap * 0.1
                if (score > bestScore) {
                    bestScore = score
                    bestIdx = idx
                }
            }
        }
        return if (bestScore >= 0.5) bestIdx else null
    }

    /**
     * Checks whether the utterance contains a distinctive exercise name from [exercises]
     * (e.g. "incline press 175 for 6") and returns `(matchedIndex, utteranceWithoutExerciseName)`.
     */
    private fun matchExerciseInsideUtterance(
        utterance: String,
        exercises: List<ActiveExerciseItem>
    ): Pair<Int, String>? {
        val stopWords = setOf(
            "for", "by", "x", "times", "pounds", "pound", "reps", "rep", "rpe",
            "set", "exercise", "done", "same", "weight", "left", "right", "each",
            "per", "hand", "arm", "side", "warm", "warmup", "drop", "dropset",
            "failure", "recovery", "deload", "seconds", "second", "minutes", "minute", "hold", "did",
            "with", "at", "on", "of", "the", "a", "an", "to", "my", "body", "bodyweight"
        )
        val uTokens = tokenize(utterance).filter { it !in stopWords && it.toDoubleOrNull() == null }
        if (uTokens.isEmpty()) return null

        var bestIdx: Int? = null
        var bestHits = 0
        var bestMatchedTokens: Set<String> = emptySet()

        exercises.forEachIndexed { idx, ex ->
            val exTokens = tokenize(ex.title).filter { it.length >= 3 && it !in stopWords }
            val matched = uTokens.filter { ut ->
                ut.length >= 3 && exTokens.any { et -> et == ut || (ut.length >= 4 && et.startsWith(ut)) }
            }.toSet()
            if (matched.size > bestHits) {
                bestHits = matched.size
                bestIdx = idx
                bestMatchedTokens = matched
            }
        }

        val chosen = bestIdx ?: return null
        if (bestHits == 0) return null

        var stripped = utterance
        bestMatchedTokens.forEach { tok ->
            stripped = stripped.replace(Regex("\\b${Regex.escape(tok)}\\b", RegexOption.IGNORE_CASE), " ")
        }
        return chosen to stripped.replace(Regex("\\s+"), " ").trim()
    }

    private fun tokenize(s: String): List<String> =
        s.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
}
