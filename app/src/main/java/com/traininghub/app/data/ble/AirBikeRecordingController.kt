package com.traininghub.app.data.ble

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.SecureCredentialStore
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
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

data class AirBikeSparkPoint(
    val tSec: Int,
    val watts: Int,
    val cadenceRpm: Int
)

data class AirBikeRecordingState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val rideId: String? = null,
    val deviceAddress: String = "",
    val deviceName: String = "",
    val startedAtMs: Long? = null,
    val elapsedSec: Int = 0,
    val intervalTimerSec: Int = 0,
    val config: AirBikeIntervalConfig = AirBikeIntervalConfig(),
    val intervalProgress: IntervalProgress = AirBikeIntervalEngine.evaluate(AirBikeIntervalConfig(), 0),
    val liveWatts: Int = 0,
    val avgWatts: Int = 0,
    val maxWatts: Int = 0,
    val liveCadenceRpm: Int = 0,
    val liveSpeedKmh: Double? = null,
    val liveResistanceLevel: Double? = null,
    val liveResistanceRaw: Int? = null,
    val isResistanceFromBike: Boolean = false,
    val manualVprLevel: Int? = null,
    val liveHrBpm: Int? = null,
    val avgHrBpm: Int? = null,
    val maxHrBpm: Int? = null,
    val activeHrSource: String = "NONE", // "BLE_STRAP", "BIKE_FTMS", "NONE"
    val distanceMeters: Double = 0.0,
    val caloriesKcal: Int = 0,
    val sampleCount: Int = 0,
    val bikeConnectionState: BleConnectionState = BleConnectionState.Disconnected,
    val hrConnectionState: BleConnectionState = BleConnectionState.Disconnected,
    val recentSparkline: List<AirBikeSparkPoint> = emptyList(),
    val lastSavedRideId: String? = null,
    val lastSavedMessage: String? = null
)

/**
 * App-scoped coordinator for direct BLE REP Strive Air Bike (FTMS `0x1826`) live workouts.
 *
 * Streams concurrently from [BleBikeClient] (watts, RPM, VPR resistance, speed, distance, calories,
 * optional bike HR) and [BleConnectionManager] (direct Garmin BLE HR strap `0x180D` with automatic
 * fallback to bike FTMS HR), runs the configurable interval timer with audio countdown cues,
 * checkpoints every 30s to Room `local_rides`, and keeps BLE alive via [BleRecordingService].
 */
