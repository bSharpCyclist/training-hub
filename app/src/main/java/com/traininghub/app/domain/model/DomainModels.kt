package com.traininghub.app.domain.model

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.remote.hevy.HevyRepRangeDto
import com.traininghub.app.data.remote.hevy.HevyRoutineExerciseDto
import com.traininghub.app.data.remote.hevy.HevyRoutineExercisePayload
import com.traininghub.app.data.remote.hevy.HevyRoutinePayload
import com.traininghub.app.data.remote.hevy.HevyRoutineSetPayload
import kotlinx.serialization.Serializable
import kotlin.math.round

// --- Dashboard & Analytics Models ---

data class DashboardKpis(
    val workouts28d: Int = 0,
    val rides28d: Int = 0,
    val avgSessionMin: Int? = null,
    val workingSetsPerWeek: Double = 0.0,
    val latestRideSprints: Int? = null,
    val latestRideSprintRpm: Int? = null,
    val latestRideSprintWatts: Int? = null
)

data class MainLiftPoint(
    val workoutId: String,
    val startEpochMs: Long,
    val startIso: String,
    val lift: String,
    val topWeightLb: Int,
    val topReps: Int,
    val e1rmLb: Int
)

data class MainLiftSummary(
    val lift: String,
    val bestE1rmLb: Int,
    val bestSet: String,
    val bestDateMs: Long,
    val latestE1rmLb: Int,
    val latestSet: String,
    val latestDateMs: Long,
    val sessions: Int
)

data class WeeklyStat(
    val weekStartIso: String, // Monday YYYY-MM-DD
    val liftingSessions: Int,
    val rides: Int,
    val workingSets: Int,
    val volumeLb: Long,
    val liftingMinutes: Int
)

data class SprintDetail(
    val index: Int, // 1-based sprint number
    val startSec: Int,
    val endSec: Int,
    val durationSec: Int,
    val avgRpm: Int,
    val minRpm: Int,
    val avgWatts: Int,
    val peakWatts: Int,
    val avgHr: Int?,
    val maxHr: Int?,
    val vprLevel: Double? = null,
    val vprLabel: String? = null
)

data class RideIntervalSummary(
    val rideId: String,
    val startLocalIso: String,
    val startEpochMs: Long,
    val sprintsCount: Int,
    val sprintRpm: Int?,
    val minSprintRpm: Int?,
    val sprintWatts: Int?,
    val bestSprintWatts: Int?,
    val sprints: List<SprintDetail>
)

data class RideSummaryRow(
    val rideId: String,
    val name: String,
    val startLocalIso: String,
    val startEpochMs: Long,
    val movingMinutes: Int,
    val sprints: Int?,
    val sprintRpm: Int?,
    val minSprintRpm: Int?,
    val sprintWatts: Int?,
    val bestSprintWatts: Int?,
    val avgWatts: Int?,
    val avgHr: Int?,
    val maxHr: Int?,
    val hasStreams: Boolean,
    val vprLevelSummary: String? = null,
    val totalCaloriesKcal: Int? = null,
    val distanceMeters: Double? = null,
    val isLocalBleRide: Boolean = false,
    val intervalConfigLabel: String? = null
)

data class RideStreamPoint(
    val tSec: Int,
    val watts: Int,
    val cadence: Int?,
    val heartRate: Int?,
    val isSprint: Boolean,
    val resistanceLevel: Double? = null
)

data class RideDetailData(
    val ride: RideSummaryRow,
    val thresholdWatts: Int,
    val sprints: List<SprintDetail>,
    val streamPoints: List<RideStreamPoint>
)

enum class HrDataSource {
    NONE,
    STRAVA,
    BLE_STRAP,
    HEALTH_CONNECT
}

data class HrStreamPoint(
    val tSec: Int,
    val bpm: Int
)

data class HrZoneBreakdown(
    val zone: Int,       // 1..5
    val label: String,   // Recovery, Aerobic, Tempo, Threshold, Peak
    val minBpm: Int,
    val maxBpm: Int?,
    val seconds: Int,
    val percent: Int
)

data class WorkoutHrDetail(
    val sessionId: String,
    val deviceName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val avgHr: Int,
    val maxHr: Int,
    val minHr: Int,
    val sampleCount: Int,
    val durationSec: Int,
    val peakAtSec: Int,
    val recoveryFloorBpm: Int?,
    val postPeakDrop1MinBpm: Int?,
    val maxHrConfigBpm: Int,
    val zones: List<HrZoneBreakdown>,
    val points: List<HrStreamPoint>
)

