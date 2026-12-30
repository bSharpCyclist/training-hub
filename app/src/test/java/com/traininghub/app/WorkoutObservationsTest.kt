package com.traininghub.app

import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.repository.ExerciseCatalogClassifier
import com.traininghub.app.data.workout.ActiveExerciseItem
import com.traininghub.app.data.workout.ActiveSetItem
import com.traininghub.app.data.workout.ActiveWorkoutReducer
import com.traininghub.app.data.workout.ActiveWorkoutState
import com.traininghub.app.data.workout.WorkoutCommand
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.PrCategory
import com.traininghub.app.ui.coach.mergeCoachDictatedText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for Wednesday live workout observations:
 * - Issue #20: Coach voice dictation prompt merging
 * - Issue #21: Deduplicating PR badges & counts per exercise within a workout
 * - Issue #22: Unilateral L/R support for Barbell movements (e.g. Meadows Rows)
 *              and starting rest timer only after BOTH Left and Right sides finish
 */
class WorkoutObservationsTest {

    private val bodyweights = listOf(
        BodyMeasurementEntity(date = "2026-12-30", weightKg = 81.65, weightLb = 180.0, source = "LOCAL")
    )

    private val meadowsTemplate = ExerciseTemplateEntity(
        id = "tpl_meadows_rows",
        title = "Meadows Rows (Barbell)",
        type = "weight_reps",
        primaryMuscleGroup = "upper_back",
        equipment = ExerciseEquipment.BARBELL.key,
        isCustom = false,
        loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE.key,
        defaultRestSeconds = 90,
        source = ExerciseSource.HEVY
    )

    private val meadowsBaseline = mapOf(
        "tpl_meadows_rows" to ExercisePrSummary(
            exerciseKey = "tpl_meadows_rows",
            exerciseTemplateId = "tpl_meadows_rows",
            exerciseTitle = "Meadows Rows (Barbell)",
            heaviestWeightLb = 50.0,
            bestE1rmLb = 67,
            bestSetVolumeLb = 500L,
            bestSessionVolumeLb = 3000L,
            bestReps = 10,
            totalSessions = 4,
            totalWorkingSets = 16
        )
    )

