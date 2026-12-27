package com.traininghub.app.data.ble

import java.util.UUID

/**
 * Standard Bluetooth SIG 16-bit GATT UUIDs for Heart Rate Monitors (Issue #6)
 * and Fitness Machine Service / Air-Bike FTMS (foundation for Issue #5).
 */
object BleUuids {
    private const val BASE_SUFFIX = "-0000-1000-8000-00805f9b34fb"

    fun from16Bit(shortHex: Int): UUID =
        UUID.fromString("%08x%s".format(shortHex and 0xFFFF, BASE_SUFFIX))

    // Heart Rate Profile (Garmin HRM-Dual, HRM-Pro, HRM-Pro Plus, HRM 200/600, Wahoo, Polar, etc.)
    val HEART_RATE_SERVICE: UUID = from16Bit(0x180D)
    val HEART_RATE_MEASUREMENT: UUID = from16Bit(0x2A37)
    val BODY_SENSOR_LOCATION: UUID = from16Bit(0x2A38)

    // Battery Service
    val BATTERY_SERVICE: UUID = from16Bit(0x180F)
    val BATTERY_LEVEL: UUID = from16Bit(0x2A19)

    // Fitness Machine Service (FTMS — REP Strive Airbike, Issue #5)
    val FTMS_SERVICE: UUID = from16Bit(0x1826)
    val FTMS_FEATURE: UUID = from16Bit(0x2ACC)
    val FTMS_INDOOR_BIKE_DATA: UUID = from16Bit(0x2AD2)
    val FTMS_TRAINING_STATUS: UUID = from16Bit(0x2AD3)
    val FTMS_SUPPORTED_RESISTANCE_RANGE: UUID = from16Bit(0x2AD6)
    val FTMS_CONTROL_POINT: UUID = from16Bit(0x2AD9)

    // Cycling Power Service (fallback discovery info)
    val CYCLING_POWER_SERVICE: UUID = from16Bit(0x1818)

    // Client Characteristic Configuration Descriptor (CCCD) for notifications/indications
    val CCCD: UUID = from16Bit(0x2902)
}