data class WorkoutSetMarker(
    val tSec: Int,
    val setLabel: String,
    val bpmAtSet: Int?
)

data class WorkoutExerciseTimelineBand(
    val exerciseIndex: Int,
    val exerciseTitle: String,
    val startSec: Int,
    val endSec: Int,
    val avgHr: Int?,
    val maxHr: Int?,
    val setMarkers: List<WorkoutSetMarker> = emptyList()
)

data class WorkoutLogRow(
    val workoutId: String,
    val startEpochMs: Long,
    val startIso: String,
    val title: String,
    val minutes: Int,
    val workingSets: Int,
    val volumeLb: Long,
    val avgHr: Int?,
    val maxHr: Int?,
    val hrSource: HrDataSource = HrDataSource.NONE,
    val hrDetail: WorkoutHrDetail? = null,
    val topSetsSummary: String,
    val exercises: List<WorkoutExerciseDetail> = emptyList(),
    val exerciseOverlayBands: List<WorkoutExerciseTimelineBand> = emptyList(),
    val source: String = "HEVY",
    val isRecovery: Boolean = false
)

data class WorkoutExerciseDetail(
    val title: String,
    val notes: String?,
    val sets: List<WorkoutSetDetail>,
    val totalVolumeLb: Long = 0L
)

data class WorkoutSetDetail(
    val setType: String,
    val weightLb: Double?,
    val reps: Int?,
    val rpe: Double?,
    val durationSeconds: Int?,
    val side: String? = null,
    val completedAtEpochMs: Long? = null
)

data class HealthConnectExerciseRow(
    val id: String,
    val title: String,
    val typeLabel: String,
    val startEpochMs: Long,
    val durationMin: Int,
    val avgHr: Int?,
    val maxHr: Int?,
    val activeCaloriesKcal: Int?,
    val sourceLabel: String
)

data class HealthConnectDayRow(
    val date: String,
    val sleepDurationMin: Int?,
    val deepSleepMin: Int?,
    val remSleepMin: Int?,
    val restingHrBpm: Int?,
    val hrvRmssdMs: Double?,
    val steps: Long?,
    val activeCaloriesKcal: Int?
)

data class HealthConnectRecoverySummary(
    val hasAnyData: Boolean = false,
    val latestSleepMin: Int? = null,
    val latestSleepDeepMin: Int? = null,
    val latestSleepRemMin: Int? = null,
    val latestSleepDate: String? = null,
    val avg7dSleepMin: Int? = null,
    val latestRestingHrBpm: Int? = null,
    val latestRestingHrDate: String? = null,
    val avg7dRestingHrBpm: Int? = null,
    val latestHrvMs: Double? = null,
    val latestHrvDate: String? = null,
    val avg7dHrvMs: Double? = null,
    val latestSteps: Long? = null,
    val latestStepsDate: String? = null,
    val avg7dSteps: Long? = null,
    val latestActiveCaloriesKcal: Int? = null,
    val latestWeightLb: Double? = null,
    val latestWeightDate: String? = null,
    val latestBodyFatPercent: Double? = null,
    val latestBodyFatDate: String? = null,
    val recentDays: List<HealthConnectDayRow> = emptyList(),
    val recentExternalExercises: List<HealthConnectExerciseRow> = emptyList()
)

data class DashboardData(
    val kpis: DashboardKpis = DashboardKpis(),
    val trackedMainLiftLabels: List<String> = emptyList(),
    val mainLiftPoints: List<MainLiftPoint> = emptyList(),
    val mainLiftSummaries: List<MainLiftSummary> = emptyList(),
    val weeklyStats: List<WeeklyStat> = emptyList(),
    val rideIntervals: List<RideIntervalSummary> = emptyList(),
    val rideRows: List<RideSummaryRow> = emptyList(),
    val recentWorkouts: List<WorkoutLogRow> = emptyList(),
    val allWorkouts: List<WorkoutLogRow> = emptyList(),
    val unmatchedHrSessions: List<WorkoutHrDetail> = emptyList(),
    val healthConnect: HealthConnectRecoverySummary = HealthConnectRecoverySummary(),
    val sharedToHealthConnectWorkoutIds: Set<String> = emptySet(),
    val sharedToHealthConnectRideIds: Set<String> = emptySet(),
    val sharedToHealthConnectHrSessionIds: Set<String> = emptySet(),
    val latestBodyweightLb: Double? = null,
    val latestBodyweightDate: String? = null
)

