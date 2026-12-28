package com.traininghub.app.data.ble

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Device roles supported by Training Hub's reusable BLE connection architecture.
 */
enum class BleDeviceRole {
    HEART_RATE,
    FITNESS_MACHINE // Foundation for Issue #5 (REP Strive Airbike FTMS)
}

data class ScannedBleDevice(
    val address: String,
    val name: String,
    val rssi: Int,
    val hasHeartRateService: Boolean = false,
    val hasFtmsService: Boolean = false,
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class SavedBleDevice(
    val address: String,
    val name: String
)

sealed interface BleConnectionState {
    data object Disconnected : BleConnectionState
    data object Connecting : BleConnectionState
    data object Connected : BleConnectionState
    data class Reconnecting(val attempt: Int) : BleConnectionState
    data class Error(val message: String) : BleConnectionState

    val label: String
        get() = when (this) {
            Disconnected -> "Disconnected"
            Connecting -> "Connecting..."
            Connected -> "Connected"
            is Reconnecting -> "Reconnecting (try $attempt)..."
            is Error -> message
        }
}

data class HeartRateMeasurement(
    val bpm: Int,
    val sensorContactDetected: Boolean?,
    val energyExpendedKj: Int?,
    val rrIntervalsMs: List<Int>,
    val timestampMs: Long = System.currentTimeMillis()
)

data class BleHrStatusSnapshot(
    val isScanning: Boolean = false,
    val scannedDevices: List<ScannedBleDevice> = emptyList(),
    val connectionState: BleConnectionState = BleConnectionState.Disconnected,
    val connectedDevice: SavedBleDevice? = null,
    val liveBpm: Int? = null,
    val sensorContactDetected: Boolean? = null,
    val batteryPercent: Int? = null,
    val lastError: String? = null
)

data class FtmsResistanceRange(
    val minLevel: Double,
    val maxLevel: Double,
    val increment: Double,
    val rawMin: Int,
    val rawMax: Int,
    val rawIncrement: Int
)

data class FtmsIndoorBikeData(
    val flags: Int,
    val rawHex: String,
    val instantSpeedKmh: Double? = null,
    val averageSpeedKmh: Double? = null,
    val instantCadenceRpm: Double? = null,
    val averageCadenceRpm: Double? = null,
    val totalDistanceMeters: Int? = null,
    val resistanceLevelRaw: Int? = null,
    val resistanceLevel: Double? = null,
    val instantPowerWatts: Int? = null,
    val averagePowerWatts: Int? = null,
    val totalEnergyKcal: Int? = null,
    val energyPerHourKcal: Int? = null,
    val energyPerMinuteKcal: Int? = null,
    val heartRateBpm: Int? = null,
    val metabolicEquivalent: Double? = null,
    val elapsedTimeSec: Int? = null,
    val remainingTimeSec: Int? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

data class BleBikeStatusSnapshot(
    val isScanning: Boolean = false,
    val scannedDevices: List<ScannedBleDevice> = emptyList(),
    val connectionState: BleConnectionState = BleConnectionState.Disconnected,
    val connectedDevice: SavedBleDevice? = null,
    val liveData: FtmsIndoorBikeData? = null,
    val resistanceRange: FtmsResistanceRange? = null,
    val discoveredServiceUuids: List<String> = emptyList(),
    val packetCount: Long = 0L,
    val lastPacketMs: Long = 0L,
    val lastError: String? = null
)

/**
 * Centralizes runtime permission sets across Android 8–11 (API 26–30),
 * Android 12 (API 31–32), and Android 13+ (API 33+).
 */
object BlePermissionsHelper {
    fun requiredScanAndConnectPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun requiredRecordingPermissions(): Array<String> = buildList {
        addAll(requiredScanAndConnectPermissions())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    fun hasBleScanPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }

    fun hasBleConnectPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun hasAllBlePermissions(context: Context): Boolean =
        hasBleScanPermission(context) && hasBleConnectPermission(context)
}
