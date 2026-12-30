package com.traininghub.app.data.healthconnect

import android.content.Context
import android.content.Intent
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.HealthConnectExportEntity
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.local.TrainingDao
import com.traininghub.app.domain.model.RideDetailData
import com.traininghub.app.domain.model.WorkoutHrDetail
import com.traininghub.app.domain.model.WorkoutLogRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.reflect.KClass

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_OR_INSTALL_REQUIRED,
    UNSUPPORTED
}

data class HealthConnectStatus(
    val availability: HealthConnectAvailability = HealthConnectAvailability.UNSUPPORTED,
    val grantedPermissions: Set<String> = emptySet(),
    val historyReadSupported: Boolean = false,
    val historyReadGranted: Boolean = false,
    val lastSyncEpochMs: Long = 0L,
    val autoShareBleWorkouts: Boolean = false
) {
    val readPermissionsGrantedCount: Int
        get() = HealthConnectRepository.READ_PERMISSIONS.count { it in grantedPermissions }
    val readPermissionsTotalCount: Int
        get() = HealthConnectRepository.READ_PERMISSIONS.size
    val writePermissionsGrantedCount: Int
        get() = HealthConnectRepository.WRITE_PERMISSIONS.count { it in grantedPermissions }
    val writePermissionsTotalCount: Int
        get() = HealthConnectRepository.WRITE_PERMISSIONS.size
    val isConnected: Boolean
        get() = availability == HealthConnectAvailability.AVAILABLE &&
            (readPermissionsGrantedCount > 0 || writePermissionsGrantedCount > 0)
    val canReadAny: Boolean
        get() = availability == HealthConnectAvailability.AVAILABLE && readPermissionsGrantedCount > 0
    val canWriteWorkouts: Boolean
        get() = availability == HealthConnectAvailability.AVAILABLE &&
            HealthConnectRepository.PERM_WRITE_EXERCISE in grantedPermissions
    val canWriteHeartRate: Boolean
        get() = availability == HealthConnectAvailability.AVAILABLE &&
            HealthConnectRepository.PERM_WRITE_HEART_RATE in grantedPermissions
}

data class HealthConnectSyncSummary(
    val dailyDaysUpdated: Int = 0,
    val exercisesSynced: Int = 0,
    val bodyweightsMerged: Int = 0,
    val warnings: List<String> = emptyList()
) {
    fun toSummaryString(): String {
        val parts = mutableListOf<String>()
        if (dailyDaysUpdated > 0) parts += "$dailyDaysUpdated recovery days"
        if (exercisesSynced > 0) parts += "$exercisesSynced activities"
        if (bodyweightsMerged > 0) parts += "$bodyweightsMerged weigh-ins"
        if (warnings.isNotEmpty()) parts += "Warnings: ${warnings.joinToString("; ")}"
        return if (parts.isEmpty()) "Health Connect up to date" else "Health Connect: ${parts.joinToString(", ")}"
    }
}

/**
 * Bidirectional Android Health Connect repository (Google Health / Fitbit / Pixel Watch / Garmin bridge).
 *
 * - Reads Sleep, Resting HR, overnight HRV, Weight, Body Fat, aggregated Steps & Calories, and external Exercise sessions.
 * - Writes Training Hub workouts & 1 Hz Garmin BLE HR streams with deterministic `clientRecordId`s.
 */
