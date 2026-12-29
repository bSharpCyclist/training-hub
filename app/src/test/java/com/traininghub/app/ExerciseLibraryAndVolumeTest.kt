package com.traininghub.app

import com.traininghub.app.data.backup.BackupCodec
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.repository.ExerciseCatalogClassifier
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.PrCategory
import com.traininghub.app.domain.model.SeedExerciseDto
import com.traininghub.app.domain.model.TonalAttachment
import com.traininghub.app.domain.model.equipmentBadgeLabel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneOffset

class ExerciseLibraryAndVolumeTest {

    private fun mkSet(
        workoutId: String = "w1",
        startIso: String = "2026-12-28T15:00:00Z",
        exIdx: Int = 0,
        exTitle: String = "Exercise",
        templateId: String? = "tpl_1",
        exType: String = "weight_reps",
        setIdx: Int = 0,
        setType: String = "normal",
        weightLb: Double? = null,
        reps: Int? = null,
        loadBasis: String = LoadBasis.TOTAL_LOAD.key,
        bwFactor: Double = 1.0,
        side: String? = null,
        isCompleted: Boolean = true
    ): WorkoutSetEntity {
        val sMs = Instant.parse(startIso).toEpochMilli()
        return WorkoutSetEntity(
            id = "${workoutId}_${exIdx}_${setIdx}",
            workoutId = workoutId,
            workoutTitle = "Session",
            startTimeIso = startIso,
            endTimeIso = startIso,
            startEpochMs = sMs,
            endEpochMs = sMs + 3_600_000L,
            exerciseIndex = exIdx,
            exerciseTitle = exTitle,
            exerciseTemplateId = templateId,
            exerciseType = exType,
            exerciseNotes = null,
            setIndex = setIdx,
            setType = setType,
            weightKg = weightLb?.let { it * TrainingConfig.KG_PER_LB },
            reps = reps,
            rpe = null,
            durationSeconds = null,
            distanceMeters = null,
            loadBasis = loadBasis,
            bodyweightFactor = bwFactor,
            side = side,
            isCompleted = isCompleted
        )
    }

    @Test
    fun `bilateral dumbbells and Tonal dual handles double logged per-hand weight for volume`() {
        val dbCurl = mkSet(
            exTitle = "Bicep Curl",
            weightLb = 20.0,
            reps = 10,
            loadBasis = LoadBasis.PER_HAND_BILATERAL.key
        )
        val tonalHandlePress = mkSet(
            exTitle = "Bench Press",
            weightLb = 40.0,
            reps = 8,
            loadBasis = LoadBasis.PER_HAND_BILATERAL.key
        )

        assertEquals(400.0, TrainingAnalyticsEngine.computeSetVolumeLb(dbCurl, emptyList(), ZoneOffset.UTC), 0.1)
        assertEquals(640.0, TrainingAnalyticsEngine.computeSetVolumeLb(tonalHandlePress, emptyList(), ZoneOffset.UTC), 0.1)
    }

    @Test
    fun `unilateral single-side sets do not double count when L and R are logged separately`() {
        val left = mkSet(
            setIdx = 0,
            exTitle = "Single-Arm Rope Curl",
            weightLb = 25.0,
            reps = 10,
            loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE.key,
            side = "L"
        )
        val right = mkSet(
            setIdx = 1,
            exTitle = "Single-Arm Rope Curl",
            weightLb = 25.0,
            reps = 10,
            loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE.key,
            side = "R"
        )

        val volL = TrainingAnalyticsEngine.computeSetVolumeLb(left, emptyList(), ZoneOffset.UTC)
        val volR = TrainingAnalyticsEngine.computeSetVolumeLb(right, emptyList(), ZoneOffset.UTC)
        assertEquals(250.0, volL, 0.1)
        assertEquals(250.0, volR, 0.1)
        assertEquals(500.0, volL + volR, 0.1)
    }

