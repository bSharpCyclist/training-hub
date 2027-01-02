package com.traininghub.app

import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.StravaLiftHrEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.RoutineExerciseDraft
import com.traininghub.app.domain.model.RoutineSetDraft
import com.traininghub.app.domain.model.toHevyPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class TrainingAnalyticsEngineTest {

    private fun mkSet(
        workoutId: String = "sat-dec12",
        title: String = "Trap Bar & Incline",
        startIso: String = "2026-12-12T14:03:11Z",
        endIso: String = "2026-12-12T15:29:22Z",
        exIdx: Int = 0,
        exTitle: String,
        exType: String = "weight_reps",
        setIdx: Int = 0,
        setType: String = "normal",
        kg: Double? = null,
        reps: Int? = null
    ): WorkoutSetEntity {
        val sMs = Instant.parse(startIso).toEpochMilli()
        val eMs = Instant.parse(endIso).toEpochMilli()
        return WorkoutSetEntity(
            id = "${workoutId}_${exIdx}_${setIdx}",
            workoutId = workoutId,
            workoutTitle = title,
            startTimeIso = startIso,
            endTimeIso = endIso,
            startEpochMs = sMs,
            endEpochMs = eMs,
            exerciseIndex = exIdx,
            exerciseTitle = exTitle,
            exerciseTemplateId = "tpl_$exIdx",
            exerciseType = exType,
            exerciseNotes = null,
            setIndex = setIdx,
            setType = setType,
            weightKg = kg,
            reps = reps,
            rpe = null,
            durationSeconds = null,
            distanceMeters = null
        )
    }

    @Test
    fun `saturday Dec 12 workout volume matches Hevy exact 19778 lb with 180_4 lb bodyweight`() {
        val sets = buildList {
            fun addEx(idx: Int, name: String, type: String, raw: List<Triple<String, Double, Int>>) {
                raw.forEachIndexed { sIdx, (st, kg, reps) ->
                    add(mkSet(exIdx = idx, exTitle = name, exType = type, setIdx = sIdx, setType = st, kg = kg, reps = reps))
                }
            }
            addEx(0, "Deadlift (Trap bar)", "weight_reps", listOf(
                Triple("warmup", 48.080848400177814, 6),
                Triple("warmup", 88.90421024938539, 6),
                Triple("normal", 111.58385572116738, 5),
                Triple("normal", 129.72757209859296, 5)
            ))
            addEx(1, "Incline Bench Press (Barbell)", "weight_reps", listOf(
                Triple("warmup", 52.16318458509857, 6),
                Triple("warmup", 65.77097186816776, 3),
                Triple("normal", 79.37875915123695, 6),
                Triple("normal", 79.37875915123695, 6),
                Triple("normal", 70.30690096252415, 10)
            ))
            addEx(2, "Landmine Row", "weight_reps", listOf(
                Triple("warmup", 20.41168092460379, 10),
                Triple("normal", 40.82336184920758, 10),
                Triple("normal", 45.35929094356398, 8)
            ))
            addEx(3, "Chest Dip (Weighted)", "bodyweight_weighted", listOf(
                Triple("normal", 11.339822735890994, 10),
                Triple("normal", 13.607787283069193, 8)
            ))
            addEx(4, "Belt Squat", "weight_reps", listOf(
                Triple("warmup", 54.43114913227677, 6),
                Triple("normal", 79.83235206067259, 8),
                Triple("normal", 79.83235206067259, 8)
            ))
            addEx(5, "Lateral Raise", "weight_reps", listOf(
                Triple("normal", 16.32934473968303, 16),
                Triple("normal", 17.23653055855431, 14)
            ))
        }

        val bw = listOf(
            BodyMeasurementEntity(date = "2026-09-23", weightKg = 81.828, weightLb = 180.4)
        )

        val log = TrainingAnalyticsEngine.computeWorkoutLog(sets, bw, emptyList(), ZoneOffset.UTC)
        assertEquals(1, log.size)
        // Claude's verified Hevy figure was 19,778 lb
        assertEquals(19778L, log.first().volumeLb)
    }

    @Test
    fun `bodyweight uses latest weigh-in on or before workout date without changing past history`() {
        val bw = listOf(
            BodyMeasurementEntity(date = "2026-09-23", weightKg = 81.6466, weightLb = 180.0),
            BodyMeasurementEntity(date = "2026-12-20", weightKg = 86.1825, weightLb = 190.0)
        )
        val oldDip = mkSet(
            workoutId = "w1",
            startIso = "2026-12-12T15:00:00Z",
            endIso = "2026-12-12T16:00:00Z",
            exTitle = "Chest Dip (Weighted)",
            exType = "bodyweight_weighted",
            kg = 10.0 * TrainingConfig.KG_PER_LB,
            reps = 10
        )
        val newDip = mkSet(
            workoutId = "w2",
            startIso = "2026-12-22T15:00:00Z",
            endIso = "2026-12-22T16:00:00Z",
            exTitle = "Chest Dip (Weighted)",
            exType = "bodyweight_weighted",
            kg = 10.0 * TrainingConfig.KG_PER_LB,
            reps = 10
        )

        val oldVol = TrainingAnalyticsEngine.computeSetVolumeLb(oldDip, bw, ZoneOffset.UTC)
        val newVol = TrainingAnalyticsEngine.computeSetVolumeLb(newDip, bw, ZoneOffset.UTC)
        assertEquals(1900.0, oldVol, 0.5) // (180 + 10) * 10
        assertEquals(2000.0, newVol, 0.5) // (190 + 10) * 10
    }

    @Test
    fun `e1RM counts singles as exact weight and excludes warmups and sets over 10 reps`() {
        val sets = listOf(
            mkSet(setIdx = 0, exTitle = "Bench Press (Barbell)", setType = "warmup", kg = 120.0 * TrainingConfig.KG_PER_LB, reps = 10),
            mkSet(setIdx = 1, exTitle = "Bench Press (Barbell)", setType = "normal", kg = 250.0 * TrainingConfig.KG_PER_LB, reps = 1),
            mkSet(setIdx = 2, exTitle = "Bench Press (Barbell)", setType = "normal", kg = 185.0 * TrainingConfig.KG_PER_LB, reps = 9),
            mkSet(setIdx = 3, exTitle = "Bench Press (Barbell)", setType = "normal", kg = 200.0 * TrainingConfig.KG_PER_LB, reps = 12) // excluded (>10)
        )
        val points = TrainingAnalyticsEngine.computeMainLifts(sets)
        assertEquals(1, points.size)
        // 250x1 = 250 e1RM vs 185*(1+9/30) = 240.5 -> single wins at exact 250 lb
        assertEquals(250, points.first().e1rmLb)
        assertEquals(250, points.first().topWeightLb)
        assertEquals(1, points.first().topReps)
    }

    @Test
    fun `sprint detector finds 8 intervals with 2s dip tolerance and computes per-sprint metrics`() {
        val times = mutableListOf<Int>()
        val watts = mutableListOf<Int>()
        val cadences = mutableListOf<Int>()
        val hrs = mutableListOf<Int>()
        var t = 0
        fun push(n: Int, w: Int, c: Int, hr: Int) {
            repeat(n) {
                times += t++
                watts += w
                cadences += c
                hrs += hr
            }
        }
        // 120s warmup at 130W / 55 rpm
        push(120, 130, 55, 120)
        // 8 sprints of 20s (400W / 81 rpm) + 60s rest (130W / 55 rpm), with a 1s dip inside sprint 3
        for (k in 0 until 8) {
            if (k == 2) {
                push(10, 410, 81, 165)
                push(1, 150, 75, 166) // 1s dip tolerated
                push(9, 410, 81, 168)
            } else {
                push(20, 400 + k * 5, if (k == 7) 77 else 81, 160 + k * 2)
            }
            push(60, 130, 55, 138)
        }

        val summary = TrainingAnalyticsEngine.detectRideSprints(
            rideId = "r1",
            startLocalIso = "2026-12-08T08:00:00",
            startEpochMs = 1_765_180_800_000L,
            times = times,
            watts = watts,
            cadences = cadences,
            heartRates = hrs
        )
        assertNotNull(summary)
        assertEquals(8, summary!!.sprintsCount)
        assertEquals(8, summary.sprints.size)
        assertEquals(81, summary.sprints[0].avgRpm)
        assertEquals(77, summary.sprints[7].avgRpm)
        assertTrue(summary.sprintWatts!! >= 400)
        assertNotNull(summary.sprints[7].maxHr)
    }

    @Test
    fun `workout log matches Strava lifting HR within 2 minutes`() {
        val startIso = "2026-12-12T14:03:11Z"
        val startMs = Instant.parse(startIso).toEpochMilli()
        val sets = listOf(
            mkSet(startIso = startIso, exTitle = "Squat (Barbell)", kg = 100.0, reps = 5)
        )
        val hr = listOf(
            StravaLiftHrEntity(
                activityId = "a1",
                name = "Trap Bar & Incline",
                startLocalIso = "2026-12-12T06:03:45",
                startEpochMs = startMs + 34_000L, // 34 seconds after Hevy start
                avgHr = 109.2,
                maxHr = 160.0,
                sufferScore = 17.0,
                isHevyTagged = true
            )
        )
        val log = TrainingAnalyticsEngine.computeWorkoutLog(sets, emptyList(), hr, ZoneOffset.UTC)
        assertEquals(109, log.first().avgHr)
        assertEquals(160, log.first().maxHr)
    }

    @Test
    fun `routine serializer enforces Hevy rep_range consistency when any set has a range`() {
        val draft = RoutineDraft(
            title = "Saturday Upper/Lower",
            folderId = 12,
            exercises = listOf(
                RoutineExerciseDraft(
                    exerciseTemplateId = "EX_INCLINE",
                    title = "Incline Bench Press (Barbell)",
                    restSeconds = 120,
                    useRepRanges = true,
                    sets = listOf(
                        RoutineSetDraft(type = "warmup", weightLb = 115.0, reps = 6),
                        RoutineSetDraft(type = "normal", weightLb = 175.0, reps = 6),
                        RoutineSetDraft(type = "normal", weightLb = 155.0, repRangeStart = 10, repRangeEnd = 12)
                    )
                )
            )
        )

        val payload = draft.toHevyPayload()
        val sets = payload.exercises.first().sets
        // Fixed sets become rep_range {start: 6, end: 6} with reps=null so Hevy shows no blank boxes
        assertNull(sets[0].reps)
        assertEquals(6, sets[0].repRange?.start)
        assertEquals(6, sets[0].repRange?.end)
        assertEquals(10, sets[2].repRange?.start)
        assertEquals(12, sets[2].repRange?.end)
        // Weight converted to kg accurately (175 lb ~= 79.3787 kg)
        assertEquals(79.3787, sets[1].weightKg!!, 0.01)
    }

    @Test
    fun `recovery workouts and recovery sets count in volume and frequency but are excluded from e1RM and PRs`() {
        val benchTemplate = com.traininghub.app.data.local.ExerciseTemplateEntity(
            id = "tpl_0",
            title = "Bench Press (Barbell)",
            type = "weight_reps",
            primaryMuscleGroup = "chest",
            equipment = "barbell",
            isCustom = false,
            loadBasis = "TOTAL_LOAD"
        )
        val tracked = listOf(
            com.traininghub.app.domain.model.TrackedMainLift(
                templateId = "tpl_0",
                exerciseTitle = "Bench Press (Barbell)",
                displayLabel = "Bench"
            )
        )
        val normalSet = mkSet(
            workoutId = "wk_norm",
            title = "Heavy Push",
            startIso = "2026-12-10T15:00:00Z",
            endIso = "2026-12-10T16:00:00Z",
            exIdx = 0,
            exTitle = "Bench Press (Barbell)",
            setIdx = 0,
            setType = "normal",
            kg = 225.0 * TrainingConfig.KG_PER_LB,
            reps = 5
        )
        val standaloneRecSet = mkSet(
            workoutId = "wk_norm",
            title = "Heavy Push",
            startIso = "2026-12-10T15:00:00Z",
            endIso = "2026-12-10T16:00:00Z",
            exIdx = 0,
            exTitle = "Bench Press (Barbell)",
            setIdx = 1,
            setType = "recovery",
            kg = 135.0 * TrainingConfig.KG_PER_LB,
            reps = 10
        )
        val recoveryWorkoutSet = mkSet(
            workoutId = "wk_rec",
            title = "Deload Bench",
            startIso = "2026-12-15T15:00:00Z",
            endIso = "2026-12-15T15:40:00Z",
            exIdx = 0,
            exTitle = "Bench Press (Barbell)",
            setIdx = 0,
            setType = "normal", // flagged at workout level
            kg = 115.0 * TrainingConfig.KG_PER_LB,
            reps = 8
        )
        val recoveryWorkout = com.traininghub.app.data.local.WorkoutEntity(
            id = "wk_rec",
            title = "Deload Bench",
            description = null,
            startTimeIso = "2026-12-15T15:00:00Z",
            endTimeIso = "2026-12-15T15:40:00Z",
            startEpochMs = Instant.parse("2026-12-15T15:00:00Z").toEpochMilli(),
            endEpochMs = Instant.parse("2026-12-15T15:40:00Z").toEpochMilli(),
            updatedAtIso = null,
            source = "LOCAL",
            isRecovery = true
        )
        val allSets = listOf(normalSet, standaloneRecSet, recoveryWorkoutSet)
        val recoveryIds = setOf("wk_rec")

        // Volume counts all three sets
        val expectedNormVol = 225.0 * 5.0
        val expectedStandaloneVol = 135.0 * 10.0
        val expectedRecWorkoutVol = 115.0 * 8.0
        assertEquals(expectedStandaloneVol, TrainingAnalyticsEngine.computeSetVolumeLb(standaloneRecSet, emptyList(), ZoneOffset.UTC), 1.0)
        assertEquals(expectedRecWorkoutVol, TrainingAnalyticsEngine.computeSetVolumeLb(recoveryWorkoutSet, emptyList(), ZoneOffset.UTC), 1.0)

        // e1RM returns null for standalone recovery set and recovery workout set
        assertNotNull(TrainingAnalyticsEngine.computeSetE1rmLb(normalSet, emptyList(), ZoneOffset.UTC))
        assertNull(TrainingAnalyticsEngine.computeSetE1rmLb(standaloneRecSet, emptyList(), ZoneOffset.UTC))
        assertNull(TrainingAnalyticsEngine.computeSetE1rmLb(recoveryWorkoutSet, emptyList(), ZoneOffset.UTC, isRecoveryWorkout = true))

        // Weekly stats, KPIs, and WorkoutLog include recovery sessions & volume
        val nowMs = Instant.parse("2026-12-16T15:00:00Z").toEpochMilli()
        val kpis = TrainingAnalyticsEngine.computeKpis(allSets, emptyList(), emptyList(), nowMs)
        assertEquals(2, kpis.workouts28d)
        assertEquals(0.8, kpis.workingSetsPerWeek, 0.01)

        val weekly = TrainingAnalyticsEngine.computeWeeklyStats(allSets, emptyList(), emptyList(), nowMs, ZoneOffset.UTC)
        assertEquals(2, weekly.sumOf { it.liftingSessions })
        assertEquals(3, weekly.sumOf { it.workingSets })
        assertTrue(weekly.sumOf { it.volumeLb } >= (expectedNormVol + expectedStandaloneVol + expectedRecWorkoutVol - 5.0).toLong())

        val workoutLog = TrainingAnalyticsEngine.computeWorkoutLog(
            sets = allSets,
            sortedBodyweights = emptyList(),
            liftHr = emptyList(),
            zoneId = ZoneOffset.UTC,
            workouts = listOf(recoveryWorkout)
        )
        val recRow = workoutLog.first { it.workoutId == "wk_rec" }
        assertTrue(recRow.isRecovery)
        assertEquals(expectedRecWorkoutVol.toLong(), recRow.volumeLb)

        // Main Lift Progress excludes recovery workout so Latest does not falsely drop
        val liftPoints = TrainingAnalyticsEngine.computeMainLifts(
            sets = allSets,
            sortedBodyweights = emptyList(),
            trackedLifts = tracked,
            exerciseTemplates = listOf(benchTemplate),
            zoneId = ZoneOffset.UTC,
            recoveryWorkoutIds = recoveryIds
        )
        assertEquals(1, liftPoints.size)
        val summaries = TrainingAnalyticsEngine.computeMainLiftSummaries(liftPoints, listOf("Bench"))
        assertEquals(1, summaries.single().sessions)
        assertEquals(263, summaries.single().latestE1rmLb)

        // ExerciseDetail keeps recovery session volume & isRecovery=true, omits from e1rmHistory
        val detail = TrainingAnalyticsEngine.computeExerciseDetail(
            template = benchTemplate,
            allSets = allSets,
            sortedBodyweights = emptyList(),
            zoneId = ZoneOffset.UTC,
            recoveryWorkoutIds = recoveryIds
        )
        assertEquals(1, detail.e1rmHistory.size)
        val recSession = detail.sessions.first { it.workoutId == "wk_rec" }
        assertTrue(recSession.isRecovery)
        assertNull(recSession.bestE1rmLb)
        assertEquals(expectedRecWorkoutVol.toLong(), recSession.totalVolumeLb)

        // PR summary tracks totalSessions for library usage, excludes recovery from PRs/working sets
        val prSummary = TrainingAnalyticsEngine.computeExercisePrSummary(
            template = benchTemplate,
            allSets = allSets,
            sortedBodyweights = emptyList(),
            zoneId = ZoneOffset.UTC,
            recoveryWorkoutIds = recoveryIds
        )
        assertEquals(2, prSummary.totalSessions)
        assertEquals(1, prSummary.totalWorkingSets)
        assertEquals(263, prSummary.bestE1rmLb)

        // detectNewPrsForSet returns empty set for recovery set and recovery workout
        assertTrue(
            TrainingAnalyticsEngine.detectNewPrsForSet(
                previousPrs = prSummary,
                candidateSet = standaloneRecSet.copy(weightKg = 315.0 * TrainingConfig.KG_PER_LB, reps = 10),
                currentSessionVolumeLb = 10_000L,
                sortedBodyweights = emptyList(),
                zoneId = ZoneOffset.UTC
            ).isEmpty()
        )
        assertTrue(
            TrainingAnalyticsEngine.detectNewPrsForSet(
                previousPrs = prSummary,
                candidateSet = normalSet.copy(weightKg = 315.0 * TrainingConfig.KG_PER_LB, reps = 10),
                currentSessionVolumeLb = 10_000L,
                sortedBodyweights = emptyList(),
                zoneId = ZoneOffset.UTC,
                isRecoveryWorkout = true
            ).isEmpty()
        )
    }
}
