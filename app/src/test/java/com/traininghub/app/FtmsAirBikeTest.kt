package com.traininghub.app

import com.traininghub.app.data.ble.AirBikeIntervalConfig
import com.traininghub.app.data.ble.AirBikeIntervalEngine
import com.traininghub.app.data.ble.AirBikeRecordingController
import com.traininghub.app.data.ble.AirBikeRideMode
import com.traininghub.app.data.ble.FtmsIndoorBikeParser
import com.traininghub.app.data.ble.IntervalBeepEvent
import com.traininghub.app.data.ble.IntervalPhase
import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.StravaRideEntity
import com.traininghub.app.data.local.StravaRideStreamEntity
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.Instant

class FtmsAirBikeTest {

    private fun writeUInt16LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    private fun writeUInt24LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
    }

    @Test
    fun `parseIndoorBikeData decodes full FTMS packet with speed cadence distance tenths-resistance power calories HR and time`() {
        val flags = FtmsIndoorBikeParser.FLAG_INSTANT_CADENCE or
            FtmsIndoorBikeParser.FLAG_TOTAL_DISTANCE or
            FtmsIndoorBikeParser.FLAG_RESISTANCE_LEVEL or
            FtmsIndoorBikeParser.FLAG_INSTANT_POWER or
            FtmsIndoorBikeParser.FLAG_EXPENDED_ENERGY or
            FtmsIndoorBikeParser.FLAG_HEART_RATE or
            FtmsIndoorBikeParser.FLAG_ELAPSED_TIME
        // Note: bit 0 (FLAG_MORE_DATA) == 0 => Instantaneous Speed IS present!

        val out = ByteArrayOutputStream()
        writeUInt16LE(out, flags)
        writeUInt16LE(out, 3250)  // Speed: 32.50 km/h
        writeUInt16LE(out, 166)   // Cadence: 83.0 rpm (0.5 rpm resolution)
        writeUInt24LE(out, 1450)  // Distance: 1450 m
        writeUInt16LE(out, 42)    // Resistance raw 42 -> 4.2 with 0.1 range
        writeUInt16LE(out, 615)   // Instantaneous Power: 615 W
        writeUInt16LE(out, 148)   // Total energy: 148 kcal
        writeUInt16LE(out, 0xFFFF)// Energy/hr unavailable
        out.write(0xFF)           // Energy/min unavailable
        out.write(154)            // Heart rate: 154 bpm
        writeUInt16LE(out, 780)   // Elapsed time: 780s

        val rangeBytes = ByteArrayOutputStream().apply {
            writeUInt16LE(this, 10) // min 1.0
            writeUInt16LE(this, 80) // max 8.0
            writeUInt16LE(this, 1)  // inc 0.1
        }.toByteArray()
        val range = FtmsIndoorBikeParser.parseSupportedResistanceRange(rangeBytes)!!
        assertEquals(1.0, range.minLevel, 0.001)
        assertEquals(8.0, range.maxLevel, 0.001)
        assertEquals(0.1, range.increment, 0.001)

        val parsed = FtmsIndoorBikeParser.parseIndoorBikeData(out.toByteArray(), resistanceRange = range)
        assertNotNull(parsed)
        assertEquals(32.50, parsed!!.instantSpeedKmh!!, 0.001)
        assertEquals(83.0, parsed.instantCadenceRpm!!, 0.001)
        assertEquals(1450, parsed.totalDistanceMeters)
        assertEquals(42, parsed.resistanceLevelRaw)
        assertEquals(4.2, parsed.resistanceLevel!!, 0.001)
        assertEquals("4.2", FtmsIndoorBikeParser.formatResistanceValue(parsed.resistanceLevel))
        assertEquals(615, parsed.instantPowerWatts)
        assertEquals(148, parsed.totalEnergyKcal)
        assertNull(parsed.energyPerHourKcal)
        assertEquals(154, parsed.heartRateBpm)
        assertEquals(780, parsed.elapsedTimeSec)
    }

    @Test
    fun `parseIndoorBikeData handles omitted speed bit0=1 and discrete integer 1-8 VPR range`() {
        val flags = FtmsIndoorBikeParser.FLAG_MORE_DATA or
            FtmsIndoorBikeParser.FLAG_INSTANT_CADENCE or
            FtmsIndoorBikeParser.FLAG_RESISTANCE_LEVEL or
            FtmsIndoorBikeParser.FLAG_INSTANT_POWER

        val out = ByteArrayOutputStream()
        writeUInt16LE(out, flags)
        writeUInt16LE(out, 160) // 80.0 rpm
        writeUInt16LE(out, 4)   // discrete level 4
        writeUInt16LE(out, 540) // 540 W

        val discreteRangeBytes = ByteArrayOutputStream().apply {
            writeUInt16LE(this, 1)
            writeUInt16LE(this, 8)
            writeUInt16LE(this, 1)
        }.toByteArray()
        val range = FtmsIndoorBikeParser.parseSupportedResistanceRange(discreteRangeBytes)!!
        assertEquals(1.0, range.minLevel, 0.001)
        assertEquals(8.0, range.maxLevel, 0.001)

        val parsed = FtmsIndoorBikeParser.parseIndoorBikeData(out.toByteArray(), resistanceRange = range)!!
        assertNull(parsed.instantSpeedKmh)
        assertEquals(80.0, parsed.instantCadenceRpm!!, 0.001)
        assertEquals(4, parsed.resistanceLevelRaw)
        assertEquals(4.0, parsed.resistanceLevel!!, 0.001)
        assertEquals("4", FtmsIndoorBikeParser.formatResistanceValue(parsed.resistanceLevel))
        assertEquals(540, parsed.instantPowerWatts)
    }

    @Test
    fun `parseIndoorBikeData decodes real REP Strive console packet with 0x2AD6 10-250 inc 10 and unscaled VPR 4`() {
        // Exact 0x2AD6 descriptor captured from REP-ABIKE-5500-02041: raw 10..250 inc 10
        val repRangeBytes = ByteArrayOutputStream().apply {
            writeUInt16LE(this, 10)
            writeUInt16LE(this, 250)
            writeUInt16LE(this, 10)
        }.toByteArray()
        val range = FtmsIndoorBikeParser.parseSupportedResistanceRange(repRangeBytes)!!
        assertEquals(1.0, range.minLevel, 0.001)
        assertEquals(25.0, range.maxLevel, 0.001)
        assertEquals(1.0, range.increment, 0.001)

        // Exact 0x2AD2 notification captured from REP-ABIKE-5500-02041 at VPR level 4
        val rawHex = "FC 0B 8C 05 2C 00 2E 00 D5 01 00 04 00 16 00 13 00 01 00 FF FF FF 41 7A 00"
        val payload = rawHex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

        val parsed = FtmsIndoorBikeParser.parseIndoorBikeData(payload, resistanceRange = range)!!
        assertEquals(0x0BFC, parsed.flags)
        assertEquals(14.20, parsed.instantSpeedKmh!!, 0.001)
        assertEquals(22.0, parsed.instantCadenceRpm!!, 0.001)
        assertEquals(23.0, parsed.averageCadenceRpm!!, 0.001)
        assertEquals(469, parsed.totalDistanceMeters)
        assertEquals(4, parsed.resistanceLevelRaw)
        assertEquals(4.0, parsed.resistanceLevel!!, 0.001)
        assertEquals("4", FtmsIndoorBikeParser.formatResistanceValue(parsed.resistanceLevel))
        assertEquals(22, parsed.instantPowerWatts)
        assertEquals(19, parsed.averagePowerWatts)
        assertEquals(1, parsed.totalEnergyKcal)
        assertEquals(65, parsed.heartRateBpm)
        assertEquals(122, parsed.elapsedTimeSec)
    }

    @Test
    fun `AirBikeIntervalEngine evaluates warmup sprints easy cooldown skip and countdown beeps`() {
        val cfg = AirBikeIntervalConfig(
            mode = AirBikeRideMode.INTERVALS,
            intervalsCount = 3,
            sprintSec = 20,
            easySec = 60,
            warmupSec = 60,
            cooldownSec = 30
        )
        // Total = 60 + 3 * (20 + 60) + 30 = 330s
        assertEquals(330, cfg.totalPlannedSec)
        assertEquals("3 × 20s/60s", cfg.summaryLabel())

        // Warm-up at t=57 -> 3s remaining triggers COUNTDOWN_TICK
        val p57 = AirBikeIntervalEngine.evaluate(cfg, 57, prevTimerSec = 56)
        assertEquals(IntervalPhase.WARMUP, p57.phase)
        assertEquals(3, p57.phaseRemainingSec)
        assertEquals(IntervalBeepEvent.COUNTDOWN_TICK, p57.beepEvent)

        // Transition at t=60 -> Sprint 1 / 3 triggers START_SPRINT
        val p60 = AirBikeIntervalEngine.evaluate(cfg, 60, prevTimerSec = 59)
        assertEquals(IntervalPhase.SPRINT, p60.phase)
        assertEquals(1, p60.currentInterval)
        assertEquals(20, p60.phaseRemainingSec)
        assertEquals(IntervalBeepEvent.START_SPRINT, p60.beepEvent)

        // Transition at t=80 -> Easy 1 / 3 triggers START_EASY
        val p80 = AirBikeIntervalEngine.evaluate(cfg, 80, prevTimerSec = 79)
        assertEquals(IntervalPhase.EASY, p80.phase)
        assertEquals(1, p80.currentInterval)
        assertEquals(60, p80.phaseRemainingSec)
        assertEquals(IntervalBeepEvent.START_EASY, p80.beepEvent)

        // Skip warm-up at t=10 -> jumps to t=60 (Sprint 1 start)
        assertEquals(60, AirBikeIntervalEngine.nextPhaseStartSec(cfg, 10))

        // After final sprint (t=240) -> Easy 3 / 3 recovery (60s)
        val p240 = AirBikeIntervalEngine.evaluate(cfg, 240, prevTimerSec = 239)
        assertEquals(IntervalPhase.EASY, p240.phase)
        assertEquals(3, p240.currentInterval)
        assertEquals(60, p240.phaseRemainingSec)
        assertEquals(IntervalBeepEvent.START_EASY, p240.beepEvent)

        // After final easy (t=300) -> Cooldown (30s)
        val p300 = AirBikeIntervalEngine.evaluate(cfg, 300, prevTimerSec = 299)
        assertEquals(IntervalPhase.COOLDOWN, p300.phase)
        assertEquals(30, p300.phaseRemainingSec)
        assertEquals(IntervalBeepEvent.START_COOLDOWN, p300.beepEvent)

        // Completion at t=330
        val p330 = AirBikeIntervalEngine.evaluate(cfg, 330, prevTimerSec = 329)
        assertEquals(IntervalPhase.COMPLETED, p330.phase)
        assertEquals(IntervalBeepEvent.WORKOUT_DONE, p330.beepEvent)
    }

    @Test
    fun `AirBikeIntervalEngine 1 interval 20s-60s with 30s warmup and no cooldown runs full 60s rest`() {
        val cfg = AirBikeIntervalConfig(
            mode = AirBikeRideMode.INTERVALS,
            intervalsCount = 1,
            sprintSec = 20,
            easySec = 60,
            warmupSec = 30,
            cooldownSec = 0
        )
        assertEquals(110, cfg.totalPlannedSec)

        // t=30 -> Sprint 1 / 1
        val sprintStart = AirBikeIntervalEngine.evaluate(cfg, 30, prevTimerSec = 29)
        assertEquals(IntervalPhase.SPRINT, sprintStart.phase)
        assertEquals(20, sprintStart.phaseRemainingSec)
        assertEquals(IntervalBeepEvent.START_SPRINT, sprintStart.beepEvent)

        // t=50 -> Easy 1 / 1 (60s rest!)
        val easyStart = AirBikeIntervalEngine.evaluate(cfg, 50, prevTimerSec = 49)
        assertEquals(IntervalPhase.EASY, easyStart.phase)
        assertEquals(60, easyStart.phaseRemainingSec)
        assertEquals(IntervalBeepEvent.START_EASY, easyStart.beepEvent)

        // t=110 -> Completed
        val done = AirBikeIntervalEngine.evaluate(cfg, 110, prevTimerSec = 109)
        assertEquals(IntervalPhase.COMPLETED, done.phase)
        assertEquals(IntervalBeepEvent.WORKOUT_DONE, done.beepEvent)
    }

    @Test
    fun `summarizeVprTenths formats steady decimal and range cleanly`() {
        assertEquals("4.2", AirBikeRecordingController.summarizeVprTenths(listOf(42, 42, 42)))
        assertEquals("4", AirBikeRecordingController.summarizeVprTenths(listOf(40, 40, 40)))
        assertEquals("4–5.5", AirBikeRecordingController.summarizeVprTenths(listOf(40, 45, 55)))
        assertNull(AirBikeRecordingController.summarizeVprTenths(emptyList()))
    }

    @Test
    fun `buildDashboard merges local BLE rides and deduplicates overlapping Strava rides`() {
        val startMs = Instant.parse("2026-12-27T15:00:00Z").toEpochMilli()
        // Build a synthetic 2-sprint stream (20s easy @ 100W, 20s sprint @ 600W/84rpm, 40s easy @ 100W, 20s sprint @ 620W/85rpm, 20s easy)
        val times = (0 until 120).toList()
        val watts = times.map { t -> if (t in 20..39 || t in 80..99) 610 else 100 }
        val cadences = times.map { t -> if (t in 20..39 || t in 80..99) 84 else 52 }
        val hrs = times.map { t -> if (t in 20..39 || t in 80..99) 162 else 125 }

        val localRide = LocalRideEntity(
            rideId = "local_ride_1",
            name = "Air-Bike 8 × 20s/60s",
            deviceAddress = "AA:BB:CC:DD:EE:FF",
            deviceName = "REP Strive",
            startLocalIso = "2026-12-27T07:00:00",
            startEpochMs = startMs,
            endEpochMs = startMs + 120_000L,
            movingTimeSec = 120,
            distanceMeters = 1800.0,
            totalCaloriesKcal = 65,
            avgCadenceRpm = 62.0,
            avgWatts = 270.0,
            maxWatts = 610,
            avgHr = 138,
            maxHr = 162,
            hrSource = "BLE_STRAP",
            vprLevelSummary = "4.2",
            avgVprLevel = 4.2,
            intervalConfigLabel = "8 × 20s/60s",
            timeJson = times.joinToString(",", "[", "]"),
            wattsJson = watts.joinToString(",", "[", "]"),
            cadenceJson = cadences.joinToString(",", "[", "]"),
            heartRateJson = hrs.joinToString(",", "[", "]"),
            resistanceTenthsJson = times.joinToString(",", "[", "]") { "42" },
            isInProgress = false
        )

        // Overlapping Strava duplicate (starts 60s later) should be suppressed in favor of local BLE ride
        val overlappingStrava = StravaRideEntity(
            rideId = "strava_dup",
            name = "Morning Ride",
            gearId = "b1",
            startLocalIso = "2026-12-27T07:01:00",
            startEpochMs = startMs + 60_000L,
            movingTimeSec = 120,
            distanceMeters = 1800.0,
            avgCadenceRpm = 62.0,
            avgWatts = 270.0,
            weightedAvgWatts = null,
            avgHr = 138.0,
            maxHr = 162.0,
            sufferScore = null,
            hasStreams = true
        )
        // Older non-overlapping Strava ride should stay
        val olderStrava = overlappingStrava.copy(
            rideId = "strava_old",
            startLocalIso = "2026-12-20T07:00:00",
            startEpochMs = startMs - 7 * 86_400_000L,
            hasStreams = false
        )

        val dash = TrainingAnalyticsEngine.buildDashboard(
            sets = emptyList(),
            bodyweights = emptyList(),
            rides = listOf(overlappingStrava, olderStrava),
            streams = listOf(
                StravaRideStreamEntity("strava_dup", overlappingStrava.startLocalIso, "[]", "[]", "[]", "[]")
            ),
            liftHr = emptyList(),
            localRides = listOf(localRide),
            nowEpochMs = startMs + 3600_000L
        )

        assertEquals(2, dash.rideRows.size)
        val newest = dash.rideRows.first()
        assertEquals("local_ride_1", newest.rideId)
        assertTrue(newest.isLocalBleRide)
        assertEquals("4.2", newest.vprLevelSummary)
        assertEquals(2, newest.sprints)
        assertEquals(84, newest.sprintRpm)
        assertEquals(610, newest.sprintWatts)
        assertEquals("strava_old", dash.rideRows[1].rideId)
    }
}
