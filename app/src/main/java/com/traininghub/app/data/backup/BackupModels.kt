package com.traininghub.app.data.backup

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.CoachMessageEntity
import com.traininghub.app.data.local.CoachThreadEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.HealthConnectExportEntity
import com.traininghub.app.data.local.HrSessionEntity
import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.data.local.SavedReportEntity
import com.traininghub.app.data.local.StravaBikeEntity
import com.traininghub.app.data.local.StravaLiftHrEntity
import com.traininghub.app.data.local.StravaRideEntity
import com.traininghub.app.data.local.StravaRideStreamEntity
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

const val CURRENT_BACKUP_FORMAT_VERSION = 1
const val CURRENT_DB_SCHEMA_VERSION = 8
const val MIN_BACKUP_PASSPHRASE_LENGTH = 6

enum class RestoreMode {
    MERGE,
    REPLACE
}

@Serializable
data class BackupEnvelope(
    val formatVersion: Int = CURRENT_BACKUP_FORMAT_VERSION,
    val dbSchemaVersion: Int = CURRENT_DB_SCHEMA_VERSION,
    val appVersionName: String = "",
    val appVersionCode: Int = 0,
    val exportedAtEpochMs: Long = 0L,
    val deviceLabel: String = "",
    val database: BackupDatabaseSnapshot = BackupDatabaseSnapshot(),
    val preferences: BackupPreferencesSnapshot = BackupPreferencesSnapshot(),
    val encryptedCredentials: EncryptedCredentialsBlock? = null
)

@Serializable
data class EncryptedCredentialsBlock(
    val algorithm: String = BackupCrypto.ALGORITHM_ID,
    val iterations: Int = BackupCrypto.DEFAULT_ITERATIONS,
    val saltBase64: String,
    val ivBase64: String,
    val ciphertextBase64: String
)

@Serializable
data class BackupCredentialsPayload(
    val hevyApiKey: String = "",
    val stravaClientId: String = "",
    val stravaClientSecret: String = "",
    val stravaAccessToken: String = "",
    val stravaRefreshToken: String = "",
    val stravaTokenExpiresAtEpochSec: Long = 0L,
    val geminiApiKey: String = ""
) {
    fun hasAnySecret(): Boolean =
        hevyApiKey.isNotBlank() ||
            stravaClientId.isNotBlank() ||
            stravaClientSecret.isNotBlank() ||
            stravaRefreshToken.isNotBlank() ||
            geminiApiKey.isNotBlank()
}

@Serializable
data class BackupPreferencesSnapshot(
    val stravaAthleteName: String = "",
    val stravaBikeGearId: String = "",
    val stravaBikeGearName: String = TrainingConfig.DEFAULT_AIRBIKE_GEAR_NAME,
    val geminiModel: String = TrainingConfig.DEFAULT_GEMINI_MODEL,
    val athleteNotes: String = TrainingConfig.DEFAULT_ATHLETE_NOTES,
    val savedHrDeviceAddress: String = "",
    val savedHrDeviceName: String = "",
    val autoConnectHrStrap: Boolean = true,
    val userMaxHrBpm: Int = TrainingConfig.DEFAULT_MAX_HR_BPM,
    val savedBikeDeviceAddress: String = "",
    val savedBikeDeviceName: String = "",
    val autoConnectBike: Boolean = true,
    val airBikeRideMode: String = "INTERVALS",
    val airBikeIntervalsCount: Int = 8,
    val airBikeSprintSec: Int = 20,
    val airBikeEasySec: Int = 60,
    val airBikeWarmupSec: Int = 180,
    val airBikeCooldownSec: Int = 120,
    val airBikeAudioCues: Boolean = true,
    val healthConnectAutoShareBleWorkouts: Boolean = false,
    val healthConnectLastSyncMs: Long = 0L,
    val lastSyncEpochMs: Long = 0L,
    val lastStravaSyncEpochSec: Long = 0L,
    val lastSyncSummary: String = "",
    val dashboardPreferencesJson: String = "",
    val showTonalEquipmentPack: Boolean? = null
)

