package com.traininghub.app.data.reporting

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.HrSessionEntity
import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.StravaLiftHrEntity
import com.traininghub.app.data.local.StravaRideEntity
import com.traininghub.app.data.local.StravaRideStreamEntity
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.HrDataSource
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/**
 * Pure-Kotlin builder that transforms raw Room entities into the 6 denormalized reporting tables
 * using [TrainingAnalyticsEngine] directly so every metric has 100% parity with the Dashboard.
 */
object ReportingDatasetBuilder {
    private val json = Json { ignoreUnknownKeys = true }
    private val dayOfWeekShort = mapOf(
        DayOfWeek.MONDAY to "Mon",
        DayOfWeek.TUESDAY to "Tue",
        DayOfWeek.WEDNESDAY to "Wed",
        DayOfWeek.THURSDAY to "Thu",
        DayOfWeek.FRIDAY to "Fri",
        DayOfWeek.SATURDAY to "Sat",
        DayOfWeek.SUNDAY to "Sun"
    )
    private val monthFmt = DateTimeFormatter.ofPattern("yyyy-MM")

    fun buildSnapshot(
        workouts: List<WorkoutEntity>,
        sets: List<WorkoutSetEntity>,
        templates: List<ExerciseTemplateEntity>,
        bodyweights: List<BodyMeasurementEntity>,
        rides: List<StravaRideEntity>,
        streams: List<StravaRideStreamEntity>,
        liftHr: List<StravaLiftHrEntity>,
        hrSessions: List<HrSessionEntity>,
        hcDaily: List<HealthConnectDailyEntity>,
        hcExercises: List<HealthConnectExerciseEntity>,
        localRides: List<LocalRideEntity>,
        maxHrBpm: Int = TrainingConfig.DEFAULT_MAX_HR_BPM,
        zoneId: ZoneId = ZoneId.systemDefault(),
        nowEpochMs: Long = System.currentTimeMillis()
    ): ReportingSnapshot {
        val inProgressWorkoutIds = workouts.asSequence()
            .filter { it.isInProgress }
            .map { it.id }
            .toSet()
        val recoveryWorkoutIds = workouts.asSequence()
            .filter { it.isRecovery }
            .map { it.id }
            .toSet()

        val completedSets = sets.filter { it.isCompleted && it.workoutId !in inProgressWorkoutIds }
        val sortedBodyweights = TrainingAnalyticsEngine.mergeBodyweights(bodyweights, hcDaily)

        val templatesById = templates.associateBy { it.id }
        val templatesByLowerTitle = templates.associateBy { it.title.trim().lowercase() }

        val dashboard = TrainingAnalyticsEngine.buildDashboard(
            sets = completedSets,
            bodyweights = bodyweights,
            rides = rides,
            streams = streams,
            liftHr = liftHr,
            hrSessions = hrSessions,
            maxHrBpm = maxHrBpm,
            hcDaily = hcDaily,
            hcExercises = hcExercises,
            localRides = localRides,
            exerciseTemplates = templates,
            nowEpochMs = nowEpochMs,
            zoneId = zoneId,
            workouts = workouts
        )

        val exerciseRows = templates.map { t ->
            ReportingExerciseRow(
                id = t.id,
                title = t.title,
                primaryMuscleGroup = t.primaryMuscleGroup,
                secondaryMuscles = decodeSecondaryMuscles(t.secondaryMusclesJson),
                equipment = t.equipment,
                tonalAttachment = t.tonalAttachment,
                loadBasis = t.loadBasis,
                isCustom = t.isCustom,
                isArchived = t.isArchived
            )
        }

        val setRows = completedSets.map { s ->
            val tpl = s.exerciseTemplateId?.let { templatesById[it] }
                ?: templatesByLowerTitle[s.exerciseTitle.trim().lowercase()]
            val localDate = Instant.ofEpochMilli(s.startEpochMs).atZone(zoneId).toLocalDate()
            val month = localDate.format(monthFmt)
            val weekStart = localDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
            val dow = dayOfWeekShort[localDate.dayOfWeek] ?: localDate.dayOfWeek.name.take(3)
            val weightLb = s.weightKg?.let { it * TrainingConfig.LB_PER_KG }
            val volumeLb = TrainingAnalyticsEngine.computeSetVolumeLb(s, sortedBodyweights, zoneId)
            val isRecoveryWorkout = s.workoutId in recoveryWorkoutIds
            val isRecoverySet = isRecoveryWorkout || s.setType.equals("recovery", ignoreCase = true)
            val e1rmLb = TrainingAnalyticsEngine.computeSetE1rmLb(
                set = s,
                sortedBodyweights = sortedBodyweights,
                zoneId = zoneId,
                isRecoveryWorkout = isRecoveryWorkout
            )

            ReportingSetRow(
                workoutId = s.workoutId,
                workoutTitle = s.workoutTitle,
                localDate = localDate.toString(),
                month = month,
                weekStart = weekStart,
                dayOfWeek = dow,
                exerciseTemplateId = s.exerciseTemplateId ?: tpl?.id,
                exerciseTitle = s.exerciseTitle,
                primaryMuscleGroup = tpl?.primaryMuscleGroup,
                secondaryMuscles = tpl?.let { decodeSecondaryMuscles(it.secondaryMusclesJson) }.orEmpty(),
                equipment = tpl?.equipment,
                tonalAttachment = tpl?.tonalAttachment,
                setType = s.setType,
                side = s.side,
                weightLb = weightLb,
                reps = s.reps,
                rpe = s.rpe,
                durationSeconds = s.durationSeconds,
                distanceMeters = s.distanceMeters,
                loadBasis = s.loadBasis,
                volumeLb = volumeLb,
                e1rmLb = e1rmLb,
                exerciseNotes = s.exerciseNotes,
                isRecovery = isRecoverySet
            )
        }

        val workoutRows = dashboard.allWorkouts.map { w ->
            val localDate = Instant.ofEpochMilli(w.startEpochMs).atZone(zoneId).toLocalDate()
            val weekStart = localDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
            val totalSets = w.exercises.sumOf { it.sets.size }
            val zoneMap = w.hrDetail?.zones?.associateBy { it.zone }.orEmpty()

            ReportingWorkoutRow(
                workoutId = w.workoutId,
                title = w.title,
                localDate = localDate.toString(),
                month = localDate.format(monthFmt),
                weekStart = weekStart,
                durationMin = w.minutes,
                workingSets = w.workingSets,
                totalSets = totalSets,
                volumeLb = w.volumeLb.toDouble(),
                avgHr = w.avgHr,
                maxHr = w.maxHr,
                hrSource = w.hrSource.takeUnless { it == HrDataSource.NONE }?.name,
                z1Pct = zoneMap[1]?.percent,
                z2Pct = zoneMap[2]?.percent,
                z3Pct = zoneMap[3]?.percent,
                z4Pct = zoneMap[4]?.percent,
                z5Pct = zoneMap[5]?.percent,
                recoveryFloorBpm = w.hrDetail?.recoveryFloorBpm,
                postPeakDrop1mBpm = w.hrDetail?.postPeakDrop1MinBpm,
                source = w.source,
                isRecovery = w.isRecovery
            )
        }

        val localRideMap = localRides.filter { !it.isInProgress }.associateBy { it.rideId }
        val stravaRideMap = rides.associateBy { it.rideId }
        val rideRows = dashboard.rideRows.map { r ->
            val localDate = Instant.ofEpochMilli(r.startEpochMs).atZone(zoneId).toLocalDate()
            val local = localRideMap[r.rideId]
            val strava = stravaRideMap[r.rideId]
            val avgCadence = local?.avgCadenceRpm ?: strava?.avgCadenceRpm
            val distanceKm = (r.distanceMeters ?: local?.distanceMeters ?: strava?.distanceMeters ?: 0.0) / 1000.0

            ReportingRideRow(
                rideId = r.rideId,
                name = r.name,
                localDate = localDate.toString(),
                month = localDate.format(monthFmt),
                movingMin = local?.let { it.movingTimeSec / 60.0 } ?: r.movingMinutes.toDouble(),
                distanceKm = distanceKm,
                caloriesKcal = r.totalCaloriesKcal ?: local?.totalCaloriesKcal,
                avgCadenceRpm = avgCadence,
                avgWatts = local?.avgWatts ?: r.avgWatts?.toDouble(),
                maxWatts = local?.maxWatts ?: r.bestSprintWatts,
                avgHr = r.avgHr,
                maxHr = r.maxHr,
                vprSummary = r.vprLevelSummary,
                avgVprLevel = local?.avgVprLevel,
                intervalLabel = r.intervalConfigLabel,
                sprintCount = r.sprints,
                avgSprintRpm = r.sprintRpm?.toDouble(),
                minSprintRpm = r.minSprintRpm?.toDouble(),
                avgSprintWatts = r.sprintWatts?.toDouble(),
                bestSprintWatts = r.bestSprintWatts,
                isLocalBle = r.isLocalBleRide
            )
        }

        val bwByDate = sortedBodyweights.associateBy { it.date }
        val hcByDate = hcDaily.associateBy { it.date }
        val allRecoveryDates = (bwByDate.keys + hcByDate.keys).sorted()
        val dailyRecoveryRows = allRecoveryDates.map { date ->
            val bw = bwByDate[date]
            val hc = hcByDate[date]
            ReportingDailyRecoveryRow(
                localDate = date,
                month = date.take(7),
                bodyweightLb = bw?.weightLb ?: hc?.weightLb,
                bodyFatPct = hc?.bodyFatPercent,
                sleepMin = hc?.sleepDurationMin,
                deepSleepMin = hc?.deepSleepMin,
                remSleepMin = hc?.remSleepMin,
                lightSleepMin = hc?.lightSleepMin,
                awakeSleepMin = hc?.awakeSleepMin,
                restingHrBpm = hc?.restingHrBpm,
                hrvRmssdMs = hc?.hrvRmssdMs,
                steps = hc?.steps,
                activeKcal = hc?.activeCaloriesKcal,
                totalKcal = hc?.totalCaloriesKcal
            )
        }

        val externalRows = hcExercises.map { ex ->
            val localDate = Instant.ofEpochMilli(ex.startEpochMs).atZone(zoneId).toLocalDate()
            ReportingExternalExerciseRow(
                localDate = localDate.toString(),
                month = localDate.format(monthFmt),
                title = ex.title,
                exerciseType = ex.exerciseTypeLabel,
                durationMin = ex.durationMin,
                avgHr = ex.avgHr,
                maxHr = ex.maxHr,
                activeKcal = ex.activeCaloriesKcal,
                distanceMeters = ex.distanceMeters,
                sourcePackage = ex.sourcePackage
            )
        }

        return ReportingSnapshot(
            sets = setRows,
            workouts = workoutRows,
            rides = rideRows,
            dailyRecovery = dailyRecoveryRows,
            externalExercises = externalRows,
            exercises = exerciseRows
        )
    }

