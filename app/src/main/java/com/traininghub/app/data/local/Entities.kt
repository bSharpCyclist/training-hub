package com.traininghub.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "workouts")
data class WorkoutEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String?,
    val startTimeIso: String,
    val endTimeIso: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val updatedAtIso: String?,
    @ColumnInfo(defaultValue = "'HEVY'") val source: String = "HEVY", // "HEVY" or "LOCAL"
    val routineId: String? = null,
    @ColumnInfo(defaultValue = "0") val isInProgress: Boolean = false,
    @ColumnInfo(defaultValue = "0") val isRecovery: Boolean = false
)

@Entity(
    tableName = "workout_sets",
    indices = [Index("workoutId"), Index("exerciseTitle")]
)
data class WorkoutSetEntity(
    @PrimaryKey val id: String, // "${workoutId}_${exerciseIndex}_${setIndex}"
    val workoutId: String,
    val workoutTitle: String,
    val startTimeIso: String,
    val endTimeIso: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val exerciseIndex: Int,
    val exerciseTitle: String,
    val exerciseTemplateId: String?,
    val exerciseType: String?, // weight_reps, bodyweight_weighted, bodyweight_assisted, reps_only, etc.
    val exerciseNotes: String?,
    val setIndex: Int,
    val setType: String, // normal, warmup, failure, dropset, recovery
    val weightKg: Double?,
    val reps: Int?,
    val rpe: Double?,
    val durationSeconds: Int?,
    val distanceMeters: Double?,
    @ColumnInfo(defaultValue = "'LEGACY_HEVY'") val loadBasis: String = "LEGACY_HEVY",
    @ColumnInfo(defaultValue = "1.0") val bodyweightFactor: Double = 1.0,
    val side: String? = null, // "L", "R", or null
    val completedAtEpochMs: Long? = null,
    @ColumnInfo(defaultValue = "1") val isCompleted: Boolean = true
)

@Entity(tableName = "exercise_templates")
data class ExerciseTemplateEntity(
    @PrimaryKey val id: String,
    val title: String,
    val type: String,
    val primaryMuscleGroup: String?,
    val equipment: String?,
    val isCustom: Boolean,
    @ColumnInfo(defaultValue = "'TOTAL_LOAD'") val loadBasis: String = "TOTAL_LOAD",
    @ColumnInfo(defaultValue = "1.0") val bodyweightFactor: Double = 1.0,
    val implementWeightLb: Double? = null,
    val tonalAttachment: String? = null, // HANDLES, SMART_BAR, ROPE, ANKLE_STRAP, NONE
    val variantTag: String? = null,
    @ColumnInfo(defaultValue = "'[]'") val secondaryMusclesJson: String = "[]",
    @ColumnInfo(defaultValue = "90") val defaultRestSeconds: Int = 90,
    val notes: String? = null,
    @ColumnInfo(defaultValue = "0") val isArchived: Boolean = false,
    @ColumnInfo(defaultValue = "'HEVY'") val source: String = "HEVY" // HEVY, SEED, LOCAL
)

@Entity(tableName = "body_measurements")
data class BodyMeasurementEntity(
    @PrimaryKey val date: String, // YYYY-MM-DD
    val weightKg: Double,
    val weightLb: Double,
    @ColumnInfo(defaultValue = "'HEVY'") val source: String = "HEVY" // HEVY, LOCAL, HEALTH_CONNECT
)

@Entity(tableName = "routine_folders")
data class RoutineFolderEntity(
    @PrimaryKey val id: Int,
    val indexOrder: Int,
    val title: String,
    @ColumnInfo(defaultValue = "'HEVY'") val source: String = "HEVY"
)

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey val id: String,
    val title: String,
    val folderId: Int?,
    val notes: String?,
    val updatedAtIso: String?,
    val exercisesJson: String, // JSON array of cached HevyRoutineExerciseDto
    @ColumnInfo(defaultValue = "'HEVY'") val source: String = "HEVY",
    @ColumnInfo(defaultValue = "0") val isRecovery: Boolean = false
)

