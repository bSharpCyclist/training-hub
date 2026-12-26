package com.traininghub.app.data.ble

import kotlin.math.roundToInt

/**
 * Pure-Kotlin Bluetooth SIG GATT characteristic parsers for:
 * - Heart Rate Measurement (`0x2A37`) including 8-bit/16-bit BPM, sensor contact,
 *   energy expended, and 1/1024s RR intervals (Garmin HRM-Dual, HRM-Pro, HRM-Pro Plus, HRM 200/600).
 * - Battery Level (`0x2A19`).
 */
object HeartRateMeasurementParser {

    private const val FLAG_HR_UINT16 = 0x01
    private const val FLAG_SENSOR_CONTACT_MASK = 0x06
    private const val FLAG_SENSOR_CONTACT_SUPPORTED_NO_CONTACT = 0x04
    private const val FLAG_SENSOR_CONTACT_SUPPORTED_DETECTED = 0x06
    private const val FLAG_ENERGY_EXPENDED_PRESENT = 0x08
    private const val FLAG_RR_INTERVAL_PRESENT = 0x10

    /**
     * Parses a raw GATT `0x2A37` Heart Rate Measurement payload.
     * Returns null if the payload is empty, truncated, or contains a non-positive BPM.
     */
    fun parseHeartRateMeasurement(
        bytes: ByteArray,
        timestampMs: Long = System.currentTimeMillis()
    ): HeartRateMeasurement? {
        if (bytes.size < 2) return null

        val flags = bytes[0].toInt() and 0xFF
        val isUint16 = (flags and FLAG_HR_UINT16) != 0
        var offset = 1

        val bpm = if (isUint16) {
            if (bytes.size < offset + 2) return null
            val lo = bytes[offset].toInt() and 0xFF
            val hi = bytes[offset + 1].toInt() and 0xFF
            offset += 2
            (hi shl 8) or lo
        } else {
            val v = bytes[offset].toInt() and 0xFF
            offset += 1
            v
        }

        if (bpm <= 0 || bpm > 260) return null

        val sensorContact: Boolean? = when (flags and FLAG_SENSOR_CONTACT_MASK) {
            FLAG_SENSOR_CONTACT_SUPPORTED_DETECTED -> true
            FLAG_SENSOR_CONTACT_SUPPORTED_NO_CONTACT -> false
            else -> null
        }

        val energyExpendedKj: Int? = if ((flags and FLAG_ENERGY_EXPENDED_PRESENT) != 0) {
            if (bytes.size < offset + 2) return null
            val lo = bytes[offset].toInt() and 0xFF
            val hi = bytes[offset + 1].toInt() and 0xFF
            offset += 2
            (hi shl 8) or lo
        } else {
            null
        }

        val rrIntervalsMs = mutableListOf<Int>()
        if ((flags and FLAG_RR_INTERVAL_PRESENT) != 0) {
            while (offset + 1 < bytes.size) {
                val lo = bytes[offset].toInt() and 0xFF
                val hi = bytes[offset + 1].toInt() and 0xFF
                offset += 2
                val raw1024 = (hi shl 8) or lo
                if (raw1024 > 0) {
                    // Bluetooth SIG spec: RR-Interval resolution is 1/1024 second
                    val ms = (raw1024 * 1000.0 / 1024.0).roundToInt()
                    if (ms in 200..2500) {
                        rrIntervalsMs += ms
                    }
                }
            }
        }

        return HeartRateMeasurement(
            bpm = bpm,
            sensorContactDetected = sensorContact,
            energyExpendedKj = energyExpendedKj,
            rrIntervalsMs = rrIntervalsMs,
            timestampMs = timestampMs
        )
    }

    /**
     * Parses a raw GATT `0x2A19` Battery Level characteristic (single UINT8, 0..100%).
     */
    fun parseBatteryLevel(bytes: ByteArray): Int? {
        if (bytes.isEmpty()) return null
        val level = bytes[0].toInt() and 0xFF
        return level.coerceIn(0, 100)
    }
}
