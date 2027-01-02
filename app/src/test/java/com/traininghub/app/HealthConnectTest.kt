package com.traininghub.app

import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.SleepSessionRecord
import com.traininghub.app.data.healthconnect.HealthConnectMapper
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.HealthConnectExportEntity
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.HrDataSource
import com.traininghub.app.domain.model.HrStreamPoint
import com.traininghub.app.domain.model.RideDetailData
import com.traininghub.app.domain.model.RideStreamPoint
import com.traininghub.app.domain.model.RideSummaryRow
import com.traininghub.app.domain.model.WorkoutExerciseDetail
import com.traininghub.app.domain.model.WorkoutHrDetail
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.domain.model.WorkoutSetDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class HealthConnectTest {

    @Test
    fun `summarizeSleepStages aggregates deep rem light and excludes awake from total sleep`() {
        val start = Instant.parse("2026-12-26T06:00:00Z")
        val end = Instant.parse("2026-12-26T14:00:00Z") // 8h in bed
        val stages = listOf(
            SleepSessionRecord.Stage(start, start.plusSeconds(90 * 60), SleepSessionRecord.STAGE_TYPE_DEEP),
            SleepSessionRecord.Stage(start.plusSeconds(90 * 60), start.plusSeconds(180 * 60), SleepSessionRecord.STAGE_TYPE_REM),
            SleepSessionRecord.Stage(start.plusSeconds(180 * 60), start.plusSeconds(430 * 60), SleepSessionRecord.STAGE_TYPE_LIGHT),
            SleepSessionRecord.Stage(start.plusSeconds(430 * 60), end, SleepSessionRecord.STAGE_TYPE_AWAKE)
        )

        val breakdown = HealthConnectMapper.summarizeSleepStages(start, end, stages)
        assertEquals(430, breakdown.totalSleepMin)
        assertEquals(90, breakdown.deepMin)
        assertEquals(90, breakdown.remMin)
        assertEquals(250, breakdown.lightMin)
        assertEquals(50, breakdown.awakeMin)
    }

    @Test
    fun `summarizeSleepStages falls back to session duration when no stages present`() {
        val start = Instant.parse("2026-12-26T06:00:00Z")
        val end = Instant.parse("2026-12-26T13:30:00Z")
        val breakdown = HealthConnectMapper.summarizeSleepStages(start, end, emptyList())
        assertEquals(450, breakdown.totalSleepMin)
        assertNull(breakdown.deepMin)
        assertNull(breakdown.remMin)
    }

    @Test
    fun `buildWorkoutRecords creates deterministic ExerciseSessionRecord and 1Hz HeartRateRecord`() {
        val startMs = Instant.parse("2026-12-27T15:00:00Z").toEpochMilli()
        val hrDetail = WorkoutHrDetail(
            sessionId = "hr-1",
            deviceName = "HRM-Dual:639159",
            startEpochMs = startMs,
            endEpochMs = startMs + 50 * 60_000L,
            avgHr = 128,
            maxHr = 164,
            minHr = 88,
            sampleCount = 3,
            durationSec = 3000,
            peakAtSec = 1200,
            recoveryFloorBpm = 102,
            postPeakDrop1MinBpm = 24,
            maxHrConfigBpm = 180,
            zones = emptyList(),
            points = listOf(
                HrStreamPoint(0, 92),
                HrStreamPoint(600, 140),
                HrStreamPoint(1200, 164)
            )
        )
        val workout = WorkoutLogRow(
            workoutId = "hevy-abc",
            startEpochMs = startMs,
            startIso = "2026-12-27T15:00:00Z",
            title = "Upper Strength",
            minutes = 50,
            workingSets = 12,
            volumeLb = 18450L,
            avgHr = 128,
            maxHr = 164,
            hrSource = HrDataSource.BLE_STRAP,
            hrDetail = hrDetail,
            topSetsSummary = "Bench Press 225×5",
            exercises = listOf(
                WorkoutExerciseDetail(
                    title = "Bench Press (Barbell)",
                    notes = null,
                    sets = listOf(
                        WorkoutSetDetail("warmup", 135.0, 5, null, null),
                        WorkoutSetDetail("normal", 225.0, 5, 8.0, null)
                    )
                )
            )
        )

        val bundle = HealthConnectMapper.buildWorkoutRecords(
            workout = workout,
            zoneId = ZoneOffset.UTC,
            version = 100L
        )

        assertEquals("th_workout_hevy-abc", bundle.clientRecordId)
        assertEquals("th_workout_hevy-abc", bundle.exerciseRecord.metadata.clientRecordId)
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, bundle.exerciseRecord.exerciseType)
        assertEquals("Upper Strength", bundle.exerciseRecord.title)
        val notes = bundle.exerciseRecord.notes.orEmpty()
        assertTrue(notes.contains("18,450 lb"))
        assertTrue(notes.contains("Bench Press (Barbell)"))
        assertTrue(notes.contains("HRM-Dual:639159"))

        assertNotNull(bundle.heartRateRecord)
        assertEquals(3, bundle.hrSampleCount)
        assertEquals("th_workout_hr_hevy-abc", bundle.heartRateRecord!!.metadata.clientRecordId)
        assertEquals(listOf(92L, 140L, 164L), bundle.heartRateRecord!!.samples.map { it.beatsPerMinute })
        assertEquals(2, bundle.toRecords(includeHeartRate = true).size)
        assertEquals(1, bundle.toRecords(includeHeartRate = false).size)
    }

    @Test
    fun `buildRideRecords produces stationary bike session and filters invalid HR samples`() {
        val startMs = Instant.parse("2026-12-27T17:00:00Z").toEpochMilli()
        val detail = RideDetailData(
            ride = RideSummaryRow(
                rideId = "ride-42",
                startLocalIso = "2026-12-27T09:00:00",
                startEpochMs = startMs,
                name = "Air-Bike 20/40s",
                movingMinutes = 20,
                sprints = 10,
                sprintRpm = 83,
                minSprintRpm = 80,
                sprintWatts = 640,
                bestSprintWatts = 710,
                avgWatts = 240,
                avgHr = 148,
                maxHr = 172,
                hasStreams = true
            ),
            thresholdWatts = 200,
            sprints = emptyList(),
            streamPoints = listOf(
                RideStreamPoint(0, 120, 50, 110, false),
                RideStreamPoint(30, 650, 84, 0, true), // invalid 0 bpm filtered out
                RideStreamPoint(60, 680, 85, 165, true)
            )
        )

        val bundle = HealthConnectMapper.buildRideRecords(detail, zoneId = ZoneOffset.UTC, version = 7L)
        assertEquals("th_ride_ride-42", bundle.clientRecordId)
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY, bundle.exerciseRecord.exerciseType)
        assertEquals(2, bundle.hrSampleCount)
        assertTrue(bundle.exerciseRecord.notes.orEmpty().contains("10 sprints"))
    }

    @Test
    fun `buildDashboard computes Health Connect 7d recovery averages, external activities, and shared IDs`() {
        val daily = listOf(
            HealthConnectDailyEntity(
                date = "2026-12-26",
                sleepDurationMin = 420,
                deepSleepMin = 80,
                remSleepMin = 95,
                lightSleepMin = 245,
                awakeSleepMin = 25,
                restingHrBpm = 56,
                hrvRmssdMs = 48.0,
                steps = 9000,
                activeCaloriesKcal = 520,
                totalCaloriesKcal = 2400,
                weightKg = 83.9,
                weightLb = 185.0,
                bodyFatPercent = 15.2,
                updatedAtMs = 1L
            ),
            HealthConnectDailyEntity(
                date = "2026-12-27",
                sleepDurationMin = 480,
                deepSleepMin = 100,
                remSleepMin = 110,
                lightSleepMin = 270,
                awakeSleepMin = 20,
                restingHrBpm = 54,
                hrvRmssdMs = 54.0,
                steps = 11000,
                activeCaloriesKcal = 680,
                totalCaloriesKcal = 2650,
                weightKg = null,
                weightLb = null,
                bodyFatPercent = null,
                updatedAtMs = 2L
            )
        )
        val exercises = listOf(
            HealthConnectExerciseEntity(
                id = "hc-ex-1",
                title = "Morning Walk",
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_WALKING,
                exerciseTypeLabel = "Walking",
                startEpochMs = Instant.parse("2026-12-27T14:00:00Z").toEpochMilli(),
                endEpochMs = Instant.parse("2026-12-27T14:35:00Z").toEpochMilli(),
                durationMin = 35,
                avgHr = 104,
                maxHr = 118,
                activeCaloriesKcal = 180,
                distanceMeters = 3200.0,
                sourcePackage = "com.fitbit.FitbitMobile",
                notes = null
            )
        )
        val exports = listOf(
            HealthConnectExportEntity(
                clientRecordId = "th_workout_w1",
                sourceKind = "workout",
                sourceId = "w1",
                exportedAtMs = 100L,
                hcRecordId = "rec-1",
                hrSampleCount = 1800
            ),
            HealthConnectExportEntity(
                clientRecordId = "th_ride_r1",
                sourceKind = "ride",
                sourceId = "r1",
                exportedAtMs = 101L,
                hcRecordId = "rec-2",
                hrSampleCount = 1200
            )
        )

        val dashboard = TrainingAnalyticsEngine.buildDashboard(
            sets = emptyList(),
            bodyweights = emptyList(),
            rides = emptyList(),
            streams = emptyList(),
            liftHr = emptyList(),
            hcDaily = daily,
            hcExercises = exercises,
            hcExports = exports,
            nowEpochMs = Instant.parse("2026-12-28T12:00:00Z").toEpochMilli(),
            zoneId = java.time.ZoneOffset.UTC
        )

        val hc = dashboard.healthConnect
        assertTrue(hc.hasAnyData)
        assertEquals(480, hc.latestSleepMin)
        assertEquals(450, hc.avg7dSleepMin)
        assertEquals(54, hc.latestRestingHrBpm)
        assertEquals(55, hc.avg7dRestingHrBpm)
        assertEquals(54.0, hc.latestHrvMs!!, 0.01)
        assertEquals(51.0, hc.avg7dHrvMs!!, 0.01)
        assertEquals(11000L, hc.latestSteps)
        assertEquals(10000L, hc.avg7dSteps)
        assertEquals(15.2, hc.latestBodyFatPercent!!, 0.01)
        assertEquals(185.0, dashboard.latestBodyweightLb!!, 0.01)
        assertEquals("2026-12-26", dashboard.latestBodyweightDate)

        assertEquals(1, hc.recentExternalExercises.size)
        assertEquals("Google Health", hc.recentExternalExercises.first().sourceLabel)
        assertTrue("w1" in dashboard.sharedToHealthConnectWorkoutIds)
        assertTrue("r1" in dashboard.sharedToHealthConnectRideIds)
    }
}
