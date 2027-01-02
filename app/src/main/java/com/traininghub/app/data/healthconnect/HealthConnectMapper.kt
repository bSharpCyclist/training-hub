package com.traininghub.app.data.healthconnect

import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import com.traininghub.app.domain.model.RideDetailData
import com.traininghub.app.domain.model.WorkoutHrDetail
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.ui.components.Formatters
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

data class SleepStageBreakdown(
    val totalSleepMin: Int,
    val deepMin: Int?,
    val remMin: Int?,
    val lightMin: Int?,
    val awakeMin: Int?
)

data class HealthConnectWriteBundle(
    val clientRecordId: String,
    val exerciseRecord: ExerciseSessionRecord,
    val heartRateRecord: HeartRateRecord?,
    val hrSampleCount: Int
) {
    fun toRecords(includeHeartRate: Boolean): List<Record> = buildList {
        add(exerciseRecord)
        if (includeHeartRate && heartRateRecord != null) {
            add(heartRateRecord)
        }
    }
}

/**
 * Pure-Kotlin mapper between Training Hub domain models and Android Health Connect records.
 */
object HealthConnectMapper {

    fun workoutClientRecordId(workoutId: String): String = "th_workout_$workoutId"
    fun workoutHrClientRecordId(workoutId: String): String = "th_workout_hr_$workoutId"
    fun rideClientRecordId(rideId: String): String = "th_ride_$rideId"
    fun rideHrClientRecordId(rideId: String): String = "th_ride_hr_$rideId"
    fun hrSessionClientRecordId(sessionId: String): String = "th_hr_session_$sessionId"
    fun hrSessionStreamClientRecordId(sessionId: String): String = "th_hr_stream_$sessionId"