    @Test
    fun `bodyweight pullups, pushups, weighted pullups, assisted pullups, and core compute accurately`() {
        val bw = listOf(
            BodyMeasurementEntity(date = "2026-12-20", weightKg = 180.0 * TrainingConfig.KG_PER_LB, weightLb = 180.0, source = ExerciseSource.LOCAL)
        )

        val bwPullup = mkSet(exTitle = "Pull-Up", weightLb = null, reps = 10, loadBasis = LoadBasis.BODYWEIGHT_ONLY.key, bwFactor = 1.0)
        val weightedPullup = mkSet(exTitle = "Pull-Up (Weighted)", weightLb = 25.0, reps = 8, loadBasis = LoadBasis.BODYWEIGHT_WEIGHTED.key, bwFactor = 1.0)
        val assistedPullup = mkSet(exTitle = "Pull-Up (Assisted)", weightLb = 40.0, reps = 10, loadBasis = LoadBasis.BODYWEIGHT_ASSISTED.key, bwFactor = 1.0)
        val pushup = mkSet(exTitle = "Push-Up", weightLb = null, reps = 20, loadBasis = LoadBasis.BODYWEIGHT_ONLY.key, bwFactor = 0.65)
        val crunch = mkSet(exTitle = "Crunch", weightLb = null, reps = 20, loadBasis = LoadBasis.BODYWEIGHT_ONLY.key, bwFactor = 0.0)
        val incomplete = mkSet(exTitle = "Bench Press", weightLb = 225.0, reps = 5, loadBasis = LoadBasis.TOTAL_LOAD.key, isCompleted = false)

        assertEquals(1800.0, TrainingAnalyticsEngine.computeSetVolumeLb(bwPullup, bw, ZoneOffset.UTC), 0.5)
        assertEquals(1640.0, TrainingAnalyticsEngine.computeSetVolumeLb(weightedPullup, bw, ZoneOffset.UTC), 0.5)
        assertEquals(1400.0, TrainingAnalyticsEngine.computeSetVolumeLb(assistedPullup, bw, ZoneOffset.UTC), 0.5)
        assertEquals(2340.0, TrainingAnalyticsEngine.computeSetVolumeLb(pushup, bw, ZoneOffset.UTC), 0.5)
        assertEquals(0.0, TrainingAnalyticsEngine.computeSetVolumeLb(crunch, bw, ZoneOffset.UTC), 0.01)
        assertEquals(0.0, TrainingAnalyticsEngine.computeSetVolumeLb(incomplete, bw, ZoneOffset.UTC), 0.01)
    }

