package com.traininghub.app.data.ble

import android.content.Context
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.HrSessionEntity
import com.traininghub.app.data.local.TrainingDao
import com.traininghub.app.data.remote.NetworkModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.util.UUID
import kotlin.math.roundToInt

data class HrRecordingState(
    val isRecording: Boolean = false,
    val sessionId: String? = null,
    val deviceAddress: String = "",
    val deviceName: String = "",
    val startedAtMs: Long? = null,
    val elapsedSec: Int = 0,
    val sampleCount: Int = 0,
    val liveBpm: Int? = null,
    val avgBpm: Int? = null,
    val maxBpm: Int? = null,
    val minBpm: Int? = null,
    val batteryPercent: Int? = null,
    val connectionState: BleConnectionState = BleConnectionState.Disconnected,
    val lastSavedMessage: String? = null
)

/**
 * App-scoped coordinator for 1 Hz BLE heart rate recording sessions.
 *
 * Streams live packets from [BleConnectionManager], checkpoints periodically to Room SQLite
 * so recordings survive backgrounding/Hevy switching/screen-off, and coordinates
 * [BleRecordingService] for the ongoing Android foreground notification.
 */
class HrRecordingController(
    context: Context,
    private val dao: TrainingDao,
    private val bleManager: BleConnectionManager
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = NetworkModule.json

    private val _recordingState = MutableStateFlow(HrRecordingState())
    val recordingState: StateFlow<HrRecordingState> = _recordingState.asStateFlow()

    private val samplesLock = Any()
    private val timeSecSamples = mutableListOf<Int>()
    private val bpmSamples = mutableListOf<Int>()
    private val rrMsSamples = mutableListOf<Int>()
    private var bpmSum: Long = 0L
    private var bpmMax: Int = 0
    private var bpmMin: Int = Int.MAX_VALUE

    private var activeSessionId: String? = null
    private var activeStartMs: Long = 0L
    private var activeDeviceAddress: String = ""
    private var activeDeviceName: String = ""
    private var activeLinkedWorkoutId: String? = null

    private var measurementJob: Job? = null
    private var tickerJob: Job? = null
    private var statusBridgeJob: Job? = null

    init {
        // Bridge BLE connection/battery state into recordingState whenever recording is active
        statusBridgeJob = scope.launch {
            bleManager.status.collect { bleStatus ->
                if (_recordingState.value.isRecording) {
                    _recordingState.update { cur ->
                        cur.copy(
                            connectionState = bleStatus.connectionState,
                            batteryPercent = bleStatus.batteryPercent ?: cur.batteryPercent,
                            liveBpm = if (bleStatus.connectionState is BleConnectionState.Connected) {
                                bleStatus.liveBpm ?: cur.liveBpm
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }
    }

    /**
     * Finalizes any interrupted `isInProgress = true` HR sessions left behind if the OS killed
     * the app process mid-workout.
     */
    fun recoverDanglingSessions() {
        scope.launch(Dispatchers.IO) {
            if (_recordingState.value.isRecording) return@launch
            val dangling = dao.getInProgressHrSessions()
            for (s in dangling) {
                if (s.sampleCount > 0) {
                    dao.upsertHrSession(s.copy(isInProgress = false))
                } else {
                    dao.deleteHrSession(s.id)
                }
            }
        }
    }

    fun attachLinkedWorkout(workoutId: String?) {
        activeLinkedWorkoutId = workoutId
    }

    fun startRecording(
        deviceAddress: String,
        deviceName: String,
        linkedWorkoutId: String? = null
    ): Boolean {
        if (_recordingState.value.isRecording) {
            if (!linkedWorkoutId.isNullOrBlank()) {
                activeLinkedWorkoutId = linkedWorkoutId
            }
            return true
        }
        val cleanAddress = deviceAddress.trim()
        if (cleanAddress.isBlank()) return false
        val cleanName = deviceName.trim().ifBlank { "Garmin HRM" }

        val sessionId = "hr_${UUID.randomUUID()}"
        val startMs = System.currentTimeMillis()

        synchronized(samplesLock) {
            timeSecSamples.clear()
            bpmSamples.clear()
            rrMsSamples.clear()
            bpmSum = 0L
            bpmMax = 0
            bpmMin = Int.MAX_VALUE
        }

        activeSessionId = sessionId
        activeStartMs = startMs
        activeDeviceAddress = cleanAddress
        activeDeviceName = cleanName
        activeLinkedWorkoutId = linkedWorkoutId

        val currentBle = bleManager.status.value
        _recordingState.value = HrRecordingState(
            isRecording = true,
            sessionId = sessionId,
            deviceAddress = cleanAddress,
            deviceName = cleanName,
            startedAtMs = startMs,
            elapsedSec = 0,
            sampleCount = 0,
            liveBpm = currentBle.liveBpm,
            avgBpm = null,
            maxBpm = null,
            minBpm = null,
            batteryPercent = currentBle.batteryPercent,
            connectionState = currentBle.connectionState,
            lastSavedMessage = null
        )

        // Connect strap with auto-reconnect enabled while recording
        bleManager.connectHeartRateDevice(cleanAddress, cleanName, autoReconnect = true)

        // Start foreground service so Android keeps BLE alive while user switches to Hevy or locks screen
        BleRecordingService.start(appContext)

        measurementJob?.cancel()
        measurementJob = scope.launch {
            bleManager.heartRateMeasurements.collect { m ->
                recordSample(m)
            }
        }

        tickerJob?.cancel()
        tickerJob = scope.launch {
            var lastCheckpointMs = startMs
            while (isActive && _recordingState.value.isRecording) {
                delay(1_000L)
                val now = System.currentTimeMillis()
                val elapsed = ((now - startMs) / 1_000L).toInt().coerceAtLeast(0)
                _recordingState.update { it.copy(elapsedSec = elapsed) }

                if (now - lastCheckpointMs >= TrainingConfig.BLE_HR_CHECKPOINT_INTERVAL_MS) {
                    lastCheckpointMs = now
                    checkpointToRoom(isInProgress = true, endEpochMs = now)
                }
            }
        }

        return true
    }

    private fun recordSample(measurement: HeartRateMeasurement) {
        if (!_recordingState.value.isRecording) return
        val elapsedSec = ((measurement.timestampMs - activeStartMs) / 1_000L).toInt().coerceAtLeast(0)

        val count: Int
        val avg: Int
        val maxVal: Int
        val minVal: Int

        synchronized(samplesLock) {
            if (timeSecSamples.isNotEmpty() && timeSecSamples.last() == elapsedSec) {
                // Keep clean 1 Hz spacing if two notifications arrive within the same second
                val prevBpm = bpmSamples[bpmSamples.lastIndex]
                bpmSamples[bpmSamples.lastIndex] = measurement.bpm
                bpmSum = bpmSum - prevBpm + measurement.bpm
            } else {
                timeSecSamples += elapsedSec
                bpmSamples += measurement.bpm
                bpmSum += measurement.bpm
            }
            if (measurement.bpm > bpmMax) bpmMax = measurement.bpm
            if (measurement.bpm < bpmMin) bpmMin = measurement.bpm
            if (measurement.rrIntervalsMs.isNotEmpty()) {
                rrMsSamples.addAll(measurement.rrIntervalsMs)
            }

            count = bpmSamples.size
            avg = (bpmSum.toDouble() / count).roundToInt()
            maxVal = bpmMax
            minVal = bpmMin
        }

        _recordingState.update { cur ->
            cur.copy(
                elapsedSec = maxOf(cur.elapsedSec, elapsedSec),
                sampleCount = count,
                liveBpm = measurement.bpm,
                avgBpm = avg,
                maxBpm = maxVal,
                minBpm = minVal
            )
        }
    }

    fun stopRecordingAndSave(
        linkedWorkoutId: String? = null,
        onComplete: ((String) -> Unit)? = null
    ) {
        if (!_recordingState.value.isRecording) return
        scope.launch {
            val (_, summary) = stopRecordingAndSaveSuspend(linkedWorkoutId)
            onComplete?.invoke(summary)
        }
    }

    suspend fun stopRecordingAndSaveSuspend(
        linkedWorkoutId: String? = null
    ): Pair<HrSessionEntity?, String> {
        if (!_recordingState.value.isRecording) return null to ""
        if (!linkedWorkoutId.isNullOrBlank()) {
            activeLinkedWorkoutId = linkedWorkoutId
        }
        val endMs = System.currentTimeMillis()
        val sessionId = activeSessionId

        measurementJob?.cancel()
        measurementJob = null
        tickerJob?.cancel()
        tickerJob = null

        bleManager.setAutoReconnect(false)
        bleManager.disconnectHeartRate()

        val savedEntity = checkpointToRoom(isInProgress = false, endEpochMs = endMs)
        val summary = if (savedEntity != null && savedEntity.sampleCount > 0) {
            val durMin = (((savedEntity.endEpochMs - savedEntity.startEpochMs).coerceAtLeast(0L)) / 60_000.0)
                .roundToInt()
                .coerceAtLeast(1)
            "Saved ${durMin}m HR recording (${savedEntity.sampleCount} samples · Avg ${savedEntity.avgHr} / Max ${savedEntity.maxHr} bpm)"
        } else {
            if (sessionId != null) {
                withContext(Dispatchers.IO) { dao.deleteHrSession(sessionId) }
            }
            "Stopped HR recording (no heart rate samples received)"
        }

        activeSessionId = null
        activeLinkedWorkoutId = null
        _recordingState.value = HrRecordingState(
            isRecording = false,
            lastSavedMessage = summary
        )
        BleRecordingService.stopIfIdle(appContext)
        return savedEntity to summary
    }

    suspend fun discardRecording() {
        if (!_recordingState.value.isRecording) return
        val sessionId = activeSessionId

        measurementJob?.cancel()
        measurementJob = null
        tickerJob?.cancel()
        tickerJob = null

        bleManager.setAutoReconnect(false)
        bleManager.disconnectHeartRate()

        synchronized(samplesLock) {
            timeSecSamples.clear()
            bpmSamples.clear()
            rrMsSamples.clear()
            bpmSum = 0L
            bpmMax = 0
            bpmMin = Int.MAX_VALUE
        }
        if (sessionId != null) {
            withContext(Dispatchers.IO) { dao.deleteHrSession(sessionId) }
        }
        activeSessionId = null
        activeLinkedWorkoutId = null
        _recordingState.value = HrRecordingState(isRecording = false)
        BleRecordingService.stopIfIdle(appContext)
    }

    fun clearSavedMessage() {
        _recordingState.update { it.copy(lastSavedMessage = null) }
    }

    private suspend fun checkpointToRoom(
        isInProgress: Boolean,
        endEpochMs: Long
    ): HrSessionEntity? {
        val sid = activeSessionId ?: return null
        val linkedId = activeLinkedWorkoutId
        val snapshot: HrSessionEntity? = synchronized(samplesLock) {
            if (bpmSamples.isEmpty()) {
                null
            } else {
                val count = bpmSamples.size
                val avg = (bpmSum.toDouble() / count).roundToInt()
                val minVal = if (bpmMin == Int.MAX_VALUE) bpmSamples.min() else bpmMin
                val maxVal = if (bpmMax == 0) bpmSamples.max() else bpmMax
                HrSessionEntity(
                    id = sid,
                    deviceAddress = activeDeviceAddress,
                    deviceName = activeDeviceName,
                    startEpochMs = activeStartMs,
                    endEpochMs = maxOf(endEpochMs, activeStartMs + (timeSecSamples.lastOrNull() ?: 0) * 1_000L),
                    avgHr = avg,
                    maxHr = maxVal,
                    minHr = minVal,
                    sampleCount = count,
                    timeSecJson = json.encodeToString(timeSecSamples.toList()),
                    bpmJson = json.encodeToString(bpmSamples.toList()),
                    rrMsJson = json.encodeToString(rrMsSamples.toList()),
                    linkedWorkoutId = linkedId,
                    isInProgress = isInProgress
                )
            }
        }
        if (snapshot != null) {
            withContext(Dispatchers.IO) {
                dao.upsertHrSession(snapshot)
            }
        }
        return snapshot
    }
}