class HealthConnectRepository(
    context: Context,
    private val dao: TrainingDao,
    private val credentials: SecureCredentialStore
) {
    private val appContext = context.applicationContext

    private val _status = MutableStateFlow(
        HealthConnectStatus(
            lastSyncEpochMs = credentials.healthConnectLastSyncMs,
            autoShareBleWorkouts = credentials.healthConnectAutoShareBleWorkouts
        )
    )
    val status: StateFlow<HealthConnectStatus> = _status.asStateFlow()

    fun checkAvailability(): HealthConnectAvailability = when (HealthConnectClient.getSdkStatus(appContext)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.UPDATE_OR_INSTALL_REQUIRED
        else -> HealthConnectAvailability.UNSUPPORTED
    }

    private fun getClientOrNull(): HealthConnectClient? {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return null
        return runCatching { HealthConnectClient.getOrCreate(appContext) }.getOrNull()
    }

    suspend fun refreshStatus(): HealthConnectStatus = withContext(Dispatchers.IO) {
        val availability = checkAvailability()
        val client = if (availability == HealthConnectAvailability.AVAILABLE) getClientOrNull() else null
        val granted = if (client != null) {
            runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        } else {
            emptySet()
        }
        val historySupported = if (client != null) {
            runCatching {
                client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
                    HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
            }.getOrDefault(false)
        } else {
            false
        }

        val updated = HealthConnectStatus(
            availability = availability,
            grantedPermissions = granted,
            historyReadSupported = historySupported,
            historyReadGranted = PERM_READ_HISTORY in granted,
            lastSyncEpochMs = credentials.healthConnectLastSyncMs,
            autoShareBleWorkouts = credentials.healthConnectAutoShareBleWorkouts
        )
        _status.value = updated
        updated
    }

    fun setAutoShareBleWorkouts(enabled: Boolean) {
        credentials.healthConnectAutoShareBleWorkouts = enabled
        _status.value = _status.value.copy(autoShareBleWorkouts = enabled)
    }

    fun buildHealthConnectSettingsIntent(): Intent =
        Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Pulls granted Health Connect data types (Sleep, RHR, HRV, Weight, Body Fat, aggregated Steps & Calories,
     * and external Exercise sessions) into Room SQLite.
     */
    suspend fun syncFromHealthConnect(forceFull: Boolean = false): Result<HealthConnectSyncSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val st = refreshStatus()
                require(st.availability == HealthConnectAvailability.AVAILABLE) {
                    "Health Connect is not available on this device."
                }
                require(st.canReadAny) {
                    "Grant Health Connect read permissions in Settings first."
                }
                val client = getClientOrNull() ?: error("Could not initialize Health Connect client.")
                val granted = st.grantedPermissions
                val zone = ZoneId.systemDefault()
                val now = Instant.now()
                val today = LocalDate.now(zone)

                // Respect Health Connect's 30-day default read window unless full history permission is granted
                val hasHistory = st.historyReadGranted
                val dailyLookbackDays = when {
                    hasHistory && forceFull -> 90L
                    hasHistory -> 45L
                    else -> 29L
                }
                val weightLookbackDays = if (hasHistory) 365L else 29L

                val dailyStartInstant = today.minusDays(dailyLookbackDays).atStartOfDay(zone).toInstant()
                val weightStartInstant = today.minusDays(weightLookbackDays).atStartOfDay(zone).toInstant()

                val warnings = mutableListOf<String>()
                val existingByDate = dao.getAllHealthConnectDaily().associateBy { it.date }.toMutableMap()
                val touchedDates = hashSetOf<String>()

                fun mutateDay(dateIso: String, block: (HealthConnectDailyEntity) -> HealthConnectDailyEntity) {
                    val cur = existingByDate[dateIso] ?: HealthConnectDailyEntity(date = dateIso)
                    existingByDate[dateIso] = block(cur).copy(updatedAtMs = System.currentTimeMillis())
                    touchedDates += dateIso
                }

                // 1. Sleep sessions (bucket by wake-up local date so overnight sleep counts for that morning)
                if (PERM_READ_SLEEP in granted) {
                    runCatching {
                        val sessions = readAllPages(client, SleepSessionRecord::class, dailyStartInstant, now)
                        val byWakeDate = sessions.groupBy { it.endTime.atZone(zone).toLocalDate().toString() }
                        for ((dateIso, list) in byWakeDate) {
                            var totalMin = 0
                            var deepMin = 0
                            var remMin = 0
                            var lightMin = 0
                            var awakeMin = 0
                            var hasDeep = false
                            var hasRem = false
                            var hasLight = false
                            var hasAwake = false

                            for (s in list) {
                                val sum = HealthConnectMapper.summarizeSleepStages(s.startTime, s.endTime, s.stages)
                                totalMin += sum.totalSleepMin
                                sum.deepMin?.let { deepMin += it; hasDeep = true }
                                sum.remMin?.let { remMin += it; hasRem = true }
                                sum.lightMin?.let { lightMin += it; hasLight = true }
                                sum.awakeMin?.let { awakeMin += it; hasAwake = true }
                            }
                            if (totalMin > 0) {
                                mutateDay(dateIso) {
                                    it.copy(
                                        sleepDurationMin = totalMin,
                                        deepSleepMin = if (hasDeep) deepMin else it.deepSleepMin,
                                        remSleepMin = if (hasRem) remMin else it.remSleepMin,
                                        lightSleepMin = if (hasLight) lightMin else it.lightSleepMin,
                                        awakeSleepMin = if (hasAwake) awakeMin else it.awakeSleepMin
                                    )
                                }
                            }
                        }
                    }.onFailure { warnings += "Sleep: ${it.message}" }
                }

                // 2. Resting Heart Rate (latest reading per local date)
                if (PERM_READ_RHR in granted) {
                    runCatching {
                        val records = readAllPages(client, RestingHeartRateRecord::class, dailyStartInstant, now)
                        val byDate = records.groupBy { it.time.atZone(zone).toLocalDate().toString() }
                        for ((dateIso, list) in byDate) {
                            val latest = list.maxByOrNull { it.time } ?: continue
                            val bpm = latest.beatsPerMinute.toInt()
                            if (bpm in 25..180) {
                                mutateDay(dateIso) { it.copy(restingHrBpm = bpm) }
                            }
                        }
                    }.onFailure { warnings += "Resting HR: ${it.message}" }
                }

                // 3. Overnight HRV (RMSSD in milliseconds, daily average/latest)
                if (PERM_READ_HRV in granted) {
                    runCatching {
                        val records = readAllPages(client, HeartRateVariabilityRmssdRecord::class, dailyStartInstant, now)
                        val byDate = records.groupBy { it.time.atZone(zone).toLocalDate().toString() }
                        for ((dateIso, list) in byDate) {
                            val avgMs = list.map { it.heartRateVariabilityMillis }.filter { it > 0.0 }.average()
                            if (!avgMs.isNaN() && avgMs > 0.0) {
                                mutateDay(dateIso) { it.copy(hrvRmssdMs = (avgMs * 10.0).roundToInt() / 10.0) }
                            }
                        }
                    }.onFailure { warnings += "HRV: ${it.message}" }
                }

                // 4. Weight & Body Fat (and merge missing dates into body_measurements for lifting volume math!)
                var bodyweightsMerged = 0
                if (PERM_READ_WEIGHT in granted) {
                    runCatching {
                        val records = readAllPages(client, WeightRecord::class, weightStartInstant, now)
                        val existingHevyDates = dao.getAllBodyMeasurements().map { it.date }.toHashSet()
                        val newBodyMeasurements = mutableListOf<BodyMeasurementEntity>()
                        val byDate = records.groupBy { it.time.atZone(zone).toLocalDate().toString() }
                        for ((dateIso, list) in byDate) {
                            val latest = list.maxByOrNull { it.time } ?: continue
                            val kg = latest.weight.inKilograms
                            if (kg > 20.0 && kg < 350.0) {
                                val lb = kg * TrainingConfig.LB_PER_KG
                                mutateDay(dateIso) { it.copy(weightKg = kg, weightLb = lb) }
                                if (dateIso !in existingHevyDates) {
                                    newBodyMeasurements += BodyMeasurementEntity(
                                        date = dateIso,
                                        weightKg = kg,
                                        weightLb = lb
                                    )
                                }
                            }
                        }
                        if (newBodyMeasurements.isNotEmpty()) {
                            dao.upsertBodyMeasurements(newBodyMeasurements)
                            bodyweightsMerged = newBodyMeasurements.size
                        }
                    }.onFailure { warnings += "Weight: ${it.message}" }
                }

                if (PERM_READ_BODY_FAT in granted) {
                    runCatching {
                        val records = readAllPages(client, BodyFatRecord::class, weightStartInstant, now)
                        val byDate = records.groupBy { it.time.atZone(zone).toLocalDate().toString() }
                        for ((dateIso, list) in byDate) {
                            val latest = list.maxByOrNull { it.time } ?: continue
                            val pct = latest.percentage.value
                            if (pct in 1.0..75.0) {
                                mutateDay(dateIso) { it.copy(bodyFatPercent = (pct * 10.0).roundToInt() / 10.0) }
                            }
                        }
                    }.onFailure { warnings += "Body fat: ${it.message}" }
                }

                // 5. Deduplicated daily Steps & Calories via Health Connect aggregateGroupByPeriod
                val aggMetrics = buildSet {
                    if (PERM_READ_STEPS in granted) add(StepsRecord.COUNT_TOTAL)
                    if (PERM_READ_ACTIVE_CALORIES in granted) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                    if (PERM_READ_TOTAL_CALORIES in granted) add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
                }
                if (aggMetrics.isNotEmpty()) {
                    runCatching {
                        val startLocal = today.minusDays(dailyLookbackDays.coerceAtMost(29L)).atStartOfDay()
                        val endLocal = LocalDateTime.now(zone)
                        val buckets = client.aggregateGroupByPeriod(
                            AggregateGroupByPeriodRequest(
                                metrics = aggMetrics,
                                timeRangeFilter = TimeRangeFilter.between(startLocal, endLocal),
                                timeRangeSlicer = Period.ofDays(1)
                            )
                        )
                        for (b in buckets) {
                            val dateIso = b.startTime.toLocalDate().toString()
                            val steps = b.result[StepsRecord.COUNT_TOTAL]
                            val activeKcal = b.result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]
                                ?.inKilocalories?.roundToInt()
                            val totalKcal = b.result[TotalCaloriesBurnedRecord.ENERGY_TOTAL]
                                ?.inKilocalories?.roundToInt()
                            if (steps != null || activeKcal != null || totalKcal != null) {
                                mutateDay(dateIso) { cur ->
                                    cur.copy(
                                        steps = steps ?: cur.steps,
                                        activeCaloriesKcal = activeKcal ?: cur.activeCaloriesKcal,
                                        totalCaloriesKcal = totalKcal ?: cur.totalCaloriesKcal
                                    )
                                }
                            }
                        }
                    }.onFailure { warnings += "Daily activity: ${it.message}" }
                }

                val toSaveDaily = touchedDates.mapNotNull { existingByDate[it] }
                if (toSaveDaily.isNotEmpty()) {
                    dao.upsertHealthConnectDaily(toSaveDaily)
                }

                // 6. External Exercise Sessions (walks, runs, cardio from Google Health / Fitbit / Garmin,
                // excluding Training Hub's own written sessions)
                var exercisesCount = 0
                if (PERM_READ_EXERCISE in granted) {
                    runCatching {
                        val sessions = readAllPages(client, ExerciseSessionRecord::class, dailyStartInstant, now)
                        val ownPkg = appContext.packageName
                        val external = sessions
                            .filter { it.metadata.dataOrigin.packageName != ownPkg }
                            .sortedByDescending { it.startTime }
                            .take(40)

                        val canReadHr = PERM_READ_HR in granted
                        val canReadCal = PERM_READ_ACTIVE_CALORIES in granted

                        val mapped = external.mapIndexed { idx, s ->
                            val durMin = Duration.between(s.startTime, s.endTime)
                                .toMinutes()
                                .toInt()
                                .coerceAtLeast(1)
                            var avgHr: Int? = null
                            var maxHr: Int? = null
                            var activeKcal: Int? = null

                            // Enrich up to 15 newest external workouts with aggregate HR/calories
                            if (idx < 15 && (canReadHr || canReadCal)) {
                                val exMetrics = buildSet {
                                    if (canReadHr) {
                                        add(HeartRateRecord.BPM_AVG)
                                        add(HeartRateRecord.BPM_MAX)
                                    }
                                    if (canReadCal) {
                                        add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                                    }
                                }
                                runCatching {
                                    val agg = client.aggregate(
                                        AggregateRequest(
                                            metrics = exMetrics,
                                            timeRangeFilter = TimeRangeFilter.between(s.startTime, s.endTime)
                                        )
                                    )
                                    avgHr = agg[HeartRateRecord.BPM_AVG]?.toInt()
                                    maxHr = agg[HeartRateRecord.BPM_MAX]?.toInt()
                                    activeKcal = agg[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]
                                        ?.inKilocalories?.roundToInt()
                                }
                            }

                            val typeLabel = HealthConnectMapper.exerciseTypeLabel(s.exerciseType)
                            HealthConnectExerciseEntity(
                                id = s.metadata.id.ifBlank { "${s.startTime.toEpochMilli()}_${s.exerciseType}" },
                                title = s.title?.takeIf { it.isNotBlank() } ?: typeLabel,
                                exerciseType = s.exerciseType,
                                exerciseTypeLabel = typeLabel,
                                startEpochMs = s.startTime.toEpochMilli(),
                                endEpochMs = s.endTime.toEpochMilli(),
                                durationMin = durMin,
                                avgHr = avgHr,
                                maxHr = maxHr,
                                activeCaloriesKcal = activeKcal,
                                distanceMeters = null,
                                sourcePackage = s.metadata.dataOrigin.packageName,
                                notes = s.notes
                            )
                        }
                        if (mapped.isNotEmpty()) {
                            dao.upsertHealthConnectExercises(mapped)
                            exercisesCount = mapped.size
                        }
                    }.onFailure { warnings += "Exercises: ${it.message}" }
                }

                credentials.healthConnectLastSyncMs = System.currentTimeMillis()
                refreshStatus()

                HealthConnectSyncSummary(
                    dailyDaysUpdated = toSaveDaily.size,
                    exercisesSynced = exercisesCount,
                    bodyweightsMerged = bodyweightsMerged,
                    warnings = warnings
                )
            }
        }

    /**
     * Shares a synced lifting workout (with its full 1 Hz Garmin BLE HR stream when attached)
     * to Android Health Connect so it appears in Google Health.
     */
    suspend fun shareWorkout(workout: WorkoutLogRow): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val st = refreshStatus()
            require(st.availability == HealthConnectAvailability.AVAILABLE) {
                "Health Connect is not available on this device."
            }
            require(st.canWriteWorkouts) {
                "Grant Health Connect write permission (Exercise) in Settings → 3. Google Health / Health Connect first."
            }
            val client = getClientOrNull() ?: error("Health Connect client unavailable.")
            val bundle = HealthConnectMapper.buildWorkoutRecords(workout)
            val includeHr = st.canWriteHeartRate && bundle.heartRateRecord != null
            val response = client.insertRecords(bundle.toRecords(includeHeartRate = includeHr))

            val hcId = response.recordIdsList.firstOrNull()
            val hrWrittenCount = if (includeHr) bundle.hrSampleCount else 0
            dao.upsertHealthConnectExport(
                HealthConnectExportEntity(
                    clientRecordId = bundle.clientRecordId,
                    sourceKind = "workout",
                    sourceId = workout.workoutId,
                    exportedAtMs = System.currentTimeMillis(),
                    hcRecordId = hcId,
                    hrSampleCount = hrWrittenCount
                )
            )

            val hrNote = if (hrWrittenCount > 0) " + $hrWrittenCount 1 Hz HR samples" else ""
            "Shared \"${workout.title}\"$hrNote to Health Connect (Google Health)"
        }
    }

    /**
     * Shares an Air-Bike ride (and second-by-second HR stream if available) to Health Connect.
     */
    suspend fun shareRide(detail: RideDetailData): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val st = refreshStatus()
            require(st.availability == HealthConnectAvailability.AVAILABLE) {
                "Health Connect is not available on this device."
            }
            require(st.canWriteWorkouts) {
                "Grant Health Connect write permission (Exercise) in Settings first."
            }
            val client = getClientOrNull() ?: error("Health Connect client unavailable.")
            val bundle = HealthConnectMapper.buildRideRecords(detail)
            val includeHr = st.canWriteHeartRate && bundle.heartRateRecord != null
            val response = client.insertRecords(bundle.toRecords(includeHeartRate = includeHr))

            val hrWrittenCount = if (includeHr) bundle.hrSampleCount else 0
            dao.upsertHealthConnectExport(
                HealthConnectExportEntity(
                    clientRecordId = bundle.clientRecordId,
                    sourceKind = "ride",
                    sourceId = detail.ride.rideId,
                    exportedAtMs = System.currentTimeMillis(),
                    hcRecordId = response.recordIdsList.firstOrNull(),
                    hrSampleCount = hrWrittenCount
                )
            )
            val hrNote = if (hrWrittenCount > 0) " + $hrWrittenCount HR samples" else ""
            "Shared \"${detail.ride.name}\"$hrNote to Health Connect (Google Health)"
        }
    }

    /**
     * Shares a standalone recorded Garmin BLE HR session to Health Connect.
     */
    suspend fun shareStandaloneHrSession(detail: WorkoutHrDetail): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val st = refreshStatus()
            require(st.availability == HealthConnectAvailability.AVAILABLE) {
                "Health Connect is not available on this device."
            }
            require(st.canWriteWorkouts) {
                "Grant Health Connect write permission (Exercise) in Settings first."
            }
            val client = getClientOrNull() ?: error("Health Connect client unavailable.")
            val bundle = HealthConnectMapper.buildStandaloneHrRecords(detail)
            val includeHr = st.canWriteHeartRate && bundle.heartRateRecord != null
            val response = client.insertRecords(bundle.toRecords(includeHeartRate = includeHr))

            val hrWrittenCount = if (includeHr) bundle.hrSampleCount else 0
            dao.upsertHealthConnectExport(
                HealthConnectExportEntity(
                    clientRecordId = bundle.clientRecordId,
                    sourceKind = "hr_session",
                    sourceId = detail.sessionId,
                    exportedAtMs = System.currentTimeMillis(),
                    hcRecordId = response.recordIdsList.firstOrNull(),
                    hrSampleCount = hrWrittenCount
                )
            )
            "Shared BLE HR session ($hrWrittenCount samples) to Health Connect (Google Health)"
        }
    }

    private suspend fun <T : Record> readAllPages(
        client: HealthConnectClient,
        recordType: KClass<T>,
        startTime: Instant,
        endTime: Instant,
        maxPages: Int = 10
    ): List<T> {
        val out = mutableListOf<T>()
        var token: String? = null
        var page = 0
        do {
            val resp = client.readRecords(
                ReadRecordsRequest(
                    recordType = recordType,
                    timeRangeFilter = TimeRangeFilter.between(startTime, endTime),
                    pageToken = token
                )
            )
            out += resp.records
            token = resp.pageToken
            page++
        } while (!token.isNullOrBlank() && page < maxPages)
        return out
    }

    companion object {
        val PERM_READ_SLEEP = HealthPermission.getReadPermission(SleepSessionRecord::class)
        val PERM_READ_RHR = HealthPermission.getReadPermission(RestingHeartRateRecord::class)
        val PERM_READ_HRV = HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class)
        val PERM_READ_WEIGHT = HealthPermission.getReadPermission(WeightRecord::class)
        val PERM_READ_BODY_FAT = HealthPermission.getReadPermission(BodyFatRecord::class)
        val PERM_READ_STEPS = HealthPermission.getReadPermission(StepsRecord::class)
        val PERM_READ_ACTIVE_CALORIES = HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
        val PERM_READ_TOTAL_CALORIES = HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
        val PERM_READ_EXERCISE = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
        val PERM_READ_HR = HealthPermission.getReadPermission(HeartRateRecord::class)
        val PERM_READ_HISTORY = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

        val PERM_WRITE_EXERCISE = HealthPermission.getWritePermission(ExerciseSessionRecord::class)
        val PERM_WRITE_HEART_RATE = HealthPermission.getWritePermission(HeartRateRecord::class)

        val READ_PERMISSIONS: Set<String> = setOf(
            PERM_READ_SLEEP,
            PERM_READ_RHR,
            PERM_READ_HRV,
            PERM_READ_WEIGHT,
            PERM_READ_BODY_FAT,
            PERM_READ_STEPS,
            PERM_READ_ACTIVE_CALORIES,
            PERM_READ_TOTAL_CALORIES,
            PERM_READ_EXERCISE,
            PERM_READ_HR
        )

        val WRITE_PERMISSIONS: Set<String> = setOf(
            PERM_WRITE_EXERCISE,
            PERM_WRITE_HEART_RATE
        )

        val CORE_PERMISSIONS: Set<String> = READ_PERMISSIONS + WRITE_PERMISSIONS
    }
}