    @Test
    fun `legacy Hevy unweighted bodyweight sets and hanging leg or oblique raises count 0 lb volume`() {
        val bw = listOf(
            BodyMeasurementEntity(date = "2026-12-20", weightKg = 180.0 * TrainingConfig.KG_PER_LB, weightLb = 180.0)
        )
        val legacyPullup = mkSet(
            exTitle = "Pull Up",
            exType = "bodyweight_reps",
            weightLb = null,
            reps = 10,
            loadBasis = LoadBasis.LEGACY_HEVY.key
        )
        // Hevy's API classifies Hanging Leg Raise / Hanging Oblique Raise as bodyweight_weighted
        val legacyHangingLegRaise = mkSet(
            exTitle = "Hanging Leg Raise",
            exType = "bodyweight_weighted",
            weightLb = null,
            reps = 15,
            loadBasis = LoadBasis.LEGACY_HEVY.key
        )
        val legacyHangingObliqueRaise = mkSet(
            exTitle = "Hanging Oblique Raise",
            exType = "bodyweight_weighted",
            weightLb = null,
            reps = 12,
            loadBasis = LoadBasis.LEGACY_HEVY.key
        )
        val legacyWeightedLegRaise = mkSet(
            exTitle = "Hanging Leg Raise",
            exType = "bodyweight_weighted",
            weightLb = 10.0,
            reps = 10,
            loadBasis = LoadBasis.LEGACY_HEVY.key
        )
        val repsOnlySet = mkSet(
            exTitle = "Hanging Oblique Raise",
            weightLb = null,
            reps = 14,
            loadBasis = LoadBasis.REPS_ONLY.key,
            bwFactor = 0.0
        )

        assertEquals(0.0, TrainingAnalyticsEngine.computeSetVolumeLb(legacyPullup, bw, ZoneOffset.UTC), 0.01)
        assertEquals(0.0, TrainingAnalyticsEngine.computeSetVolumeLb(legacyHangingLegRaise, bw, ZoneOffset.UTC), 0.01)
        assertEquals(0.0, TrainingAnalyticsEngine.computeSetVolumeLb(legacyHangingObliqueRaise, bw, ZoneOffset.UTC), 0.01)
        // Adding a 10 lb DB between feet counts only the 10 lb external load (10 * 10 = 100 lb), not full 180 lb BW
        assertEquals(100.0, TrainingAnalyticsEngine.computeSetVolumeLb(legacyWeightedLegRaise, bw, ZoneOffset.UTC), 0.5)
        assertEquals(0.0, TrainingAnalyticsEngine.computeSetVolumeLb(repsOnlySet, bw, ZoneOffset.UTC), 0.01)

        // Legacy classifier maps Hanging Oblique Raise to REPS_ONLY (0 lb volume)
        val classified = ExerciseCatalogClassifier.classifyLegacyTemplate(
            ExerciseTemplateEntity(
                id = "hevy_oblique",
                title = "Hanging Oblique Raise",
                type = "bodyweight_weighted",
                primaryMuscleGroup = "abdominals",
                equipment = "none",
                isCustom = true
            )
        )
        assertEquals(LoadBasis.REPS_ONLY.key, classified.loadBasis)
        assertEquals(0.0, classified.bodyweightFactor, 0.01)
    }

    @Test
    fun `Tonal and Gym Cable exercises with identical title track PRs and history completely separately`() {
        val tonalCurl = ExerciseTemplateEntity(
            id = "seed_tonal_rope_curl",
            title = "Bicep Curl",
            type = "weight_reps",
            primaryMuscleGroup = "biceps",
            equipment = ExerciseEquipment.TONAL.key,
            tonalAttachment = TonalAttachment.ROPE.key,
            isCustom = false,
            loadBasis = LoadBasis.TOTAL_LOAD.key,
            source = ExerciseSource.SEED
        )
        val gymCableCurl = ExerciseTemplateEntity(
            id = "seed_cable_bicep_curl",
            title = "Bicep Curl",
            type = "weight_reps",
            primaryMuscleGroup = "biceps",
            equipment = ExerciseEquipment.CABLE.key,
            isCustom = false,
            loadBasis = LoadBasis.TOTAL_LOAD.key,
            source = ExerciseSource.SEED
        )

        val sets = listOf(
            mkSet(workoutId = "w1", exTitle = "Bicep Curl", templateId = tonalCurl.id, weightLb = 35.0, reps = 10),
            mkSet(workoutId = "w2", exTitle = "Bicep Curl", templateId = gymCableCurl.id, weightLb = 60.0, reps = 10)
        )

        val tonalDetail = TrainingAnalyticsEngine.computeExerciseDetail(tonalCurl, sets, emptyList(), ZoneOffset.UTC)
        val cableDetail = TrainingAnalyticsEngine.computeExerciseDetail(gymCableCurl, sets, emptyList(), ZoneOffset.UTC)

        assertEquals(1, tonalDetail.sessions.size)
        assertEquals(35.0, tonalDetail.prSummary.heaviestWeightLb!!, 0.1)
        assertEquals("Tonal · Rope", tonalCurl.equipmentBadgeLabel())

        assertEquals(1, cableDetail.sessions.size)
        assertEquals(60.0, cableDetail.prSummary.heaviestWeightLb!!, 0.1)
        assertEquals("Cable", gymCableCurl.equipmentBadgeLabel())
    }

