package com.traininghub.app

import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.StravaRideEntity
import com.traininghub.app.data.local.StravaRideStreamEntity
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.ui.components.RideChartScaling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RideProfileChartAndVprTest {

    @Test
    fun `powerScale produces clean rounded ticks covering peak watts`() {
        val scale475 = RideChartScaling.powerScale(peakWatts = 475, thresholdWatts = 200)
        assertEquals(0.0, scale475.min, 0.001)
        assertEquals(listOf(0.0, 200.0, 400.0, 600.0), scale475.ticks)

        val scale260 = RideChartScaling.powerScale(peakWatts = 260, thresholdWatts = 200)
        assertEquals(listOf(0.0, 100.0, 200.0, 300.0), scale260.ticks)

        val scale700 = RideChartScaling.powerScale(peakWatts = 700, thresholdWatts = 200)
        assertTrue(scale700.max >= 700.0)
        assertTrue(scale700.ticks.all { it.toInt() % 50 == 0 })
    }

    @Test
    fun `cadenceScale produces rounded ticks and always includes 80 rpm target`() {
        val scale85 = RideChartScaling.cadenceScale(peakRpm = 85)
        assertEquals(listOf(0.0, 50.0, 100.0), scale85.ticks)

        val scale108 = RideChartScaling.cadenceScale(peakRpm = 108)
        assertEquals(listOf(0.0, 40.0, 80.0, 120.0), scale108.ticks)

        val scale135 = RideChartScaling.cadenceScale(peakRpm = 135)
        assertEquals(listOf(0.0, 50.0, 100.0, 150.0), scale135.ticks)
    }

    @Test
    fun `heartRateScale auto-ranges to actual HR band instead of starting at zero`() {
        val morningScale = RideChartScaling.heartRateScale(minHrBpm = 71, maxHrBpm = 177)
        assertTrue("Expected HR min > 40, got ${morningScale.min}", morningScale.min >= 50.0)
        assertTrue("Expected HR min <= 61, got ${morningScale.min}", morningScale.min <= 61.0)
        assertTrue("Expected HR max >= 187, got ${morningScale.max}", morningScale.max >= 187.0)
        assertTrue("Expected 3–4 ticks, got ${morningScale.ticks}", morningScale.ticks.size in 3..4)

        val tightScale = RideChartScaling.heartRateScale(minHrBpm = 132, maxHrBpm = 168)
        assertTrue("Expected tight HR min >= 110, got ${tightScale.min}", tightScale.min >= 110.0)
        assertTrue("Expected tight HR max <= 190, got ${tightScale.max}", tightScale.max <= 190.0)
        assertTrue(tightScale.min <= 122.0 && tightScale.max >= 178.0)

        val flatScale = RideChartScaling.heartRateScale(minHrBpm = 140, maxHrBpm = 140)
        assertTrue(flatScale.span >= 20.0)
        assertTrue(flatScale.ticks.size in 3..4)
    }

    @Test
    fun `vprScale uses integer ticks 1-4-8 with half-unit padding for standard REP Strive range`() {
        val std = RideChartScaling.vprScale(maxVprObserved = 4.0)
        assertEquals(0.5, std.min, 0.001)
        assertEquals(8.5, std.max, 0.001)
        assertEquals(listOf(1.0, 4.0, 8.0), std.ticks)

        val high = RideChartScaling.vprScale(maxVprObserved = 10.0)
        assertEquals(10.5, high.max, 0.001)
        assertEquals(10.0, high.ticks.last(), 0.001)
    }

    @Test
    fun `summarizeSprintVprTenths filters lever transition edges and formats steady or mid-sprint changes`() {
        // Steady VPR 4
        val steady = TrainingAnalyticsEngine.summarizeSprintVprTenths(List(20) { 40 })
        assertEquals(4.0, steady.first!!, 0.001)
        assertEquals("4", steady.second)

        // 1s lever-up from 1 and 1s lever-down to 1 around 18s at VPR 4 -> dominant "4"
        val withTransition = listOf(10) + List(18) { 40 } + listOf(10)
        val filtered = TrainingAnalyticsEngine.summarizeSprintVprTenths(withTransition)
        assertEquals(4.0, filtered.first!!, 0.001)
        assertEquals("4", filtered.second)

        // Genuine mid-sprint shift: 10s at VPR 3, 10s at VPR 4 -> "3–4"
        val shifted = List(10) { 30 } + List(10) { 40 }
        val shiftResult = TrainingAnalyticsEngine.summarizeSprintVprTenths(shifted)
        assertEquals(3.5, shiftResult.first!!, 0.001)
        assertEquals("3–4", shiftResult.second)

        // Fractional VPR 4.2
        val frac = TrainingAnalyticsEngine.summarizeSprintVprTenths(List(15) { 42 })
        assertEquals(4.2, frac.first!!, 0.001)
        assertEquals("4.2", frac.second)

        // Missing data
        val missing = TrainingAnalyticsEngine.summarizeSprintVprTenths(listOf(-1, -1, 0))
        assertNull(missing.first)
        assertNull(missing.second)
    }

    @Test
    fun `buildLocalRideDetail populates per-second VPR stream and per-sprint VPR labels`() {
        val startMs = Instant.parse("2026-12-28T15:00:00Z").toEpochMilli()
        val times = (0 until 140).toList()
        // Warmup 0..19 (VPR 1), Sprint 1 20..39 (VPR 4, 1s edge at 1), Easy 40..79 (VPR 1),
        // Sprint 2 80..99 (VPR 5), Cooldown 100..139 (VPR 1)
        val watts = times.map { t -> if (t in 20..39 || t in 80..99) 420 else 95 }
        val cadences = times.map { t -> if (t in 20..39 || t in 80..99) 81 else 54 }
        val hrs = times.map { t ->
            when {
                t < 20 -> 90 + t
                t in 20..39 -> 135 + (t - 20)
                t in 40..79 -> 150 - (t - 40) / 2
                t in 80..99 -> 145 + (t - 80)
                else -> 160 - (t - 100) / 2
            }
        }
        val resTenths = times.map { t ->
            when {
                t == 20 -> 10 // brief lever-up edge at sprint 1 start
                t in 21..39 -> 40
                t in 80..99 -> 50
                else -> 10
            }
        }

        val localRide = LocalRideEntity(
            rideId = "local_vpr_test",
            name = "Air-Bike 2 × 20s/40s",
            deviceAddress = "AA:BB:CC:DD:EE:FF",
            deviceName = "REP-ABIKE-5500-00001",
            startLocalIso = "2026-12-28T07:00:00",
            startEpochMs = startMs,
            endEpochMs = startMs + 140_000L,
            movingTimeSec = 140,
            distanceMeters = 2100.0,
            totalCaloriesKcal = 80,
            avgCadenceRpm = 62.0,
            avgWatts = 185.0,
            maxWatts = 420,
            avgHr = 138,
            maxHr = 164,
            hrSource = "BLE_STRAP",
            vprLevelSummary = "1–5",
            avgVprLevel = 2.1,
            intervalConfigLabel = "2 × 20s/40s",
            timeJson = times.joinToString(",", "[", "]"),
            wattsJson = watts.joinToString(",", "[", "]"),
            cadenceJson = cadences.joinToString(",", "[", "]"),
            heartRateJson = hrs.joinToString(",", "[", "]"),
            resistanceTenthsJson = resTenths.joinToString(",", "[", "]"),
            isInProgress = false
        )

        val detail = TrainingAnalyticsEngine.buildLocalRideDetail(localRide)
        assertEquals(2, detail.sprints.size)
        assertEquals("4", detail.sprints[0].vprLabel)
        assertEquals(4.0, detail.sprints[0].vprLevel!!, 0.001)
        assertEquals("5", detail.sprints[1].vprLabel)
        assertEquals(5.0, detail.sprints[1].vprLevel!!, 0.001)

        // Per-second stream has VPR values
        assertEquals(1.0, detail.streamPoints[10].resistanceLevel!!, 0.001)
        assertEquals(4.0, detail.streamPoints[25].resistanceLevel!!, 0.001)
        assertEquals(5.0, detail.streamPoints[90].resistanceLevel!!, 0.001)

        // Strava rides without resistanceTenths leave VPR null cleanly
        val stravaRide = StravaRideEntity(
            rideId = "strava_1",
            name = "Strava Ride",
            gearId = "b1",
            startLocalIso = "2026-12-28T07:00:00",
            startEpochMs = startMs,
            movingTimeSec = 140,
            distanceMeters = 2100.0,
            avgCadenceRpm = 62.0,
            avgWatts = 185.0,
            weightedAvgWatts = null,
            avgHr = 138.0,
            maxHr = 164.0,
            sufferScore = null,
            hasStreams = true
        )
        val stravaStream = StravaRideStreamEntity(
            rideId = "strava_1",
            startLocalIso = "2026-12-28T07:00:00",
            timeJson = localRide.timeJson,
            wattsJson = localRide.wattsJson,
            cadenceJson = localRide.cadenceJson,
            heartRateJson = localRide.heartRateJson
        )
        val stravaDetail = TrainingAnalyticsEngine.buildRideDetail(stravaRide, stravaStream)
        assertEquals(2, stravaDetail.sprints.size)
        assertNotNull(stravaDetail.streamPoints.firstOrNull())
        assertNull(stravaDetail.sprints[0].vprLabel)
        assertNull(stravaDetail.streamPoints[25].resistanceLevel)
    }
}