@Serializable
data class BackupDatabaseSnapshot(
    val workouts: List<BackupWorkout> = emptyList(),
    val workoutSets: List<BackupWorkoutSet> = emptyList(),
    val exerciseTemplates: List<BackupExerciseTemplate> = emptyList(),
    val bodyMeasurements: List<BackupBodyMeasurement> = emptyList(),
    val routineFolders: List<BackupRoutineFolder> = emptyList(),
    val routines: List<BackupRoutine> = emptyList(),
    val stravaRides: List<BackupStravaRide> = emptyList(),
    val stravaRideStreams: List<BackupStravaRideStream> = emptyList(),
    val stravaLiftHr: List<BackupStravaLiftHr> = emptyList(),
    val stravaBikes: List<BackupStravaBike> = emptyList(),
    val coachThreads: List<BackupCoachThread> = emptyList(),
    val coachMessages: List<BackupCoachMessage> = emptyList(),
    val hrSessions: List<BackupHrSession> = emptyList(),
    val hcDailyMetrics: List<BackupHealthConnectDaily> = emptyList(),
    val hcExercises: List<BackupHealthConnectExercise> = emptyList(),
    val hcExports: List<BackupHealthConnectExport> = emptyList(),
    val localRides: List<BackupLocalRide> = emptyList(),
    val savedReports: List<BackupSavedReport> = emptyList()
)

@Serializable
data class BackupWorkout(
    val id: String,
    val title: String,
    val description: String? = null,
    val startTimeIso: String,
    val endTimeIso: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val updatedAtIso: String? = null,
    val source: String = "HEVY",
    val routineId: String? = null,
    val isInProgress: Boolean = false,
    val isRecovery: Boolean = false
)

@Serializable
data class BackupWorkoutSet(
    val id: String,
    val workoutId: String,
    val workoutTitle: String,
    val startTimeIso: String,
    val endTimeIso: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val exerciseIndex: Int,
    val exerciseTitle: String,
    val exerciseTemplateId: String? = null,
    val exerciseType: String? = null,
    val exerciseNotes: String? = null,
    val setIndex: Int,
    val setType: String,
    val weightKg: Double? = null,
    val reps: Int? = null,
    val rpe: Double? = null,
    val durationSeconds: Int? = null,
    val distanceMeters: Double? = null,
    val loadBasis: String = "LEGACY_HEVY",
    val bodyweightFactor: Double = 1.0,
    val side: String? = null,
    val completedAtEpochMs: Long? = null,
    val isCompleted: Boolean = true
)

@Serializable
data class BackupExerciseTemplate(
    val id: String,
    val title: String,
    val type: String,
    val primaryMuscleGroup: String? = null,
    val equipment: String? = null,
    val isCustom: Boolean = false,
    val loadBasis: String = "TOTAL_LOAD",
    val bodyweightFactor: Double = 1.0,
    val implementWeightLb: Double? = null,
    val tonalAttachment: String? = null,
    val variantTag: String? = null,
    val secondaryMusclesJson: String = "[]",
    val defaultRestSeconds: Int = 90,
    val notes: String? = null,
    val isArchived: Boolean = false,
    val source: String = "HEVY"
)

@Serializable
data class BackupBodyMeasurement(
    val date: String,
    val weightKg: Double,
    val weightLb: Double,
    val source: String = "HEVY"
)

@Serializable
data class BackupRoutineFolder(
    val id: Int,
    val indexOrder: Int,
    val title: String,
    val source: String = "HEVY"
)

@Serializable
data class BackupRoutine(
    val id: String,
    val title: String,
    val folderId: Int? = null,
    val notes: String? = null,
    val updatedAtIso: String? = null,
    val exercisesJson: String,
    val source: String = "HEVY",
    val isRecovery: Boolean = false
)

@Serializable
data class BackupStravaRide(
    val rideId: String,
    val name: String,
    val gearId: String? = null,
    val startLocalIso: String,
    val startEpochMs: Long,
    val movingTimeSec: Int,
    val distanceMeters: Double,
    val avgCadenceRpm: Double? = null,
    val avgWatts: Double? = null,
    val weightedAvgWatts: Double? = null,
    val avgHr: Double? = null,
    val maxHr: Double? = null,
    val sufferScore: Double? = null,
    val hasStreams: Boolean = false
)

@Serializable
data class BackupStravaRideStream(
    val rideId: String,
    val startLocalIso: String,
    val timeJson: String,
    val wattsJson: String,
    val cadenceJson: String,
    val heartRateJson: String
)

