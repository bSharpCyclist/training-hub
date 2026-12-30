package com.traininghub.app

import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.hevy.HevyRepRangeDto
import com.traininghub.app.data.remote.hevy.HevyRoutineExerciseDto
import com.traininghub.app.data.remote.hevy.HevyRoutineSetDto
import com.traininghub.app.data.repository.ExerciseCatalogClassifier
import com.traininghub.app.data.workout.ActiveExerciseItem
import com.traininghub.app.data.workout.ActiveSetItem
import com.traininghub.app.data.workout.ActiveWorkoutReducer
import com.traininghub.app.data.workout.ActiveWorkoutState
import com.traininghub.app.data.workout.WorkoutCommand
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.LoadBasis
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4ExerciseManagementTest {

    @Test
    fun cleanLegacyTonalTitle_stripsRedundantTonalMarkersAndPreservesCoreName() {
        assertEquals("Bench Press", ExerciseCatalogClassifier.cleanLegacyTonalTitle("Bench Press - Tonal"))
        assertEquals("Bicep Curl", ExerciseCatalogClassifier.cleanLegacyTonalTitle("Bicep Curl (Tonal)"))
        assertEquals("Single Arm Rope Curl", ExerciseCatalogClassifier.cleanLegacyTonalTitle("Single Arm Rope Curl - Tonal Rope"))
        assertEquals("Lat Pulldown", ExerciseCatalogClassifier.cleanLegacyTonalTitle("Tonal Lat Pulldown"))
        assertEquals("Bosu Crunch", ExerciseCatalogClassifier.cleanLegacyTonalTitle("Bosu Crunch - Tonal"))
        assertEquals("Trap Bar Deadlift", ExerciseCatalogClassifier.cleanLegacyTonalTitle("Trap Bar Deadlift"))
        // Never returns blank even if the whole name is "Tonal"
        assertEquals("Tonal", ExerciseCatalogClassifier.cleanLegacyTonalTitle("Tonal"))
    }

    @Test
    fun hasLegacyTonalSuffix_onlyMatchesActiveTonalExercisesWithSuffix() {
        val tonalWithSuffix = ExerciseTemplateEntity(
            id = "ex_1",
            title = "Bench Press - Tonal",
            type = "weight_reps",
            primaryMuscleGroup = "chest",
            equipment = ExerciseEquipment.TONAL.key,
            isCustom = true
        )
        val tonalClean = tonalWithSuffix.copy(id = "ex_2", title = "Bench Press")
        val nonTonalWithTonalText = tonalWithSuffix.copy(id = "ex_3", equipment = ExerciseEquipment.BARBELL.key)
        val archivedTonal = tonalWithSuffix.copy(id = "ex_4", isArchived = true)

        assertTrue(ExerciseCatalogClassifier.hasLegacyTonalSuffix(tonalWithSuffix))
        assertFalse(ExerciseCatalogClassifier.hasLegacyTonalSuffix(tonalClean))
        assertFalse(ExerciseCatalogClassifier.hasLegacyTonalSuffix(nonTonalWithTonalText))
        assertFalse(ExerciseCatalogClassifier.hasLegacyTonalSuffix(archivedTonal))
    }

    @Test
    fun rewriteRoutineExercisesJson_updatesMatchingTemplateIdAndPreservesSetsAndSupersets() {
        val original = listOf(
            HevyRoutineExerciseDto(
                index = 0,
                title = "Deadlift (Trap bar)",
                notes = "Keep chest up",
                exerciseTemplateId = "hevy_trap_old",
                supersetId = 1,
                restSeconds = 180,
                sets = listOf(
                    HevyRoutineSetDto(index = 0, type = "warmup", weightKg = 60.0, reps = 8),
                    HevyRoutineSetDto(index = 1, type = "normal", weightKg = 120.0, repRange = HevyRepRangeDto(5, 8))
                )
            ),
            HevyRoutineExerciseDto(
                index = 1,
                title = "Pull Up",
                exerciseTemplateId = "seed_pullup",
                supersetId = 1,
                restSeconds = 120,
                sets = listOf(HevyRoutineSetDto(index = 0, type = "normal", reps = 10))
            )
        )
        val rawJson = NetworkModule.json.encodeToString(original)

        val (rewrittenJson, changed) = ExerciseCatalogClassifier.rewriteRoutineExercisesJson(
            exercisesJson = rawJson,
            matchTemplateId = "hevy_trap_old",
            matchOldTitle = "Deadlift (Trap bar)",
            newTemplateId = "seed_trap_bar_deadlift",
            newTitle = "Trap Bar Deadlift"
        )

        assertTrue(changed)
        val decoded = NetworkModule.json.decodeFromString<List<HevyRoutineExerciseDto>>(rewrittenJson)
        assertEquals(2, decoded.size)
        assertEquals("seed_trap_bar_deadlift", decoded[0].exerciseTemplateId)
        assertEquals("Trap Bar Deadlift", decoded[0].title)
        assertEquals("Keep chest up", decoded[0].notes)
        assertEquals(1, decoded[0].supersetId)
        assertEquals(180, decoded[0].restSeconds)
        assertEquals(2, decoded[0].sets.size)
        assertEquals(5, decoded[0].sets[1].repRange?.start)
        assertEquals(8, decoded[0].sets[1].repRange?.end)
        // Untouched sibling exercise remains intact
        assertEquals("seed_pullup", decoded[1].exerciseTemplateId)
        assertEquals("Pull Up", decoded[1].title)

        // Second pass with no matches should report changed = false
        val (_, changedAgain) = ExerciseCatalogClassifier.rewriteRoutineExercisesJson(
            exercisesJson = rewrittenJson,
            matchTemplateId = "hevy_trap_old",
            matchOldTitle = "Deadlift (Trap bar)",
            newTemplateId = "seed_trap_bar_deadlift",
            newTitle = "Trap Bar Deadlift"
        )
        assertFalse(changedAgain)
    }

    @Test
    fun syncExerciseTemplate_updatesActiveWorkoutMetadataVolumeAndUnilateralSides() {
        val state = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_test",
            title = "Upper",
            startedAtMs = 1_750_000_000_000L,
            exercises = listOf(
                ActiveExerciseItem(
                    exerciseTemplateId = "ex_curl",
                    title = "Bicep Curl",
                    equipmentBadge = "Dumbbell",
                    equipment = ExerciseEquipment.DUMBBELL,
                    loadBasis = LoadBasis.TOTAL_LOAD,
                    bodyweightFactor = 1.0,
                    restSeconds = 90,
                    sets = listOf(
                        ActiveSetItem(weightLb = 20.0, reps = 10, isCompleted = true, completedAtEpochMs = 1_750_000_060_000L)
                    )
                )
            )
        )

        val updatedTemplate = ExerciseTemplateEntity(
            id = "ex_curl",
            title = "Dumbbell Bicep Curl",
            type = "weight_reps",
            primaryMuscleGroup = "biceps",
            equipment = ExerciseEquipment.DUMBBELL.key,
            isCustom = true,
            loadBasis = LoadBasis.PER_HAND_BILATERAL.key,
            bodyweightFactor = 1.0,
            defaultRestSeconds = 75,
            notes = "Elbows pinned"
        )

        val outcome = ActiveWorkoutReducer.reduce(
            state = state,
            command = WorkoutCommand.SyncExerciseTemplate(updatedTemplate),
            prBaselineByTemplateId = emptyMap(),
            sortedBodyweights = listOf(BodyMeasurementEntity(date = "2026-01-01", weightKg = 80.0, weightLb = 176.4))
        )

        val ex = outcome.nextState.exercises.first()
        assertEquals("Dumbbell Bicep Curl", ex.title)
        assertEquals(LoadBasis.PER_HAND_BILATERAL, ex.loadBasis)
        assertEquals(75, ex.restSeconds)
        assertEquals("Elbows pinned", ex.routineNotes)
        // Per-hand bilateral: 20 lb × 2 hands × 10 reps = 400 lb volume
        assertEquals(400L, outcome.nextState.totalVolumeLb)
        assertNull(ex.sets.first().side)
        assertTrue(outcome.shouldCheckpoint)

        // Switching to unilateral auto-assigns L/R sides and computes single-side volume (20 × 10 = 200 lb)
        val uniTemplate = updatedTemplate.copy(loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE.key)
        val uniOutcome = ActiveWorkoutReducer.reduce(
            state = outcome.nextState,
            command = WorkoutCommand.SyncExerciseTemplate(uniTemplate),
            prBaselineByTemplateId = emptyMap(),
            sortedBodyweights = emptyList()
        )
        assertEquals("L", uniOutcome.nextState.exercises.first().sets.first().side)
        assertEquals(200L, uniOutcome.nextState.totalVolumeLb)
    }

    @Test
    fun backfillMissingTemplatesFromSets_restoresOrphanedCustomExercisesWithExactId() {
        val existing = listOf(
            ExerciseTemplateEntity(
                id = "hevy_bench",
                title = "Bench Press",
                type = "weight_reps",
                primaryMuscleGroup = "chest",
                equipment = ExerciseEquipment.BARBELL.key,
                isCustom = false
            )
        )
        val sets = listOf(
            com.traininghub.app.data.local.WorkoutSetEntity(
                id = "wk1_0_0",
                workoutId = "wk1",
                workoutTitle = "Morning workout",
                startTimeIso = "2026-12-27T14:00:00Z",
                endTimeIso = "2026-12-27T15:00:00Z",
                startEpochMs = 1_798_380_000_000L,
                endEpochMs = 1_798_383_600_000L,
                exerciseIndex = 0,
                exerciseTitle = "Bulgarian Split Squat (Trap Bar)",
                exerciseTemplateId = "hevy_custom_bss_tb",
                exerciseType = "weight_reps",
                exerciseNotes = null,
                setIndex = 0,
                setType = "normal",
                weightKg = 25.4,
                reps = 6,
                rpe = null,
                durationSeconds = null,
                distanceMeters = null
            ),
            com.traininghub.app.data.local.WorkoutSetEntity(
                id = "wk1_1_0",
                workoutId = "wk1",
                workoutTitle = "Morning workout",
                startTimeIso = "2026-12-27T14:00:00Z",
                endTimeIso = "2026-12-27T15:00:00Z",
                startEpochMs = 1_798_380_000_000L,
                endEpochMs = 1_798_383_600_000L,
                exerciseIndex = 1,
                exerciseTitle = "Bench Press",
                exerciseTemplateId = "hevy_bench",
                exerciseType = "weight_reps",
                exerciseNotes = null,
                setIndex = 0,
                setType = "normal",
                weightKg = 80.0,
                reps = 8,
                rpe = null,
                durationSeconds = null,
                distanceMeters = null
            )
        )

        val backfilled = ExerciseCatalogClassifier.backfillMissingTemplatesFromSets(existing, sets)
        assertEquals(1, backfilled.size)
        val bss = backfilled.first()
        assertEquals("hevy_custom_bss_tb", bss.id)
        assertEquals("Bulgarian Split Squat (Trap Bar)", bss.title)
        assertEquals(ExerciseEquipment.TRAP_BAR.key, bss.equipment)
        assertEquals(56.0, bss.implementWeightLb!!, 0.01)
        assertEquals(LoadBasis.UNILATERAL_SINGLE_SIDE.key, bss.loadBasis)
        assertEquals("quadriceps", bss.primaryMuscleGroup)
    }
}
