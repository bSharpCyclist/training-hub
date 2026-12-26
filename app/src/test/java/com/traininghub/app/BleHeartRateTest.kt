package com.traininghub.app

import com.traininghub.app.data.ble.HeartRateMeasurementParser
import com.traininghub.app.data.local.HrSessionEntity
import com.traininghub.app.data.local.StravaLiftHrEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.HrDataSource
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class BleHeartRateTest {

    private val json = Json

    @Test
    fun `parses 8-bit BPM with sensor contact detected`() {
        val bytes = byteArrayOf(0x06.toByte(), 142.toByte())
        val parsed = HeartRateMeasurementParser.parseHeartRateMeasurement(bytes, timestampMs = 1_000L)
        assertNotNull(parsed)
        assertEquals(142, parsed!!.bpm)
        assertEquals(true, parsed.sensorContactDetected)
        assertNull(parsed.energyExpendedKj)
        assertTrue(parsed.rrIntervalsMs.isEmpty())
    }

    @Test
    fun `parses 8-bit BPM with sensor contact not detected`() {
        val bytes = byteArrayOf(0x04.toByte(), 78.toByte())
        val parsed = HeartRateMeasurementParser.parseHeartRateMeasurement(bytes)
        assertNotNull(parsed)
        assertEquals(78, parsed!!.bpm)
        assertEquals(false, parsed.sensorContactDetected)
    }

    @Test
    fun `parses 16-bit BPM with energy expended and Garmin RR intervals`() {
        // flags: 0x01 (uint16 HR) | 0x06 (contact detected) | 0x08 (energy) | 0x10 (RR) = 0x1F
        // BPM = 165 -> 0xA5, 0x00
        // Energy = 512 kJ -> 0x00, 0x02
        // RR1 = 1024 (1/1024s) = 1000 ms -> 0x00, 0x04
        // RR2 = 512 (1/1024s) = 500 ms -> 0x00, 0x02
        val bytes = byteArrayOf(
            0x1F.toByte(),
            0xA5.toByte(), 0x00.toByte(),
            0x00.toByte(), 0x02.toByte(),
            0x00.toByte(), 0x04.toByte(),
            0x00.toByte(), 0x02.toByte()
        )
        val parsed = HeartRateMeasurementParser.parseHeartRateMeasurement(bytes)
        assertNotNull(parsed)
        assertEquals(165, parsed!!.bpm)
        assertEquals(true, parsed.sensorContactDetected)
        assertEquals(512, parsed.energyExpendedKj)
        assertEquals(listOf(1000, 500), parsed.rrIntervalsMs)
    }

    @Test
    fun `returns null on empty truncated or zero-BPM payloads`() {
        assertNull(HeartRateMeasurementParser.parseHeartRateMeasurement(byteArrayOf()))
        assertNull(HeartRateMeasurementParser.parseHeartRateMeasurement(byteArrayOf(0x00)))
        assertNull(HeartRateMeasurementParser.parseHeartRateMeasurement(byteArrayOf(0x01, 0x70))) // uint16 truncated
        assertNull(HeartRateMeasurementParser.parseHeartRateMeasurement(byteArrayOf(0x00, 0x00))) // 0 bpm
    }

    @Test
    fun `parses GATT battery level 0x2A19`() {
        assertEquals(87, HeartRateMeasurementParser.parseBatteryLevel(byteArrayOf(87.toByte())))
        assertEquals(100, HeartRateMeasurementParser.parseBatteryLevel(byteArrayOf(120.toByte())))
        assertNull(HeartRateMeasurementParser.parseBatteryLevel(byteArrayOf()))
    }

    @Test
    fun `BLE HR session auto-attaches to overlapping Hevy workout and overrides Strava HR`() {
        val workoutStartIso = "2026-12-20T15:00:00Z"
        val workoutEndIso = "2026-12-20T15:45:00Z"
        val wStartMs = Instant.parse(workoutStartIso).toEpochMilli()
        val wEndMs = Instant.parse(workoutEndIso).toEpochMilli()

        val sets = listOf(
            WorkoutSetEntity(
                id = "w1_0_0",
                workoutId = "w1",
                workoutTitle = "Saturday Lifting",
                startTimeIso = workoutStartIso,
                endTimeIso = workoutEndIso,
                startEpochMs = wStartMs,
                endEpochMs = wEndMs,
                exerciseIndex = 0,
                exerciseTitle = "Squat (Barbell)",
                exerciseTemplateId = "tpl_sq",
                exerciseType = "weight_reps",
                exerciseNotes = null,
                setIndex = 0,
                setType = "normal",
                weightKg = 100.0,
                reps = 5,
                rpe = 8.0,
                durationSeconds = null,
                distanceMeters = null
            )
        )

        // Strava summary HR that also matches w1
        val stravaHr = listOf(
            StravaLiftHrEntity(
                activityId = "strava_1",
                name = "Saturday Lifting",
                startLocalIso = "2026-12-20T07:00:30",
                startEpochMs = wStartMs + 30_000L,
                avgHr = 112.0,
                maxHr = 148.0,
                sufferScore = 15.0,
                isHevyTagged = true
            )
        )

        // BLE HR started 2 minutes before Hevy and stopped 1 minute after
        val bleTimes = (0 until 200).toList()
        val bleBpms = bleTimes.map { t ->
            when {
                t < 40 -> 100        // Z1 (<111 @ 185 max)
                t < 100 -> 125       // Z2 (111..129)
                t == 120 -> 170      // Z5 peak (>=167) at t=120s
                t in 100..139 -> 155 // Z4 (148..166)
                else -> 132          // Z3 (130..147) -> 60s after peak (t=180s), HR dropped 38 bpm!
            }
        }

        val bleSession = HrSessionEntity(
            id = "hr_session_1",
            deviceAddress = "AA:BB:CC:DD:EE:FF",
            deviceName = "Garmin HRM-Pro",
            startEpochMs = wStartMs - 120_000L,
            endEpochMs = wEndMs + 60_000L,
            avgHr = 129,
            maxHr = 170,
            minHr = 100,
            sampleCount = bleBpms.size,
            timeSecJson = json.encodeToString(bleTimes),
            bpmJson = json.encodeToString(bleBpms),
            rrMsJson = "[]",
            linkedWorkoutId = null,
            isInProgress = false
        )

        val dashboard = TrainingAnalyticsEngine.buildDashboard(
            sets = sets,
            bodyweights = emptyList(),
            rides = emptyList(),
            streams = emptyList(),
            liftHr = stravaHr,
            hrSessions = listOf(bleSession),
            maxHrBpm = 185,
            nowEpochMs = wEndMs + 3_600_000L,
            zoneId = ZoneOffset.UTC
        )

        assertEquals(1, dashboard.recentWorkouts.size)
        val row = dashboard.recentWorkouts.first()
        assertEquals(HrDataSource.BLE_STRAP, row.hrSource)
        assertNotNull(row.hrDetail)
        assertEquals(170, row.maxHr)
        assertEquals("Garmin HRM-Pro", row.hrDetail!!.deviceName)
        assertEquals(120, row.hrDetail!!.peakAtSec)
        assertEquals(38, row.hrDetail!!.postPeakDrop1MinBpm)
        assertEquals(100, row.hrDetail!!.recoveryFloorBpm)

        // Matched session should NOT also appear in unmatchedHrSessions
        assertTrue(dashboard.unmatchedHrSessions.isEmpty())

        // Verify 5-zone breakdown sums to 200 seconds
        assertEquals(5, row.hrDetail!!.zones.size)
        assertEquals(200, row.hrDetail!!.zones.sumOf { it.seconds })
        assertEquals(40, row.hrDetail!!.zones[0].seconds) // Z1
        assertEquals(60, row.hrDetail!!.zones[1].seconds) // Z2
        assertEquals(60, row.hrDetail!!.zones[2].seconds) // Z3
        assertEquals(39, row.hrDetail!!.zones[3].seconds) // Z4
        assertEquals(1, row.hrDetail!!.zones[4].seconds)  // Z5
    }

    @Test
    fun `unmatched completed BLE HR sessions appear on dashboard while in-progress ones do not`() {
        val t0 = Instant.parse("2026-12-26T16:00:00Z").toEpochMilli()
        val doneSession = HrSessionEntity(
            id = "hr_done",
            deviceAddress = "11:22:33:44:55:66",
            deviceName = "HRM-Dual",
            startEpochMs = t0,
            endEpochMs = t0 + 180_000L,
            avgHr = 122,
            maxHr = 150,
            minHr = 98,
            sampleCount = 3,
            timeSecJson = "[0,60,120]",
            bpmJson = "[98,150,118]",
            isInProgress = false
        )
        val activeSession = doneSession.copy(id = "hr_active", isInProgress = true)

        val dashboard = TrainingAnalyticsEngine.buildDashboard(
            sets = emptyList(),
            bodyweights = emptyList(),
            rides = emptyList(),
            streams = emptyList(),
            liftHr = emptyList(),
            hrSessions = listOf(doneSession, activeSession),
            maxHrBpm = 185,
            nowEpochMs = t0 + 600_000L,
            zoneId = ZoneOffset.UTC
        )

        assertEquals(1, dashboard.unmatchedHrSessions.size)
        assertEquals("hr_done", dashboard.unmatchedHrSessions.first().sessionId)
        assertFalse(dashboard.unmatchedHrSessions.any { it.sessionId == "hr_active" })
    }
}