class AirBikeRecordingController(
    context: Context,
    private val dao: TrainingDao,
    private val credentials: SecureCredentialStore,
    private val bikeClient: BleBikeClient,
    private val hrManager: BleConnectionManager
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = NetworkModule.json

    private val _state = MutableStateFlow(
        AirBikeRecordingState(
            config = loadSavedConfig(),
            intervalProgress = AirBikeIntervalEngine.evaluate(loadSavedConfig(), 0)
        )
    )
    val state: StateFlow<AirBikeRecordingState> = _state.asStateFlow()

    private val samplesLock = Any()
    private val timeSecSamples = mutableListOf<Int>()
    private val wattsSamples = mutableListOf<Int>()
    private val cadenceSamples = mutableListOf<Int>()
    private val hrSamples = mutableListOf<Int>()
    private val resistanceTenthsSamples = mutableListOf<Int>()

    private var wattsSum: Long = 0L
    private var wattsCount: Int = 0
    private var maxWattsSeen: Int = 0
    private var cadenceSum: Long = 0L
    private var cadenceCount: Int = 0
    private var hrSum: Long = 0L
    private var hrCount: Int = 0
    private var maxHrSeen: Int = 0
    private var usedDirectBleHr = false
    private var usedBikeFtmsHr = false

    // Latest live telemetry cache
    @Volatile private var latestBikeData: FtmsIndoorBikeData? = null
    @Volatile private var latestBikePacketMs: Long = 0L
    @Volatile private var latestDirectHrBpm: Int? = null
    @Volatile private var latestDirectHrMs: Long = 0L
    @Volatile private var latestBikeHrBpm: Int? = null
    @Volatile private var latestBikeHrMs: Long = 0L

    private var baseFtmsDistanceMeters: Int? = null
    private var accumulatedDistanceMeters: Double = 0.0
    private var baseFtmsCaloriesKcal: Int? = null
    private var accumulatedWorkJoules: Double = 0.0

    private var activeRideId: String? = null
    private var activeStartMs: Long = 0L
    private var activeStartLocalIso: String = ""
    private var activeDeviceAddress: String = ""
    private var activeDeviceName: String = ""

    private var bikeCollectorJob: Job? = null
    private var hrCollectorJob: Job? = null
    private var tickerJob: Job? = null
    private var statusBridgeJob: Job? = null

    init {
        statusBridgeJob = scope.launch {
            launch {
                bikeClient.status.collect { bikeSt ->
                    _state.update { cur ->
                        val live = bikeSt.liveData
                        val bikeRes = live?.resistanceLevel
                        cur.copy(
                            bikeConnectionState = bikeSt.connectionState,
                            liveWatts = if (cur.isRecording) cur.liveWatts else (live?.instantPowerWatts ?: 0),
                            liveCadenceRpm = if (cur.isRecording) cur.liveCadenceRpm else (live?.instantCadenceRpm?.roundToInt() ?: 0),
                            liveResistanceLevel = if (cur.isRecording) {
                                bikeRes ?: cur.liveResistanceLevel
                            } else {
                                bikeRes ?: cur.manualVprLevel?.toDouble()
                            },
                            liveResistanceRaw = live?.resistanceLevelRaw ?: cur.liveResistanceRaw,
                            isResistanceFromBike = bikeRes != null || cur.isResistanceFromBike
                        )
                    }
                }
            }
            launch {
                hrManager.status.collect { hrSt ->
                    _state.update { cur ->
                        cur.copy(
                            hrConnectionState = hrSt.connectionState,
                            liveHrBpm = if (cur.isRecording) cur.liveHrBpm else hrSt.liveBpm
                        )
                    }
                }
            }
        }
    }

    private fun loadSavedConfig(): AirBikeIntervalConfig {
        val mode = runCatching { AirBikeRideMode.valueOf(credentials.airBikeRideMode) }
            .getOrDefault(AirBikeRideMode.INTERVALS)
        return AirBikeIntervalConfig(
            mode = mode,
            intervalsCount = credentials.airBikeIntervalsCount,
            sprintSec = credentials.airBikeSprintSec,
            easySec = credentials.airBikeEasySec,
            warmupSec = credentials.airBikeWarmupSec,
            cooldownSec = credentials.airBikeCooldownSec,
            audioCuesEnabled = credentials.airBikeAudioCues
        )
    }

    fun updateIntervalConfig(updated: AirBikeIntervalConfig) {
        val sanitized = updated.copy(
            intervalsCount = updated.intervalsCount.coerceIn(1, 30),
            sprintSec = updated.sprintSec.coerceIn(5, 180),
            easySec = updated.easySec.coerceIn(5, 300),
            warmupSec = updated.warmupSec.coerceIn(0, 900),
            cooldownSec = updated.cooldownSec.coerceIn(0, 900)
        )
        credentials.airBikeRideMode = sanitized.mode.name
        credentials.airBikeIntervalsCount = sanitized.intervalsCount
        credentials.airBikeSprintSec = sanitized.sprintSec
        credentials.airBikeEasySec = sanitized.easySec
        credentials.airBikeWarmupSec = sanitized.warmupSec
        credentials.airBikeCooldownSec = sanitized.cooldownSec
        credentials.airBikeAudioCues = sanitized.audioCuesEnabled

        _state.update { cur ->
            cur.copy(
                config = sanitized,
                intervalProgress = AirBikeIntervalEngine.evaluate(sanitized, cur.intervalTimerSec)
            )
        }
    }

    fun reloadSavedConfig() {
        if (_state.value.isRecording) return
        val loaded = loadSavedConfig()
        _state.update { cur ->
            cur.copy(
                config = loaded,
                intervalProgress = AirBikeIntervalEngine.evaluate(loaded, 0)
            )
        }
    }

    fun setManualVprLevel(level: Int?) {
        val clamped = level?.coerceIn(1, 8)
        _state.update { cur ->
            cur.copy(
                manualVprLevel = clamped,
                liveResistanceLevel = if (cur.isResistanceFromBike) cur.liveResistanceLevel else clamped?.toDouble()
            )
        }
    }

    fun recoverDanglingRides() {
        scope.launch(Dispatchers.IO) {
            if (_state.value.isRecording) return@launch
            val dangling = dao.getInProgressLocalRides()
            for (r in dangling) {
                if (r.movingTimeSec >= 10) {
                    dao.upsertLocalRide(r.copy(isInProgress = false))
                } else {
                    dao.deleteLocalRide(r.rideId)
                }
            }
        }
    }

    fun startRide(
        bikeAddress: String,
        bikeName: String,
        hrAddress: String,
        hrName: String
    ): Boolean {
        if (_state.value.isRecording) return true
        val cleanBikeAddr = bikeAddress.trim()
        val cleanBikeName = bikeName.trim().ifBlank { TrainingConfig.DEFAULT_AIRBIKE_GEAR_NAME }
        val rideId = "local_ride_${UUID.randomUUID()}"
        val startMs = System.currentTimeMillis()
        val startIso = LocalDateTime.ofInstant(Instant.ofEpochMilli(startMs), ZoneId.systemDefault())
            .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)

        synchronized(samplesLock) {
            timeSecSamples.clear()
            wattsSamples.clear()
            cadenceSamples.clear()
            hrSamples.clear()
            resistanceTenthsSamples.clear()
            wattsSum = 0L
            wattsCount = 0
            maxWattsSeen = 0
            cadenceSum = 0L
            cadenceCount = 0
            hrSum = 0L
            hrCount = 0
            maxHrSeen = 0
            usedDirectBleHr = false
            usedBikeFtmsHr = false
        }

        latestBikeData = bikeClient.status.value.liveData
        latestBikePacketMs = bikeClient.status.value.lastPacketMs
        latestDirectHrBpm = hrManager.status.value.liveBpm
        latestDirectHrMs = if (latestDirectHrBpm != null) startMs else 0L
        latestBikeHrBpm = latestBikeData?.heartRateBpm
        latestBikeHrMs = if (latestBikeHrBpm != null) latestBikePacketMs else 0L

        baseFtmsDistanceMeters = latestBikeData?.totalDistanceMeters
        accumulatedDistanceMeters = 0.0
        baseFtmsCaloriesKcal = latestBikeData?.totalEnergyKcal
        accumulatedWorkJoules = 0.0

        activeRideId = rideId
        activeStartMs = startMs
        activeStartLocalIso = startIso
        activeDeviceAddress = cleanBikeAddr
        activeDeviceName = cleanBikeName

        val cfg = _state.value.config
        val initialProg = AirBikeIntervalEngine.evaluate(cfg, 0)
        val initialManualVpr = _state.value.manualVprLevel
        val bikeRes = latestBikeData?.resistanceLevel

        _state.value = AirBikeRecordingState(
            isRecording = true,
            isPaused = false,
            rideId = rideId,
            deviceAddress = cleanBikeAddr,
            deviceName = cleanBikeName,
            startedAtMs = startMs,
            elapsedSec = 0,
            intervalTimerSec = 0,
            config = cfg,
            intervalProgress = initialProg,
            liveWatts = latestBikeData?.instantPowerWatts ?: 0,
            liveCadenceRpm = latestBikeData?.instantCadenceRpm?.roundToInt() ?: 0,
            liveSpeedKmh = latestBikeData?.instantSpeedKmh,
            liveResistanceLevel = bikeRes ?: initialManualVpr?.toDouble(),
            liveResistanceRaw = latestBikeData?.resistanceLevelRaw,
            isResistanceFromBike = bikeRes != null,
            manualVprLevel = initialManualVpr,
            liveHrBpm = latestDirectHrBpm ?: latestBikeHrBpm,
            activeHrSource = when {
                latestDirectHrBpm != null -> "BLE_STRAP"
                latestBikeHrBpm != null -> "BIKE_FTMS"
                else -> "NONE"
            },
            bikeConnectionState = bikeClient.status.value.connectionState,
            hrConnectionState = hrManager.status.value.connectionState
        )

        if (cleanBikeAddr.isNotBlank()) {
            bikeClient.connectBike(cleanBikeAddr, cleanBikeName, autoReconnect = true, preferAutoConnect = false)
        }
        if (hrAddress.isNotBlank()) {
            hrManager.connectHeartRateDevice(hrAddress, hrName.ifBlank { "Garmin HRM" }, autoReconnect = true, preferAutoConnect = false)
        }

        BleRecordingService.start(appContext)

        bikeCollectorJob?.cancel()
        bikeCollectorJob = scope.launch {
            bikeClient.bikeDataFlow.collect { pkt ->
                latestBikeData = pkt
                latestBikePacketMs = pkt.timestampMs
                if (pkt.heartRateBpm != null) {
                    latestBikeHrBpm = pkt.heartRateBpm
                    latestBikeHrMs = pkt.timestampMs
                }
                if (baseFtmsDistanceMeters == null && pkt.totalDistanceMeters != null) {
                    baseFtmsDistanceMeters = pkt.totalDistanceMeters
                }
                if (baseFtmsCaloriesKcal == null && pkt.totalEnergyKcal != null) {
                    baseFtmsCaloriesKcal = pkt.totalEnergyKcal
                }
                _state.update { cur ->
                    if (!cur.isRecording) cur
                    else cur.copy(
                        liveWatts = pkt.instantPowerWatts ?: cur.liveWatts,
                        liveCadenceRpm = pkt.instantCadenceRpm?.roundToInt() ?: cur.liveCadenceRpm,
                        liveSpeedKmh = pkt.instantSpeedKmh ?: cur.liveSpeedKmh,
                        liveResistanceLevel = pkt.resistanceLevel ?: cur.liveResistanceLevel,
                        liveResistanceRaw = pkt.resistanceLevelRaw ?: cur.liveResistanceRaw,
                        isResistanceFromBike = pkt.resistanceLevel != null || cur.isResistanceFromBike
                    )
                }
            }
        }

        hrCollectorJob?.cancel()
        hrCollectorJob = scope.launch {
            hrManager.heartRateMeasurements.collect { m ->
                latestDirectHrBpm = m.bpm
                latestDirectHrMs = m.timestampMs
                _state.update { cur ->
                    if (!cur.isRecording) cur
                    else cur.copy(
                        liveHrBpm = m.bpm,
                        activeHrSource = "BLE_STRAP"
                    )
                }
            }
        }

        tickerJob?.cancel()
        tickerJob = scope.launch {
            var lastCheckpointMs = startMs
            while (isActive && _state.value.isRecording) {
                delay(1_000L)
                val cur = _state.value
                if (!cur.isRecording) break
                if (cur.isPaused) continue

                val now = System.currentTimeMillis()
                val nextElapsed = cur.elapsedSec + 1
                val prevTimer = cur.intervalTimerSec
                val nextTimer = prevTimer + 1
                val prog = AirBikeIntervalEngine.evaluate(cur.config, nextTimer, prevTimer)

                if (cur.config.audioCuesEnabled && prog.beepEvent != null) {
                    playBeep(prog.beepEvent)
                }

                sampleOneSecond(
                    tSec = nextElapsed,
                    nowMs = now,
                    nextTimerSec = nextTimer,
                    prog = prog
                )

                if (now - lastCheckpointMs >= TrainingConfig.BLE_HR_CHECKPOINT_INTERVAL_MS) {
                    lastCheckpointMs = now
                    checkpointToRoom(isInProgress = true, endEpochMs = now, customTitle = null)
                }
            }
        }

        return true
    }

    fun togglePause() {
        _state.update { cur ->
            if (!cur.isRecording) cur else cur.copy(isPaused = !cur.isPaused)
        }
    }

    fun skipCurrentPhase() {
        _state.update { cur ->
            if (!cur.isRecording || cur.config.mode != AirBikeRideMode.INTERVALS) return@update cur
            val nextStart = AirBikeIntervalEngine.nextPhaseStartSec(cur.config, cur.intervalTimerSec)
            val nextProg = AirBikeIntervalEngine.evaluate(cur.config, nextStart)
            if (cur.config.audioCuesEnabled) {
                when (nextProg.phase) {
                    IntervalPhase.SPRINT -> playBeep(IntervalBeepEvent.START_SPRINT)
                    IntervalPhase.EASY -> playBeep(IntervalBeepEvent.START_EASY)
                    IntervalPhase.COOLDOWN -> playBeep(IntervalBeepEvent.START_COOLDOWN)
                    IntervalPhase.COMPLETED -> playBeep(IntervalBeepEvent.WORKOUT_DONE)
                    else -> Unit
                }
            }
            cur.copy(
                intervalTimerSec = nextStart,
                intervalProgress = nextProg
            )
        }
    }

    fun addOneInterval() {
        _state.update { cur ->
            if (cur.config.mode != AirBikeRideMode.INTERVALS) return@update cur
            val updatedCfg = cur.config.copy(intervalsCount = (cur.config.intervalsCount + 1).coerceAtMost(30))
            cur.copy(
                config = updatedCfg,
                intervalProgress = AirBikeIntervalEngine.evaluate(updatedCfg, cur.intervalTimerSec)
            )
        }
    }

    fun toggleAudioCues() {
        val curCfg = _state.value.config
        updateIntervalConfig(curCfg.copy(audioCuesEnabled = !curCfg.audioCuesEnabled))
    }

    private fun sampleOneSecond(
        tSec: Int,
        nowMs: Long,
        nextTimerSec: Int,
        prog: IntervalProgress
    ) {
        val bikeFresh = nowMs - latestBikePacketMs <= 4_000L
        val pkt = if (bikeFresh) latestBikeData else null

        val watts = pkt?.instantPowerWatts ?: 0
        val cadence = pkt?.instantCadenceRpm?.roundToInt()
            ?: if (bikeFresh) 0 else -1

        // HR Priority: Direct Garmin BLE strap first -> automatic fallback to FTMS bike HR
        val directFresh = latestDirectHrBpm != null && (nowMs - latestDirectHrMs <= 5_000L)
        val bikeHrFresh = latestBikeHrBpm != null && (nowMs - latestBikeHrMs <= 5_000L)
        val (hrValue, hrSource) = when {
            directFresh -> {
                usedDirectBleHr = true
                latestDirectHrBpm!! to "BLE_STRAP"
            }
            bikeHrFresh -> {
                usedBikeFtmsHr = true
                latestBikeHrBpm!! to "BIKE_FTMS"
            }
            else -> -1 to "NONE"
        }

        // VPR Resistance (tenths precision so 4.2 -> 42 and 4 -> 40)
        val effectiveResLevel = pkt?.resistanceLevel
            ?: _state.value.liveResistanceLevel
            ?: _state.value.manualVprLevel?.toDouble()
        val resTenths = effectiveResLevel?.let { (it * 10.0).roundToInt() } ?: -1

        // Distance: prefer FTMS cumulative totalDistance delta, else integrate speed
        val ftmsDist = pkt?.totalDistanceMeters
        val distMeters = if (ftmsDist != null) {
            val base = baseFtmsDistanceMeters ?: ftmsDist.also { baseFtmsDistanceMeters = it }
            val delta = (ftmsDist - base).coerceAtLeast(0).toDouble()
            accumulatedDistanceMeters = maxOf(accumulatedDistanceMeters, delta)
            accumulatedDistanceMeters
        } else {
            val speedKmh = pkt?.instantSpeedKmh ?: 0.0
            if (speedKmh > 0.0) {
                accumulatedDistanceMeters += speedKmh / 3.6
            }
            accumulatedDistanceMeters
        }

        // Calories: prefer FTMS totalEnergyKcal delta, else mechanical work (1 kJ ≈ 1 kcal)
        accumulatedWorkJoules += watts.toDouble()
        val ftmsCal = pkt?.totalEnergyKcal
        val calories = if (ftmsCal != null) {
            val base = baseFtmsCaloriesKcal ?: ftmsCal.also { baseFtmsCaloriesKcal = it }
            (ftmsCal - base).coerceAtLeast(0)
        } else {
            (accumulatedWorkJoules / 1000.0).roundToInt()
        }

        val avgW: Int
        val maxW: Int
        val avgHr: Int?
        val maxHr: Int?
        val count: Int
        val spark: List<AirBikeSparkPoint>

        synchronized(samplesLock) {
            timeSecSamples += tSec
            wattsSamples += watts
            cadenceSamples += cadence
            hrSamples += hrValue
            resistanceTenthsSamples += resTenths

            if (watts > 0) {
                wattsSum += watts
                wattsCount += 1
                if (watts > maxWattsSeen) maxWattsSeen = watts
            }
            if (cadence > 0) {
                cadenceSum += cadence
                cadenceCount += 1
            }
            if (hrValue > 0) {
                hrSum += hrValue
                hrCount += 1
                if (hrValue > maxHrSeen) maxHrSeen = hrValue
            }

            count = timeSecSamples.size
            avgW = if (wattsCount > 0) (wattsSum.toDouble() / wattsCount).roundToInt() else 0
            maxW = maxWattsSeen
            avgHr = if (hrCount > 0) (hrSum.toDouble() / hrCount).roundToInt() else null
            maxHr = if (maxHrSeen > 0) maxHrSeen else null

            val startIdx = (count - 90).coerceAtLeast(0)
            spark = (startIdx until count).map { idx ->
                AirBikeSparkPoint(
                    tSec = timeSecSamples[idx],
                    watts = wattsSamples[idx],
                    cadenceRpm = cadenceSamples[idx].coerceAtLeast(0)
                )
            }
        }

        _state.update { cur ->
            cur.copy(
                elapsedSec = tSec,
                intervalTimerSec = nextTimerSec,
                intervalProgress = prog,
                liveWatts = watts,
                avgWatts = avgW,
                maxWatts = maxW,
                liveCadenceRpm = cadence.coerceAtLeast(0),
                liveSpeedKmh = pkt?.instantSpeedKmh ?: cur.liveSpeedKmh,
                liveResistanceLevel = effectiveResLevel,
                liveResistanceRaw = pkt?.resistanceLevelRaw ?: cur.liveResistanceRaw,
                isResistanceFromBike = pkt?.resistanceLevel != null || cur.isResistanceFromBike,
                liveHrBpm = hrValue.takeIf { it > 0 },
                avgHrBpm = avgHr,
                maxHrBpm = maxHr,
                activeHrSource = hrSource,
                distanceMeters = distMeters,
                caloriesKcal = calories,
                sampleCount = count,
                recentSparkline = spark
            )
        }
    }

    fun stopAndSave(
        customTitle: String? = null,
        discard: Boolean = false,
        onComplete: ((savedRideId: String?, summary: String) -> Unit)? = null
    ) {
        if (!_state.value.isRecording) return
        val endMs = System.currentTimeMillis()
        val rideId = activeRideId

        bikeCollectorJob?.cancel()
        bikeCollectorJob = null
        hrCollectorJob?.cancel()
        hrCollectorJob = null
        tickerJob?.cancel()
        tickerJob = null

        bikeClient.setAutoReconnect(false)
        bikeClient.disconnectBike()
        hrManager.setAutoReconnect(false)
        hrManager.disconnectHeartRate()
        BleRecordingService.stopIfIdle(appContext)

        scope.launch {
            val savedEntity = if (discard) {
                if (rideId != null) {
                    withContext(Dispatchers.IO) { dao.deleteLocalRide(rideId) }
                }
                null
            } else {
                checkpointToRoom(isInProgress = false, endEpochMs = endMs, customTitle = customTitle)
            }

            val summary = when {
                discard -> "Discarded Air-Bike ride."
                savedEntity != null && savedEntity.movingTimeSec >= 5 -> {
                    val durMin = (savedEntity.movingTimeSec / 60.0).roundToInt().coerceAtLeast(1)
                    val vprPart = savedEntity.vprLevelSummary?.let { " · VPR $it" }.orEmpty()
                    val hrPart = savedEntity.avgHr?.let { " · HR $it/${savedEntity.maxHr ?: "—"}" }.orEmpty()
                    "Saved ${savedEntity.name} (${durMin}m$vprPart$hrPart)"
                }
                else -> {
                    if (rideId != null) {
                        withContext(Dispatchers.IO) { dao.deleteLocalRide(rideId) }
                    }
                    "Stopped Air-Bike ride (too short to save)."
                }
            }

            val savedId = if (!discard && savedEntity != null && savedEntity.movingTimeSec >= 5) savedEntity.rideId else null
            activeRideId = null
            val savedCfg = loadSavedConfig()
            _state.value = AirBikeRecordingState(
                isRecording = false,
                config = savedCfg,
                intervalProgress = AirBikeIntervalEngine.evaluate(savedCfg, 0),
                lastSavedRideId = savedId,
                lastSavedMessage = summary
            )
            onComplete?.invoke(savedId, summary)
        }
    }

    private suspend fun checkpointToRoom(
        isInProgress: Boolean,
        endEpochMs: Long,
        customTitle: String?
    ): LocalRideEntity? {
        val rid = activeRideId ?: return null
        val curState = _state.value

        val snapshot: LocalRideEntity? = synchronized(samplesLock) {
            if (timeSecSamples.isEmpty()) return@synchronized null
            val movingSec = timeSecSamples.lastOrNull()?.coerceAtLeast(1) ?: 1
            val avgW = if (wattsCount > 0) wattsSum.toDouble() / wattsCount else null
            val avgCad = if (cadenceCount > 0) cadenceSum.toDouble() / cadenceCount else null
            val avgHr = if (hrCount > 0) (hrSum.toDouble() / hrCount).roundToInt() else null
            val maxHr = maxHrSeen.takeIf { it > 0 }
            val hrSrc = when {
                usedDirectBleHr -> "BLE_STRAP"
                usedBikeFtmsHr -> "BIKE_FTMS"
                else -> "NONE"
            }

            val validResTenths = resistanceTenthsSamples.filter { it >= 0 }
            val avgVpr = if (validResTenths.isNotEmpty()) {
                validResTenths.average() / 10.0
            } else null
            val vprSummary = summarizeVprTenths(validResTenths)

            val defaultName = when (curState.config.mode) {
                AirBikeRideMode.INTERVALS -> "Air-Bike ${curState.config.summaryLabel()}"
                AirBikeRideMode.FREE_RIDE -> "Air-Bike Ride"
            }
            val title = customTitle?.trim()?.takeIf { it.isNotBlank() } ?: defaultName

            LocalRideEntity(
                rideId = rid,
                name = title,
                deviceAddress = activeDeviceAddress,
                deviceName = activeDeviceName,
                startLocalIso = activeStartLocalIso,
                startEpochMs = activeStartMs,
                endEpochMs = maxOf(endEpochMs, activeStartMs + movingSec * 1_000L),
                movingTimeSec = movingSec,
                distanceMeters = curState.distanceMeters,
                totalCaloriesKcal = curState.caloriesKcal.takeIf { it > 0 },
                avgCadenceRpm = avgCad,
                avgWatts = avgW,
                maxWatts = maxWattsSeen.takeIf { it > 0 },
                avgHr = avgHr,
                maxHr = maxHr,
                hrSource = hrSrc,
                vprLevelSummary = vprSummary,
                avgVprLevel = avgVpr,
                intervalConfigLabel = curState.config.summaryLabel(),
                timeJson = json.encodeToString(timeSecSamples.toList()),
                wattsJson = json.encodeToString(wattsSamples.toList()),
                cadenceJson = json.encodeToString(cadenceSamples.toList()),
                heartRateJson = json.encodeToString(hrSamples.toList()),
                resistanceTenthsJson = json.encodeToString(resistanceTenthsSamples.toList()),
                isInProgress = isInProgress
            )
        }

        if (snapshot != null) {
            withContext(Dispatchers.IO) {
                dao.upsertLocalRide(snapshot)
            }
        }
        return snapshot
    }

    private fun playBeep(event: IntervalBeepEvent) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
                try {
                    when (event) {
                        IntervalBeepEvent.COUNTDOWN_TICK -> {
                            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
                            delay(150)
                        }
                        IntervalBeepEvent.START_SPRINT -> {
                            tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 320)
                            delay(360)
                        }
                        IntervalBeepEvent.START_EASY -> {
                            tg.startTone(ToneGenerator.TONE_PROP_ACK, 260)
                            delay(300)
                        }
                        IntervalBeepEvent.START_COOLDOWN -> {
                            tg.startTone(ToneGenerator.TONE_PROP_PROMPT, 350)
                            delay(400)
                        }
                        IntervalBeepEvent.WORKOUT_DONE -> {
                            tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 500)
                            delay(550)
                        }
                    }
                } finally {
                    tg.release()
                }
            }
        }
    }

    companion object {
        fun summarizeVprTenths(tenths: List<Int>): String? {
            if (tenths.isEmpty()) return null
            val minT = tenths.min()
            val maxT = tenths.max()
            val minStr = FtmsIndoorBikeParser.formatResistanceValue(minT / 10.0)
            val maxStr = FtmsIndoorBikeParser.formatResistanceValue(maxT / 10.0)
            return if (abs(maxT - minT) <= 1) {
                val avgT = tenths.average() / 10.0
                FtmsIndoorBikeParser.formatResistanceValue(avgT)
            } else {
                "$minStr–$maxStr"
            }
        }
    }
}
