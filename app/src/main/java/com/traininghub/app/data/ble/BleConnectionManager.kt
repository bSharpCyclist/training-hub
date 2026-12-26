package com.traininghub.app.data.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.SecureCredentialStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.ArrayDeque
import java.util.UUID
import kotlin.math.min

/**
 * Reusable Bluetooth Low Energy (BLE) scanner and GATT client.
 *
 * Implements standard Heart Rate Service (`0x180D` / `0x2A37`) + Battery Service (`0x180F` / `0x2A19`)
 * with a serialized GATT operation queue and exponential-backoff auto-reconnect so it works reliably
 * alongside Hevy and provides the shared BLE foundation for future FTMS air-bike streaming (Issue #5).
 */
class BleConnectionManager(
    context: Context,
    private val credentials: SecureCredentialStore
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _status = MutableStateFlow(
        BleHrStatusSnapshot(
            batteryPercent = credentials.savedHrBatteryPercent.takeIf { it in 0..100 }
        )
    )
    val status: StateFlow<BleHrStatusSnapshot> = _status.asStateFlow()

    private val _heartRateMeasurements = MutableSharedFlow<HeartRateMeasurement>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val heartRateMeasurements: SharedFlow<HeartRateMeasurement> = _heartRateMeasurements.asSharedFlow()

    // Internal GATT & scan state (touched on Main/synchronized queue)
    private var activeGatt: BluetoothGatt? = null
    private var targetDevice: SavedBleDevice? = null
    private var shouldAutoReconnect: Boolean = false
    private var reconnectAttempt: Int = 0
    private var reconnectJob: Job? = null
    private var scanTimeoutJob: Job? = null
    private var activeScanCallback: ScanCallback? = null

    private sealed interface GattOp {
        data class EnableNotification(
            val characteristic: BluetoothGattCharacteristic,
            val useIndication: Boolean = false
        ) : GattOp

        data class ReadCharacteristic(
            val characteristic: BluetoothGattCharacteristic
        ) : GattOp
    }

    private val gattQueueLock = Any()
    private val gattQueue = ArrayDeque<GattOp>()
    private var gattOpInFlight = false

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    /**
     * Scans for BLE peripherals advertising the requested service UUID (defaults to Heart Rate `0x180D`).
     * Automatically stops after [TrainingConfig.BLE_SCAN_TIMEOUT_MS].
     */
    @SuppressLint("MissingPermission")
    fun startScan(serviceUuid: UUID? = BleUuids.HEART_RATE_SERVICE) {
        if (!BlePermissionsHelper.hasBleScanPermission(appContext)) {
            _status.update { it.copy(lastError = "Bluetooth scan permission is required.") }
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null) {
            _status.update { it.copy(lastError = "This device does not support Bluetooth LE.") }
            return
        }
        if (!adapter.isEnabled) {
            _status.update { it.copy(lastError = "Turn on Bluetooth to scan for your Garmin HR strap.") }
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _status.update { it.copy(lastError = "BLE scanner is unavailable right now.") }
            return
        }

        stopScan()

        val foundByAddress = linkedMapOf<String, ScannedBleDevice>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleScanResult(result, foundByAddress)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { handleScanResult(it, foundByAddress) }
            }

            override fun onScanFailed(errorCode: Int) {
                _status.update {
                    it.copy(
                        isScanning = false,
                        lastError = "BLE scan failed (code $errorCode). Ensure Bluetooth is enabled."
                    )
                }
            }
        }

        activeScanCallback = callback
        _status.update {
            it.copy(
                isScanning = true,
                scannedDevices = emptyList(),
                lastError = null
            )
        }

        val filters = if (serviceUuid != null) {
            listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(serviceUuid)).build())
        } else {
            emptyList()
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        runCatching {
            scanner.startScan(filters, settings, callback)
        }.onFailure { err ->
            activeScanCallback = null
            _status.update {
                it.copy(
                    isScanning = false,
                    lastError = "Could not start BLE scan: ${err.message ?: err.javaClass.simpleName}"
                )
            }
            return
        }

        scanTimeoutJob = scope.launch {
            delay(TrainingConfig.BLE_SCAN_TIMEOUT_MS)
            stopScan()
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleScanResult(
        result: ScanResult,
        foundByAddress: MutableMap<String, ScannedBleDevice>
    ) {
        val device = result.device ?: return
        val address = device.address ?: return
        val recordName = result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
        val deviceName = if (BlePermissionsHelper.hasBleConnectPermission(appContext)) {
            runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
        } else null
        val displayName = recordName ?: deviceName ?: "HR Monitor ($address)"
        val hasHr = result.scanRecord?.serviceUuids
            ?.any { it.uuid == BleUuids.HEART_RATE_SERVICE }
            ?: true

        foundByAddress[address] = ScannedBleDevice(
            address = address,
            name = displayName,
            rssi = result.rssi,
            hasHeartRateService = hasHr,
            lastSeenMs = System.currentTimeMillis()
        )
        val sorted = foundByAddress.values.sortedByDescending { it.rssi }
        _status.update { it.copy(scannedDevices = sorted) }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        val cb = activeScanCallback ?: run {
            _status.update { it.copy(isScanning = false) }
            return
        }
        activeScanCallback = null
        if (BlePermissionsHelper.hasBleScanPermission(appContext)) {
            runCatching { bluetoothAdapter?.bluetoothLeScanner?.stopScan(cb) }
        }
        _status.update { it.copy(isScanning = false) }
    }

    /**
     * Connects to a BLE Heart Rate Monitor by MAC address, subscribes to `0x2A37`,
     * and reads `0x2A19` battery level.
     *
     * @param preferAutoConnect When true (used for passive foreground auto-connect), passes
     * `autoConnect = true` to `connectGatt` so Android waits in low-power mode until the strap
     * wakes up without timing out or showing errors if the strap isn't worn yet.
     */
    @SuppressLint("MissingPermission")
    fun connectHeartRateDevice(
        address: String,
        name: String,
        autoReconnect: Boolean = true,
        preferAutoConnect: Boolean = false
    ) {
        if (!BlePermissionsHelper.hasBleConnectPermission(appContext)) {
            if (!preferAutoConnect) {
                _status.update {
                    it.copy(
                        connectionState = BleConnectionState.Error("Bluetooth connect permission required"),
                        lastError = "Grant Bluetooth permission to connect to your HR strap."
                    )
                }
            }
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            if (!preferAutoConnect) {
                _status.update {
                    it.copy(
                        connectionState = BleConnectionState.Error("Bluetooth is off"),
                        lastError = "Turn on Bluetooth to connect to $name."
                    )
                }
            }
            return
        }

        val cleanAddress = address.trim()
        val cleanName = name.trim().ifBlank { "Garmin HRM" }
        val device = runCatching { adapter.getRemoteDevice(cleanAddress) }.getOrNull()
        if (device == null) {
            if (!preferAutoConnect) {
                _status.update {
                    it.copy(
                        connectionState = BleConnectionState.Error("Invalid BLE address"),
                        lastError = "Saved HR strap address is invalid. Please scan again."
                    )
                }
            }
            return
        }

        // If already connected or connecting to this exact strap, just update reconnect preference
        val currentState = _status.value.connectionState
        if (targetDevice?.address == cleanAddress &&
            (currentState is BleConnectionState.Connected || currentState is BleConnectionState.Connecting)
        ) {
            shouldAutoReconnect = autoReconnect
            return
        }

        stopScan()
        reconnectJob?.cancel()
        reconnectJob = null
        closeActiveGatt()

        targetDevice = SavedBleDevice(cleanAddress, cleanName)
        shouldAutoReconnect = autoReconnect
        reconnectAttempt = 0

        _status.update {
            it.copy(
                connectionState = BleConnectionState.Connecting,
                connectedDevice = targetDevice,
                liveBpm = null,
                sensorContactDetected = null,
                lastError = null
            )
        }

        openGattConnection(device, useAutoConnect = preferAutoConnect)
    }

    fun setAutoReconnect(enabled: Boolean) {
        shouldAutoReconnect = enabled
        if (!enabled) {
            reconnectJob?.cancel()
            reconnectJob = null
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectHeartRate() {
        shouldAutoReconnect = false
        reconnectJob?.cancel()
        reconnectJob = null
        targetDevice = null
        closeActiveGatt()
        _status.update {
            it.copy(
                connectionState = BleConnectionState.Disconnected,
                connectedDevice = null,
                liveBpm = null,
                sensorContactDetected = null,
                lastError = null
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun openGattConnection(device: BluetoothDevice, useAutoConnect: Boolean) {
        clearGattQueue()
        activeGatt = runCatching {
            device.connectGatt(appContext, useAutoConnect, gattCallback, BluetoothDevice.TRANSPORT_LE)
        }.onFailure { err ->
            _status.update {
                it.copy(
                    connectionState = BleConnectionState.Error("Connection failed"),
                    lastError = "Failed to connect to BLE strap: ${err.message}"
                )
            }
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun closeActiveGatt() {
        clearGattQueue()
        val gatt = activeGatt
        activeGatt = null
        if (gatt != null && BlePermissionsHelper.hasBleConnectPermission(appContext)) {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }

    private fun scheduleReconnect() {
        val target = targetDevice ?: return
        if (!shouldAutoReconnect) return
        if (bluetoothAdapter?.isEnabled != true) {
            _status.update {
                it.copy(
                    connectionState = BleConnectionState.Error("Bluetooth turned off"),
                    liveBpm = null
                )
            }
            return
        }

        reconnectJob?.cancel()
        reconnectAttempt++
        val delayMs = min(15_000L, 2_000L shl min(reconnectAttempt - 1, 3))
        _status.update {
            it.copy(
                connectionState = BleConnectionState.Reconnecting(reconnectAttempt),
                liveBpm = null
            )
        }
        reconnectJob = scope.launch {
            delay(delayMs)
            if (!shouldAutoReconnect) return@launch
            val adapter = bluetoothAdapter ?: return@launch
            if (!adapter.isEnabled || !BlePermissionsHelper.hasBleConnectPermission(appContext)) return@launch
            closeActiveGatt()
            val remote = runCatching { adapter.getRemoteDevice(target.address) }.getOrNull() ?: return@launch
            openGattConnection(remote, useAutoConnect = true)
        }
    }

    // --- Serialized GATT Operation Queue ---

    private fun clearGattQueue() {
        synchronized(gattQueueLock) {
            gattQueue.clear()
            gattOpInFlight = false
        }
    }

    private fun enqueueGattOp(op: GattOp) {
        synchronized(gattQueueLock) {
            gattQueue.addLast(op)
            if (!gattOpInFlight) {
                drainNextGattOpLocked()
            }
        }
    }

    private fun onGattOpFinished() {
        synchronized(gattQueueLock) {
            gattOpInFlight = false
            drainNextGattOpLocked()
        }
    }

    @SuppressLint("MissingPermission")
    private fun drainNextGattOpLocked() {
        val gatt = activeGatt ?: run {
            gattQueue.clear()
            gattOpInFlight = false
            return
        }
        if (!BlePermissionsHelper.hasBleConnectPermission(appContext)) {
            gattQueue.clear()
            gattOpInFlight = false
            return
        }

        while (gattQueue.isNotEmpty()) {
            val op = gattQueue.removeFirst()
            val started = when (op) {
                is GattOp.EnableNotification -> startEnableNotification(gatt, op.characteristic, op.useIndication)
                is GattOp.ReadCharacteristic -> gatt.readCharacteristic(op.characteristic)
            }
            if (started) {
                gattOpInFlight = true
                return
            }
        }
        gattOpInFlight = false
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun startEnableNotification(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        useIndication: Boolean
    ): Boolean {
        if (!gatt.setCharacteristicNotification(characteristic, true)) return false
        val cccd = characteristic.getDescriptor(BleUuids.CCCD) ?: return false
        val payload = if (useIndication) {
            BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        } else {
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(cccd, payload) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            cccd.value = payload
            gatt.writeDescriptor(cccd)
        }
    }

    // --- GATT Callback (API 26–36 compatible) ---

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (gatt != activeGatt) return

            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                reconnectAttempt = 0
                reconnectJob?.cancel()
                _status.update {
                    it.copy(
                        connectionState = BleConnectionState.Connected,
                        lastError = null
                    )
                }
                if (BlePermissionsHelper.hasBleConnectPermission(appContext)) {
                    gatt.discoverServices()
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                closeActiveGatt()
                if (shouldAutoReconnect && targetDevice != null) {
                    scheduleReconnect()
                } else {
                    _status.update {
                        it.copy(
                            connectionState = BleConnectionState.Disconnected,
                            liveBpm = null,
                            sensorContactDetected = null
                        )
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (gatt != activeGatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _status.update { it.copy(lastError = "GATT service discovery failed ($status)") }
                return
            }

            val hrService = gatt.getService(BleUuids.HEART_RATE_SERVICE)
            val hrChar = hrService?.getCharacteristic(BleUuids.HEART_RATE_MEASUREMENT)
            if (hrChar != null) {
                enqueueGattOp(GattOp.EnableNotification(hrChar))
            } else {
                _status.update {
                    it.copy(lastError = "Connected device does not expose Heart Rate Service (0x180D).")
                }
            }

            val batteryChar = gatt.getService(BleUuids.BATTERY_SERVICE)
                ?.getCharacteristic(BleUuids.BATTERY_LEVEL)
            if (batteryChar != null) {
                enqueueGattOp(GattOp.ReadCharacteristic(batteryChar))
                val supportsNotify = (batteryChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                if (supportsNotify) {
                    enqueueGattOp(GattOp.EnableNotification(batteryChar))
                }
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (gatt != activeGatt) return
            onGattOpFinished()
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            if (gatt != activeGatt) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                handleCharacteristicPayload(characteristic.uuid, value)
            }
            onGattOpFinished()
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            if (gatt != activeGatt) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                handleCharacteristicPayload(characteristic.uuid, characteristic.value ?: ByteArray(0))
            }
            onGattOpFinished()
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (gatt != activeGatt) return
            handleCharacteristicPayload(characteristic.uuid, value)
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            if (gatt != activeGatt) return
            handleCharacteristicPayload(characteristic.uuid, characteristic.value ?: ByteArray(0))
        }
    }

    private fun handleCharacteristicPayload(uuid: UUID, bytes: ByteArray) {
        when (uuid) {
            BleUuids.HEART_RATE_MEASUREMENT -> {
                val parsed = HeartRateMeasurementParser.parseHeartRateMeasurement(bytes) ?: return
                _status.update {
                    it.copy(
                        connectionState = BleConnectionState.Connected,
                        liveBpm = parsed.bpm,
                        sensorContactDetected = parsed.sensorContactDetected,
                        lastError = null
                    )
                }
                _heartRateMeasurements.tryEmit(parsed)
            }

            BleUuids.BATTERY_LEVEL -> {
                val pct = HeartRateMeasurementParser.parseBatteryLevel(bytes) ?: return
                credentials.savedHrBatteryPercent = pct
                _status.update { it.copy(batteryPercent = pct) }
            }
        }
    }
}