// --- Routine Draft & Review/Approve Editor Models ---

@Serializable
data class RoutineDraft(
    val existingRoutineId: String? = null,
    val title: String = "",
    val folderId: Int? = null,
    val folderNameHint: String? = null,
    val notes: String = "",
    val rationale: String = "",
    val exercises: List<RoutineExerciseDraft> = emptyList(),
    val isRecovery: Boolean = false
)

@Serializable
data class RoutineExerciseDraft(
    val exerciseTemplateId: String = "",
    val title: String = "",
    val restSeconds: Int? = 90,
    val notes: String = "",
    val supersetId: Int? = null,
    val useRepRanges: Boolean = false,
    val sets: List<RoutineSetDraft> = emptyList()
)

@Serializable
data class RoutineSetDraft(
    val type: String = "normal", // warmup, normal, failure, dropset, recovery
    val weightLb: Double? = null,
    val reps: Int? = null,
    val repRangeStart: Int? = null,
    val repRangeEnd: Int? = null,
    val durationSeconds: Int? = null
)

/**
 * Converts an approved RoutineDraft (in lb) to Hevy's exact REST payload (in kg),
 * enforcing Hevy's rep-range consistency rule: if ANY set in an exercise uses a rep range,
 * ALL sets in that exercise serialize `rep_range` (with fixed sets as start=n, end=n) and
 * omit `reps` so Hevy never renders blank rep boxes.
 */
fun RoutineDraft.toHevyPayload(): HevyRoutinePayload {
    return HevyRoutinePayload(
        title = title.trim(),
        folderId = folderId,
        notes = notes.trim().ifBlank { null },
        exercises = exercises.map { ex ->
            val anySetHasRange = ex.useRepRanges || ex.sets.any {
                it.repRangeStart != null && it.repRangeEnd != null && it.repRangeStart != it.repRangeEnd
            }
            HevyRoutineExercisePayload(
                exerciseTemplateId = ex.exerciseTemplateId,
                supersetId = ex.supersetId,
                restSeconds = ex.restSeconds?.takeIf { it > 0 },
                notes = ex.notes.trim().ifBlank { null },
                sets = ex.sets.map { s ->
                    val weightKg = s.weightLb?.takeIf { it > 0.0 }?.let { lb ->
                        // Keep clean precision so Hevy displays exact lb without floating jitter
                        round(lb * TrainingConfig.KG_PER_LB * 10000.0) / 10000.0
                    }
                    val hevySetType = if (s.type.equals("recovery", ignoreCase = true)) {
                        "normal"
                    } else {
                        s.type.lowercase()
                    }
                    if (anySetHasRange) {
                        val start = s.repRangeStart ?: s.reps
                        val end = s.repRangeEnd ?: s.reps ?: start
                        val range = if (start != null && end != null) {
                            HevyRepRangeDto(start = minOf(start, end), end = maxOf(start, end))
                        } else null
                        HevyRoutineSetPayload(
                            type = hevySetType,
                            weightKg = weightKg,
                            reps = null,
                            repRange = range,
                            durationSeconds = s.durationSeconds?.takeIf { it > 0 }
                        )
                    } else {
                        val fixedReps = s.reps ?: s.repRangeStart
                        HevyRoutineSetPayload(
                            type = hevySetType,
                            weightKg = weightKg,
                            reps = fixedReps,
                            repRange = null,
                            durationSeconds = s.durationSeconds?.takeIf { it > 0 }
                        )
                    }
                }
            )
        }
    )
}

fun List<HevyRoutineExerciseDto>.toExerciseDrafts(): List<RoutineExerciseDraft> = map { ex ->
    val hasRange = ex.sets.any { it.repRange != null }
    RoutineExerciseDraft(
        exerciseTemplateId = ex.exerciseTemplateId,
        title = ex.title,
        restSeconds = ex.restSeconds,
        notes = ex.notes.orEmpty(),
        supersetId = ex.supersetId,
        useRepRanges = hasRange,
        sets = ex.sets.map { s ->
            val lb = s.weightKg?.takeIf { it > 0.0 }?.let { kg ->
                round(kg * TrainingConfig.LB_PER_KG * 2.0) / 2.0
            }
            RoutineSetDraft(
                type = s.type.lowercase(),
                weightLb = lb,
                reps = s.reps ?: s.repRange?.start,
                repRangeStart = s.repRange?.start,
                repRangeEnd = s.repRange?.end,
                durationSeconds = s.durationSeconds
            )
        }
    )
}
