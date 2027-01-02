package com.traininghub.app

import com.traininghub.app.data.voice.VoiceCommandParser
import com.traininghub.app.data.voice.VoiceIntent
import com.traininghub.app.data.workout.ActiveExerciseItem
import com.traininghub.app.data.workout.ActiveSetItem
import com.traininghub.app.data.workout.ActiveWorkoutReducer
import com.traininghub.app.data.workout.ActiveWorkoutState
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.LoadBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandParserTest {

    private fun sampleWorkoutState(): ActiveWorkoutState = ActiveWorkoutState(
        isActive = true,
        workoutId = "local_wk_voice_test",
        title = "Upper Strength",
        startedAtMs = 1_750_000_000_000L,
        focusedExerciseIndex = 0,
        canUndo = true,
        lastUndoDescription = "Completed set",
        exercises = listOf(
            ActiveExerciseItem(
                exerciseTemplateId = "ex_bench",
                title = "Incline Bench Press",
                equipmentBadge = "Barbell",
                equipment = ExerciseEquipment.BARBELL,
                loadBasis = LoadBasis.TOTAL_LOAD,
                restSeconds = 120,
                sets = listOf(
                    ActiveSetItem(weightLb = 185.0, reps = 8, previousWeightLb = 185.0, previousReps = 8),
                    ActiveSetItem(weightLb = 185.0, reps = 8, previousWeightLb = 185.0, previousReps = 8)
                )
            ),
            ActiveExerciseItem(
                exerciseTemplateId = "ex_db_curl",
                title = "Dumbbell Bicep Curl",
                equipmentBadge = "Dumbbell",
                equipment = ExerciseEquipment.DUMBBELL,
                loadBasis = LoadBasis.PER_HAND_BILATERAL,
                restSeconds = 75,
                sets = listOf(ActiveSetItem(weightLb = 20.0, reps = 12))
            ),
            ActiveExerciseItem(
                exerciseTemplateId = "ex_tonal_curl",
                title = "Single Arm Rope Curl",
                equipmentBadge = "Tonal · Rope",
                equipment = ExerciseEquipment.TONAL,
                loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE,
                restSeconds = 60,
                sets = listOf(ActiveSetItem(weightLb = 25.0, reps = 10, side = "L"))
            ),
            ActiveExerciseItem(
                exerciseTemplateId = "ex_plank",
                title = "Plank",
                equipmentBadge = "Bodyweight",
                equipment = ExerciseEquipment.BODYWEIGHT,
                loadBasis = LoadBasis.DURATION_ONLY,
                restSeconds = 60,
                sets = listOf(ActiveSetItem(durationSeconds = 60))
            )
        )
    )

    @Test
    fun normalizeSpokenNumbers_handlesGymShorthandAndDecimals() {
        assertEquals("215 for 6", VoiceCommandParser.normalizeSpokenNumbers("two fifteen for six"))
        assertEquals("185 pounds 8 reps", VoiceCommandParser.normalizeSpokenNumbers("one eighty five pounds eight reps"))
        assertEquals("rpe 8.5", VoiceCommandParser.normalizeSpokenNumbers("RPE eight point five"))
        assertEquals("rpe 8.5", VoiceCommandParser.normalizeSpokenNumbers("RPE 8 and a half"))
        assertEquals("25 for 12", VoiceCommandParser.normalizeSpokenNumbers("twenty five for twelve"))
    }

    @Test
    fun parse_standardSetWithExerciseSetWeightRepsAndRpe() {
        val state = sampleWorkoutState()
        val intent = VoiceCommandParser.parse(
            "Exercise 1, set 2, 215 pounds for 6 reps, RPE 8.5",
            state
        ) as VoiceIntent.LogSet

        assertEquals(0, intent.exerciseIndex)
        assertEquals(1, intent.setIndex)
        assertEquals(215.0, intent.weightLb!!, 0.01)
        assertEquals(6, intent.reps)
        assertEquals(8.5, intent.rpe!!, 0.01)
    }

    @Test
    fun parse_perHandDumbbellAndUnilateralSideAndSetTypes() {
        val state = sampleWorkoutState()

        val dbIntent = VoiceCommandParser.parse("20 each hand for 12", state.copy(focusedExerciseIndex = 1)) as VoiceIntent.LogSet
        assertEquals(20.0, dbIntent.weightLb!!, 0.01)
        assertEquals(12, dbIntent.reps)
        assertTrue(dbIntent.perHandSpoken)

        val leftIntent = VoiceCommandParser.parse("left arm 25 for 10", state.copy(focusedExerciseIndex = 2)) as VoiceIntent.LogSet
        assertEquals("L", leftIntent.side)
        assertEquals(25.0, leftIntent.weightLb!!, 0.01)
        assertEquals(10, leftIntent.reps)

        val rightIntent = VoiceCommandParser.parse("25 for 9 right side", state.copy(focusedExerciseIndex = 2)) as VoiceIntent.LogSet
        assertEquals("R", rightIntent.side)
        assertEquals(25.0, rightIntent.weightLb!!, 0.01)
        assertEquals(9, rightIntent.reps)

        val warmup = VoiceCommandParser.parse("warmup 135 for 8", state) as VoiceIntent.LogSet
        assertEquals("warmup", warmup.setType)
        assertEquals(135.0, warmup.weightLb!!, 0.01)
        assertEquals(8, warmup.reps)

        val dropset = VoiceCommandParser.parse("drop set 155 for 10", state) as VoiceIntent.LogSet
        assertEquals("dropset", dropset.setType)
        assertEquals(155.0, dropset.weightLb!!, 0.01)
        assertEquals(10, dropset.reps)

        val failure = VoiceCommandParser.parse("185 for 5 to failure", state) as VoiceIntent.LogSet
        assertEquals("failure", failure.setType)
        assertEquals(185.0, failure.weightLb!!, 0.01)
        assertEquals(5, failure.reps)

        val recovery = VoiceCommandParser.parse("recovery set 135 for 10", state) as VoiceIntent.LogSet
        assertEquals("recovery", recovery.setType)
        assertEquals(135.0, recovery.weightLb!!, 0.01)
        assertEquals(10, recovery.reps)

        val deload = VoiceCommandParser.parse("deload 115 for 8", state) as VoiceIntent.LogSet
        assertEquals("recovery", deload.setType)
        assertEquals(115.0, deload.weightLb!!, 0.01)
        assertEquals(8, deload.reps)
    }

    @Test
    fun parse_sameWeightDoneDurationAndInlineExerciseName() {
        val state = sampleWorkoutState()

        val same = VoiceCommandParser.parse("same weight, 8 reps, RPE 8", state) as VoiceIntent.LogSet
        assertTrue(same.useSameWeight)
        assertNull(same.weightLb)
        assertEquals(8, same.reps)
        assertEquals(8.0, same.rpe!!, 0.01)

        val done = VoiceCommandParser.parse("done", state) as VoiceIntent.LogSet
        assertNull(done.weightLb)
        assertNull(done.reps)

        val hold = VoiceCommandParser.parse("plank hold for 60 seconds", state) as VoiceIntent.LogSet
        assertEquals(3, hold.exerciseIndex)
        assertEquals(60, hold.durationSeconds)

        val inline = VoiceCommandParser.parse("bicep curl 22.5 for 10", state) as VoiceIntent.LogSet
        assertEquals(1, inline.exerciseIndex)
        assertEquals(22.5, inline.weightLb!!, 0.01)
        assertEquals(10, inline.reps)
    }

    @Test
    fun parse_restTimerNavigationNotesAndUndo() {
        val state = sampleWorkoutState()

        assertEquals(VoiceIntent.Undo, VoiceCommandParser.parse("undo", state))
        assertEquals(VoiceIntent.Undo, VoiceCommandParser.parse("scratch that", state))
        assertEquals(VoiceIntent.SkipRestTimer, VoiceCommandParser.parse("skip rest", state))
        assertEquals(VoiceIntent.StartRestTimer(90), VoiceCommandParser.parse("rest 90 seconds", state))
        assertEquals(VoiceIntent.StartRestTimer(120), VoiceCommandParser.parse("rest 2 minutes", state))
        assertEquals(VoiceIntent.AdjustRestTimer(30), VoiceCommandParser.parse("add 30 seconds", state))
        assertEquals(VoiceIntent.AdjustRestTimer(-15), VoiceCommandParser.parse("minus 15 seconds", state))
        assertEquals(VoiceIntent.FocusExercise(1), VoiceCommandParser.parse("next exercise", state))
        assertEquals(VoiceIntent.FocusExercise(2), VoiceCommandParser.parse("switch to rope curl", state))

        val note = VoiceCommandParser.parse("note elbows felt strong today", state) as VoiceIntent.AddExerciseNote
        assertEquals("elbows felt strong today", note.note)
    }

    @Test
    fun stripWakeWordIfNeeded_filtersChatterWhenRequired() {
        assertEquals("215 for 6", VoiceCommandParser.stripWakeWordIfNeeded("Hey Hub, 215 for 6", requireWakeWord = true))
        assertEquals("185 for 8", VoiceCommandParser.stripWakeWordIfNeeded("log set 185 for 8", requireWakeWord = true))
        assertEquals("undo", VoiceCommandParser.stripWakeWordIfNeeded("undo", requireWakeWord = true))
        assertNull(VoiceCommandParser.stripWakeWordIfNeeded("great song playing right now", requireWakeWord = true))
        assertEquals("215 for 6", VoiceCommandParser.stripWakeWordIfNeeded("215 for 6", requireWakeWord = false))
    }

    @Test
    fun endToEndVoiceExecution_logsPerHandDumbbellSetAndComputesSmartVolume() {
        val state = sampleWorkoutState().copy(focusedExerciseIndex = 1)
        val intent = VoiceCommandParser.parse("20 each hand for 12 RPE 8", state)
        val exec = VoiceCommandParser.toExecutionResult(intent, state)

        assertTrue(exec.handled)
        assertTrue(exec.isUndoable)
        assertTrue(exec.displaySummary.contains("20 lb/hand"))
        assertTrue(exec.spokenSummary.contains("Logged"))

        var nextState = state
        exec.commands.forEach { cmd ->
            nextState = ActiveWorkoutReducer.reduce(
                state = nextState,
                command = cmd,
                prBaselineByTemplateId = emptyMap(),
                sortedBodyweights = emptyList()
            ).nextState
        }

        // Per-hand bilateral: 20 lb × 2 hands × 12 reps = 480 lb volume
        assertEquals(480L, nextState.totalVolumeLb)
        assertEquals(1, nextState.completedWorkingSets)
        assertEquals(8.0, nextState.exercises[1].sets[0].rpe!!, 0.01)
        assertFalse(nextState.exercises[1].sets[0].completedAtEpochMs == null)
    }
}
