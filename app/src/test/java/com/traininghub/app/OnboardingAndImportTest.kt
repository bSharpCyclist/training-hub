package com.traininghub.app

import com.traininghub.app.data.importdata.CsvImportKind
import com.traininghub.app.data.importdata.CsvWeightUnit
import com.traininghub.app.data.importdata.HevyCsvParser
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.repository.ExerciseLibraryRepository
import com.traininghub.app.data.repository.StarterRoutinesCatalog
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.HrDataSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class OnboardingAndImportTest {

    @Test
    fun hevyWorkoutsCsv_parsesQuotedFieldsUnitsWarmupsAndCreatesCustomExercises() {
        val csv = """
            "title","start_time","end_time","description","exercise_title","superset_id","exercise_notes","set_index","set_type","weight_lbs","reps","distance_miles","duration_seconds","rpe"
            "Upper A, Heavy","24 Feb 2026, 07:15","24 Feb 2026, 08:05","Felt ""great"" today","Bench Press (Barbell)",,"Pause at chest",0,"warmup",135,8,,,
            "Upper A, Heavy","24 Feb 2026, 07:15","24 Feb 2026, 08:05","Felt ""great"" today","Bench Press (Barbell)",,"Pause at chest",1,"normal",225,5,,,8.5
            "Upper A, Heavy","24 Feb 2026, 07:15","24 Feb 2026, 08:05","Felt ""great"" today","My Custom Belt Row",,,0,"normal",90,10,,,
            "Upper A, Heavy","24 Feb 2026, 07:15","24 Feb 2026, 08:05","Felt ""great"" today","Plank",,,0,"normal",,, ,60,
        """.trimIndent()

        val doc = HevyCsvParser.parseCsvText(csv, ZoneOffset.UTC)
        assertEquals(CsvImportKind.WORKOUTS, doc.kind)
        assertEquals(CsvWeightUnit.LBS, doc.detectedWeightUnit)
        assertEquals(1, doc.workouts.size)

        val workout = doc.workouts.first()
        assertEquals("Upper A, Heavy", workout.title)
        assertEquals("Felt \"great\" today", workout.description)
        assertEquals(4, workout.sets.size)
        assertEquals("warmup", workout.sets[0].setType)
        assertEquals(8.5, workout.sets[1].rpe!!, 0.01)
        assertEquals(60, workout.sets[3].durationSeconds)

        val existingTemplates = listOf(
            ExerciseTemplateEntity(
                id = "seed_bb_bench",
                title = "Bench Press (Barbell)",
                type = "weight_reps",
                primaryMuscleGroup = "chest",
                equipment = "BARBELL",
                isCustom = false,
                source = ExerciseSource.SEED
            ),
            ExerciseTemplateEntity(
                id = "seed_bw_plank",
                title = "Plank",
                type = "duration",
                primaryMuscleGroup = "abdominals",
                equipment = "BODYWEIGHT",
                isCustom = false,
                source = ExerciseSource.SEED
            )
        )

        val plan = HevyCsvParser.buildImportPlan(
            document = doc,
            sourceFileName = "workouts.csv",
            weightUnit = CsvWeightUnit.LBS,
            existingWorkouts = emptyList(),
            existingTemplates = existingTemplates
        )

        assertEquals(1, plan.workoutsToInsert.size)
        assertEquals(4, plan.setsToInsert.size)
        assertEquals(2, plan.preview.matchedExercisesCount)
        assertEquals(1, plan.preview.newCustomExercisesCount)
        assertEquals(listOf("My Custom Belt Row"), plan.preview.newCustomExerciseTitles)
        assertTrue(plan.newTemplatesToInsert.first().isCustom)
        assertEquals(ExerciseSource.LOCAL, plan.newTemplatesToInsert.first().source)
        // Verify lb -> kg conversion for 225 lb working set
        val benchWorking = plan.setsToInsert[1]
        assertEquals(225.0, benchWorking.weightKg!! * TrainingConfig.LB_PER_KG, 0.05)
    }

    @Test
    fun hevyWorkoutsCsv_skipsDuplicatesByIdOrOverlappingTimestamp() {
        val csv = """
            title,start_time,end_time,description,exercise_title,superset_id,exercise_notes,set_index,set_type,weight_kg,reps,distance_km,duration_seconds,rpe
            Lower A,24 Feb 2026, 07:15,24 Feb 2026, 08:00,,Squat (Barbell),,,0,normal,100,5,,,
        """.trimIndent()
        // Properly quote date strings containing commas
        val validCsv = """
            title,start_time,end_time,description,exercise_title,superset_id,exercise_notes,set_index,set_type,weight_kg,reps,distance_km,duration_seconds,rpe
            "Lower A","24 Feb 2026, 07:15","24 Feb 2026, 08:00",,"Squat (Barbell)",,,0,normal,100,5,,,
            "Upper B","26 Feb 2026, 07:30","26 Feb 2026, 08:15",,"Bench Press (Barbell)",,,0,normal,80,8,,,
        """.trimIndent()

        val doc = HevyCsvParser.parseCsvText(validCsv, ZoneOffset.UTC)
        assertEquals(CsvWeightUnit.KG, doc.detectedWeightUnit)
        assertEquals(2, doc.workouts.size)

        val lowerStartMs = doc.workouts.first { it.title == "Lower A" }.startEpochMs
        val existingFromApi = listOf(
            WorkoutEntity(
                id = "hevy_api_uuid_123",
                title = "Lower A",
                description = null,
                startTimeIso = "2026-02-24T07:15:30Z",
                endTimeIso = "2026-02-24T08:00:00Z",
                startEpochMs = lowerStartMs + 30_000L, // 30s offset from Hevy API
                endEpochMs = lowerStartMs + 2_700_000L,
                updatedAtIso = null,
                source = ExerciseSource.HEVY
            )
        )

        val plan = HevyCsvParser.buildImportPlan(
            document = doc,
            sourceFileName = "workouts.csv",
            existingWorkouts = existingFromApi,
            existingTemplates = emptyList()
        )
        assertEquals(2, plan.preview.totalWorkoutsInFile)
        assertEquals(1, plan.preview.duplicateWorkoutsCount)
        assertEquals(1, plan.preview.newWorkoutsCount)
        assertEquals("Upper B", plan.workoutsToInsert.first().title)
        assertEquals(80.0, plan.setsToInsert.first().weightKg!!, 0.001)
    }

    @Test
    fun hevyMeasurementsCsv_importsNewWeighInsAndPreservesLocalEntries() {
        val csv = """
            date,weight_lbs,body_fat_percentage
            2026-02-20,182.4,15.2
            2026-02-25,181.0,15.0
        """.trimIndent()

        val doc = HevyCsvParser.parseCsvText(csv, ZoneOffset.UTC)
        assertEquals(CsvImportKind.MEASUREMENTS, doc.kind)
        assertEquals(CsvWeightUnit.LBS, doc.detectedWeightUnit)

        val existingLocal = listOf(
            BodyMeasurementEntity(
                date = "2026-02-20",
                weightKg = 183.0 * TrainingConfig.KG_PER_LB,
                weightLb = 183.0,
                source = ExerciseSource.LOCAL
            )
        )
        val plan = HevyCsvParser.buildImportPlan(
            document = doc,
            sourceFileName = "measurements.csv",
            existingWorkouts = emptyList(),
            existingTemplates = emptyList(),
            existingBodyMeasurements = existingLocal
        )
        assertEquals(1, plan.measurementsToInsert.size)
        assertEquals("2026-02-25", plan.measurementsToInsert.first().date)
        assertEquals(181.0, plan.measurementsToInsert.first().weightLb, 0.01)
    }

    @Test
    fun tonalEquipmentPackFilter_hidesUnusedSeedTonalButPreservesLoggedOrCustomTonal() {
        val templates = listOf(
            ExerciseTemplateEntity("seed_bb_bench", "Bench Press", "weight_reps", "chest", ExerciseEquipment.BARBELL.key, false, source = ExerciseSource.SEED),
            ExerciseTemplateEntity("seed_tonal_unused", "Tonal Bench Press", "weight_reps", "chest", ExerciseEquipment.TONAL.key, false, source = ExerciseSource.SEED),
            ExerciseTemplateEntity("seed_tonal_used", "Tonal Lat Pulldown", "weight_reps", "lats", ExerciseEquipment.TONAL.key, false, source = ExerciseSource.SEED),
            ExerciseTemplateEntity("local_tonal_custom", "My Tonal Fly", "weight_reps", "chest", ExerciseEquipment.TONAL.key, true, source = ExerciseSource.LOCAL)
        )

        val hidden = ExerciseLibraryRepository.filterVisibleTemplates(
            templates = templates,
            showTonalPack = false,
            usedTemplateIds = setOf("seed_tonal_used")
        )
        assertEquals(3, hidden.size)
        assertFalse(hidden.any { it.id == "seed_tonal_unused" })
        assertTrue(hidden.any { it.id == "seed_tonal_used" })
        assertTrue(hidden.any { it.id == "local_tonal_custom" })

        val shown = ExerciseLibraryRepository.filterVisibleTemplates(
            templates = templates,
            showTonalPack = true,
            usedTemplateIds = setOf("seed_tonal_used")
        )
        assertEquals(4, shown.size)
    }

    @Test
    fun starterRoutinesCatalog_buildsValidDraftsForAllPacks() {
        assertEquals(3, StarterRoutinesCatalog.PACKS.size)
        StarterRoutinesCatalog.PACKS.forEach { pack ->
            assertTrue(pack.routines.isNotEmpty())
            pack.routines.forEach { spec ->
                val draft = StarterRoutinesCatalog.toRoutineDraft(spec, emptyList(), folderId = 1)
                assertEquals(spec.title, draft.title)
                assertTrue(draft.exercises.isNotEmpty())
                draft.exercises.forEach { ex ->
                    assertTrue(ex.sets.isNotEmpty())
                }
            }
        }
    }

    @Test
    fun computeWorkoutLog_matchesHealthConnectHrFallbackForImportedHevyWorkouts() {
        val startMs = 1_740_000_000_000L
        val endMs = startMs + 45L * 60_000L
        val sets = listOf(
            WorkoutSetEntity(
                id = "hevy_1_0_0",
                workoutId = "hevy_csv_abc123",
                workoutTitle = "Upper Body",
                startTimeIso = "2026-02-20T07:00:00Z",
                endTimeIso = "2026-02-20T07:45:00Z",
                startEpochMs = startMs,
                endEpochMs = endMs,
                exerciseIndex = 0,
                exerciseTitle = "Bench Press (Barbell)",
                exerciseTemplateId = "seed_bb_bench",
                exerciseType = "weight_reps",
                exerciseNotes = null,
                setIndex = 0,
                setType = "normal",
                weightKg = 100.0,
                reps = 5,
                rpe = null,
                durationSeconds = null,
                distanceMeters = null
            )
        )
        val hcExercises = listOf(
            HealthConnectExerciseEntity(
                id = "hc_ex_1",
                title = "Weightlifting",
                exerciseType = 81,
                exerciseTypeLabel = "Weightlifting",
                startEpochMs = startMs + 120_000L, // 2 minutes after Hevy start
                endEpochMs = endMs + 60_000L,
                durationMin = 44,
                avgHr = 128,
                maxHr = 162,
                activeCaloriesKcal = 310,
                distanceMeters = null,
                sourcePackage = "com.hevy",
                notes = null
            )
        )

        val dashboard = TrainingAnalyticsEngine.buildDashboard(
            sets = sets,
            bodyweights = emptyList(),
            rides = emptyList(),
            streams = emptyList(),
            liftHr = emptyList(),
            hcExercises = hcExercises,
            zoneId = ZoneOffset.UTC
        )

        val row = dashboard.allWorkouts.firstOrNull()
        assertNotNull(row)
        assertEquals(HrDataSource.HEALTH_CONNECT, row!!.hrSource)
        assertEquals(128, row.avgHr)
        assertEquals(162, row.maxHr)
    }

    @Test
    fun hevyApiExerciseFilter_onlyUsedAndCustomExcludesUnusedBuiltIns() {
        val fetched = listOf(
            ExerciseTemplateEntity(
                id = "hevy_used_workout",
                title = "Bench Press (Barbell)",
                type = "weight_reps",
                primaryMuscleGroup = "chest",
                equipment = "barbell",
                isCustom = false,
                source = ExerciseSource.HEVY
            ),
            ExerciseTemplateEntity(
                id = "hevy_used_routine",
                title = "Lat Pulldown (Cable)",
                type = "weight_reps",
                primaryMuscleGroup = "lats",
                equipment = "machine",
                isCustom = false,
                source = ExerciseSource.HEVY
            ),
            ExerciseTemplateEntity(
                id = "hevy_custom_unused",
                title = "My Custom Tonal Row",
                type = "weight_reps",
                primaryMuscleGroup = "upper_back",
                equipment = "other",
                isCustom = true,
                source = ExerciseSource.HEVY
            ),
            ExerciseTemplateEntity(
                id = "hevy_builtin_unused",
                title = "Bosu Ball Squat",
                type = "bodyweight_reps",
                primaryMuscleGroup = "quadriceps",
                equipment = "none",
                isCustom = false,
                source = ExerciseSource.HEVY
            )
        )

        val referenced = setOf("hevy_used_workout", "hevy_used_routine")

        val filtered = com.traininghub.app.data.repository.TrainingSyncRepository.selectHevyTemplatesToImport(
            fetchedTemplates = fetched,
            referencedTemplateIds = referenced,
            onlyUsedAndCustom = true
        )
        assertEquals(3, filtered.size)
        assertTrue(filtered.any { it.id == "hevy_used_workout" })
        assertTrue(filtered.any { it.id == "hevy_used_routine" })
        assertTrue(filtered.any { it.id == "hevy_custom_unused" })
        assertFalse(filtered.any { it.id == "hevy_builtin_unused" })

        val fullCatalog = com.traininghub.app.data.repository.TrainingSyncRepository.selectHevyTemplatesToImport(
            fetchedTemplates = fetched,
            referencedTemplateIds = referenced,
            onlyUsedAndCustom = false
        )
        assertEquals(4, fullCatalog.size)
    }
}