@Serializable
data class BackupStravaLiftHr(
    val activityId: String,
    val name: String,
    val startLocalIso: String,
    val startEpochMs: Long,
    val avgHr: Double? = null,
    val maxHr: Double? = null,
    val sufferScore: Double? = null,
    val isHevyTagged: Boolean = false
)

@Serializable
data class BackupStravaBike(
    val id: String,
    val name: String,
    val isPrimary: Boolean = false
)

@Serializable
data class BackupCoachThread(
    val id: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Serializable
data class BackupCoachMessage(
    val id: Long = 0,
    val threadId: String,
    val role: String,
    val text: String,
    val proposalJson: String? = null,
    val reportJson: String? = null,
    val createdAtMs: Long
)

@Serializable
data class BackupSavedReport(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val prompt: String,
    val sqlQuery: String,
    val reportSpecJson: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val lastRunAtMs: Long
)

@Serializable
data class BackupHrSession(
    val id: String,
    val deviceAddress: String,
    val deviceName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val minHr: Int? = null,
    val sampleCount: Int,
    val timeSecJson: String,
    val bpmJson: String,
    val rrMsJson: String = "[]",
    val linkedWorkoutId: String? = null,
    val isInProgress: Boolean = false
)

@Serializable
data class BackupHealthConnectDaily(
    val date: String,
    val sleepDurationMin: Int? = null,
    val deepSleepMin: Int? = null,
    val remSleepMin: Int? = null,
    val lightSleepMin: Int? = null,
    val awakeSleepMin: Int? = null,
    val restingHrBpm: Int? = null,
    val hrvRmssdMs: Double? = null,
    val steps: Long? = null,
    val activeCaloriesKcal: Int? = null,
    val totalCaloriesKcal: Int? = null,
    val weightKg: Double? = null,
    val weightLb: Double? = null,
    val bodyFatPercent: Double? = null,
    val updatedAtMs: Long = 0L
)

@Serializable
data class BackupHealthConnectExercise(
    val id: String,
    val title: String,
    val exerciseType: Int,
    val exerciseTypeLabel: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationMin: Int,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val activeCaloriesKcal: Int? = null,
    val distanceMeters: Double? = null,
    val sourcePackage: String = "",
    val notes: String? = null
)

@Serializable
data class BackupHealthConnectExport(
    val clientRecordId: String,
    val sourceKind: String,
    val sourceId: String,
    val exportedAtMs: Long,
    val hcRecordId: String? = null,
    val hrSampleCount: Int = 0
)

@Serializable
data class BackupLocalRide(
    val rideId: String,
    val name: String,
    val deviceAddress: String,
    val deviceName: String,
    val startLocalIso: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val movingTimeSec: Int,
    val distanceMeters: Double,
    val totalCaloriesKcal: Int? = null,
    val avgCadenceRpm: Double? = null,
    val avgWatts: Double? = null,
    val maxWatts: Int? = null,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val hrSource: String = "NONE",
    val vprLevelSummary: String? = null,
    val avgVprLevel: Double? = null,
    val intervalConfigLabel: String? = null,
    val timeJson: String,
    val wattsJson: String,
    val cadenceJson: String,
    val heartRateJson: String,
    val resistanceTenthsJson: String = "[]",
    val isInProgress: Boolean = false
)

// --- UI Preview & Results ---

data class BackupPreview(
    val sourceFileName: String,
    val exportedAtEpochMs: Long,
    val deviceLabel: String,
    val appVersionName: String,
    val formatVersion: Int,
    val dbSchemaVersion: Int,
    val workoutCount: Int,
    val setCount: Int,
    val templateCount: Int,
    val routineCount: Int,
    val bodyMeasurementCount: Int,
    val stravaRideCount: Int,
    val stravaStreamCount: Int,
    val localRideCount: Int,
    val hrSessionCount: Int,
    val coachThreadCount: Int,
    val coachMessageCount: Int,
    val hcDailyCount: Int,
    val hcExerciseCount: Int,
    val hcExportCount: Int,
    val hasEncryptedCredentials: Boolean,
    val isNewerSchemaWarning: Boolean
)

data class BackupExportResult(
    val exportedAtEpochMs: Long,
    val bytesWritten: Long,
    val workoutCount: Int,
    val stravaRideCount: Int,
    val localRideCount: Int,
    val hrSessionCount: Int,
    val coachThreadCount: Int,
    val hcDailyCount: Int,
    val includedEncryptedCredentials: Boolean
) {
    fun toSummaryString(): String {
        val parts = mutableListOf<String>()
        if (workoutCount > 0) parts += "$workoutCount workouts"
        if (localRideCount > 0) parts += "$localRideCount BLE rides"
        if (stravaRideCount > 0) parts += "$stravaRideCount Strava rides"
        if (hrSessionCount > 0) parts += "$hrSessionCount HR sessions"
        if (coachThreadCount > 0) parts += "$coachThreadCount Coach chats"
        if (hcDailyCount > 0) parts += "$hcDailyCount HC days"
        val core = if (parts.isEmpty()) "Settings & empty history" else parts.joinToString(" · ")
        val sizeKb = (bytesWritten / 1024L).coerceAtLeast(1L)
        val keysTag = if (includedEncryptedCredentials) " · encrypted keys" else ""
        return "$core ($sizeKb KB$keysTag)"
    }
}

data class BackupRestoreResult(
    val mode: RestoreMode,
    val workoutCount: Int,
    val localRideCount: Int,
    val stravaRideCount: Int,
    val hrSessionCount: Int,
    val coachThreadCount: Int,
    val coachMessagesInserted: Int,
    val hcDailyCount: Int,
    val restoredPreferences: Boolean,
    val restoredCredentials: Boolean
) {
    fun toSummaryString(): String {
        val modeLabel = if (mode == RestoreMode.MERGE) "Merged" else "Restored"
        val parts = mutableListOf<String>()
        if (workoutCount > 0) parts += "$workoutCount workouts"
        if (localRideCount > 0) parts += "$localRideCount BLE rides"
        if (stravaRideCount > 0) parts += "$stravaRideCount Strava rides"
        if (hrSessionCount > 0) parts += "$hrSessionCount HR sessions"
        if (coachThreadCount > 0) parts += "$coachThreadCount Coach chats"
        if (hcDailyCount > 0) parts += "$hcDailyCount HC days"
        val core = if (parts.isEmpty()) "settings" else parts.joinToString(" · ")
        val keysNote = if (restoredCredentials) " + API keys" else ""
        return "$modeLabel $core$keysNote."
    }
}

// --- Entity <-> DTO Mappers ---

fun WorkoutEntity.toBackup() = BackupWorkout(
    id, title, description, startTimeIso, endTimeIso, startEpochMs, endEpochMs, updatedAtIso,
    source, routineId, isInProgress, isRecovery
)

fun BackupWorkout.toEntity() = WorkoutEntity(
    id, title, description, startTimeIso, endTimeIso, startEpochMs, endEpochMs, updatedAtIso,
    source, routineId, isInProgress = false, isRecovery = isRecovery
)

fun WorkoutSetEntity.toBackup() = BackupWorkoutSet(
    id, workoutId, workoutTitle, startTimeIso, endTimeIso, startEpochMs, endEpochMs,
    exerciseIndex, exerciseTitle, exerciseTemplateId, exerciseType, exerciseNotes,
    setIndex, setType, weightKg, reps, rpe, durationSeconds, distanceMeters,
    loadBasis, bodyweightFactor, side, completedAtEpochMs, isCompleted
)

fun BackupWorkoutSet.toEntity() = WorkoutSetEntity(
    id, workoutId, workoutTitle, startTimeIso, endTimeIso, startEpochMs, endEpochMs,
    exerciseIndex, exerciseTitle, exerciseTemplateId, exerciseType, exerciseNotes,
    setIndex, setType, weightKg, reps, rpe, durationSeconds, distanceMeters,
    loadBasis, bodyweightFactor, side, completedAtEpochMs, isCompleted
)

fun ExerciseTemplateEntity.toBackup() = BackupExerciseTemplate(
    id, title, type, primaryMuscleGroup, equipment, isCustom,
    loadBasis, bodyweightFactor, implementWeightLb, tonalAttachment, variantTag,
    secondaryMusclesJson, defaultRestSeconds, notes, isArchived, source
)

fun BackupExerciseTemplate.toEntity() = ExerciseTemplateEntity(
    id, title, type, primaryMuscleGroup, equipment, isCustom,
    loadBasis, bodyweightFactor, implementWeightLb, tonalAttachment, variantTag,
    secondaryMusclesJson, defaultRestSeconds, notes, isArchived, source
)

fun BodyMeasurementEntity.toBackup() = BackupBodyMeasurement(date, weightKg, weightLb, source)
fun BackupBodyMeasurement.toEntity() = BodyMeasurementEntity(date, weightKg, weightLb, source)

fun RoutineFolderEntity.toBackup() = BackupRoutineFolder(id, indexOrder, title, source)
fun BackupRoutineFolder.toEntity() = RoutineFolderEntity(id, indexOrder, title, source)

fun RoutineEntity.toBackup() = BackupRoutine(id, title, folderId, notes, updatedAtIso, exercisesJson, source, isRecovery)
fun BackupRoutine.toEntity() = RoutineEntity(id, title, folderId, notes, updatedAtIso, exercisesJson, source, isRecovery)

fun StravaRideEntity.toBackup() = BackupStravaRide(
    rideId, name, gearId, startLocalIso, startEpochMs, movingTimeSec, distanceMeters,
    avgCadenceRpm, avgWatts, weightedAvgWatts, avgHr, maxHr, sufferScore, hasStreams
)

fun BackupStravaRide.toEntity() = StravaRideEntity(
    rideId, name, gearId, startLocalIso, startEpochMs, movingTimeSec, distanceMeters,
    avgCadenceRpm, avgWatts, weightedAvgWatts, avgHr, maxHr, sufferScore, hasStreams
)

fun StravaRideStreamEntity.toBackup() = BackupStravaRideStream(
    rideId, startLocalIso, timeJson, wattsJson, cadenceJson, heartRateJson
)

fun BackupStravaRideStream.toEntity() = StravaRideStreamEntity(
    rideId, startLocalIso, timeJson, wattsJson, cadenceJson, heartRateJson
)

fun StravaLiftHrEntity.toBackup() = BackupStravaLiftHr(
    activityId, name, startLocalIso, startEpochMs, avgHr, maxHr, sufferScore, isHevyTagged
)

fun BackupStravaLiftHr.toEntity() = StravaLiftHrEntity(
    activityId, name, startLocalIso, startEpochMs, avgHr, maxHr, sufferScore, isHevyTagged
)

fun StravaBikeEntity.toBackup() = BackupStravaBike(id, name, isPrimary)
fun BackupStravaBike.toEntity() = StravaBikeEntity(id, name, isPrimary)

fun CoachThreadEntity.toBackup() = BackupCoachThread(id, title, createdAtMs, updatedAtMs)
fun BackupCoachThread.toEntity() = CoachThreadEntity(id, title, createdAtMs, updatedAtMs)

fun CoachMessageEntity.toBackup() = BackupCoachMessage(
    id, threadId, role, text, proposalJson, reportJson, createdAtMs
)

fun BackupCoachMessage.toEntity(preserveId: Boolean = false) = CoachMessageEntity(
    id = if (preserveId) id else 0L,
    threadId = threadId,
    role = role,
    text = text,
    proposalJson = proposalJson,
    reportJson = reportJson,
    createdAtMs = createdAtMs
)

fun SavedReportEntity.toBackup() = BackupSavedReport(
    id, title, subtitle, prompt, sqlQuery, reportSpecJson, createdAtMs, updatedAtMs, lastRunAtMs
)

fun BackupSavedReport.toEntity() = SavedReportEntity(
    id, title, subtitle, prompt, sqlQuery, reportSpecJson, createdAtMs, updatedAtMs, lastRunAtMs
)

fun HrSessionEntity.toBackup() = BackupHrSession(
    id, deviceAddress, deviceName, startEpochMs, endEpochMs, avgHr, maxHr, minHr,
    sampleCount, timeSecJson, bpmJson, rrMsJson, linkedWorkoutId, isInProgress
)

fun BackupHrSession.toEntity() = HrSessionEntity(
    id, deviceAddress, deviceName, startEpochMs, endEpochMs, avgHr, maxHr, minHr,
    sampleCount, timeSecJson, bpmJson, rrMsJson, linkedWorkoutId, isInProgress = false
)

fun HealthConnectDailyEntity.toBackup() = BackupHealthConnectDaily(
    date, sleepDurationMin, deepSleepMin, remSleepMin, lightSleepMin, awakeSleepMin,
    restingHrBpm, hrvRmssdMs, steps, activeCaloriesKcal, totalCaloriesKcal,
    weightKg, weightLb, bodyFatPercent, updatedAtMs
)

fun BackupHealthConnectDaily.toEntity() = HealthConnectDailyEntity(
    date, sleepDurationMin, deepSleepMin, remSleepMin, lightSleepMin, awakeSleepMin,
    restingHrBpm, hrvRmssdMs, steps, activeCaloriesKcal, totalCaloriesKcal,
    weightKg, weightLb, bodyFatPercent, updatedAtMs
)

fun HealthConnectExerciseEntity.toBackup() = BackupHealthConnectExercise(
    id, title, exerciseType, exerciseTypeLabel, startEpochMs, endEpochMs, durationMin,
    avgHr, maxHr, activeCaloriesKcal, distanceMeters, sourcePackage, notes
)

fun BackupHealthConnectExercise.toEntity() = HealthConnectExerciseEntity(
    id, title, exerciseType, exerciseTypeLabel, startEpochMs, endEpochMs, durationMin,
    avgHr, maxHr, activeCaloriesKcal, distanceMeters, sourcePackage, notes
)

fun HealthConnectExportEntity.toBackup() = BackupHealthConnectExport(
    clientRecordId, sourceKind, sourceId, exportedAtMs, hcRecordId, hrSampleCount
)

fun BackupHealthConnectExport.toEntity() = HealthConnectExportEntity(
    clientRecordId, sourceKind, sourceId, exportedAtMs, hcRecordId, hrSampleCount
)

fun LocalRideEntity.toBackup() = BackupLocalRide(
    rideId, name, deviceAddress, deviceName, startLocalIso, startEpochMs, endEpochMs,
    movingTimeSec, distanceMeters, totalCaloriesKcal, avgCadenceRpm, avgWatts, maxWatts,
    avgHr, maxHr, hrSource, vprLevelSummary, avgVprLevel, intervalConfigLabel,
    timeJson, wattsJson, cadenceJson, heartRateJson, resistanceTenthsJson, isInProgress
)

fun BackupLocalRide.toEntity() = LocalRideEntity(
    rideId, name, deviceAddress, deviceName, startLocalIso, startEpochMs, endEpochMs,
    movingTimeSec, distanceMeters, totalCaloriesKcal, avgCadenceRpm, avgWatts, maxWatts,
    avgHr, maxHr, hrSource, vprLevelSummary, avgVprLevel, intervalConfigLabel,
    timeJson, wattsJson, cadenceJson, heartRateJson, resistanceTenthsJson, isInProgress = false
)

fun BackupEnvelope.toPreview(sourceFileName: String): BackupPreview = BackupPreview(
    sourceFileName = sourceFileName,
    exportedAtEpochMs = exportedAtEpochMs,
    deviceLabel = deviceLabel.ifBlank { "Unknown device" },
    appVersionName = appVersionName.ifBlank { "Unknown" },
    formatVersion = formatVersion,
    dbSchemaVersion = dbSchemaVersion,
    workoutCount = database.workouts.size,
    setCount = database.workoutSets.size,
    templateCount = database.exerciseTemplates.size,
    routineCount = database.routines.size,
    bodyMeasurementCount = database.bodyMeasurements.size,
    stravaRideCount = database.stravaRides.size,
    stravaStreamCount = database.stravaRideStreams.size,
    localRideCount = database.localRides.size,
    hrSessionCount = database.hrSessions.size,
    coachThreadCount = database.coachThreads.size,
    coachMessageCount = database.coachMessages.size,
    hcDailyCount = database.hcDailyMetrics.size,
    hcExerciseCount = database.hcExercises.size,
    hcExportCount = database.hcExports.size,
    hasEncryptedCredentials = encryptedCredentials != null,
    isNewerSchemaWarning = dbSchemaVersion > CURRENT_DB_SCHEMA_VERSION
)

/**
 * Pure-JVM codec for encoding/decoding Training Hub backup archives (.json.gz or plain .json).
 */
object BackupCodec {
    private const val MAX_UNCOMPRESSED_BYTES = 128L * 1024L * 1024L

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encodeGzipBytes(envelope: BackupEnvelope): ByteArray {
        val baos = ByteArrayOutputStream()
        writeGzip(envelope, baos)
        return baos.toByteArray()
    }

    fun writeGzip(envelope: BackupEnvelope, output: OutputStream): Long {
        val payloadBytes = json.encodeToString(envelope).toByteArray(StandardCharsets.UTF_8)
        val counting = CountingOutputStream(output)
        GZIPOutputStream(counting).use { gzip ->
            gzip.write(payloadBytes)
            gzip.finish()
        }
        return counting.bytesWritten
    }

    fun readEnvelope(input: InputStream): BackupEnvelope {
        val buffered = BufferedInputStream(input)
        buffered.mark(2)
        val b0 = buffered.read()
        val b1 = buffered.read()
        if (b0 == -1) {
            throw IllegalArgumentException("Backup file is empty.")
        }
        buffered.reset()

        val isGzip = (b0 == 0x1F && b1 == 0x8B)
        val decodedStream = if (isGzip) GZIPInputStream(buffered) else buffered
        val rawText = readBoundedUtf8(decodedStream, MAX_UNCOMPRESSED_BYTES)
        val envelope = json.decodeFromString<BackupEnvelope>(rawText)
        if (envelope.formatVersion < 1) {
            throw IllegalArgumentException("Invalid backup file (missing formatVersion).")
        }
        if (envelope.formatVersion > CURRENT_BACKUP_FORMAT_VERSION) {
            throw IllegalArgumentException(
                "This backup uses newer format v${envelope.formatVersion}. Update Training Hub before restoring."
            )
        }
        return envelope
    }

    fun encryptCredentials(payload: BackupCredentialsPayload, passphrase: String): EncryptedCredentialsBlock {
        val payloadJson = json.encodeToString(payload)
        return BackupCrypto.encrypt(payloadJson, passphrase)
    }

    fun decryptCredentials(block: EncryptedCredentialsBlock, passphrase: String): BackupCredentialsPayload {
        val payloadJson = BackupCrypto.decrypt(block, passphrase)
        return json.decodeFromString<BackupCredentialsPayload>(payloadJson)
    }

    private fun readBoundedUtf8(stream: InputStream, maxBytes: Long): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Backup file exceeds maximum supported size (${maxBytes / (1024 * 1024)} MB).")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    private class CountingOutputStream(private val delegate: OutputStream) : OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten += 1
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len
        }

        override fun flush() = delegate.flush()
        override fun close() = delegate.flush()
    }
}

