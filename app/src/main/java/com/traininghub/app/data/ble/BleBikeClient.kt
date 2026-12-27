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
 * Dedicated Bluetooth Low Energy (BLE) FTMS (`0x1826`) client for the REP Strive Air Bike.
 *
 * Uses its own independent [BluetoothGatt] and serialized GATT queue so it runs concurrently
 * alongside [BleConnectionManager]'s Garmin BLE Heart Rate Strap (`0x180D`) connection without
 * interference. Subscribes to Indoor Bike Data (`0x2AD2`), reads Supported Resistance Level Range
 * (`0x2AD6`), and exposes live parsed metrics + raw flag/hex diagnostics.
 */
class BleBikeClient(
    context: Context
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _status = MutableStateFlow(BleBikeStatusSnapshot())
    val status: StateFlow<BleBikeStatusSnapshot> = _status.asStateFlow()

    private val _bikeDataFlow = MutableSharedFlow<FtmsIndoorBikeData>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val bikeDataFlow: SharedFlow<FtmsIndoorBikeData> = _bikeDataFlow.asSharedFlow()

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

    @SuppressLint("MissingPermission")
    fun startScan(filterFtmsOnly: Boolean = true) {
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
            _status.update { it.copy(lastError = "Turn on Bluetooth to scan for your REP Strive Air Bike.") }
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _status.update { it.copy(lastError = "BLE scanner unavailable.") }
            return
        }

        stopScan()

        val filters = if (filterFtmsOnly) {
            listOf(
                ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid(BleUuids.FTMS_SERVICE))
                    .build()
            )
        } else {
            emptyList()
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleScanResult(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { handleScanResult(it) }
            }

            override fun onScanFailed(errorCode: Int) {
                _status.update {
                    it.copy(
                        isScanning = false,
                        lastError = "BLE bike scan failed (code $errorCode)."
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

        runCatching {
            scanner.startScan(filters, settings, callback)
        }.onFailure { err ->
            activeScanCallback = null
            _status.update {
                it.copy(
                    isScanning = false,
                    lastError = "Could not start bike scan: ${err.message}"
                )
            }
            return
        }

        scanTimeoutJob?.cancel()
        scanTimeoutJob = scope.launch {
            delay(TrainingConfig.BLE_SCAN_TIMEOUT_MS)
            stopScan()
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        val cb = activeScanCallback ?: return
        activeScanCallback = null
        if (BlePermissionsHelper.hasBleScanPermission(appContext)) {
            runCatching { bluetoothAdapter?.bluetoothLeScanner?.stopScan(cb) }
        }
        _status.update { it.copy(isScanning = false) }
    }

    @SuppressLint("MissingPermission")
    private fun handleScanResult(result: ScanResult) {
        val device = result.device ?: return
        val address = device.address ?: return
        val name = result.scanRecord?.deviceName
            ?.takeIf { it.isNotBlank() }
            ?: runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: return // Ignore unnamed BLE beacons

        val advertisedUuids = result.scanRecord?.serviceUuids.orEmpty().map { it.uuid }
        val hasFtms = BleUuids.FTMS_SERVICE in advertisedUuids ||
            name.contains("REP", ignoreCase = true) ||
            name.contains("STRIVE", ignoreCase = true) ||
            name.contains("FTMS", ignoreCase = true) ||
            name.contains("BIKE", ignoreCase = true)
        val hasHr = BleUuids.HEART_RATE_SERVICE in advertisedUuids

        val entry = ScannedBleDevice(
            address = address,
            name = name.trim(),
            rssi = result.rssi,
            hasHeartRateService = hasHr,
            hasFtmsService = hasFtms,
            lastSeenMs = System.currentTimeMillis()
        )

        _status.update { cur ->
            val updated = cur.scannedDevices
                .filterNot { it.address == address }
                .plus(entry)
                .sortedWith(
                    compareByDescending<ScannedBleDevice> { it.hasFtmsService }
                        .thenByDescending { it.rssi }
                )
            cur.copy(scannedDevices = updated)
        }
    }

    @SuppressLint("MissingPermission")
    fun connectBike(
        address: String,
        name: String,
        autoReconnect: Boolean = true,
        preferAutoConnect: Boolean = false
    ) {
        if (!BlePermissionsHelper.hasBleConnectPermission(appContext)) {
            _status.update {
                it.copy(
                    connectionState = BleConnectionState.Error("Bluetooth connect permission required"),
                    lastError = "Bluetooth connect permission is required."
                )
            }
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _status.update {
                it.copy(
                    connectionState = BleConnectionState.Error("Bluetooth is off"),
                    lastError = "Turn on Bluetooth to connect to your REP Strive Air Bike."
                )
            }
            return
        }

        val cleanAddress = address.trim()
        val cleanName = name.trim().ifBlank { "REP Strive Airbike" }
        val currentState = _status.value.connectionState
        if (
            targetDevice?.address == cleanAddress &&
            activeGatt != null &&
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

        openGatt(cleanAddress, cleanName, autoConnect = preferAutoConnect)
    }

    fun setAutoReconnect(enabled: Boolean) {
        shouldAutoReconnect = enabled
        if (!enabled) {
            reconnectJob?.cancel()
            reconnectJob = null
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectBike() {
        shouldAutoReconnect = false
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectAttempt = 0
        targetDevice = null
        closeActiveGatt()
        _status.update {
            it.copy(
                connectionState = BleConnectionState.Disconnected,
                connectedDevice = null,
                liveData = null,
                resistanceRange = null,
                discoveredServiceUuids = emptyList(),
                packetCount = 0L,
                lastError = null
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun openGatt(address: String, name: String, autoConnect: Boolean) {
        val adapter = bluetoothAdapter ?: return
        val device: BluetoothDevice = runCatching { adapter.getRemoteDevice(address) }.getOrElse { err ->
            _status.update {
                it.copy(
                    connectionState = BleConnectionState.Error("Invalid BLE address"),
                    lastError = "Invalid BLE device address: ${err.message}"
                )
            }
            return
        }

        clearGattQueue()
        _status.update {
            it.copy(
                connectionState = if (reconnectAttempt > 0) {
                    BleConnectionState.Reconnecting(reconnectAttempt)
                } else {
                    BleConnectionState.Connecting
                },
                connectedDevice = SavedBleDevice(address, name),
                lastError = null
            )
        }

        val gatt = runCatching {
            device.connectGatt(appContext, autoConnect, gattCallback, BluetoothDevice.TRANSPORT_LE)
        }.getOrElse { err ->
            _status.update {
                it.copy(
                    connectionState = BleConnectionState.Error("Connection failed"),
                    lastError = "Could not open bike GATT connection: ${err.message}"
                )
            }
            scheduleReconnectIfNeeded()
            return
        }

        activeGatt = gatt
    }

    @SuppressLint("MissingPermission")
    private fun closeActiveGatt() {
        clearGattQueue()
        val gatt = activeGatt
        activeGatt = null
        if (gatt != null) {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }

    private fun scheduleReconnectIfNeeded() {
        val target = targetDevice ?: return
        if (!shouldAutoReconnect) return
        if (bluetoothAdapter?.isEnabled != true) return

        reconnectJob?.cancel()
        reconnectAttempt += 1
        val attempt = reconnectAttempt
        val delayMs = min(15_000L, 1_500L * attempt)

        _status.update {
            it.copy(
                connectionState = BleConnectionState.Reconnecting(attempt),
                liveData = null
            )
        }

        reconnectJob = scope.launch {
            delay(delayMs)
            if (!shouldAutoReconnect) return@launch
            val currentTarget = targetDevice ?: return@launch
            closeActiveGatt()
            openGatt(currentTarget.address, currentTarget.name, autoConnect = attempt >= 2)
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

    private fun onGattOpComplete() {
        synchronized(gattQueueLock) {
            gattOpInFlight = false
            drainNextGattOpLocked()
        }
    }

    private fun clearGattQueue() {
        synchronized(gattQueueLock) {
            gattQueue.clear()
            gattOpInFlight = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun drainNextGattOpLocked() {
        val gatt = activeGatt ?: run {
            gattQueue.clear()
            gattOpInFlight = false
            return
        }
        val next = gattQueue.pollFirst() ?: run {
            gattOpInFlight = false
            return
        }
        gattOpInFlight = true

        val started = when (next) {
            is GattOp.EnableNotification -> {
                val cccd = next.characteristic.getDescriptor(BleUuids.CCCD)
                val notifSet = gatt.setCharacteristicNotification(next.characteristic, true)
                if (!notifSet || cccd == null) {
                    false
                } else {
                    val value = if (next.useIndication) {
                        BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                    } else {
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    }
                    writeDescriptorCompat(gatt, cccd, value)
                }
            }

            is GattOp.ReadCharacteristic -> gatt.readCharacteristic(next.characteristic)
        }

        if (!started) {
            gattOpInFlight = false
            drainNextGattOpLocked()
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun writeDescriptorCompat(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        value: ByteArray
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, value) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            descriptor.value = value
            gatt.writeDescriptor(descriptor)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {

        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (gatt != activeGatt) {
                runCatching { gatt.close() }
                return
            }

            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                reconnectAttempt = 0
                reconnectJob?.cancel()
                _status.update {
                    it.copy(
                        connectionState = BleConnectionState.Connected,
                        lastError = null
                    )
                }
                scope.launch {
                    delay(300L)
                    if (activeGatt == gatt) {
                        runCatching { gatt.discoverServices() }
                    }
                }
            } else {
                closeActiveGatt()
                if (shouldAutoReconnect && targetDevice != null) {
                    scheduleReconnectIfNeeded()
                } else {
                    _status.update {
                        it.copy(
                            connectionState = BleConnectionState.Disconnected,
                            liveData = null,
                            lastError = if (status != BluetoothGatt.GATT_SUCCESS && status != 19 && status != 8) {
                                "Bike BLE disconnected (status $status)."
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (gatt != activeGatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _status.update { it.copy(lastError = "Bike GATT service discovery failed ($status).") }
                return
            }

            val serviceHexes = gatt.services.map { svc ->
                val short = svc.uuid.toString().substring(4, 8).uppercase()
                "0x$short"
            }.distinct()

            val ftmsService = gatt.getService(BleUuids.FTMS_SERVICE)
            val indoorBikeChar = ftmsService?.getCharacteristic(BleUuids.FTMS_INDOOR_BIKE_DATA)
            val resRangeChar = ftmsService?.getCharacteristic(BleUuids.FTMS_SUPPORTED_RESISTANCE_RANGE)

            _status.update { it.copy(discoveredServiceUuids = serviceHexes) }

            if (indoorBikeChar == null) {
                _status.update {
                    it.copy(
                        lastError = "Device does not expose FTMS Indoor Bike Data (0x1826 / 0x2AD2). Services: ${serviceHexes.joinToString(", ")}"
                    )
                }
                return
            }

            // Read Supported Resistance Level Range (0x2AD6) first so we know exact VPR scaling
            if (resRangeChar != null) {
                enqueueGattOp(GattOp.ReadCharacteristic(resRangeChar))
            }

            val props = indoorBikeChar.properties
            val useIndicate = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0 &&
                (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
            enqueueGattOp(GattOp.EnableNotification(indoorBikeChar, useIndication = useIndicate))
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (gatt != activeGatt) return
            onGattOpComplete()
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                handleCharacteristicRead(gatt, characteristic, characteristic.value ?: ByteArray(0), status)
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            handleCharacteristicRead(gatt, characteristic, value, status)
        }

        private fun handleCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            if (gatt != activeGatt) return
            if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == BleUuids.FTMS_SUPPORTED_RESISTANCE_RANGE) {
                val range = FtmsIndoorBikeParser.parseSupportedResistanceRange(value)
                if (range != null) {
                    _status.update { it.copy(resistanceRange = range) }
                }
            }
            onGattOpComplete()
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                handleCharacteristicChanged(gatt, characteristic, characteristic.value ?: ByteArray(0))
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleCharacteristicChanged(gatt, characteristic, value)
        }

        private fun handleCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (gatt != activeGatt) return
            if (characteristic.uuid == BleUuids.FTMS_INDOOR_BIKE_DATA) {
                val parsed = FtmsIndoorBikeParser.parseIndoorBikeData(
                    payload = value,
                    resistanceRange = _status.value.resistanceRange,
                    timestampMs = System.currentTimeMillis()
                ) ?: return

                _status.update { cur ->
                    cur.copy(
                        connectionState = BleConnectionState.Connected,
                        liveData = parsed,
                        packetCount = cur.packetCount + 1L,
                        lastPacketMs = parsed.timestampMs,
                        lastError = null
                    )
                }
                _bikeDataFlow.tryEmit(parsed)
            }
        }
    }
}
