package com.traininghub.app.data.ble

import kotlin.math.abs

/**
 * Pure-Kotlin parser for Bluetooth SIG FTMS 1.0 (Fitness Machine Service `0x1826`):
 * - Indoor Bike Data (`0x2AD2`)
 * - Supported Resistance Level Range (`0x2AD6`)
 *
 * Handles dynamic little-endian offsets per the 16-bit flags bitmask, including the spec's
 * inverted bit 0 ("More Data" == 0 means Instantaneous Speed IS present), uint24 Total Distance,
 * and both 0.1-scaled and integer VPR resistance levels.
 */
object FtmsIndoorBikeParser {

    const val FLAG_MORE_DATA = 1 shl 0           // 0 => Instantaneous Speed present; 1 => omitted
    const val FLAG_AVERAGE_SPEED = 1 shl 1
    const val FLAG_INSTANT_CADENCE = 1 shl 2
    const val FLAG_AVERAGE_CADENCE = 1 shl 3
    const val FLAG_TOTAL_DISTANCE = 1 shl 4
    const val FLAG_RESISTANCE_LEVEL = 1 shl 5
    const val FLAG_INSTANT_POWER = 1 shl 6
    const val FLAG_AVERAGE_POWER = 1 shl 7
    const val FLAG_EXPENDED_ENERGY = 1 shl 8
    const val FLAG_HEART_RATE = 1 shl 9
    const val FLAG_METABOLIC_EQUIV = 1 shl 10
    const val FLAG_ELAPSED_TIME = 1 shl 11
    const val FLAG_REMAINING_TIME = 1 shl 12

    fun parseSupportedResistanceRange(payload: ByteArray): FtmsResistanceRange? {
        if (payload.size < 6) return null
        val rawMin = readSInt16LE(payload, 0)
        val rawMax = readSInt16LE(payload, 2)
        val rawInc = readUInt16LE(payload, 4)
        // FTMS 0x2AD6 defines min/max/increment with 0.1 resolution.
        // Some bikes encode discrete levels directly as integers (e.g. min=1, max=8, inc=1).
        val usesTenths = usesTenthsScaling(rawMin, rawMax, rawInc)
        val divisor = if (usesTenths) 10.0 else 1.0
        return FtmsResistanceRange(
            minLevel = rawMin / divisor,
            maxLevel = rawMax / divisor,
            increment = rawInc / divisor,
            rawMin = rawMin,
            rawMax = rawMax,
            rawIncrement = rawInc
        )
    }

    fun scaleResistanceLevel(raw: Int, range: FtmsResistanceRange?): Double {
        if (range != null) {
            // Case 1: True fractional tenths range (e.g. 10..80 inc 1 -> 1.0..8.0 in 0.1 steps)
            if (range.rawIncrement in 1..9 && range.rawMax >= 15) {
                return raw / 10.0
            }
            // Case 2: Whole-step tenths descriptor (e.g. REP Strive 0x2AD6: raw 10..250 inc 10).
            // Some consoles send 40 for level 4; REP Strive firmware sends integer 4 directly in 0x2AD2.
            if (range.rawIncrement >= 10 && range.rawMax >= 15) {
                val isScaledTenthsPacket = raw >= range.rawMin && (raw % range.rawIncrement == 0)
                return if (isScaledTenthsPacket) raw / 10.0 else raw.toDouble()
            }
            return raw.toDouble()
        }
        // Without 0x2AD6 metadata: REP Strive VPR has 8 levels; values > 10 strongly indicate 0.1 resolution (e.g. 42 -> 4.2)
        return if (abs(raw) > 10) raw / 10.0 else raw.toDouble()
    }

    private fun usesTenthsScaling(rawMin: Int, rawMax: Int, rawInc: Int): Boolean {
        if (rawMax >= 15) return true
        if (rawInc in 1..9 && rawMax > 8) return true
        return false
    }

