package com.traininghub.app

import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.hevy.HevyRoutineExerciseDto
import com.traininghub.app.data.remote.hevy.HevyRoutineSetDto
import com.traininghub.app.data.repository.AiCoachBridge
import com.traininghub.app.data.repository.AiCoachPromptMode
import com.traininghub.app.data.repository.RoutineRepository
import com.traininghub.app.domain.model.DashboardData
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.HealthConnectRecoverySummary
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.RideSummaryRow
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.RoutineExerciseDraft
import com.traininghub.app.domain.model.RoutineSetDraft
import com.traininghub.app.domain.model.TonalAttachment
import com.traininghub.app.domain.model.WorkoutExerciseDetail
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.domain.model.WorkoutSetDetail
import com.traininghub.app.domain.model.toExerciseDrafts
import com.traininghub.app.domain.model.toHevyPayload
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class RoutineAndAiBridgeTest {

    private val sampleTemplates = listOf(
        ExerciseTemplateEntity(
            id = "tpl_tonal_rope_curl",
            title = "Bicep Curl",
            type = "weight_reps",
            primaryMuscleGroup = "biceps",
            equipment = ExerciseEquipment.TONAL.key,
            isCustom = false,
            tonalAttachment = TonalAttachment.ROPE.key,
            loadBasis = LoadBasis.TOTAL_LOAD.key,
            defaultRestSeconds = 75
        ),
        ExerciseTemplateEntity(
            id = "tpl_tonal_handles_curl",
            title = "Bicep Curl",
            type = "weight_reps",
            primaryMuscleGroup = "biceps",
            equipment = ExerciseEquipment.TONAL.key,
            isCustom = false,
            tonalAttachment = TonalAttachment.HANDLES.key,
            loadBasis = LoadBasis.PER_HAND_BILATERAL.key,
            defaultRestSeconds = 75
        ),
        ExerciseTemplateEntity(
            id = "tpl_gym_cable_curl",
            title = "Bicep Curl",
            type = "weight_reps",
            primaryMuscleGroup = "biceps",
            equipment = ExerciseEquipment.CABLE.key,
            isCustom = false,
            loadBasis = LoadBasis.TOTAL_LOAD.key,
            defaultRestSeconds = 60
        ),
        ExerciseTemplateEntity(
            id = "tpl_db_incline",
            title = "Incline Bench Press",
            type = "weight_reps",
            primaryMuscleGroup = "chest",
            equipment = ExerciseEquipment.DUMBBELL.key,
            isCustom = false,
            loadBasis = LoadBasis.PER_HAND_BILATERAL.key,
            defaultRestSeconds = 120
        ),
        ExerciseTemplateEntity(
            id = "tpl_trap_dl",
            title = "Trap Bar Deadlift",
            type = "weight_reps",
            primaryMuscleGroup = "hamstrings",
            equipment = ExerciseEquipment.TRAP_BAR.key,
            isCustom = false,
            loadBasis = LoadBasis.TOTAL_LOAD.key,
            implementWeightLb = 56.0,
            defaultRestSeconds = 180
        ),
        ExerciseTemplateEntity(
            id = "tpl_pullup_bw",
            title = "Pull Up (Bodyweight)",
            type = "bodyweight_reps",
            primaryMuscleGroup = "lats",
            equipment = ExerciseEquipment.BODYWEIGHT.key,
            isCustom = false,
            loadBasis = LoadBasis.BODYWEIGHT_ONLY.key,
            bodyweightFactor = 1.0,
            defaultRestSeconds = 120
        )
    )

    private val sampleFolders = listOf(
        RoutineFolderEntity(id = -1, indexOrder = 0, title = "Saturday", source = ExerciseSource.LOCAL),
        RoutineFolderEntity(id = 42, indexOrder = 1, title = "Wednesday", source = ExerciseSource.HEVY)
    )

    @Test
    fun `resolveTemplate separates Tonal Rope, Tonal Handles, and Gym Cable variants with identical titles`() {
        val rope = AiCoachBridge.resolveTemplate(
            title = "Bicep Curl",
            templates = sampleTemplates,
            equipmentHint = "TONAL",
            tonalAttachmentHint = "ROPE"
        )
        val handles = AiCoachBridge.resolveTemplate(
            title = "Bicep Curl",
            templates = sampleTemplates,
            equipmentHint = "TONAL",
            tonalAttachmentHint = "HANDLES"
        )
        val gymCable = AiCoachBridge.resolveTemplate(
            title = "Bicep Curl",
            templates = sampleTemplates,
            equipmentHint = "CABLE"
        )

        assertEquals("tpl_tonal_rope_curl", rope?.id)
        assertEquals("tpl_tonal_handles_curl", handles?.id)
        assertEquals("tpl_gym_cable_curl", gymCable?.id)
    }

    @Test
    fun `resolveTemplate prioritizes explicit template id over fuzzy title`() {
        val matched = AiCoachBridge.resolveTemplate(
            title = "Some Different Alias",
            templates = sampleTemplates,
            explicitTemplateId = "tpl_trap_dl"
        )
        assertEquals("tpl_trap_dl", matched?.id)
    }

    @Test
    fun `parseRoutineImportText extracts fenced JSON inside conversational AI prose`() {
        val aiReply = """
            Great progress on your Trap Bar Deadlift this week! Since your HRV is slightly elevated and sleep was solid, let's bump incline dumbbells to 55 lb/hand and keep Tonal Rope Curls in an 8–10 rep range.

            ```json
            {
              "mode": "create",
              "title": "Saturday – Upper & Hinge",
              "folder_name": "Saturday",
              "notes": "Keep 1-2 reps in reserve on working sets",
              "rationale": "Builds on last week's 275 lb trap bar pull while staying joint-friendly.",
              "exercises": [
                {
                  "exercise_template_id": "tpl_trap_dl",
                  "title": "Trap Bar Deadlift",
                  "rest_seconds": 180,
                  "notes": "Includes 56 lb Rogue TB-3",
                  "sets": [
                    { "type": "warmup", "weight_lb": 146, "reps": 5 },
                    { "type": "normal", "weight_lb": 285, "reps": 5 }
                  ]
                },
                {
                  "title": "Incline Bench Press",
                  "equipment": "DUMBBELL",
                  "rest_seconds": 120,
                  "superset_id": "SS A",
                  "sets": [
                    { "type": "normal", "weight_lb": 55, "rep_range": "8-10" },
                    { "type": "normal", "weight_lb": 55, "rep_range": [8, 10] }
                  ]
                },
                {
                  "title": "Bicep Curl",
                  "equipment": "TONAL",
                  "tonal_attachment": "ROPE",
                  "superset_id": "A",
                  "sets": [
                    { "type": "normal", "weight_lb": 48, "rep_range_start": 10, "rep_range_end": 12 }
                  ]
                },
                {
                  "title": "Brand New Unmatched Finisher",
                  "sets": [
                    { "type": "normal", "reps": 15 }
                  ]
                }
              ]
            }
            ```

            Let me know how this feels and we can adjust next week!
        """.trimIndent()

        val result = AiCoachBridge.parseRoutineImportText(aiReply, sampleTemplates, sampleFolders)
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()

        assertEquals(3, parsed.matchedCount)
        assertEquals(1, parsed.unmatchedCount)
        assertEquals("Saturday – Upper & Hinge", parsed.draft.title)
        assertNull(parsed.draft.existingRoutineId)
        assertEquals(-1, parsed.draft.folderId)
        assertTrue(parsed.draft.rationale.contains("275 lb"))

        val ex0 = parsed.draft.exercises[0]
        assertEquals("tpl_trap_dl", ex0.exerciseTemplateId)
        assertEquals(180, ex0.restSeconds)
        assertEquals(2, ex0.sets.size)
        assertEquals("warmup", ex0.sets[0].type)
        assertEquals(146.0, ex0.sets[0].weightLb!!, 0.01)

        val ex1 = parsed.draft.exercises[1]
        assertEquals("tpl_db_incline", ex1.exerciseTemplateId)
        assertEquals(1, ex1.supersetId)
        assertTrue(ex1.useRepRanges)
        assertEquals(8, ex1.sets[0].repRangeStart)
        assertEquals(10, ex1.sets[0].repRangeEnd)
        assertEquals(8, ex1.sets[1].repRangeStart)
        assertEquals(10, ex1.sets[1].repRangeEnd)

        val ex2 = parsed.draft.exercises[2]
        assertEquals("tpl_tonal_rope_curl", ex2.exerciseTemplateId)
        assertEquals(1, ex2.supersetId)

        val ex3 = parsed.draft.exercises[3]
        assertEquals("", ex3.exerciseTemplateId)
        assertEquals("Brand New Unmatched Finisher", ex3.title)
    }

    @Test
    fun `parseRoutineImportText handles wrapped routine object and update mode`() {
        val wrappedJson = """
            {
              "routine": {
                "mode": "update",
                "existing_routine_id": "local_rt_99",
                "title": "Wednesday Reloaded",
                "folder_name": "Wednesday",
                "exercises": [
                  {
                    "title": "Pull Up (Bodyweight)",
                    "sets": [
                      { "type": "normal", "reps": 10 }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = AiCoachBridge.parseRoutineImportText(wrappedJson, sampleTemplates, sampleFolders).getOrThrow()
        assertEquals("local_rt_99", parsed.draft.existingRoutineId)
        assertEquals(42, parsed.draft.folderId)
        assertEquals(1, parsed.matchedCount)
        assertNull(parsed.draft.exercises[0].sets[0].weightLb)
    }

    @Test
    fun `parseRoutineImportText fails gracefully on invalid text`() {
        val res = AiCoachBridge.parseRoutineImportText("Just some coaching text with no JSON.", sampleTemplates, sampleFolders)
        assertTrue(res.isFailure)
        assertNotNull(res.exceptionOrNull()?.message)
    }

    @Test
    fun `buildCoachContextPrompt includes workouts, PRs, recovery, air bike, target routine and schema`() {
        val targetRoutine = RoutineEntity(
            id = "local_rt_sat",
            title = "Saturday Strength",
            folderId = -1,
            notes = "Focus on clean reps",
            updatedAtIso = "2026-12-28T10:00:00Z",
            exercisesJson = NetworkModule.json.encodeToString(
                listOf(
                    HevyRoutineExerciseDto(
                        index = 0,
                        title = "Incline Bench Press",
                        exerciseTemplateId = "tpl_db_incline",
                        restSeconds = 120,
                        sets = listOf(HevyRoutineSetDto(index = 0, type = "normal", weightKg = 22.68, reps = 8))
                    )
                )
            ),
            source = ExerciseSource.LOCAL
        )

        val dashboard = DashboardData(
            latestBodyweightLb = 182.4,
            latestBodyweightDate = "2026-12-29",
            recentWorkouts = listOf(
                WorkoutLogRow(
                    workoutId = "w1",
                    startEpochMs = 1_766_900_000_000L,
                    startIso = "2026-12-28T10:00:00Z",
                    title = "Saturday Strength",
                    minutes = 48,
                    workingSets = 12,
                    volumeLb = 14200,
                    avgHr = 128,
                    maxHr = 156,
                    topSetsSummary = "Trap Bar Deadlift 275×5",
                    exercises = listOf(
                        WorkoutExerciseDetail(
                            title = "Trap Bar Deadlift",
                            notes = "Felt snappy",
                            sets = listOf(WorkoutSetDetail("normal", 275.0, 5, 8.0, null))
                        )
                    )
                )
            ),
            rideRows = listOf(
                RideSummaryRow(
                    rideId = "r1",
                    name = "REP Strive Intervals",
                    startLocalIso = "2026-12-27T08:00:00",
                    startEpochMs = 1_766_822_400_000L,
                    movingMinutes = 16,
                    sprints = 8,
                    sprintRpm = 83,
                    minSprintRpm = 80,
                    sprintWatts = 520,
                    bestSprintWatts = 610,
                    avgWatts = 240,
                    avgHr = 148,
                    maxHr = 171,
                    hasStreams = true,
                    vprLevelSummary = "5",
                    isLocalBleRide = true
                )
            ),
            healthConnect = HealthConnectRecoverySummary(
                hasAnyData = true,
                latestSleepMin = 455,
                latestSleepDate = "2026-12-29",
                latestRestingHrBpm = 54,
                latestRestingHrDate = "2026-12-29",
                latestHrvMs = 62.5,
                latestHrvDate = "2026-12-29"
            )
        )

        val prMap = mapOf(
            "tpl_db_incline" to ExercisePrSummary(
                exerciseKey = "tpl_db_incline",
                exerciseTemplateId = "tpl_db_incline",
                exerciseTitle = "Incline Bench Press",
                heaviestWeightLb = 55.0,
                bestE1rmLb = 70,
                bestReps = 10,
                totalSessions = 6,
                lastPerformedMs = 1_766_900_000_000L
            )
        )

        val prompt = AiCoachBridge.buildCoachContextPrompt(
            mode = AiCoachPromptMode.ADJUST_ROUTINE,
            dashboard = dashboard,
            templates = sampleTemplates,
            prSummaries = prMap,
            folders = sampleFolders,
            routines = listOf(targetRoutine),
            athleteNotes = "Rogue TB-3 trap bar (56 lb) + Tonal",
            maxHrBpm = 178,
            targetRoutine = targetRoutine,
            customRequest = "Keep session under 45 min",
            zoneId = ZoneOffset.UTC
        )

        assertTrue(prompt.contains("Keep session under 45 min"))
        assertTrue(prompt.contains("Target Routine to Update"))
        assertTrue(prompt.contains("local_rt_sat"))
        assertTrue(prompt.contains("182.4 lb"))
        assertTrue(prompt.contains("62.5 ms"))
        assertTrue(prompt.contains("83 rpm avg"))
        assertTrue(prompt.contains("Max 55/hand"))
        assertTrue(prompt.contains("tpl_tonal_rope_curl"))
        assertTrue(prompt.contains("```json"))
    }

    @Test
    fun `draftToStoredExerciseDtos round-trips weights, rep ranges, and superset IDs cleanly`() {
        val draft = RoutineDraft(
            title = "Local Test Routine",
            exercises = listOf(
                RoutineExerciseDraft(
                    exerciseTemplateId = "tpl_db_incline",
                    title = "Incline Bench Press",
                    restSeconds = 120,
                    notes = "30 deg bench",
                    supersetId = 1,
                    useRepRanges = true,
                    sets = listOf(
                        RoutineSetDraft(type = "warmup", weightLb = 30.0, reps = 8, repRangeStart = 8, repRangeEnd = 8),
                        RoutineSetDraft(type = "normal", weightLb = 52.5, reps = 8, repRangeStart = 8, repRangeEnd = 10)
                    )
                ),
                RoutineExerciseDraft(
                    exerciseTemplateId = "tpl_pullup_bw",
                    title = "Pull Up (Bodyweight)",
                    restSeconds = 90,
                    supersetId = 1,
                    useRepRanges = false,
                    sets = listOf(
                        RoutineSetDraft(type = "normal", weightLb = null, reps = 10)
                    )
                )
            )
        )

        val storedDtos = RoutineRepository.draftToStoredExerciseDtos(draft)
        val roundTripped = storedDtos.toExerciseDrafts()

        assertEquals(2, roundTripped.size)
        assertEquals(1, roundTripped[0].supersetId)
        assertTrue(roundTripped[0].useRepRanges)
        assertEquals(30.0, roundTripped[0].sets[0].weightLb!!, 0.25)
        assertEquals(52.5, roundTripped[0].sets[1].weightLb!!, 0.25)
        assertEquals(8, roundTripped[0].sets[1].repRangeStart)
        assertEquals(10, roundTripped[0].sets[1].repRangeEnd)

        assertEquals(1, roundTripped[1].supersetId)
        assertFalse(roundTripped[1].useRepRanges)
        assertNull(roundTripped[1].sets[0].weightLb)
        assertEquals(10, roundTripped[1].sets[0].reps)
    }

    @Test
    fun `parseRoutineImportText handles is_recovery flag and infers recovery from set types`() {
        val explicitFlagJson = """
            {
              "title": "Deload Push",
              "is_recovery": true,
              "exercises": [
                {
                  "exercise_template_id": "tpl_db_incline",
                  "title": "Incline Bench Press",
                  "sets": [
                    { "type": "warmup", "weight_lb": 25, "reps": 10 },
                    { "type": "normal", "weight_lb": 35, "reps": 10 }
                  ]
                }
              ]
            }
        """.trimIndent()
        val explicitParsed = AiCoachBridge.parseRoutineImportText(explicitFlagJson, sampleTemplates, sampleFolders).getOrThrow()
        assertTrue(explicitParsed.draft.isRecovery)
        assertEquals("warmup", explicitParsed.draft.exercises[0].sets[0].type)
        assertEquals("recovery", explicitParsed.draft.exercises[0].sets[1].type)

        val inferredJson = """
            {
              "title": "Technique Day",
              "exercises": [
                {
                  "exercise_template_id": "tpl_trap_dl",
                  "title": "Trap Bar Deadlift",
                  "sets": [
                    { "type": "warmup", "weight_lb": 135, "reps": 5 },
                    { "type": "recovery", "weight_lb": 185, "reps": 5 }
                  ]
                }
              ]
            }
        """.trimIndent()
        val inferredParsed = AiCoachBridge.parseRoutineImportText(inferredJson, sampleTemplates, sampleFolders).getOrThrow()
        assertTrue(inferredParsed.draft.isRecovery)
        assertEquals("warmup", inferredParsed.draft.exercises[0].sets[0].type)
        assertEquals("recovery", inferredParsed.draft.exercises[0].sets[1].type)

        val hevyPayload = inferredParsed.draft.toHevyPayload()
        assertEquals("warmup", hevyPayload.exercises[0].sets[0].type)
        assertEquals("normal", hevyPayload.exercises[0].sets[1].type)
    }

    @Test
    fun `buildCoachContextPrompt includes recovery tags, cadence summary, and is_recovery schema`() {
        val nowMs = 1_766_900_000_000L
        val recoveryWorkout = WorkoutLogRow(
            workoutId = "wk_rec_1",
            title = "Active Deload",
            startIso = "2026-12-27T10:00:00Z",
            startEpochMs = nowMs - 2 * 86_400_000L,
            minutes = 35,
            workingSets = 6,
            volumeLb = 4_200L,
            topSetsSummary = "Squat 135×8",
            avgHr = null,
            maxHr = null,
            exercises = listOf(
                WorkoutExerciseDetail(
                    title = "Squat (Barbell)",
                    notes = null,
                    sets = listOf(
                        WorkoutSetDetail(
                            setType = "recovery",
                            weightLb = 135.0,
                            reps = 8,
                            rpe = 5.0,
                            durationSeconds = null
                        )
                    )
                )
            ),
            isRecovery = true
        )
        val dashboard = DashboardData(
            recentWorkouts = listOf(recoveryWorkout),
            allWorkouts = listOf(recoveryWorkout)
        )
        val prompt = AiCoachBridge.buildCoachContextPrompt(
            mode = AiCoachPromptMode.NEW_ROUTINE,
            dashboard = dashboard,
            templates = sampleTemplates,
            prSummaries = emptyMap(),
            folders = sampleFolders,
            routines = emptyList(),
            athleteNotes = "",
            maxHrBpm = 185,
            zoneId = ZoneOffset.UTC
        )
        assertTrue("Expected [RECOVERY] workout tag in prompt", prompt.contains("[RECOVERY]"))
        assertTrue("Expected R: set prefix in prompt", prompt.contains("R:"))
        assertTrue("Expected Recovery cadence summary", prompt.contains("Recovery"))
        assertTrue("Expected is_recovery in JSON template", prompt.contains("\"is_recovery\""))
    }
}
