package com.traininghub.app

import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.workout.ActiveWorkoutReducer
import com.traininghub.app.data.workout.ActiveWorkoutState
import com.traininghub.app.data.workout.WorkoutCommand
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.HrStreamPoint
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.PrCategory
import com.traininghub.app.domain.model.TonalAttachment
import com.traininghub.app.domain.model.WorkoutHrDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveWorkoutAndOverlayTest {

    private val dbCurlTemplate = ExerciseTemplateEntity(
        id = "tpl_db_curl",
        title = "Bicep Curl",
        type = "weight_reps",
        primaryMuscleGroup = "biceps",
        equipment = ExerciseEquipment.DUMBBELL.key,
        isCustom = false,
        loadBasis = LoadBasis.PER_HAND_BILATERAL.key,
        defaultRestSeconds = 90
    )

    private val singleArmTonalTemplate = ExerciseTemplateEntity(
        id = "tpl_tonal_1arm_curl",
        title = "Single-Arm Rope Curl",
        type = "weight_reps",
        primaryMuscleGroup = "biceps",
        equipment = ExerciseEquipment.TONAL.key,
        isCustom = false,
        tonalAttachment = TonalAttachment.ROPE.key,
        loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE.key,
        defaultRestSeconds = 60
    )

    private val bodyweights = listOf(
        BodyMeasurementEntity(date = "2026-12-29", weightKg = 81.65, weightLb = 180.0, source = "LOCAL")
    )

    @Test
    fun `completing bilateral dumbbell set computes 2x smart volume, triggers rest timer, and detects PR`() {
        val baseState = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_1",
            title = "Arms",
            startedAtMs = 1_766_900_000_000L
        )
        val prBaseline = mapOf(
            "tpl_db_curl" to ExercisePrSummary(
                exerciseKey = "tpl_db_curl",
                exerciseTemplateId = "tpl_db_curl",
                exerciseTitle = "Bicep Curl",
                heaviestWeightLb = 20.0,
                bestE1rmLb = 26,
                bestSetVolumeLb = 400L,
                bestSessionVolumeLb = 1200L,
                bestReps = 10,
                totalSessions = 3,
                totalWorkingSets = 9
            )
        )

        val added = ActiveWorkoutReducer.reduce(
            state = baseState,
            command = WorkoutCommand.AddExercise(dbCurlTemplate),
            prBaselineByTemplateId = prBaseline,
            sortedBodyweights = bodyweights
        ).nextState

        val withWeight = ActiveWorkoutReducer.reduce(
            state = added,
            command = WorkoutCommand.UpdateSetValues(0, 0, weightLb = 25.0, reps = 10, rpe = 8.5),
            prBaselineByTemplateId = prBaseline,
            sortedBodyweights = bodyweights
        ).nextState

        val completedOutcome = ActiveWorkoutReducer.reduce(
            state = withWeight,
            command = WorkoutCommand.ToggleSetCompleted(0, 0, nowMs = 1_766_900_060_000L),
            prBaselineByTemplateId = prBaseline,
            sortedBodyweights = bodyweights
        )

        val next = completedOutcome.nextState
        // (25 lb/hand * 2) * 10 reps = 500 lb volume
        assertEquals(500L, next.totalVolumeLb)
        assertEquals(1, next.completedWorkingSets)
        assertEquals(90, completedOutcome.startRestSeconds)
        assertEquals("Bicep Curl", completedOutcome.restExerciseTitle)
        assertTrue(completedOutcome.recordUndoSnapshot)
        assertTrue(completedOutcome.shouldCheckpoint)
        assertEquals(1_766_900_060_000L, next.exercises[0].sets[0].completedAtEpochMs)
        assertTrue(PrCategory.HEAVIEST_WEIGHT in next.exercises[0].sets[0].prsHit)
        assertTrue(PrCategory.BEST_SET_VOLUME in next.exercises[0].sets[0].prsHit)
        assertNotNull(next.lastPrBanner)
    }

    @Test
    fun `unilateral exercise auto-alternates L and R sides and counts single-side volume without doubling`() {
        val baseState = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_uni",
            title = "Tonal Unilateral",
            startedAtMs = 1_766_900_000_000L
        )
        var state = ActiveWorkoutReducer.reduce(
            baseState,
            WorkoutCommand.AddExercise(singleArmTonalTemplate),
            emptyMap(),
            bodyweights
        ).nextState

        assertEquals("L", state.exercises[0].sets[0].side)
        assertEquals("R", state.exercises[0].sets[1].side)

        // Add third set -> alternates back to L
        state = ActiveWorkoutReducer.reduce(state, WorkoutCommand.AddSet(0), emptyMap(), bodyweights).nextState
        assertEquals("L", state.exercises[0].sets[2].side)

        // Log set 1 (L: 30 lb x 10) and set 2 (R: 30 lb x 10) -> 300 + 300 = 600 lb total (NOT 1200)
        state = ActiveWorkoutReducer.reduce(
            state,
            WorkoutCommand.LogNextSet(weightLb = 30.0, reps = 10, nowMs = 1_766_900_030_000L),
            emptyMap(),
            bodyweights
        ).nextState
        state = ActiveWorkoutReducer.reduce(
            state,
            WorkoutCommand.LogNextSet(weightLb = 30.0, reps = 10, nowMs = 1_766_900_070_000L),
            emptyMap(),
            bodyweights
        ).nextState

        assertEquals(600L, state.totalVolumeLb)
        assertEquals(2, state.completedWorkingSets)
        assertTrue(state.exercises[0].sets[0].isCompleted)
        assertTrue(state.exercises[0].sets[1].isCompleted)
        assertFalse(state.exercises[0].sets[2].isCompleted)
    }

    @Test
    fun `LogNextSet auto-appends new set when all existing sets are already completed`() {
        val baseState = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_voice",
            title = "Voice Ready",
            startedAtMs = 1_766_900_000_000L
        )
        var state = ActiveWorkoutReducer.reduce(
            baseState,
            WorkoutCommand.AddExercise(singleArmTonalTemplate),
            emptyMap(),
            bodyweights
        ).nextState
        assertEquals(2, state.exercises[0].sets.size)

        repeat(3) { idx ->
            state = ActiveWorkoutReducer.reduce(
                state,
                WorkoutCommand.LogNextSet(weightLb = 25.0, reps = 12, nowMs = 1_766_900_000_000L + idx * 30_000L),
                emptyMap(),
                bodyweights
            ).nextState
        }

        assertEquals(3, state.exercises[0].sets.size)
        assertEquals(3, state.completedWorkingSets)
        assertEquals("L", state.exercises[0].sets[2].side)
    }

    @Test
    fun `rest timer adjust and skip update rest state cleanly`() {
        val baseState = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_rest",
            title = "Rest Test",
            startedAtMs = 1_766_900_000_000L
        )
        val started = ActiveWorkoutReducer.reduce(
            baseState,
            WorkoutCommand.StartRestTimer(90, "Squat"),
            emptyMap(),
            bodyweights
        ).nextState
        assertTrue(started.restTimer.isRunning)
        assertEquals(90, started.restTimer.remainingSec)

        val bumped = ActiveWorkoutReducer.reduce(
            started,
            WorkoutCommand.AdjustRestTimer(+15),
            emptyMap(),
            bodyweights
        ).nextState
        assertEquals(105, bumped.restTimer.remainingSec)

        val skipped = ActiveWorkoutReducer.reduce(
            bumped,
            WorkoutCommand.SkipRestTimer,
            emptyMap(),
            bodyweights
        ).nextState
        assertFalse(skipped.restTimer.isRunning)
        assertEquals(0, skipped.restTimer.remainingSec)
    }

    @Test
    fun `computeWorkoutExerciseHrOverlay aligns completed sets to 1Hz HR curve with per-exercise HR stats`() {
        val startMs = 1_766_900_000_000L
        // 300-second HR session: low HR during ex1 (110..120), higher HR during ex2 (145..160)
        val hrPoints = (0..300).map { t ->
            val bpm = when {
                t < 150 -> 110 + (t % 10)
                else -> 145 + (t % 15)
            }
            HrStreamPoint(tSec = t, bpm = bpm)
        }
        val hrDetail = WorkoutHrDetail(
            sessionId = "hr_test",
            deviceName = "Garmin HRM-Pro",
            startEpochMs = startMs,
            endEpochMs = startMs + 300_000L,
            avgHr = 132,
            maxHr = 159,
            minHr = 110,
            sampleCount = hrPoints.size,
            durationSec = 300,
            peakAtSec = 299,
            recoveryFloorBpm = 110,
            postPeakDrop1MinBpm = 20,
            maxHrConfigBpm = 180,
            zones = emptyList(),
            points = hrPoints
        )

        val sets = listOf(
            WorkoutSetEntity(
                id = "w_0_0", workoutId = "local_wk_hr", workoutTitle = "Full Body",
                startTimeIso = "2026-12-29T10:00:00Z", endTimeIso = "2026-12-29T10:05:00Z",
                startEpochMs = startMs, endEpochMs = startMs + 300_000L,
                exerciseIndex = 0, exerciseTitle = "Bench Press", exerciseTemplateId = "tpl_bench",
                exerciseType = "weight_reps", exerciseNotes = null,
                setIndex = 0, setType = "normal", weightKg = 83.91, reps = 5, rpe = null,
                durationSeconds = null, distanceMeters = null,
                loadBasis = LoadBasis.TOTAL_LOAD.key, completedAtEpochMs = startMs + 40_000L, isCompleted = true
            ),
            WorkoutSetEntity(
                id = "w_0_1", workoutId = "local_wk_hr", workoutTitle = "Full Body",
                startTimeIso = "2026-12-29T10:00:00Z", endTimeIso = "2026-12-29T10:05:00Z",
                startEpochMs = startMs, endEpochMs = startMs + 300_000L,
                exerciseIndex = 0, exerciseTitle = "Bench Press", exerciseTemplateId = "tpl_bench",
                exerciseType = "weight_reps", exerciseNotes = null,
                setIndex = 1, setType = "normal", weightKg = 83.91, reps = 5, rpe = null,
                durationSeconds = null, distanceMeters = null,
                loadBasis = LoadBasis.TOTAL_LOAD.key, completedAtEpochMs = startMs + 110_000L, isCompleted = true
            ),
            WorkoutSetEntity(
                id = "w_1_0", workoutId = "local_wk_hr", workoutTitle = "Full Body",
                startTimeIso = "2026-12-29T10:00:00Z", endTimeIso = "2026-12-29T10:05:00Z",
                startEpochMs = startMs, endEpochMs = startMs + 300_000L,
                exerciseIndex = 1, exerciseTitle = "Trap Bar Deadlift", exerciseTemplateId = "tpl_dl",
                exerciseType = "weight_reps", exerciseNotes = null,
                setIndex = 0, setType = "normal", weightKg = 124.74, reps = 5, rpe = null,
                durationSeconds = null, distanceMeters = null,
                loadBasis = LoadBasis.TOTAL_LOAD.key, completedAtEpochMs = startMs + 200_000L, isCompleted = true
            ),
            WorkoutSetEntity(
                id = "w_1_1", workoutId = "local_wk_hr", workoutTitle = "Full Body",
                startTimeIso = "2026-12-29T10:00:00Z", endTimeIso = "2026-12-29T10:05:00Z",
                startEpochMs = startMs, endEpochMs = startMs + 300_000L,
                exerciseIndex = 1, exerciseTitle = "Trap Bar Deadlift", exerciseTemplateId = "tpl_dl",
                exerciseType = "weight_reps", exerciseNotes = null,
                setIndex = 1, setType = "normal", weightKg = 124.74, reps = 5, rpe = null,
                durationSeconds = null, distanceMeters = null,
                loadBasis = LoadBasis.TOTAL_LOAD.key, completedAtEpochMs = startMs + 270_000L, isCompleted = true
            )
        )

        val bands = TrainingAnalyticsEngine.computeWorkoutExerciseHrOverlay(sets, hrDetail)
        assertEquals(2, bands.size)

        val benchBand = bands[0]
        assertEquals("Bench Press", benchBand.exerciseTitle)
        assertEquals(15, benchBand.startSec) // 40 - 25
        assertEquals(115, benchBand.endSec)  // 110 + 5
        assertEquals(2, benchBand.setMarkers.size)
        assertTrue(benchBand.avgHr!! in 110..120)

        val dlBand = bands[1]
        assertEquals("Trap Bar Deadlift", dlBand.exerciseTitle)
        assertEquals(175, dlBand.startSec) // 200 - 25
        assertEquals(275, dlBand.endSec)   // 270 + 5
        assertTrue(dlBand.avgHr!! in 145..160)
        assertTrue(dlBand.maxHr!! > benchBand.maxHr!!)
        assertTrue(dlBand.setMarkers[0].setLabel.contains("275lb×5"))
    }

    @Test
    fun `SetWorkoutRecovery toggles sets, suppresses PRs while preserving volume, and supports defaults and undo`() {
        val baseState = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_rec_test",
            title = "Push",
            startedAtMs = 1_766_900_000_000L
        )
        val prBaseline = mapOf(
            "tpl_db_curl" to ExercisePrSummary(
                exerciseKey = "tpl_db_curl",
                exerciseTemplateId = "tpl_db_curl",
                exerciseTitle = "Bicep Curl",
                heaviestWeightLb = 20.0,
                bestE1rmLb = 26,
                bestSetVolumeLb = 400L,
                bestSessionVolumeLb = 800L,
                bestReps = 10,
                totalSessions = 2,
                totalWorkingSets = 6
            )
        )

        var state = ActiveWorkoutReducer.reduce(baseState, WorkoutCommand.AddExercise(dbCurlTemplate), prBaseline, bodyweights).nextState
        state = ActiveWorkoutReducer.reduce(state, WorkoutCommand.UpdateSetValues(0, 0, weightLb = 30.0, reps = 10, rpe = null), prBaseline, bodyweights).nextState
        state = ActiveWorkoutReducer.reduce(state, WorkoutCommand.ToggleSetCompleted(0, 0, nowMs = 1_766_900_030_000L), prBaseline, bodyweights).nextState
        assertTrue(state.exercises[0].sets[0].prsHit.isNotEmpty())
        assertNotNull(state.lastPrBanner)
        assertEquals(600L, state.totalVolumeLb) // (30 * 2) * 10

        val flaggedOutcome = ActiveWorkoutReducer.reduce(state, WorkoutCommand.SetWorkoutRecovery(true), prBaseline, bodyweights)
        val flagged = flaggedOutcome.nextState
        assertTrue(flagged.isRecovery)
        assertTrue(flaggedOutcome.recordUndoSnapshot)
        assertEquals("recovery", flagged.exercises[0].sets[0].setType)
        assertTrue("Recovery workout must suppress PRs", flagged.exercises[0].sets[0].prsHit.isEmpty())
        assertNull("Recovery workout must clear PR banner", flagged.lastPrBanner)
        assertEquals("Recovery workout must preserve total volume", 600L, flagged.totalVolumeLb)

        // AddSet, AddExercise, and LogNextSet default to recovery in recovery mode
        var withMore = ActiveWorkoutReducer.reduce(flagged, WorkoutCommand.AddSet(0), prBaseline, bodyweights).nextState
        assertEquals("recovery", withMore.exercises[0].sets.last().setType)

        withMore = ActiveWorkoutReducer.reduce(withMore, WorkoutCommand.AddExercise(singleArmTonalTemplate), prBaseline, bodyweights).nextState
        assertEquals("recovery", withMore.exercises[1].sets.first().setType)

        withMore = ActiveWorkoutReducer.reduce(
            withMore,
            WorkoutCommand.LogNextSet(exerciseIndex = 1, weightLb = 20.0, reps = 10, nowMs = 1_766_900_060_000L),
            prBaseline,
            bodyweights
        ).nextState
        assertEquals("recovery", withMore.exercises[1].sets.first().setType)

        // Turning recovery off reverts recovery sets back to normal
        val cleared = ActiveWorkoutReducer.reduce(flagged, WorkoutCommand.SetWorkoutRecovery(false), prBaseline, bodyweights).nextState
        assertFalse(cleared.isRecovery)
        assertEquals("normal", cleared.exercises[0].sets[0].setType)
        assertTrue(cleared.exercises[0].sets[0].prsHit.isNotEmpty())
    }

    @Test
    fun `selectPreviousSessionForExercise skips newer recovery session for normal workouts and falls back with R badge`() {
        val normalMs = 1_766_800_000_000L
        val recoveryMs = 1_766_900_000_000L
        val normalSet = WorkoutSetEntity(
            id = "s_norm", workoutId = "wk_norm", workoutTitle = "Heavy Push",
            startTimeIso = "2026-12-27T10:00:00Z", endTimeIso = "2026-12-27T11:00:00Z",
            startEpochMs = normalMs, endEpochMs = normalMs + 3600_000L,
            exerciseIndex = 0, exerciseTitle = "Bicep Curl", exerciseTemplateId = "tpl_db_curl",
            exerciseType = "weight_reps", exerciseNotes = "Normal note",
            setIndex = 0, setType = "normal", weightKg = 25.0 * TrainingConfig.KG_PER_LB, reps = 10,
            rpe = 8.0, durationSeconds = null, distanceMeters = null
        )
        val recSet = normalSet.copy(
            id = "s_rec", workoutId = "wk_rec", workoutTitle = "Deload",
            startTimeIso = "2026-12-28T10:00:00Z", endTimeIso = "2026-12-28T10:30:00Z",
            startEpochMs = recoveryMs, endEpochMs = recoveryMs + 1800_000L,
            exerciseNotes = "Deload note", setType = "recovery",
            weightKg = 15.0 * TrainingConfig.KG_PER_LB, reps = 12
        )

        // Normal workout skips newer recovery session
        val forNormal = ActiveWorkoutReducer.selectPreviousSessionForExercise(
            historySets = listOf(normalSet, recSet),
            recoveryWorkoutIds = setOf("wk_rec"),
            templateId = "tpl_db_curl",
            title = "Bicep Curl",
            forRecoveryWorkout = false
        )
        assertFalse(forNormal.isFromRecoverySession)
        assertEquals("wk_norm", forNormal.sets.single().workoutId)
        assertEquals("Normal note", forNormal.note)

        // Recovery workout picks most recent session (including recovery)
        val forRec = ActiveWorkoutReducer.selectPreviousSessionForExercise(
            historySets = listOf(normalSet, recSet),
            recoveryWorkoutIds = setOf("wk_rec"),
            templateId = "tpl_db_curl",
            title = "Bicep Curl",
            forRecoveryWorkout = true
        )
        assertTrue(forRec.isFromRecoverySession)
        assertEquals("wk_rec", forRec.sets.single().workoutId)

        // Normal workout falls back to recovery session when only recovery history exists
        val fallback = ActiveWorkoutReducer.selectPreviousSessionForExercise(
            historySets = listOf(recSet),
            recoveryWorkoutIds = setOf("wk_rec"),
            templateId = "tpl_db_curl",
            title = "Bicep Curl",
            forRecoveryWorkout = false
        )
        assertTrue(fallback.isFromRecoverySession)
        assertEquals("wk_rec", fallback.sets.single().workoutId)
        val recPrevLabel = ActiveWorkoutReducer.formatPreviousSetLabel(15.0, 12, null, null, isRecovery = true)
        assertTrue(recPrevLabel != null && recPrevLabel.startsWith("R "))
    }
}