    @Test
    fun `PR detector catches new max weight, e1RM, set volume, session volume, and ignores warmups`() {
        val bench = ExerciseTemplateEntity(
            id = "seed_bb_bench_press",
            title = "Bench Press",
            type = "weight_reps",
            primaryMuscleGroup = "chest",
            equipment = ExerciseEquipment.BARBELL.key,
            isCustom = false,
            loadBasis = LoadBasis.TOTAL_LOAD.key,
            source = ExerciseSource.SEED
        )
        val history = listOf(
            mkSet(workoutId = "w1", exTitle = "Bench Press", templateId = bench.id, setIdx = 0, weightLb = 200.0, reps = 5),
            mkSet(workoutId = "w1", exTitle = "Bench Press", templateId = bench.id, setIdx = 1, weightLb = 200.0, reps = 5)
        )
        val priorPrs = TrainingAnalyticsEngine.computeExercisePrSummary(bench, history, emptyList(), ZoneOffset.UTC)
        assertEquals(200.0, priorPrs.heaviestWeightLb!!, 0.1)
        assertEquals(233, priorPrs.bestE1rmLb) // 200 * (1 + 5/30) = 233.33
        assertEquals(1000L, priorPrs.bestSetVolumeLb)
        assertEquals(2000L, priorPrs.bestSessionVolumeLb)

        val warmup = mkSet(workoutId = "w2", exTitle = "Bench Press", templateId = bench.id, setType = "warmup", weightLb = 250.0, reps = 5)
        assertTrue(TrainingAnalyticsEngine.detectNewPrsForSet(priorPrs, warmup, 2500L, emptyList(), true, ZoneOffset.UTC).isEmpty())

        val newPrSet = mkSet(workoutId = "w2", exTitle = "Bench Press", templateId = bench.id, setType = "normal", weightLb = 210.0, reps = 6)
        val beaten = TrainingAnalyticsEngine.detectNewPrsForSet(priorPrs, newPrSet, 2400L, emptyList(), true, ZoneOffset.UTC)
        assertTrue(PrCategory.HEAVIEST_WEIGHT in beaten)
        assertTrue(PrCategory.BEST_E1RM in beaten)
        assertTrue(PrCategory.BEST_SET_VOLUME in beaten)
        assertTrue(PrCategory.BEST_SESSION_VOLUME in beaten)
        assertTrue(PrCategory.BEST_REPS in beaten)
    }

    @Test
    fun `legacy Hevy classifier infers Tonal, Trap Bar 56 lb, Dumbbells, and Bodyweight while preserving IDs`() {
        val tonalSingle = ExerciseCatalogClassifier.classifyLegacyTemplate(
            ExerciseTemplateEntity(
                id = "hevy_1",
                title = "Single Arm Rope Curl - Tonal",
                type = "weight_reps",
                primaryMuscleGroup = "biceps",
                equipment = "other",
                isCustom = true
            )
        )
        assertEquals("hevy_1", tonalSingle.id)
        assertEquals("Single Arm Rope Curl - Tonal", tonalSingle.title)
        assertEquals(ExerciseEquipment.TONAL.key, tonalSingle.equipment)
        assertEquals(TonalAttachment.ROPE.key, tonalSingle.tonalAttachment)
        assertEquals(LoadBasis.UNILATERAL_SINGLE_SIDE.key, tonalSingle.loadBasis)

        val trapBar = ExerciseCatalogClassifier.classifyLegacyTemplate(
            ExerciseTemplateEntity(
                id = "hevy_2",
                title = "Deadlift (Trap bar)",
                type = "weight_reps",
                primaryMuscleGroup = "quadriceps",
                equipment = "barbell",
                isCustom = false
            )
        )
        assertEquals(ExerciseEquipment.TRAP_BAR.key, trapBar.equipment)
        assertEquals(56.0, trapBar.implementWeightLb!!, 0.01)
        assertEquals(LoadBasis.TOTAL_LOAD.key, trapBar.loadBasis)

        val dbCurl = ExerciseCatalogClassifier.classifyLegacyTemplate(
            ExerciseTemplateEntity(
                id = "hevy_3",
                title = "Bicep Curl (Dumbbell)",
                type = "weight_reps",
                primaryMuscleGroup = "biceps",
                equipment = "dumbbell",
                isCustom = false
            )
        )
        assertEquals(ExerciseEquipment.DUMBBELL.key, dbCurl.equipment)
        assertEquals(LoadBasis.PER_HAND_BILATERAL.key, dbCurl.loadBasis)
    }