    /**
     * Case-insensitive fuzzy search across both exercise templates and distinct logged set titles.
     * Logged exercises rank first, with exact/prefix matches boosted above substring/token matches.
     */
    fun searchExercises(
        snapshot: ReportingSnapshot,
        query: String,
        limit: Int = 25
    ): List<ExerciseSearchHit> {
        val normalizedQuery = query.trim().lowercase()
        val queryTokens = normalizedQuery.split(Regex("\\s+")).filter { it.isNotBlank() }

        // Group logged sets by canonical exercise title (lowercase key)
        data class LoggedStats(
            val title: String,
            val templateId: String?,
            val equipment: String?,
            val primaryMuscle: String?,
            val loadBasis: String?,
            val workoutIds: MutableSet<String> = mutableSetOf(),
            var setCount: Int = 0,
            var firstDate: String? = null,
            var lastDate: String? = null
        )

        val candidates = linkedMapOf<String, LoggedStats>()
        snapshot.exercises.forEach { ex ->
            val key = ex.id.ifBlank { ex.title.trim().lowercase() }
            candidates[key] = LoggedStats(
                title = ex.title,
                templateId = ex.id,
                equipment = ex.equipment,
                primaryMuscle = ex.primaryMuscleGroup,
                loadBasis = ex.loadBasis
            )
        }

        val byLowerTitle = candidates.values.associateBy { it.title.trim().lowercase() }.toMutableMap()
        snapshot.sets.forEach { s ->
            val target = s.exerciseTemplateId?.let { candidates[it] }
                ?: byLowerTitle[s.exerciseTitle.trim().lowercase()]
                ?: run {
                    val created = LoggedStats(
                        title = s.exerciseTitle,
                        templateId = s.exerciseTemplateId,
                        equipment = s.equipment,
                        primaryMuscle = s.primaryMuscleGroup,
                        loadBasis = s.loadBasis
                    )
                    val key = s.exerciseTemplateId ?: "title:${s.exerciseTitle.trim().lowercase()}"
                    candidates[key] = created
                    byLowerTitle[s.exerciseTitle.trim().lowercase()] = created
                    created
                }
            target.workoutIds += s.workoutId
            target.setCount += 1
            if (target.firstDate == null || s.localDate < target.firstDate!!) {
                target.firstDate = s.localDate
            }
            if (target.lastDate == null || s.localDate > target.lastDate!!) {
                target.lastDate = s.localDate
            }
        }

        fun score(item: LoggedStats): Int {
            val titleLower = item.title.lowercase()
            val eqLower = item.equipment.orEmpty().lowercase()
            val muscleLower = item.primaryMuscle.orEmpty().lowercase()
            val haystack = "$titleLower $eqLower $muscleLower"

            if (normalizedQuery.isEmpty()) {
                return if (item.setCount > 0) 100 + item.workoutIds.size else 1
            }

            val exactTitle = titleLower == normalizedQuery
            val startsWith = titleLower.startsWith(normalizedQuery)
            val containsPhrase = haystack.contains(normalizedQuery)
            val allTokensMatch = queryTokens.isNotEmpty() && queryTokens.all { haystack.contains(it) }

            if (!exactTitle && !startsWith && !containsPhrase && !allTokensMatch) return 0

            var pts = 0
            if (exactTitle) pts += 1000
            else if (startsWith) pts += 500
            else if (containsPhrase) pts += 250
            else pts += 120

            if (item.setCount > 0) pts += 80
            pts += minOf(item.workoutIds.size, 50)
            return pts
        }

        return candidates.values
            .map { it to score(it) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<LoggedStats, Int>> { it.second }
                .thenByDescending { it.first.workoutIds.size }
                .thenBy { it.first.title })
            .take(limit)
            .map { (item, _) ->
                ExerciseSearchHit(
                    templateId = item.templateId,
                    title = item.title,
                    equipment = item.equipment,
                    primaryMuscleGroup = item.primaryMuscle,
                    loadBasis = item.loadBasis,
                    sessionCount = item.workoutIds.size,
                    setCount = item.setCount,
                    firstDate = item.firstDate,
                    lastDate = item.lastDate
                )
            }
    }

    private fun decodeSecondaryMuscles(rawJson: String): String {
        if (rawJson.isBlank() || rawJson == "[]") return ""
        return runCatching {
            json.decodeFromString<List<String>>(rawJson).joinToString(", ")
        }.getOrDefault("")
    }
}