    fun exerciseTypeLabel(type: Int): String = when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Strength Training"
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Weightlifting"
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Running"
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Treadmill Run"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walking"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hiking"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Cycling"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Stationary Bike"
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "Rowing"
        ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "Elliptical"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Swimming"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
        ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING -> "Stretching"
        ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> "Calisthenics"
        ExerciseSessionRecord.EXERCISE_TYPE_BOOT_CAMP -> "Boot Camp"
        else -> "Workout"
    }

    /**
     * Summarizes sleep stages from a Health Connect [SleepSessionRecord].
     * Uses stage durations when present; falls back to full session duration if no stages were logged.
     */
    fun summarizeSleepStages(
        startTime: Instant,
        endTime: Instant,
        stages: List<SleepSessionRecord.Stage>
    ): SleepStageBreakdown {
        val sessionMin = Duration.between(startTime, endTime).toMinutes().toInt().coerceAtLeast(0)
        if (stages.isEmpty()) {
            return SleepStageBreakdown(
                totalSleepMin = sessionMin,
                deepMin = null,
                remMin = null,
                lightMin = null,
                awakeMin = null
            )
        }

        var deepSec = 0L
        var remSec = 0L
        var lightSec = 0L
        var awakeSec = 0L
        var genericAsleepSec = 0L

        for (st in stages) {
            val sec = Duration.between(st.startTime, st.endTime).seconds.coerceAtLeast(0L)
            when (st.stage) {
                SleepSessionRecord.STAGE_TYPE_DEEP -> deepSec += sec
                SleepSessionRecord.STAGE_TYPE_REM -> remSec += sec
                SleepSessionRecord.STAGE_TYPE_LIGHT -> lightSec += sec
                SleepSessionRecord.STAGE_TYPE_AWAKE,
                SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
                SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> awakeSec += sec
                SleepSessionRecord.STAGE_TYPE_SLEEPING -> genericAsleepSec += sec
            }
        }

        val asleepSec = deepSec + remSec + lightSec + genericAsleepSec
        val totalSleepMin = if (asleepSec > 0L) {
            (asleepSec / 60.0).roundToInt()
        } else {
            (sessionMin - (awakeSec / 60.0).roundToInt()).coerceAtLeast(0)
        }

        return SleepStageBreakdown(
            totalSleepMin = totalSleepMin,
            deepMin = if (deepSec > 0L) (deepSec / 60.0).roundToInt() else null,
            remMin = if (remSec > 0L) (remSec / 60.0).roundToInt() else null,
            lightMin = if (lightSec > 0L) (lightSec / 60.0).roundToInt() else null,
            awakeMin = if (awakeSec > 0L) (awakeSec / 60.0).roundToInt() else null
        )
    }

    /**
     * Builds human-readable workout notes so Google Health / Health Connect displays full
     * lifting volume, exercise sets, and Garmin BLE heart rate recovery stats.
     */
    fun formatWorkoutNotesForHealthConnect(workout: WorkoutLogRow): String = buildString {
        val header = if (workout.isRecovery) "Training Hub (Recovery)" else "Training Hub"
        val setsLabel = if (workout.isRecovery) "recovery sets" else "working sets"
        appendLine("$header · ${workout.minutes} min · ${workout.workingSets} $setsLabel · ${Formatters.commaLong(workout.volumeLb)} lb volume")
        workout.hrDetail?.let { d ->
            val floor = d.recoveryFloorBpm?.let { " · Floor $it" }.orEmpty()
            val drop = d.postPeakDrop1MinBpm?.let { " · 1m drop -$it" }.orEmpty()
            appendLine("HR (${d.deviceName}): Avg ${d.avgHr} / Peak ${d.maxHr} bpm$floor$drop")
        } ?: workout.avgHr?.let { avg ->
            appendLine("HR: Avg $avg / Max ${workout.maxHr ?: "—"} bpm")
        }
        if (workout.exercises.isNotEmpty()) {
            appendLine()
            workout.exercises.forEach { ex ->
                val setsStr = ex.sets.joinToString(", ") { s ->
                    val prefix = when {
                        s.setType.equals("warmup", true) -> "W "
                        s.setType.equals("recovery", true) -> "R "
                        else -> ""
                    }
                    val w = Formatters.weightLb(s.weightLb)
                    val rep = when {
                        s.reps != null -> "×${s.reps}"
                        s.durationSeconds != null -> "${s.durationSeconds}s"
                        else -> ""
                    }
                    "$prefix$w$rep"
                }
                appendLine("• ${ex.title}: $setsStr")
            }
        }
    }.trim()

    fun formatRideNotesForHealthConnect(detail: RideDetailData): String = buildString {
        val r = detail.ride
        append("Training Hub Air-Bike · ${r.movingMinutes} min")
        r.vprLevelSummary?.let { append(" · VPR $it") }
        if (r.sprints != null && r.sprints > 0) {
            append(" · ${r.sprints} sprints")
            r.sprintRpm?.let { append(" · Avg $it rpm") }
            r.sprintWatts?.let { append(" / $it W") }
        }
        r.avgHr?.let { avg ->
            append(" · HR $avg/${r.maxHr ?: "—"} bpm")
        }
        r.totalCaloriesKcal?.let { append(" · $it kcal") }
        r.distanceMeters?.takeIf { it > 0.0 }?.let { distM ->
            val miles = distM / 1609.344
            append(" · ${"%.2f".format(miles)} mi")
        }
    }

    fun buildWorkoutRecords(
        workout: WorkoutLogRow,
        zoneId: ZoneId = ZoneId.systemDefault(),
        version: Long = System.currentTimeMillis()
    ): HealthConnectWriteBundle {
        val startInstant = Instant.ofEpochMilli(workout.startEpochMs)
        val rawEndMs = workout.startEpochMs + workout.minutes.coerceAtLeast(1) * 60_000L
        val endInstant = Instant.ofEpochMilli(
            maxOf(rawEndMs, workout.hrDetail?.endEpochMs ?: rawEndMs)
        ).let { end ->
            if (!end.isAfter(startInstant)) startInstant.plusSeconds(60) else end
        }

        val startOffset = zoneId.rules.getOffset(startInstant)
        val endOffset = zoneId.rules.getOffset(endInstant)
        val clientId = workoutClientRecordId(workout.workoutId)

        val hrDetail = workout.hrDetail
        val sessionMetadata = if (hrDetail != null) {
            Metadata.activelyRecorded(
                clientRecordId = clientId,
                clientRecordVersion = version,
                device = Device(type = Device.TYPE_PHONE)
            )
        } else {
            Metadata.manualEntry(
                clientRecordId = clientId,
                clientRecordVersion = version,
                device = Device(type = Device.TYPE_PHONE)
            )
        }

        val exerciseRecord = ExerciseSessionRecord(
            startTime = startInstant,
            startZoneOffset = startOffset,
            endTime = endInstant,
            endZoneOffset = endOffset,
            metadata = sessionMetadata,
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
            title = workout.title.ifBlank { "Strength Training" },
            notes = formatWorkoutNotesForHealthConnect(workout)
        )

        val hrRecord = hrDetail?.let { detail ->
            buildHeartRateRecord(
                clientRecordId = workoutHrClientRecordId(workout.workoutId),
                version = version,
                streamStartEpochMs = detail.startEpochMs,
                points = detail.points.map { it.tSec to it.bpm },
                deviceModel = detail.deviceName,
                zoneId = zoneId
            )
        }

        return HealthConnectWriteBundle(
            clientRecordId = clientId,
            exerciseRecord = exerciseRecord,
            heartRateRecord = hrRecord,
            hrSampleCount = hrRecord?.samples?.size ?: 0
        )
    }

    fun buildRideRecords(
        detail: RideDetailData,
        zoneId: ZoneId = ZoneId.systemDefault(),
        version: Long = System.currentTimeMillis()
    ): HealthConnectWriteBundle {
        val r = detail.ride
        val startInstant = Instant.ofEpochMilli(r.startEpochMs)
        val streamMaxSec = detail.streamPoints.lastOrNull()?.tSec ?: 0
        val durSec = maxOf(r.movingMinutes * 60, streamMaxSec, 60)
        val endInstant = startInstant.plusSeconds(durSec.toLong())

        val clientId = rideClientRecordId(r.rideId)
        val exerciseRecord = ExerciseSessionRecord(
            startTime = startInstant,
            startZoneOffset = zoneId.rules.getOffset(startInstant),
            endTime = endInstant,
            endZoneOffset = zoneId.rules.getOffset(endInstant),
            metadata = Metadata.activelyRecorded(
                clientRecordId = clientId,
                clientRecordVersion = version,
                device = Device(type = Device.TYPE_PHONE)
            ),
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY,
            title = r.name.ifBlank { "Air-Bike Intervals" },
            notes = formatRideNotesForHealthConnect(detail)
        )

        val hrPoints = detail.streamPoints.mapNotNull { pt ->
            pt.heartRate?.takeIf { it in 1..300 }?.let { pt.tSec to it }
        }
        val hrRecord = if (hrPoints.isNotEmpty()) {
            buildHeartRateRecord(
                clientRecordId = rideHrClientRecordId(r.rideId),
                version = version,
                streamStartEpochMs = r.startEpochMs,
                points = hrPoints,
                deviceModel = "Air-Bike HRM",
                zoneId = zoneId
            )
        } else null

        return HealthConnectWriteBundle(
            clientRecordId = clientId,
            exerciseRecord = exerciseRecord,
            heartRateRecord = hrRecord,
            hrSampleCount = hrRecord?.samples?.size ?: 0
        )
    }

    fun buildStandaloneHrRecords(
        detail: WorkoutHrDetail,
        zoneId: ZoneId = ZoneId.systemDefault(),
        version: Long = System.currentTimeMillis()
    ): HealthConnectWriteBundle {
        val startInstant = Instant.ofEpochMilli(detail.startEpochMs)
        val endInstant = Instant.ofEpochMilli(maxOf(detail.endEpochMs, detail.startEpochMs + 60_000L))
        val clientId = hrSessionClientRecordId(detail.sessionId)

        val notes = buildString {
            val durMin = (detail.durationSec / 60.0).roundToInt().coerceAtLeast(1)
            append("Training Hub BLE HR Recording (${detail.deviceName}) · $durMin min · Avg ${detail.avgHr} / Peak ${detail.maxHr} bpm")
            detail.recoveryFloorBpm?.let { append(" · Floor $it bpm") }
            detail.postPeakDrop1MinBpm?.let { append(" · 1m drop -$it bpm") }
        }

        val exerciseRecord = ExerciseSessionRecord(
            startTime = startInstant,
            startZoneOffset = zoneId.rules.getOffset(startInstant),
            endTime = endInstant,
            endZoneOffset = zoneId.rules.getOffset(endInstant),
            metadata = Metadata.activelyRecorded(
                clientRecordId = clientId,
                clientRecordVersion = version,
                device = Device(type = Device.TYPE_CHEST_STRAP, model = detail.deviceName)
            ),
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
            title = "Strength Training (${detail.deviceName})",
            notes = notes
        )

        val hrRecord = buildHeartRateRecord(
            clientRecordId = hrSessionStreamClientRecordId(detail.sessionId),
            version = version,
            streamStartEpochMs = detail.startEpochMs,
            points = detail.points.map { it.tSec to it.bpm },
            deviceModel = detail.deviceName,
            zoneId = zoneId
        )

        return HealthConnectWriteBundle(
            clientRecordId = clientId,
            exerciseRecord = exerciseRecord,
            heartRateRecord = hrRecord,
            hrSampleCount = hrRecord?.samples?.size ?: 0
        )
    }

    fun buildHeartRateRecord(
        clientRecordId: String,
        version: Long,
        streamStartEpochMs: Long,
        points: List<Pair<Int, Int>>,
        deviceModel: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HeartRateRecord? {
        val valid = points
            .filter { (tSec, bpm) -> tSec >= 0 && bpm in 1..300 }
            .sortedBy { it.first }
        if (valid.isEmpty()) return null

        val baseInstant = Instant.ofEpochMilli(streamStartEpochMs)
        val samples = valid.map { (tSec, bpm) ->
            HeartRateRecord.Sample(
                time = baseInstant.plusSeconds(tSec.toLong()),
                beatsPerMinute = bpm.toLong()
            )
        }
        val firstTime = samples.first().time
        val lastTime = samples.last().time.let { end ->
            if (!end.isAfter(firstTime)) firstTime.plusSeconds(1) else end
        }

        return HeartRateRecord(
            startTime = firstTime,
            startZoneOffset = zoneId.rules.getOffset(firstTime),
            endTime = lastTime,
            endZoneOffset = zoneId.rules.getOffset(lastTime),
            samples = samples,
            metadata = Metadata.activelyRecorded(
                clientRecordId = clientRecordId,
                clientRecordVersion = version,
                device = Device(type = Device.TYPE_CHEST_STRAP, model = deviceModel.ifBlank { "Garmin HRM" })
            )
        )
    }
}