    @Test
    fun `cloneForEquipment creates independent template with clean title and auto loadBasis`() {
        val gymCable = ExerciseTemplateEntity(
            id = "seed_cable_lat_pulldown",
            title = "Lat Pulldown (Cable)",
            type = "weight_reps",
            primaryMuscleGroup = "lats",
            equipment = ExerciseEquipment.CABLE.key,
            isCustom = false,
            loadBasis = LoadBasis.TOTAL_LOAD.key,
            defaultRestSeconds = 120,
            source = ExerciseSource.SEED
        )

        val tonalHandles = ExerciseCatalogClassifier.cloneForEquipment(
            source = gymCable,
            newEquipment = ExerciseEquipment.TONAL,
            newTonalAttachment = TonalAttachment.HANDLES
        )

        assertNotEquals(gymCable.id, tonalHandles.id)
        assertEquals("Lat Pulldown", tonalHandles.title)
        assertEquals(ExerciseEquipment.TONAL.key, tonalHandles.equipment)
        assertEquals(TonalAttachment.HANDLES.key, tonalHandles.tonalAttachment)
        assertEquals(LoadBasis.PER_HAND_BILATERAL.key, tonalHandles.loadBasis)
        assertEquals(120, tonalHandles.defaultRestSeconds)
        assertEquals(ExerciseSource.LOCAL, tonalHandles.source)
    }

    @Test
    fun `bundled seed_exercises json parses cleanly with unique IDs and covers all equipment worlds`() {
        val assetFile = listOf(
            File("src/main/assets/seed_exercises.json"),
            File("app/src/main/assets/seed_exercises.json")
        ).firstOrNull { it.exists() }
        assertNotNull("Expected seed_exercises.json in assets", assetFile)

        val dtos = Json { ignoreUnknownKeys = true }
            .decodeFromString<List<SeedExerciseDto>>(assetFile!!.readText())
        assertTrue("Expected at least 100 curated exercises, got ${dtos.size}", dtos.size >= 100)
        assertEquals("Seed exercise IDs must be unique", dtos.size, dtos.map { it.id }.toSet().size)

        val entities = dtos.map { ExerciseCatalogClassifier.seedDtoToEntity(it) }
        assertTrue(entities.any { it.equipment == ExerciseEquipment.TONAL.key && it.tonalAttachment == TonalAttachment.HANDLES.key })
        assertTrue(entities.any { it.equipment == ExerciseEquipment.TONAL.key && it.tonalAttachment == TonalAttachment.SMART_BAR.key })
        assertTrue(entities.any { it.equipment == ExerciseEquipment.TONAL.key && it.tonalAttachment == TonalAttachment.ROPE.key })
        assertTrue(entities.any { it.equipment == ExerciseEquipment.TONAL.key && it.loadBasis == LoadBasis.UNILATERAL_SINGLE_SIDE.key })
        assertTrue(entities.any { it.equipment == ExerciseEquipment.DUMBBELL.key && it.loadBasis == LoadBasis.PER_HAND_BILATERAL.key })
        assertTrue(entities.any { it.equipment == ExerciseEquipment.TRAP_BAR.key && it.implementWeightLb == 56.0 })
        assertTrue(entities.any { it.loadBasis == LoadBasis.BODYWEIGHT_ONLY.key && it.bodyweightFactor == 1.0 })
        assertTrue(entities.any { it.loadBasis == LoadBasis.BODYWEIGHT_WEIGHTED.key && it.bodyweightFactor == 1.0 })
        assertTrue(entities.any { it.equipment == ExerciseEquipment.CABLE.key })
    }