    fun parseIndoorBikeData(
        payload: ByteArray,
        resistanceRange: FtmsResistanceRange? = null,
        timestampMs: Long = System.currentTimeMillis()
    ): FtmsIndoorBikeData? {
        if (payload.size < 2) return null

        val flags = readUInt16LE(payload, 0)
        var offset = 2

        var instantSpeedKmh: Double? = null
        var averageSpeedKmh: Double? = null
        var instantCadenceRpm: Double? = null
        var averageCadenceRpm: Double? = null
        var totalDistanceMeters: Int? = null
        var resistanceRaw: Int? = null
        var resistanceScaled: Double? = null
        var instantPowerWatts: Int? = null
        var averagePowerWatts: Int? = null
        var totalEnergyKcal: Int? = null
        var energyPerHourKcal: Int? = null
        var energyPerMinuteKcal: Int? = null
        var heartRateBpm: Int? = null
        var met: Double? = null
        var elapsedTimeSec: Int? = null
        var remainingTimeSec: Int? = null

        // Bit 0 == 0 => Instantaneous Speed present (uint16, 0.01 km/h)
        if ((flags and FLAG_MORE_DATA) == 0 && offset + 2 <= payload.size) {
            instantSpeedKmh = readUInt16LE(payload, offset) * 0.01
            offset += 2
        }

        // Bit 1 => Average Speed (uint16, 0.01 km/h)
        if ((flags and FLAG_AVERAGE_SPEED) != 0 && offset + 2 <= payload.size) {
            averageSpeedKmh = readUInt16LE(payload, offset) * 0.01
            offset += 2
        }

        // Bit 2 => Instantaneous Cadence (uint16, 0.5 rpm)
        if ((flags and FLAG_INSTANT_CADENCE) != 0 && offset + 2 <= payload.size) {
            instantCadenceRpm = readUInt16LE(payload, offset) * 0.5
            offset += 2
        }

        // Bit 3 => Average Cadence (uint16, 0.5 rpm)
        if ((flags and FLAG_AVERAGE_CADENCE) != 0 && offset + 2 <= payload.size) {
            averageCadenceRpm = readUInt16LE(payload, offset) * 0.5
            offset += 2
        }

        // Bit 4 => Total Distance (uint24, 1 m)
        if ((flags and FLAG_TOTAL_DISTANCE) != 0 && offset + 3 <= payload.size) {
            totalDistanceMeters = readUInt24LE(payload, offset)
            offset += 3
        }

        // Bit 5 => Resistance Level (sint16, 0.1 unitless per FTMS spec; some consoles send integer levels)
        if ((flags and FLAG_RESISTANCE_LEVEL) != 0 && offset + 2 <= payload.size) {
            val raw = readSInt16LE(payload, offset)
            resistanceRaw = raw
            resistanceScaled = scaleResistanceLevel(raw, resistanceRange)
            offset += 2
        }

        // Bit 6 => Instantaneous Power (sint16, 1 W)
        if ((flags and FLAG_INSTANT_POWER) != 0 && offset + 2 <= payload.size) {
            instantPowerWatts = readSInt16LE(payload, offset).coerceAtLeast(0)
            offset += 2
        }

        // Bit 7 => Average Power (sint16, 1 W)
        if ((flags and FLAG_AVERAGE_POWER) != 0 && offset + 2 <= payload.size) {
            averagePowerWatts = readSInt16LE(payload, offset).coerceAtLeast(0)
            offset += 2
        }

        // Bit 8 => Expended Energy (uint16 total kcal + uint16 kcal/hr + uint8 kcal/min)
        if ((flags and FLAG_EXPENDED_ENERGY) != 0 && offset + 5 <= payload.size) {
            val total = readUInt16LE(payload, offset)
            val perHr = readUInt16LE(payload, offset + 2)
            val perMin = payload[offset + 4].toInt() and 0xFF
            if (total != 0xFFFF) totalEnergyKcal = total
            if (perHr != 0xFFFF) energyPerHourKcal = perHr
            if (perMin != 0xFF) energyPerMinuteKcal = perMin
            offset += 5
        }

        // Bit 9 => Heart Rate (uint8, 1 bpm)
        if ((flags and FLAG_HEART_RATE) != 0 && offset + 1 <= payload.size) {
            val hr = payload[offset].toInt() and 0xFF
            if (hr in 30..240) heartRateBpm = hr
            offset += 1
        }

        // Bit 10 => Metabolic Equivalent (uint8, 0.1 MET)
        if ((flags and FLAG_METABOLIC_EQUIV) != 0 && offset + 1 <= payload.size) {
            met = (payload[offset].toInt() and 0xFF) * 0.1
            offset += 1
        }

        // Bit 11 => Elapsed Time (uint16, 1 s)
        if ((flags and FLAG_ELAPSED_TIME) != 0 && offset + 2 <= payload.size) {
            elapsedTimeSec = readUInt16LE(payload, offset)
            offset += 2
        }

        // Bit 12 => Remaining Time (uint16, 1 s)
        if ((flags and FLAG_REMAINING_TIME) != 0 && offset + 2 <= payload.size) {
            remainingTimeSec = readUInt16LE(payload, offset)
        }

        return FtmsIndoorBikeData(
            flags = flags,
            rawHex = payload.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) },
            instantSpeedKmh = instantSpeedKmh,
            averageSpeedKmh = averageSpeedKmh,
            instantCadenceRpm = instantCadenceRpm,
            averageCadenceRpm = averageCadenceRpm,
            totalDistanceMeters = totalDistanceMeters,
            resistanceLevelRaw = resistanceRaw,
            resistanceLevel = resistanceScaled,
            instantPowerWatts = instantPowerWatts,
            averagePowerWatts = averagePowerWatts,
            totalEnergyKcal = totalEnergyKcal,
            energyPerHourKcal = energyPerHourKcal,
            energyPerMinuteKcal = energyPerMinuteKcal,
            heartRateBpm = heartRateBpm,
            metabolicEquivalent = met,
            elapsedTimeSec = elapsedTimeSec,
            remainingTimeSec = remainingTimeSec,
            timestampMs = timestampMs
        )
    }

    fun formatFlagsDiagnostic(flags: Int): String {
        val names = buildList {
            if ((flags and FLAG_MORE_DATA) == 0) add("Speed")
            if ((flags and FLAG_AVERAGE_SPEED) != 0) add("AvgSpeed")
            if ((flags and FLAG_INSTANT_CADENCE) != 0) add("Cadence")
            if ((flags and FLAG_AVERAGE_CADENCE) != 0) add("AvgCadence")
            if ((flags and FLAG_TOTAL_DISTANCE) != 0) add("Distance")
            if ((flags and FLAG_RESISTANCE_LEVEL) != 0) add("Resistance")
            if ((flags and FLAG_INSTANT_POWER) != 0) add("Power")
            if ((flags and FLAG_AVERAGE_POWER) != 0) add("AvgPower")
            if ((flags and FLAG_EXPENDED_ENERGY) != 0) add("Calories")
            if ((flags and FLAG_HEART_RATE) != 0) add("HR")
            if ((flags and FLAG_METABOLIC_EQUIV) != 0) add("MET")
            if ((flags and FLAG_ELAPSED_TIME) != 0) add("ElapsedTime")
            if ((flags and FLAG_REMAINING_TIME) != 0) add("RemTime")
        }
        return "0x%04X (%s)".format(flags, if (names.isEmpty()) "none" else names.joinToString(", "))
    }

    fun formatResistanceValue(level: Double?): String {
        if (level == null) return "—"
        val roundedInt = kotlin.math.round(level)
        return if (abs(level - roundedInt) < 0.05) {
            roundedInt.toInt().toString()
        } else {
            "%.1f".format(level)
        }
    }

    private fun readUInt16LE(bytes: ByteArray, offset: Int): Int {
        val lo = bytes[offset].toInt() and 0xFF
        val hi = bytes[offset + 1].toInt() and 0xFF
        return lo or (hi shl 8)
    }

    private fun readSInt16LE(bytes: ByteArray, offset: Int): Int {
        val u = readUInt16LE(bytes, offset)
        return if (u >= 0x8000) u - 0x10000 else u
    }

    private fun readUInt24LE(bytes: ByteArray, offset: Int): Int {
        val b0 = bytes[offset].toInt() and 0xFF
        val b1 = bytes[offset + 1].toInt() and 0xFF
        val b2 = bytes[offset + 2].toInt() and 0xFF
        return b0 or (b1 shl 8) or (b2 shl 16)
    }
}