@Entity(tableName = "strava_rides")
data class StravaRideEntity(
    @PrimaryKey val rideId: String,
    val name: String,
    val gearId: String?,
    val startLocalIso: String,
    val startEpochMs: Long,
    val movingTimeSec: Int,
    val distanceMeters: Double,
    val avgCadenceRpm: Double?,
    val avgWatts: Double?,
    val weightedAvgWatts: Double?,
    val avgHr: Double?,
    val maxHr: Double?,
    val sufferScore: Double?,
    val hasStreams: Boolean
)

@Entity(tableName = "strava_ride_streams")
data class StravaRideStreamEntity(
    @PrimaryKey val rideId: String,
    val startLocalIso: String,
    val timeJson: String,      // JSON IntArray
    val wattsJson: String,     // JSON IntArray
    val cadenceJson: String,   // JSON IntArray (nullable values encoded as -1)
    val heartRateJson: String  // JSON IntArray (nullable values encoded as -1)
)

@Entity(tableName = "strava_lift_hr")
data class StravaLiftHrEntity(
    @PrimaryKey val activityId: String,
    val name: String,
    val startLocalIso: String,
    val startEpochMs: Long,
    val avgHr: Double?,
    val maxHr: Double?,
    val sufferScore: Double?,
    val isHevyTagged: Boolean
)

@Entity(tableName = "strava_bikes")
data class StravaBikeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isPrimary: Boolean
)

@Entity(tableName = "coach_threads")
data class CoachThreadEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "coach_messages")
data class CoachMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val threadId: String,
    val role: String, // "user" or "model"
    val text: String,
    val proposalJson: String? = null, // Optional RoutineDraft JSON
    val reportJson: String? = null, // Optional ReportSpec JSON
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "saved_reports",
    indices = [Index("updatedAtMs")]
)
data class SavedReportEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String? = null,
    val prompt: String,
    val sqlQuery: String,
    val reportSpecJson: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val lastRunAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "hr_sessions",
    indices = [Index("startEpochMs"), Index("linkedWorkoutId")]
)
data class HrSessionEntity(
    @PrimaryKey val id: String,
    val deviceAddress: String,
    val deviceName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val avgHr: Int?,
    val maxHr: Int?,
    val minHr: Int?,
    val sampleCount: Int,
    val timeSecJson: String,      // JSON IntArray: elapsed seconds since startEpochMs
    val bpmJson: String,          // JSON IntArray: 1 Hz heart rate readings (bpm)
    val rrMsJson: String = "[]",  // JSON IntArray: RR intervals in milliseconds when reported
    val linkedWorkoutId: String? = null,
    val isInProgress: Boolean = false
)

@Entity(tableName = "hc_daily_metrics")
data class HealthConnectDailyEntity(
    @PrimaryKey val date: String, // Local date YYYY-MM-DD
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
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "hc_exercises",
    indices = [Index("startEpochMs")]
)
data class HealthConnectExerciseEntity(
    @PrimaryKey val id: String,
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

@Entity(tableName = "hc_exports")
data class HealthConnectExportEntity(
    @PrimaryKey val clientRecordId: String, // e.g., "th_workout_<workoutId>"
    val sourceKind: String,                 // "workout", "ride", "hr_session"
    val sourceId: String,
    val exportedAtMs: Long,
    val hcRecordId: String? = null,
    val hrSampleCount: Int = 0
)

@Entity(
    tableName = "local_rides",
    indices = [Index("startEpochMs")]
)
data class LocalRideEntity(
    @PrimaryKey val rideId: String,         // e.g., "local_ride_<uuid>"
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
    val hrSource: String = "NONE",          // "BLE_STRAP", "BIKE_FTMS", "NONE"
    val vprLevelSummary: String? = null,    // e.g., "4.2" or "4–5"
    val avgVprLevel: Double? = null,
    val intervalConfigLabel: String? = null,// e.g., "8 × 20s/60s" or "Free Ride"
    val timeJson: String,                   // JSON IntArray
    val wattsJson: String,                  // JSON IntArray
    val cadenceJson: String,                // JSON IntArray (-1 when missing)
    val heartRateJson: String,              // JSON IntArray (-1 when missing)
    val resistanceTenthsJson: String = "[]",// JSON IntArray (level * 10; -1 when missing)
    val isInProgress: Boolean = false
)