    @Test
    fun `mergeBodyweights merges local and Health Connect weights with local priority on same date`() {
        val local = listOf(
            BodyMeasurementEntity(date = "2026-12-20", weightKg = 82.0, weightLb = 180.8, source = ExerciseSource.LOCAL),
            BodyMeasurementEntity(date = "2026-12-25", weightKg = 82.5, weightLb = 181.9, source = ExerciseSource.HEVY)
        )
        val hc = listOf(
            HealthConnectDailyEntity(date = "2026-12-20", weightKg = 81.0, weightLb = 178.6),
            HealthConnectDailyEntity(date = "2026-12-27", weightKg = 83.0, weightLb = 183.0)
        )
        val merged = TrainingAnalyticsEngine.mergeBodyweights(local, hc)
        assertEquals(3, merged.size)
        assertEquals(180.8, merged[0].weightLb, 0.01) // Local wins over HC on 2026-12-20
        assertEquals(181.9, merged[1].weightLb, 0.01)
        assertEquals(183.0, merged[2].weightLb, 0.01) // HC adds 2026-12-27
    }

    @Test
    fun `v5 legacy backup JSON restores cleanly into v6 entities with safe defaults`() {
        val legacyV5Json = """
            {
              "formatVersion": 1,
              "dbSchemaVersion": 5,
              "appVersionName": "1.0.8",
              "appVersionCode": 9,
              "exportedAtEpochMs": 1766500000000,
              "database": {
                "workouts": [{
                  "id": "hevy_w1",
                  "title": "Saturday Lift",
                  "startTimeIso": "2026-12-20T15:00:00Z",
                  "endTimeIso": "2026-12-20T16:00:00Z",
                  "startEpochMs": 1766242800000,
                  "endEpochMs": 1766246400000
                }],
                "workoutSets": [{
                  "id": "hevy_w1_0_0",
                  "workoutId": "hevy_w1",
                  "workoutTitle": "Saturday Lift",
                  "startTimeIso": "2026-12-20T15:00:00Z",
                  "endTimeIso": "2026-12-20T16:00:00Z",
                  "startEpochMs": 1766242800000,
                  "endEpochMs": 1766246400000,
                  "exerciseIndex": 0,
                  "exerciseTitle": "Bench Press (Barbell)",
                  "setIndex": 0,
                  "setType": "normal",
                  "weightKg": 100.0,
                  "reps": 5
                }],
                "exerciseTemplates": [{
                  "id": "tpl_1",
                  "title": "Bench Press (Barbell)",
                  "type": "weight_reps",
                  "primaryMuscleGroup": "chest",
                  "equipment": "barbell",
                  "isCustom": false
                }],
                "bodyMeasurements": [{
                  "date": "2026-12-20",
                  "weightKg": 82.0,
                  "weightLb": 180.8
                }]
              }
            }
        """.trimIndent()

        val env = BackupCodec.readEnvelope(ByteArrayInputStream(legacyV5Json.toByteArray(StandardCharsets.UTF_8)))
        assertEquals(5, env.dbSchemaVersion)
        val w = env.database.workouts.single()
        assertEquals("HEVY", w.source)
        assertFalse(w.isInProgress)
        val s = env.database.workoutSets.single()
        assertEquals(LoadBasis.LEGACY_HEVY.key, s.loadBasis)
        assertTrue(s.isCompleted)
        val t = env.database.exerciseTemplates.single()
        assertEquals(ExerciseSource.HEVY, t.source)
        assertEquals(90, t.defaultRestSeconds)
    }
}