    @Test
    fun `issue 21 - four identical PR sets only award PR badge and count once on first set`() {
        val initial = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_pr_dedup",
            title = "Wednesday",
            startedAtMs = 1_767_000_000_000L,
            exercises = listOf(
                ActiveExerciseItem(
                    exerciseTemplateId = meadowsTemplate.id,
                    title = meadowsTemplate.title,
                    equipmentBadge = "Barbell",
                    equipment = ExerciseEquipment.BARBELL,
                    loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE,
                    restSeconds = 90,
                    sets = listOf(
                        ActiveSetItem(setType = "warmup", weightLb = 25.0, reps = 10, side = "L"),
                        ActiveSetItem(setType = "warmup", weightLb = 45.0, reps = 10, side = "R"),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "L"),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "R"),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "L"),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "R")
                    )
                )
            )
        )

        // Complete 2 warmups -> no PRs
        var state = ActiveWorkoutReducer.reduce(initial, WorkoutCommand.ToggleSetCompleted(0, 0, 1000L), meadowsBaseline, bodyweights).nextState
        state = ActiveWorkoutReducer.reduce(state, WorkoutCommand.ToggleSetCompleted(0, 1, 2000L), meadowsBaseline, bodyweights).nextState
        assertEquals(0, state.totalPrCount)

        // Complete Set 3 (first working set: 55 x 8 beats 50 lb & e1RM 67 -> 70)
        val set3Outcome = ActiveWorkoutReducer.reduce(state, WorkoutCommand.ToggleSetCompleted(0, 2, 3000L), meadowsBaseline, bodyweights)
        state = set3Outcome.nextState
        assertTrue(set3Outcome.hitNewPr)
        assertEquals(setOf(PrCategory.HEAVIEST_WEIGHT, PrCategory.BEST_E1RM), state.exercises[0].sets[2].prsHit)
        assertEquals(2, state.totalPrCount)

        // Complete Sets 4, 5, 6 at identical 55 x 8 -> none should duplicate PR badges or inflate totalPrCount!
        for (idx in 3..5) {
            val outcome = ActiveWorkoutReducer.reduce(state, WorkoutCommand.ToggleSetCompleted(0, idx, 3000L + idx * 1000L), meadowsBaseline, bodyweights)
            state = outcome.nextState
            assertFalse("Set $idx at same 55x8 should not trigger new PR", outcome.hitNewPr)
            assertTrue("Set $idx should have no duplicate PR badges", state.exercises[0].sets[idx].prsHit.isEmpty())
        }

        // Only Set 3 has the PR badges and totalPrCount is 2 (not 8!)
        assertEquals(setOf(PrCategory.HEAVIEST_WEIGHT, PrCategory.BEST_E1RM), state.exercises[0].sets[2].prsHit)
        assertEquals(2, state.totalPrCount)
    }

    @Test
    fun `issue 21 - later strictly heavier set supersedes earlier PR badge without double counting`() {
        val initial = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_pr_supersede",
            title = "Wednesday",
            startedAtMs = 1_767_000_000_000L,
            exercises = listOf(
                ActiveExerciseItem(
                    exerciseTemplateId = meadowsTemplate.id,
                    title = meadowsTemplate.title,
                    equipmentBadge = "Barbell",
                    equipment = ExerciseEquipment.BARBELL,
                    loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE,
                    restSeconds = 90,
                    sets = listOf(
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 10, side = "L"), // 55 lb, e1RM 73, setVol 550
                        ActiveSetItem(setType = "normal", weightLb = 60.0, reps = 5, side = "R"),  // 60 lb (beats max weight), e1RM 70 (< 73), setVol 300 (< 550)
                        ActiveSetItem(setType = "normal", weightLb = 60.0, reps = 8, side = "L")   // 60 lb (tied), e1RM 76 (beats 73), setVol 480 (< 550)
                    )
                )
            )
        )

        val o1 = ActiveWorkoutReducer.reduce(initial, WorkoutCommand.ToggleSetCompleted(0, 0, 1000L), meadowsBaseline, bodyweights)
        assertTrue(o1.hitNewPr)
        assertEquals(
            setOf(PrCategory.HEAVIEST_WEIGHT, PrCategory.BEST_E1RM, PrCategory.BEST_SET_VOLUME),
            o1.nextState.exercises[0].sets[0].prsHit
        )
        assertEquals(3, o1.nextState.totalPrCount)

        // Set 2 (60x5): takes HEAVIEST_WEIGHT from Set 1; Set 1 keeps BEST_E1RM and BEST_SET_VOLUME
        val o2 = ActiveWorkoutReducer.reduce(o1.nextState, WorkoutCommand.ToggleSetCompleted(0, 1, 2000L), meadowsBaseline, bodyweights)
        assertTrue(o2.hitNewPr)
        assertEquals(setOf(PrCategory.BEST_E1RM, PrCategory.BEST_SET_VOLUME), o2.nextState.exercises[0].sets[0].prsHit)
        assertEquals(setOf(PrCategory.HEAVIEST_WEIGHT), o2.nextState.exercises[0].sets[1].prsHit)
        assertEquals(3, o2.nextState.totalPrCount)

        // Set 3 (60x8): ties weight (no duplicate!), beats BEST_E1RM (76 > 73) so takes BEST_E1RM from Set 1
        val o3 = ActiveWorkoutReducer.reduce(o2.nextState, WorkoutCommand.ToggleSetCompleted(0, 2, 3000L), meadowsBaseline, bodyweights)
        assertTrue(o3.hitNewPr)
        assertEquals(setOf(PrCategory.BEST_SET_VOLUME), o3.nextState.exercises[0].sets[0].prsHit)
        assertEquals(setOf(PrCategory.HEAVIEST_WEIGHT), o3.nextState.exercises[0].sets[1].prsHit)
        assertEquals(setOf(PrCategory.BEST_E1RM), o3.nextState.exercises[0].sets[2].prsHit)
        assertEquals(3, o3.nextState.totalPrCount)
    }

    @Test
    fun `issue 22 - Meadows Rows (Barbell) classifies as Barbell + Unilateral Single-Side`() {
        val rawHevy = ExerciseTemplateEntity(
            id = "hevy_meadows_1",
            title = "Meadows Rows (Barbell)",
            type = "weight_reps",
            primaryMuscleGroup = "upper_back",
            equipment = "barbell",
            isCustom = false,
            source = ExerciseSource.HEVY
        )
        val classified = ExerciseCatalogClassifier.classifyLegacyTemplate(rawHevy)
        assertEquals(ExerciseEquipment.BARBELL.key, classified.equipment)
        assertEquals(LoadBasis.UNILATERAL_SINGLE_SIDE.key, classified.loadBasis)
        assertTrue(ExerciseCatalogClassifier.isUnilateralTitle("Meadows Rows (Barbell)"))
    }

    @Test
    fun `issue 22 - unilateral rest timer waits until BOTH Left and Right sides complete`() {
        val initial = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_uni_rest",
            title = "Wednesday",
            startedAtMs = 1_767_000_000_000L,
            exercises = listOf(
                ActiveExerciseItem(
                    exerciseTemplateId = meadowsTemplate.id,
                    title = meadowsTemplate.title,
                    equipmentBadge = "Barbell",
                    equipment = ExerciseEquipment.BARBELL,
                    loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE,
                    restSeconds = 90,
                    sets = listOf(
                        ActiveSetItem(setType = "warmup", weightLb = 25.0, reps = 10, side = "L"),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "L"),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "R"),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "L"),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "R")
                    )
                )
            )
        )

        // Warmup -> no rest
        val w = ActiveWorkoutReducer.reduce(initial, WorkoutCommand.ToggleSetCompleted(0, 0, 1000L), emptyMap(), bodyweights)
        assertNull(w.startRestSeconds)

        // Working Set 1 (L) -> NO rest between Left and Right
        val s1L = ActiveWorkoutReducer.reduce(w.nextState, WorkoutCommand.ToggleSetCompleted(0, 1, 2000L), emptyMap(), bodyweights)
        assertNull("Rest timer must NOT start after only Left side", s1L.startRestSeconds)

        // Working Set 2 (R) -> BOTH L and R done -> START rest (90s)!
        val s2R = ActiveWorkoutReducer.reduce(s1L.nextState, WorkoutCommand.ToggleSetCompleted(0, 2, 3000L), emptyMap(), bodyweights)
        assertEquals(90, s2R.startRestSeconds)
        assertEquals("Meadows Rows (Barbell)", s2R.restExerciseTitle)

        // Now test starting with Right first on pair 2 (Set 4 R then Set 3 L)
        val s4R = ActiveWorkoutReducer.reduce(s2R.nextState, WorkoutCommand.ToggleSetCompleted(0, 4, 4000L), emptyMap(), bodyweights)
        assertNull("Rest timer must NOT start after only Right side", s4R.startRestSeconds)

        val s3L = ActiveWorkoutReducer.reduce(s4R.nextState, WorkoutCommand.ToggleSetCompleted(0, 3, 5000L), emptyMap(), bodyweights)
        assertEquals(90, s3L.startRestSeconds)
    }

    @Test
    fun `issue 22 - voice LogNextSet on unilateral exercise also waits for L+R pair before resting`() {
        val initial = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_uni_voice",
            title = "Wednesday",
            startedAtMs = 1_767_000_000_000L
        )
        val withEx = ActiveWorkoutReducer.reduce(
            initial,
            WorkoutCommand.AddExercise(meadowsTemplate),
            emptyMap(),
            bodyweights
        ).nextState

        val logLeft = ActiveWorkoutReducer.reduce(
            withEx,
            WorkoutCommand.LogNextSet(weightLb = 55.0, reps = 8, nowMs = 1000L),
            emptyMap(),
            bodyweights
        )
        assertEquals("L", logLeft.nextState.exercises[0].sets[0].side)
        assertNull("Voice logging Left side should not start rest timer", logLeft.startRestSeconds)

        val logRight = ActiveWorkoutReducer.reduce(
            logLeft.nextState,
            WorkoutCommand.LogNextSet(weightLb = 55.0, reps = 8, nowMs = 2000L),
            emptyMap(),
            bodyweights
        )
        assertEquals("R", logRight.nextState.exercises[0].sets[1].side)
        assertEquals(90, logRight.startRestSeconds)
    }

    @Test
    fun `issue 22 - assignUnilateralSides pairs warmups and working sets independently`() {
        val sets = listOf(
            ActiveSetItem(setType = "warmup", reps = 10),
            ActiveSetItem(setType = "normal", reps = 8),
            ActiveSetItem(setType = "normal", reps = 8)
        )
        val assigned = ActiveWorkoutReducer.assignUnilateralSides(sets, isUnilateral = true)
        assertEquals(listOf("L", "L", "R"), assigned.map { it.side })
    }

    @Test
    fun `issue 22 - computeWorkingSetDisplayNumbers counts L and R pairs as 1L 1R 2L 2R`() {
        val rlSets = listOf(
            ActiveSetItem(setType = "normal", side = "R"),
            ActiveSetItem(setType = "normal", side = "L"),
            ActiveSetItem(setType = "normal", side = "R"),
            ActiveSetItem(setType = "normal", side = "L"),
            ActiveSetItem(setType = "normal", side = "R"),
            ActiveSetItem(setType = "normal", side = "L")
        )
        assertEquals(
            listOf(1, 1, 2, 2, 3, 3),
            ActiveWorkoutReducer.computeWorkingSetDisplayNumbers(rlSets)
        )

        val warmupAndLr = listOf(
            ActiveSetItem(setType = "warmup", side = "L"),
            ActiveSetItem(setType = "warmup", side = "R"),
            ActiveSetItem(setType = "normal", side = "L"),
            ActiveSetItem(setType = "normal", side = "R"),
            ActiveSetItem(setType = "normal", side = "L"),
            ActiveSetItem(setType = "normal", side = "R")
        )
        assertEquals(
            listOf(null, null, 1, 1, 2, 2),
            ActiveWorkoutReducer.computeWorkingSetDisplayNumbers(warmupAndLr)
        )

        val bilateral = listOf(
            ActiveSetItem(setType = "warmup"),
            ActiveSetItem(setType = "normal"),
            ActiveSetItem(setType = "normal"),
            ActiveSetItem(setType = "normal")
        )
        assertEquals(
            listOf(null, 1, 2, 3),
            ActiveWorkoutReducer.computeWorkingSetDisplayNumbers(bilateral)
        )
    }

    @Test
    fun `issue 20 - mergeCoachDictatedText cleanly appends spoken prompts`() {
        assertEquals("Build a Wednesday routine", mergeCoachDictatedText("", "Build a Wednesday routine"))
        assertEquals(
            "For Wednesday, focus on upper back and biceps",
            mergeCoachDictatedText("For Wednesday,", "focus on upper back and biceps")
        )
        assertEquals(
            "Keep Meadows Rows at 55 lb",
            mergeCoachDictatedText("Keep Meadows Rows   ", "  at 55 lb  ")
        )
        assertEquals("Existing prompt", mergeCoachDictatedText("Existing prompt", "   "))
    }

    @Test
    fun `per-exercise totalVolumeLb matches completed sets in active edit view and workout summary`() {
        val state = ActiveWorkoutState(
            isActive = true,
            workoutId = "local_wk_ex_vol",
            title = "Wednesday",
            startedAtMs = 1_767_000_000_000L,
            exercises = listOf(
                ActiveExerciseItem(
                    exerciseTemplateId = "tpl_dl",
                    title = "Deadlift (Barbell)",
                    equipmentBadge = "Barbell",
                    equipment = ExerciseEquipment.BARBELL,
                    loadBasis = LoadBasis.TOTAL_LOAD,
                    sets = listOf(
                        ActiveSetItem(setType = "warmup", weightLb = 135.0, reps = 5, isCompleted = true),
                        ActiveSetItem(setType = "normal", weightLb = 315.0, reps = 2, isCompleted = true),
                        ActiveSetItem(setType = "normal", weightLb = 275.0, reps = 4, isCompleted = true)
                    )
                ),
                ActiveExerciseItem(
                    exerciseTemplateId = "tpl_bp",
                    title = "Bench Press (Barbell)",
                    equipmentBadge = "Barbell",
                    equipment = ExerciseEquipment.BARBELL,
                    loadBasis = LoadBasis.TOTAL_LOAD,
                    sets = listOf(
                        ActiveSetItem(setType = "normal", weightLb = 215.0, reps = 5, isCompleted = true),
                        ActiveSetItem(setType = "normal", weightLb = 225.0, reps = 3, isCompleted = true)
                    )
                ),
                ActiveExerciseItem(
                    exerciseTemplateId = meadowsTemplate.id,
                    title = meadowsTemplate.title,
                    equipmentBadge = "Barbell",
                    equipment = ExerciseEquipment.BARBELL,
                    loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE,
                    sets = listOf(
                        ActiveSetItem(setType = "normal", weightLb = 50.0, reps = 8, side = "R", isCompleted = true),
                        ActiveSetItem(setType = "normal", weightLb = 50.0, reps = 8, side = "L", isCompleted = true),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "R", isCompleted = true),
                        ActiveSetItem(setType = "normal", weightLb = 55.0, reps = 8, side = "L", isCompleted = true)
                    )
                )
            )
        )

        val recomputed = ActiveWorkoutReducer.recomputeMetricsAndPrs(state, emptyMap(), bodyweights)
        // Deadlift: 135*5 + 315*2 + 275*4 = 675 + 630 + 1100 = 2405
        assertEquals(2405L, recomputed.exercises[0].totalVolumeLb)
        // Bench: 215*5 + 225*3 = 1075 + 675 = 1750
        assertEquals(1750L, recomputed.exercises[1].totalVolumeLb)
        // Meadows Rows: 50*8*2 + 55*8*2 = 800 + 880 = 1680
        assertEquals(1680L, recomputed.exercises[2].totalVolumeLb)
        assertEquals(2405L + 1750L + 1680L, recomputed.totalVolumeLb)

        // Verify WorkoutSummary / Dashboard WorkoutLogRow computes identical per-exercise volumes
        val entities = recomputed.exercises.flatMapIndexed { exIdx, ex ->
            ex.sets.mapIndexed { sIdx, s ->
                ActiveWorkoutReducer.toWorkoutSetEntity(recomputed, exIdx, ex, sIdx, s)
            }
        }
        val rows = com.traininghub.app.domain.analytics.TrainingAnalyticsEngine.computeWorkoutLog(
            sets = entities,
            sortedBodyweights = bodyweights,
            liftHr = emptyList()
        )
        assertEquals(1, rows.size)
        assertEquals(listOf(2405L, 1750L, 1680L), rows[0].exercises.map { it.totalVolumeLb })
    }
}