/**
 * Pure-JVM merge helper for auto-increment Coach messages and thread timestamps across devices.
 */
object BackupMergePlanner {
    private data class MessageSignature(
        val threadId: String,
        val createdAtMs: Long,
        val role: String,
        val text: String,
        val proposalJson: String?,
        val reportJson: String?
    )

    fun mergeCoachThreads(
        existing: List<CoachThreadEntity>,
        incoming: List<CoachThreadEntity>
    ): List<CoachThreadEntity> {
        val byId = existing.associateBy { it.id }
        return incoming.map { inc ->
            val prev = byId[inc.id]
            if (prev == null) {
                inc
            } else {
                CoachThreadEntity(
                    id = inc.id,
                    title = if (inc.updatedAtMs >= prev.updatedAtMs) inc.title else prev.title,
                    createdAtMs = minOf(prev.createdAtMs, inc.createdAtMs),
                    updatedAtMs = maxOf(prev.updatedAtMs, inc.updatedAtMs)
                )
            }
        }
    }

    fun filterNewCoachMessages(
        existing: List<CoachMessageEntity>,
        incoming: List<BackupCoachMessage>
    ): List<CoachMessageEntity> {
        val existingCounts = mutableMapOf<MessageSignature, Int>()
        existing.forEach { msg ->
            val sig = MessageSignature(msg.threadId, msg.createdAtMs, msg.role, msg.text, msg.proposalJson, msg.reportJson)
            existingCounts[sig] = (existingCounts[sig] ?: 0) + 1
        }

        val toInsert = mutableListOf<CoachMessageEntity>()
        val sortedIncoming = incoming.sortedWith(compareBy<BackupCoachMessage> { it.createdAtMs }.thenBy { it.id })
        for (inc in sortedIncoming) {
            val sig = MessageSignature(inc.threadId, inc.createdAtMs, inc.role, inc.text, inc.proposalJson, inc.reportJson)
            val remaining = existingCounts[sig] ?: 0
            if (remaining > 0) {
                existingCounts[sig] = remaining - 1
            } else {
                toInsert += inc.toEntity(preserveId = false)
            }
        }
        return toInsert
    }
}
