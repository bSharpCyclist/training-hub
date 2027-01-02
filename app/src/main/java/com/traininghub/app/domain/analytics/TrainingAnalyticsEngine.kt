package com.traininghub.app.domain.analytics

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.ble.FtmsIndoorBikeParser
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.HealthConnectExportEntity
import com.traininghub.app.data.local.HrSessionEntity
import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.StravaLiftHrEntity
import com.traininghub.app.data.local.StravaRideEntity
import com.traininghub.app.data.local.StravaRideStreamEntity
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.domain.model.DashboardData
import com.traininghub.app.domain.model.DashboardKpis
import com.traininghub.app.domain.model.DashboardLayoutPreferences
import com.traininghub.app.domain.model.ExerciseDetailData
import com.traininghub.app.domain.model.ExerciseE1rmPoint
import com.traininghub.app.domain.model.ExerciseHistorySession
import com.traininghub.app.domain.model.ExerciseHistorySetItem
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.HealthConnectDayRow
import com.traininghub.app.domain.model.HealthConnectExerciseRow
import com.traininghub.app.domain.model.HealthConnectRecoverySummary
import com.traininghub.app.domain.model.HrDataSource
import com.traininghub.app.domain.model.HrStreamPoint
import com.traininghub.app.domain.model.HrZoneBreakdown
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.MainLiftPoint
import com.traininghub.app.domain.model.MainLiftSummary
import com.traininghub.app.domain.model.PrCategory
import com.traininghub.app.domain.model.RideDetailData
import com.traininghub.app.domain.model.RideIntervalSummary
import com.traininghub.app.domain.model.RideStreamPoint
import com.traininghub.app.domain.model.RideSummaryRow
import com.traininghub.app.domain.model.SprintDetail
import com.traininghub.app.domain.model.TrackedMainLift
import com.traininghub.app.domain.model.WeeklyStat
import com.traininghub.app.domain.model.WorkoutExerciseDetail
import com.traininghub.app.domain.model.WorkoutHrDetail
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.domain.model.WorkoutSetDetail
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure-Kotlin analytics engine matching 100% of the Claude Training Dashboard formulas,
 * plus per-ride sprint-by-sprint breakdown, direct BLE 1 Hz heart rate analytics,
 * direct REP Strive Air-Bike FTMS local rides, and Google Health / Health Connect recovery trends.
 */
object TrainingAnalyticsEngine {

    private val json = NetworkModule.json

    fun buildDashboard(
        sets: List<WorkoutSetEntity>,
        bodyweights: List<BodyMeasurementEntity>,
        rides: List<StravaRideEntity>,
        streams: List<StravaRideStreamEntity>,
        liftHr: List<StravaLiftHrEntity>,
        hrSessions: List<HrSessionEntity> = emptyList(),
        maxHrBpm: Int = TrainingConfig.DEFAULT_MAX_HR_BPM,
        hcDaily: List<HealthConnectDailyEntity> = emptyList(),
        hcExercises: List<HealthConnectExerciseEntity> = emptyList(),
        hcExports: List<HealthConnectExportEntity> = emptyList(),
        localRides: List<LocalRideEntity> = emptyList(),
        exerciseTemplates: List<ExerciseTemplateEntity> = emptyList(),
        trackedMainLifts: List<TrackedMainLift> = DashboardLayoutPreferences.DEFAULT_TRACKED_MAIN_LIFTS,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        workouts: List<WorkoutEntity> = emptyList()
    ): DashboardData {
        val completedSets = sets.filter { it.isCompleted }
        val recoveryWorkoutIds = workouts.asSequence().filter { it.isRecovery }.map { it.id }.toSet()
        val sortedBw = mergeBodyweights(bodyweights, hcDaily)
        val resolvedLifts = resolveTrackedMainLifts(trackedMainLifts, exerciseTemplates)
        val liftLabels = resolvedLifts.map { it.resolvedLabel }
        val liftPoints = computeMainLifts(
            sets = completedSets,
            sortedBodyweights = sortedBw,
            trackedLifts = trackedMainLifts,
            exerciseTemplates = exerciseTemplates,
            zoneId = zoneId,
            recoveryWorkoutIds = recoveryWorkoutIds
        )
        val liftSummaries = computeMainLiftSummaries(liftPoints, liftLabels)

        // Merge completed direct BLE air-bike rides with Strava rides (prefer local BLE if within ±5 min)
        val completedLocalRides = localRides.filter { !it.isInProgress && it.movingTimeSec >= 5 }
        val localRideMap = completedLocalRides.associateBy { it.rideId }
        val filteredStravaRides = rides.filter { sr ->
            completedLocalRides.none { lr -> abs(lr.startEpochMs - sr.startEpochMs) <= 300_000L }
        }
        val filteredStravaIds = filteredStravaRides.map { it.rideId }.toSet()
        val combinedRides: List<StravaRideEntity> = filteredStravaRides + completedLocalRides.map { lr ->
            StravaRideEntity(
                rideId = lr.rideId,
                name = lr.name,
                gearId = "local_ble_ftms",
                startLocalIso = lr.startLocalIso,
                startEpochMs = lr.startEpochMs,
                movingTimeSec = lr.movingTimeSec,
                distanceMeters = lr.distanceMeters,
                avgCadenceRpm = lr.avgCadenceRpm,
                avgWatts = lr.avgWatts,
                weightedAvgWatts = null,
                avgHr = lr.avgHr?.toDouble(),
                maxHr = lr.maxHr?.toDouble(),
                sufferScore = null,
                hasStreams = true
            )
        }
        val combinedStreams: List<StravaRideStreamEntity> =
            streams.filter { it.rideId in filteredStravaIds } + completedLocalRides.map { lr ->
                StravaRideStreamEntity(
                    rideId = lr.rideId,
                    startLocalIso = lr.startLocalIso,
                    timeJson = lr.timeJson,
                    wattsJson = lr.wattsJson,
                    cadenceJson = lr.cadenceJson,
                    heartRateJson = lr.heartRateJson
                )
            }

        val weekly = computeWeeklyStats(completedSets, combinedRides, sortedBw, nowEpochMs, zoneId)
        val rideMap = combinedRides.associateBy { it.rideId }
        val rideIntervals = combinedStreams.mapNotNull { st ->
            val r = rideMap[st.rideId]
            val local = localRideMap[st.rideId]
            val startEpoch = r?.startEpochMs ?: parseLocalMs(st.startLocalIso, zoneId)
            detectRideSprints(
                rideId = st.rideId,
                startLocalIso = st.startLocalIso,
                startEpochMs = startEpoch,
                times = decodeIntList(st.timeJson),
                watts = decodeIntList(st.wattsJson),
                cadences = decodeIntList(st.cadenceJson),
                heartRates = decodeIntList(st.heartRateJson),
                resistanceTenths = local?.let { decodeIntList(it.resistanceTenthsJson) } ?: emptyList()
            )
        }.sortedByDescending { it.startLocalIso }

        val rideRows = buildRideTable(combinedRides, rideIntervals, localRideMap)
        val kpis = computeKpis(completedSets, combinedRides, rideIntervals, nowEpochMs)
        val allWorkouts = computeWorkoutLog(
            sets = completedSets,
            sortedBodyweights = sortedBw,
            liftHr = liftHr,
            zoneId = zoneId,
            hrSessions = hrSessions,
            maxHrBpm = maxHrBpm,
            hcExercises = hcExercises,
            workouts = workouts
        )
        val matchedSessionIds = allWorkouts.mapNotNull { it.hrDetail?.sessionId }.toSet()
        val unmatchedHr = hrSessions
            .asSequence()
            .filter { !it.isInProgress && it.sampleCount > 0 && it.id !in matchedSessionIds }
            .sortedByDescending { it.startEpochMs }
            .mapNotNull { buildWorkoutHrDetail(it, maxHrBpm) }
            .take(10)
            .toList()

        val hcSummary = buildHealthConnectSummary(hcDaily, hcExercises, nowEpochMs, zoneId)
        val exportedWorkouts = hcExports.filter { it.sourceKind == "workout" }.map { it.sourceId }.toSet()
        val exportedRides = hcExports.filter { it.sourceKind == "ride" }.map { it.sourceId }.toSet()
        val exportedHrSessions = hcExports.filter { it.sourceKind == "hr_session" }.map { it.sourceId }.toSet()

        val recentWorkouts = allWorkouts.take(TrainingConfig.RECENT_WORKOUTS_LIMIT)
        val latestBw = sortedBw.lastOrNull()

        return DashboardData(
            kpis = kpis,
            trackedMainLiftLabels = liftLabels,
            mainLiftPoints = liftPoints,
            mainLiftSummaries = liftSummaries,
            weeklyStats = weekly,
            rideIntervals = rideIntervals,
            rideRows = rideRows,
            recentWorkouts = recentWorkouts,
            allWorkouts = allWorkouts,
            unmatchedHrSessions = unmatchedHr,
            healthConnect = hcSummary,
            sharedToHealthConnectWorkoutIds = exportedWorkouts,
            sharedToHealthConnectRideIds = exportedRides,
            sharedToHealthConnectHrSessionIds = exportedHrSessions,
            latestBodyweightLb = latestBw?.weightLb ?: hcSummary.latestWeightLb,
            latestBodyweightDate = latestBw?.date ?: hcSummary.latestWeightDate
        )
    }

    /**
     * Merges dated bodyweights from local/Hevy `body_measurements` and Health Connect daily metrics.
     * Local manual weigh-ins take priority over Health Connect on the same date.
     */
    fun mergeBodyweights(
        bodyweights: List<BodyMeasurementEntity>,
        hcDaily: List<HealthConnectDailyEntity> = emptyList()
    ): List<BodyMeasurementEntity> {
        val byDate = sortedMapOf<String, BodyMeasurementEntity>()
        hcDaily.forEach { d ->
            val lb = d.weightLb?.takeIf { it > 0.0 }
                ?: d.weightKg?.takeIf { it > 0.0 }?.let { it * TrainingConfig.LB_PER_KG }
            if (lb != null) {
                byDate[d.date] = BodyMeasurementEntity(
                    date = d.date,
                    weightKg = d.weightKg ?: (lb * TrainingConfig.KG_PER_LB),
                    weightLb = lb,
                    source = "HEALTH_CONNECT"
                )
            }
        }
        bodyweights
            .filter { it.weightLb > 0.0 }
            .forEach { bw ->
                val existing = byDate[bw.date]
                if (existing == null || bw.source == "LOCAL" || existing.source == "HEALTH_CONNECT") {
                    byDate[bw.date] = bw
                }
            }
        return byDate.values.toList()
    }

    private data class ResolvedTrackedLift(
        val templateId: String?,
        val currentTitle: String,
        val storedTitle: String,
        val resolvedLabel: String
    )

    private fun resolveTrackedMainLifts(
        trackedLifts: List<TrackedMainLift>,
        exerciseTemplates: List<ExerciseTemplateEntity>
    ): List<ResolvedTrackedLift> {
        val templatesById = exerciseTemplates.associateBy { it.id }
        val preliminary = trackedLifts.map { lift ->
            val currentTemplate = lift.templateId?.let { templatesById[it] }
            val currentTitle = currentTemplate?.title ?: lift.exerciseTitle
            val autoOld = DashboardLayoutPreferences.suggestShortLabel(lift.exerciseTitle)
            val baseLabel = if (
                currentTemplate != null &&
                currentTemplate.title != lift.exerciseTitle &&
                lift.displayLabel.equals(autoOld, ignoreCase = true)
            ) {
                DashboardLayoutPreferences.suggestShortLabel(currentTemplate.title)
            } else {
                lift.displayLabel.ifBlank { DashboardLayoutPreferences.suggestShortLabel(currentTitle) }
            }
            ResolvedTrackedLift(
                templateId = lift.templateId?.takeIf { it.isNotBlank() },
                currentTitle = currentTitle,
                storedTitle = lift.exerciseTitle,
                resolvedLabel = baseLabel
            )
        }
        val labelCounts = preliminary.groupingBy { it.resolvedLabel.lowercase() }.eachCount()
        val usedLabels = mutableSetOf<String>()
        return preliminary.map { item ->
            var candidate = if ((labelCounts[item.resolvedLabel.lowercase()] ?: 0) > 1) {
                item.currentTitle
            } else {
                item.resolvedLabel
            }
            var suffix = 2
            while (!usedLabels.add(candidate.lowercase())) {
                candidate = "${item.currentTitle} ($suffix)"
                suffix++
            }
            item.copy(resolvedLabel = candidate)
        }
    }

    private fun matchTrackedLift(
        set: WorkoutSetEntity,
        resolvedLifts: List<ResolvedTrackedLift>
    ): ResolvedTrackedLift? {
        val setTplId = set.exerciseTemplateId?.takeIf { it.isNotBlank() }
        // Pass 1: exact templateId match (survives any exercise rename)
        if (setTplId != null) {
            resolvedLifts.firstOrNull { it.templateId != null && it.templateId == setTplId }?.let { return it }
        }
        // Pass 2: case-insensitive title match against current or stored title
        val title = set.exerciseTitle.trim()
        return resolvedLifts.firstOrNull { lift ->
            title.equals(lift.currentTitle, ignoreCase = true) ||
                title.equals(lift.storedTitle, ignoreCase = true)
        }
    }

    /**
     * Epley e1RM = weight * (1 + reps / 30), with singles counted at actual weight.
     * Excludes warm-ups and sets over 10 reps. Tracks user-selected Main Lifts (any weighted exercise).
     */
    fun computeMainLifts(
        sets: List<WorkoutSetEntity>,
        sortedBodyweights: List<BodyMeasurementEntity> = emptyList(),
        trackedLifts: List<TrackedMainLift> = DashboardLayoutPreferences.DEFAULT_TRACKED_MAIN_LIFTS,
        exerciseTemplates: List<ExerciseTemplateEntity> = emptyList(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        recoveryWorkoutIds: Set<String> = emptySet()
    ): List<MainLiftPoint> {
        val resolvedLifts = resolveTrackedMainLifts(trackedLifts, exerciseTemplates)
        if (resolvedLifts.isEmpty()) return emptyList()

        val bestBySessionLift = linkedMapOf<String, Pair<Double, MainLiftPoint>>()
        for (s in sets) {
            if (!s.isCompleted) continue
            val matched = matchTrackedLift(s, resolvedLifts) ?: continue
            val e1rm = computeSetE1rmLb(
                set = s,
                sortedBodyweights = sortedBodyweights,
                zoneId = zoneId,
                isRecoveryWorkout = s.workoutId in recoveryWorkoutIds
            ) ?: continue
            val reps = s.reps ?: continue
            val loggedLb = (s.weightKg ?: 0.0) * TrainingConfig.LB_PER_KG
            val topWeightLb = if (loggedLb > 0.0) {
                loggedLb.roundToInt()
            } else {
                val effectiveLoad = if (reps == 1) e1rm else e1rm / (1.0 + reps / 30.0)
                effectiveLoad.roundToInt()
            }
            val liftLabel = matched.resolvedLabel
            val key = "${s.workoutId}|$liftLabel"
            val existing = bestBySessionLift[key]
            if (existing == null || e1rm > existing.first) {
                bestBySessionLift[key] = e1rm to MainLiftPoint(
                    workoutId = s.workoutId,
                    startEpochMs = s.startEpochMs,
                    startIso = s.startTimeIso,
                    lift = liftLabel,
                    topWeightLb = topWeightLb,
                    topReps = reps,
                    e1rmLb = e1rm.roundToInt()
                )
            }
        }
        return bestBySessionLift.values
            .map { it.second }
            .sortedBy { it.startEpochMs }
    }

    fun computeMainLiftSummaries(
        points: List<MainLiftPoint>,
        liftOrder: List<String> = TrainingConfig.MAIN_LIFTS.values.toList()
    ): List<MainLiftSummary> {
        return liftOrder.mapNotNull { lift ->
            val rows = points.filter { it.lift == lift }
            if (rows.isEmpty()) return@mapNotNull null
            val top = rows.maxBy { it.e1rmLb }
            val latest = rows.last()
            MainLiftSummary(
                lift = lift,
                bestE1rmLb = top.e1rmLb,
                bestSet = "${top.topWeightLb} × ${top.topReps}",
                bestDateMs = top.startEpochMs,
                latestE1rmLb = latest.e1rmLb,
                latestSet = "${latest.topWeightLb} × ${latest.topReps}",
                latestDateMs = latest.startEpochMs,
                sessions = rows.size
            )
        }
    }

    /**
     * Looks up the latest bodyweight entry dated on or before the workout date
     * (falling back to the earliest weigh-in if the workout predates all entries).
     */
    fun bodyweightOn(
        workoutDate: LocalDate,
        sortedBodyweights: List<BodyMeasurementEntity>
    ): Double {
        if (sortedBodyweights.isEmpty()) return 0.0
        val key = workoutDate.toString() // YYYY-MM-DD
        var chosen = sortedBodyweights.first().weightLb
        for (bw in sortedBodyweights) {
            if (bw.date <= key) chosen = bw.weightLb else break
        }
        return chosen
    }

    /**
     * Smart volume calculation:
     * - Historical Hevy sets (`LEGACY_HEVY`) preserve the exact original Hevy formula untouched.
     * - `TOTAL_LOAD`: weight × reps (barbell, trap bar, EZ-bar, Tonal Smart Bar/Rope, cables).
     * - `PER_HAND_BILATERAL`: (weight × 2) × reps (bilateral dumbbells, Tonal dual handles).
     * - `UNILATERAL_SINGLE_SIDE`: weight × reps (each L/R side logged as its own set).
     * - `BODYWEIGHT_ONLY`: (BW × bodyweightFactor) × reps (e.g. bodyweight pull-ups = 1.0, push-ups = 0.65).
     * - `BODYWEIGHT_WEIGHTED`: (BW × bodyweightFactor + addedWeight) × reps.
     * - `BODYWEIGHT_ASSISTED`: max(0, BW × bodyweightFactor - assistWeight) × reps.
     * - `DURATION_ONLY` / `WEIGHT_DURATION`: 0 lb (tracked by time).
     */
    fun computeSetVolumeLb(
        set: WorkoutSetEntity,
        sortedBodyweights: List<BodyMeasurementEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Double {
        if (!set.isCompleted) return 0.0
        val reps = set.reps ?: return 0.0
        if (reps <= 0) return 0.0
        val weightLb = (set.weightKg ?: 0.0) * TrainingConfig.LB_PER_KG
        val basis = LoadBasis.fromRaw(set.loadBasis)

        return when (basis) {
            LoadBasis.LEGACY_HEVY -> {
                val type = set.exerciseType?.lowercase()
                when (type) {
                    "bodyweight_weighted", "bodyweight_reps" -> {
                        if (type == "bodyweight_weighted") {
                            // Hevy's API marks exercises like Hanging Leg Raise / Hanging Oblique Raise as
                            // bodyweight_weighted (to allow optional ankle/DB weight), but Hevy itself does NOT
                            // add full athlete bodyweight to core/raise exercises—only to suspension moves like dips/pull-ups.
                            val bwFactor = com.traininghub.app.data.repository.ExerciseCatalogClassifier
                                .inferBodyweightFactor(set.exerciseTitle.lowercase())
                            if (bwFactor > 0.0) {
                                val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                                (bw + weightLb) * reps
                            } else {
                                if (weightLb > 0.0) weightLb * reps else 0.0
                            }
                        } else {
                            if (weightLb > 0.0) weightLb * reps else 0.0
                        }
                    }
                    "bodyweight_assisted", "bodyweight_assisted_reps" -> {
                        val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                        max(0.0, bw - weightLb) * reps
                    }
                    else -> if (weightLb > 0.0) weightLb * reps else 0.0
                }
            }
            LoadBasis.TOTAL_LOAD,
            LoadBasis.UNILATERAL_SINGLE_SIDE -> if (weightLb > 0.0) weightLb * reps else 0.0
            LoadBasis.PER_HAND_BILATERAL -> if (weightLb > 0.0) (weightLb * 2.0) * reps else 0.0
            LoadBasis.BODYWEIGHT_ONLY -> {
                val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                val eff = bw * set.bodyweightFactor.coerceAtLeast(0.0)
                if (eff > 0.0) eff * reps else 0.0
            }
            LoadBasis.BODYWEIGHT_WEIGHTED -> {
                val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                val eff = bw * set.bodyweightFactor.coerceAtLeast(0.0) + max(0.0, weightLb)
                if (eff > 0.0) eff * reps else 0.0
            }
            LoadBasis.BODYWEIGHT_ASSISTED -> {
                val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                val eff = max(0.0, bw * set.bodyweightFactor.coerceAtLeast(0.0) - max(0.0, weightLb))
                eff * reps
            }
            LoadBasis.REPS_ONLY,
            LoadBasis.DURATION_ONLY,
            LoadBasis.WEIGHT_DURATION -> 0.0
        }
    }

    fun computeWeeklyStats(
        sets: List<WorkoutSetEntity>,
        rides: List<StravaRideEntity>,
        sortedBodyweights: List<BodyMeasurementEntity>,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<WeeklyStat> {
        data class MutableWeek(
            var liftingSessions: Int = 0,
            var rides: Int = 0,
            var workingSets: Int = 0,
            var volumeLb: Double = 0.0,
            var liftingMin: Double = 0.0
        )

        val weeks = sortedMapOf<LocalDate, MutableWeek>()
        fun weekOf(date: LocalDate): LocalDate =
            date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        val seenWorkouts = hashSetOf<String>()
        for (s in sets) {
            val mon = weekOf(epochToLocalDate(s.startEpochMs, zoneId))
            val w = weeks.getOrPut(mon) { MutableWeek() }
            if (seenWorkouts.add(s.workoutId)) {
                w.liftingSessions++
                val durMin = ((s.endEpochMs - s.startEpochMs).coerceAtLeast(0L)) / 60_000.0
                w.liftingMin += durMin
            }
            if (!s.setType.equals("warmup", ignoreCase = true)) {
                w.workingSets++
            }
            w.volumeLb += computeSetVolumeLb(s, sortedBodyweights, zoneId)
        }

        for (r in rides) {
            val rideDate = parseLocalDate(r.startLocalIso, r.startEpochMs, zoneId)
            val mon = weekOf(rideDate)
            weeks.getOrPut(mon) { MutableWeek() }.rides++
        }

        if (weeks.isEmpty()) return emptyList()
        val firstWeek = weeks.firstKey()
        val currentWeek = weekOf(epochToLocalDate(nowEpochMs, zoneId))
        val endWeek = if (weeks.lastKey().isAfter(currentWeek)) weeks.lastKey() else currentWeek

        val out = mutableListOf<WeeklyStat>()
        var cursor = firstWeek
        while (!cursor.isAfter(endWeek)) {
            val w = weeks[cursor] ?: MutableWeek()
            out += WeeklyStat(
                weekStartIso = cursor.toString(),
                liftingSessions = w.liftingSessions,
                rides = w.rides,
                workingSets = w.workingSets,
                volumeLb = w.volumeLb.roundToLong(),
                liftingMinutes = w.liftingMin.roundToInt()
            )
            cursor = cursor.plusWeeks(1)
        }
        return out
    }

    fun computeKpis(
        sets: List<WorkoutSetEntity>,
        rides: List<StravaRideEntity>,
        rideIntervals: List<RideIntervalSummary>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): DashboardKpis {
        val sinceMs = nowEpochMs - TrainingConfig.KPI_WINDOW_DAYS * 86_400_000L
        val sessionDurationsMin = linkedMapOf<String, Double>()
        var workingSets = 0

        for (s in sets) {
            if (s.startEpochMs < sinceMs) continue
            if (s.workoutId !in sessionDurationsMin) {
                sessionDurationsMin[s.workoutId] =
                    ((s.endEpochMs - s.startEpochMs).coerceAtLeast(0L)) / 60_000.0
            }
            if (!s.setType.equals("warmup", ignoreCase = true)) {
                workingSets++
            }
        }

        val rides28d = rides.count { it.startEpochMs >= sinceMs }
        val avgMin = if (sessionDurationsMin.isNotEmpty()) {
            (sessionDurationsMin.values.sum() / sessionDurationsMin.size).roundToInt()
        } else null
        val setsPerWeek = ((workingSets / 4.0) * 10.0).roundToInt() / 10.0
        val latest = rideIntervals.firstOrNull { it.sprintsCount > 0 }

        return DashboardKpis(
            workouts28d = sessionDurationsMin.size,
            rides28d = rides28d,
            avgSessionMin = avgMin,
            workingSetsPerWeek = setsPerWeek,
            latestRideSprints = latest?.sprintsCount,
            latestRideSprintRpm = latest?.sprintRpm,
            latestRideSprintWatts = latest?.sprintWatts
        )
    }

    /**
     * Automatic sprint detector matching the exact Claude dashboard algorithm:
     * - threshold = max(200 W, 1.6 * median(non-zero watts))
     * - tolerates dips of up to 2 seconds inside a sprint
     * - keeps runs of 8..45 samples (seconds)
     * Returns both ride-level aggregates and per-sprint details.
     */
    fun detectRideSprints(
        rideId: String,
        startLocalIso: String,
        startEpochMs: Long,
        times: List<Int>,
        watts: List<Int>,
        cadences: List<Int>,
        heartRates: List<Int>,
        resistanceTenths: List<Int> = emptyList()
    ): RideIntervalSummary? {
        if (watts.isEmpty()) return null
        val nonZeroWatts = watts.filter { it > 0 }.sorted()
        if (nonZeroWatts.isEmpty()) return null

        val medianWatts = nonZeroWatts[nonZeroWatts.size / 2].toDouble()
        val threshold = max(
            TrainingConfig.SPRINT_MIN_WATTS,
            medianWatts * TrainingConfig.SPRINT_MEDIAN_MULTIPLIER
        )

        val segments = mutableListOf<List<Int>>() // lists of sample indices
        var current: MutableList<Int>? = null
        var gap = 0

        for (i in watts.indices) {
            if (watts[i].toDouble() >= threshold) {
                if (current == null) current = mutableListOf()
                current.add(i)
                gap = 0
            } else if (current != null) {
                gap++
                if (gap > TrainingConfig.SPRINT_MAX_DIP_SECONDS) {
                    segments += current
                    current = null
                    gap = 0
                }
            }
        }
        if (current != null) segments += current

        val validSegments = segments.filter {
            it.size in TrainingConfig.SPRINT_MIN_DURATION_SECONDS..TrainingConfig.SPRINT_MAX_DURATION_SECONDS
        }

        val sprintDetails = validSegments.mapIndexed { idx, indices ->
            val segWatts = indices.map { watts[it] }
            val segRpms = indices.map { cadences.getOrNull(it)?.takeIf { c -> c >= 0 } ?: 0 }
            val segHrs = indices.mapNotNull { heartRates.getOrNull(it)?.takeIf { h -> h > 0 } }
            val segResTenths = indices.mapNotNull { resistanceTenths.getOrNull(it)?.takeIf { r -> r > 0 } }
            val (vprLevel, vprLabel) = summarizeSprintVprTenths(segResTenths)
            val startT = times.getOrNull(indices.first()) ?: indices.first()
            val endT = times.getOrNull(indices.last()) ?: indices.last()
            val dur = (endT - startT + 1).coerceAtLeast(indices.size)

            SprintDetail(
                index = idx + 1,
                startSec = startT,
                endSec = endT,
                durationSec = dur,
                avgRpm = segRpms.average().roundToInt(),
                minRpm = segRpms.minOrNull() ?: 0,
                avgWatts = segWatts.average().roundToInt(),
                peakWatts = segWatts.maxOrNull() ?: 0,
                avgHr = if (segHrs.isNotEmpty()) segHrs.average().roundToInt() else null,
                maxHr = segHrs.maxOrNull(),
                vprLevel = vprLevel,
                vprLabel = vprLabel
            )
        }

        return RideIntervalSummary(
            rideId = rideId,
            startLocalIso = startLocalIso,
            startEpochMs = startEpochMs,
            sprintsCount = sprintDetails.size,
            sprintRpm = if (sprintDetails.isNotEmpty()) sprintDetails.map { it.avgRpm }.average().roundToInt() else null,
            minSprintRpm = sprintDetails.minOfOrNull { it.avgRpm },
            sprintWatts = if (sprintDetails.isNotEmpty()) sprintDetails.map { it.avgWatts }.average().roundToInt() else null,
            bestSprintWatts = sprintDetails.maxOfOrNull { it.avgWatts },
            sprints = sprintDetails
        )
    }

    /**
     * Summarizes the VPR resistance level(s) used during a single sprint.
     *
     * Uses the dominant (mode) VPR level when it accounts for >= 70% of the sprint so brief
     * 1–2s lever transitions entering/exiting a sprint don't create noisy ranges (e.g., showing "4"
     * rather than "1–4"). If resistance genuinely changed mid-sprint, reports the range of
     * significant levels (e.g., "3–4").
     */
    fun summarizeSprintVprTenths(tenths: List<Int>): Pair<Double?, String?> {
        val valid = tenths.filter { it > 0 }
        if (valid.isEmpty()) return null to null

        val counts = valid.groupingBy { it }.eachCount()
        val (modeTenths, modeCount) = counts.entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key })
            .first()

        if (modeCount.toDouble() / valid.size >= 0.70) {
            val level = modeTenths / 10.0
            return level to FtmsIndoorBikeParser.formatResistanceValue(level)
        }

        val minSamples = max(2, (valid.size * 0.15).roundToInt())
        val significant = counts.filterValues { it >= minSamples }.keys
            .ifEmpty { counts.keys }
        val minT = significant.min()
        val maxT = significant.max()
        val avgLevel = valid.average() / 10.0
        val label = if (minT == maxT) {
            FtmsIndoorBikeParser.formatResistanceValue(minT / 10.0)
        } else {
            "${FtmsIndoorBikeParser.formatResistanceValue(minT / 10.0)}–${FtmsIndoorBikeParser.formatResistanceValue(maxT / 10.0)}"
        }
        return avgLevel to label
    }

    fun buildRideDetail(
        ride: StravaRideEntity,
        stream: StravaRideStreamEntity?,
        resistanceTenths: List<Int> = emptyList()
    ): RideDetailData {
        val times = stream?.let { decodeIntList(it.timeJson) } ?: emptyList()
        val watts = stream?.let { decodeIntList(it.wattsJson) } ?: emptyList()
        val cadences = stream?.let { decodeIntList(it.cadenceJson) } ?: emptyList()
        val hrs = stream?.let { decodeIntList(it.heartRateJson) } ?: emptyList()

        val interval = if (watts.isNotEmpty()) {
            detectRideSprints(
                rideId = ride.rideId,
                startLocalIso = ride.startLocalIso,
                startEpochMs = ride.startEpochMs,
                times = times,
                watts = watts,
                cadences = cadences,
                heartRates = hrs,
                resistanceTenths = resistanceTenths
            )
        } else null

        val nonZero = watts.filter { it > 0 }.sorted()
        val threshold = if (nonZero.isNotEmpty()) {
            max(TrainingConfig.SPRINT_MIN_WATTS, nonZero[nonZero.size / 2] * TrainingConfig.SPRINT_MEDIAN_MULTIPLIER)
                .roundToInt()
        } else TrainingConfig.SPRINT_MIN_WATTS.roundToInt()

        val sprints = interval?.sprints ?: emptyList()
        val points = watts.indices.map { i ->
            val t = times.getOrNull(i) ?: i
            val inSprint = sprints.any { t in it.startSec..it.endSec }
            RideStreamPoint(
                tSec = t,
                watts = watts[i],
                cadence = cadences.getOrNull(i)?.takeIf { it >= 0 },
                heartRate = hrs.getOrNull(i)?.takeIf { it > 0 },
                isSprint = inSprint,
                resistanceLevel = resistanceTenths.getOrNull(i)?.takeIf { it > 0 }?.let { it / 10.0 }
            )
        }

        val row = RideSummaryRow(
            rideId = ride.rideId,
            name = ride.name,
            startLocalIso = ride.startLocalIso,
            startEpochMs = ride.startEpochMs,
            movingMinutes = (ride.movingTimeSec / 60.0).roundToInt().coerceAtLeast(1),
            sprints = interval?.sprintsCount,
            sprintRpm = interval?.sprintRpm,
            minSprintRpm = interval?.minSprintRpm,
            sprintWatts = interval?.sprintWatts,
            bestSprintWatts = interval?.bestSprintWatts,
            avgWatts = ride.avgWatts?.roundToInt(),
            avgHr = ride.avgHr?.roundToInt(),
            maxHr = ride.maxHr?.roundToInt(),
            hasStreams = stream != null,
            distanceMeters = ride.distanceMeters.takeIf { it > 0.0 }
        )

        return RideDetailData(
            ride = row,
            thresholdWatts = threshold,
            sprints = sprints,
            streamPoints = points
        )
    }

    fun buildLocalRideDetail(ride: LocalRideEntity): RideDetailData {
        val virtualRide = StravaRideEntity(
            rideId = ride.rideId,
            name = ride.name,
            gearId = "local_ble_ftms",
            startLocalIso = ride.startLocalIso,
            startEpochMs = ride.startEpochMs,
            movingTimeSec = ride.movingTimeSec,
            distanceMeters = ride.distanceMeters,
            avgCadenceRpm = ride.avgCadenceRpm,
            avgWatts = ride.avgWatts,
            weightedAvgWatts = null,
            avgHr = ride.avgHr?.toDouble(),
            maxHr = ride.maxHr?.toDouble(),
            sufferScore = null,
            hasStreams = true
        )
        val virtualStream = StravaRideStreamEntity(
            rideId = ride.rideId,
            startLocalIso = ride.startLocalIso,
            timeJson = ride.timeJson,
            wattsJson = ride.wattsJson,
            cadenceJson = ride.cadenceJson,
            heartRateJson = ride.heartRateJson
        )
        val resistanceTenths = decodeIntList(ride.resistanceTenthsJson)
        val base = buildRideDetail(virtualRide, virtualStream, resistanceTenths)
        return base.copy(
            ride = base.ride.copy(
                vprLevelSummary = ride.vprLevelSummary,
                totalCaloriesKcal = ride.totalCaloriesKcal,
                distanceMeters = ride.distanceMeters.takeIf { it > 0.0 },
                isLocalBleRide = true,
                intervalConfigLabel = ride.intervalConfigLabel
            )
        )
    }

    fun buildRideTable(
        rides: List<StravaRideEntity>,
        intervals: List<RideIntervalSummary>,
        localRideMap: Map<String, LocalRideEntity> = emptyMap()
    ): List<RideSummaryRow> {
        val byId = intervals.associateBy { it.rideId }
        return rides.map { r ->
            val iv = byId[r.rideId]
            val local = localRideMap[r.rideId]
            RideSummaryRow(
                rideId = r.rideId,
                name = r.name,
                startLocalIso = r.startLocalIso,
                startEpochMs = r.startEpochMs,
                movingMinutes = (r.movingTimeSec / 60.0).roundToInt().coerceAtLeast(1),
                sprints = iv?.sprintsCount,
                sprintRpm = iv?.sprintRpm,
                minSprintRpm = iv?.minSprintRpm,
                sprintWatts = iv?.sprintWatts,
                bestSprintWatts = iv?.bestSprintWatts,
                avgWatts = r.avgWatts?.roundToInt(),
                avgHr = r.avgHr?.roundToInt(),
                maxHr = r.maxHr?.roundToInt(),
                hasStreams = r.hasStreams || iv != null,
                vprLevelSummary = local?.vprLevelSummary,
                totalCaloriesKcal = local?.totalCaloriesKcal,
                distanceMeters = r.distanceMeters.takeIf { it > 0.0 },
                isLocalBleRide = local != null,
                intervalConfigLabel = local?.intervalConfigLabel
            )
        }.sortedByDescending { it.startLocalIso }
    }

    fun computeWorkoutLog(
        sets: List<WorkoutSetEntity>,
        sortedBodyweights: List<BodyMeasurementEntity>,
        liftHr: List<StravaLiftHrEntity>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        hrSessions: List<HrSessionEntity> = emptyList(),
        maxHrBpm: Int = TrainingConfig.DEFAULT_MAX_HR_BPM,
        hcExercises: List<HealthConnectExerciseEntity> = emptyList(),
        workouts: List<WorkoutEntity> = emptyList()
    ): List<WorkoutLogRow> {
        val workoutById = workouts.associateBy { it.id }
        data class TopSet(
            val name: String,
            val kg: Double,
            val reps: Int,
            val duration: Int?,
            val score: Double
        )

        data class WorkoutAcc(
            val id: String,
            val startMs: Long,
            val endMs: Long,
            val startIso: String,
            val title: String,
            var workingSets: Int = 0,
            var volumeLb: Double = 0.0,
            val topByExerciseIdx: MutableMap<Int, TopSet> = linkedMapOf(),
            val exercisesByIdx: MutableMap<Int, MutableList<WorkoutSetEntity>> = linkedMapOf()
        )

        val map = linkedMapOf<String, WorkoutAcc>()
        for (s in sets) {
            val acc = map.getOrPut(s.workoutId) {
                WorkoutAcc(
                    id = s.workoutId,
                    startMs = s.startEpochMs,
                    endMs = s.endEpochMs,
                    startIso = s.startTimeIso,
                    title = s.workoutTitle
                )
            }
            acc.exercisesByIdx.getOrPut(s.exerciseIndex) { mutableListOf() }.add(s)
            acc.volumeLb += computeSetVolumeLb(s, sortedBodyweights, zoneId)
            if (s.setType.equals("warmup", ignoreCase = true)) continue
            acc.workingSets++

            val kg = s.weightKg ?: 0.0
            val reps = s.reps ?: 0
            val score = (if (kg > 0.0) kg * 1000.0 else 0.0) + reps
            val cur = acc.topByExerciseIdx[s.exerciseIndex]
            if (cur == null || score > cur.score) {
                acc.topByExerciseIdx[s.exerciseIndex] = TopSet(
                    name = s.exerciseTitle,
                    kg = kg,
                    reps = reps,
                    duration = s.durationSeconds,
                    score = score
                )
            }
        }

        fun formatTop(t: TopSet): String {
            val cleanName = t.name.replace(Regex("\\s*-\\s*Tonal.*$", RegexOption.IGNORE_CASE), "")
            val lb = if (t.kg > 0.0) (t.kg * TrainingConfig.LB_PER_KG).roundToInt() else null
            val detail = when {
                lb != null && t.reps > 0 -> {
                    val prefix = if (t.name.contains("weighted", ignoreCase = true)) "+" else ""
                    "$prefix${lb}×${t.reps}"
                }
                t.reps > 0 -> "×${t.reps}"
                t.duration != null && t.duration > 0 -> "${t.duration}s"
                else -> ""
            }
            return "$cleanName $detail".trim()
        }

        fun matchStravaHr(startMs: Long): Pair<Int?, Int?> {
            val match = liftHr.minByOrNull { abs(it.startEpochMs - startMs) }
                ?.takeIf { abs(it.startEpochMs - startMs) <= TrainingConfig.STRAVA_HR_MATCH_WINDOW_MS }
            return Pair(match?.avgHr?.roundToInt(), match?.maxHr?.roundToInt())
        }

        val hcWithHr = hcExercises.filter { it.avgHr != null || it.maxHr != null }
        fun matchHealthConnectHr(startMs: Long, endMs: Long): Pair<Int?, Int?> {
            if (hcWithHr.isEmpty()) return Pair(null, null)
            val effectiveEnd = max(endMs, startMs + 60_000L)
            val best = hcWithHr
                .mapNotNull { ex ->
                    val exEnd = max(ex.endEpochMs, ex.startEpochMs + 60_000L)
                    val startDiff = abs(ex.startEpochMs - startMs)
                    val overlapMs = min(effectiveEnd, exEnd) - max(startMs, ex.startEpochMs)
                    val minDurMs = min(effectiveEnd - startMs, exEnd - ex.startEpochMs).coerceAtLeast(60_000L)
                    val matches = startDiff <= 600_000L || (overlapMs > 0L && overlapMs * 4L >= minDurMs)
                    if (matches) ex to startDiff else null
                }
                .minByOrNull { it.second }
                ?.first
            return Pair(best?.avgHr, best?.maxHr)
        }

        val usedBleSessionIds = hashSetOf<String>()

        return map.values
            .sortedByDescending { it.startMs }
            .map { w ->
                val bleSession = matchHrSessionForWorkout(
                    workoutId = w.id,
                    workoutStartMs = w.startMs,
                    workoutEndMs = w.endMs,
                    hrSessions = hrSessions.filter { it.id !in usedBleSessionIds }
                )
                val bleDetail = bleSession?.let { sess ->
                    buildWorkoutHrDetail(sess, maxHrBpm)?.also { usedBleSessionIds += sess.id }
                }

                val avgHr: Int?
                val maxHr: Int?
                val hrSource: HrDataSource
                if (bleDetail != null) {
                    // Direct BLE 1 Hz strap stream takes priority over summary HR
                    avgHr = bleDetail.avgHr
                    maxHr = bleDetail.maxHr
                    hrSource = HrDataSource.BLE_STRAP
                } else {
                    val (sAvg, sMax) = matchStravaHr(w.startMs)
                    if (sAvg != null || sMax != null) {
                        avgHr = sAvg
                        maxHr = sMax
                        hrSource = HrDataSource.STRAVA
                    } else {
                        val (hcAvg, hcMax) = matchHealthConnectHr(w.startMs, w.endMs)
                        avgHr = hcAvg
                        maxHr = hcMax
                        hrSource = if (hcAvg != null || hcMax != null) HrDataSource.HEALTH_CONNECT else HrDataSource.NONE
                    }
                }

                val minutes = (((w.endMs - w.startMs).coerceAtLeast(0L)) / 60_000.0).roundToInt()
                val topSummary = w.topByExerciseIdx.entries
                    .sortedBy { it.key }
                    .joinToString(" · ") { formatTop(it.value) }
                val exercises = w.exercisesByIdx.entries
                    .sortedBy { it.key }
                    .map { (_, exSets) ->
                        val sorted = exSets.sortedBy { it.setIndex }
                        val exVolLb = sorted
                            .sumOf { computeSetVolumeLb(it, sortedBodyweights, zoneId) }
                            .roundToLong()
                        WorkoutExerciseDetail(
                            title = sorted.first().exerciseTitle,
                            notes = sorted.first().exerciseNotes,
                            sets = sorted.map { st ->
                                WorkoutSetDetail(
                                    setType = st.setType,
                                    weightLb = st.weightKg?.takeIf { it > 0.0 }?.let { it * TrainingConfig.LB_PER_KG },
                                    reps = st.reps,
                                    rpe = st.rpe,
                                    durationSeconds = st.durationSeconds,
                                    side = st.side,
                                    completedAtEpochMs = st.completedAtEpochMs
                                )
                            },
                            totalVolumeLb = exVolLb
                        )
                    }

                val allWorkoutSets = w.exercisesByIdx.values.flatten()
                val overlayBands = if (bleDetail != null) {
                    computeWorkoutExerciseHrOverlay(
                        workoutSets = allWorkoutSets,
                        hrDetail = bleDetail
                    )
                } else {
                    emptyList()
                }
                val nonWarmupSets = allWorkoutSets.filter { !it.setType.equals("warmup", ignoreCase = true) }
                val inferredRecovery = allWorkoutSets.isNotEmpty() && (
                    (nonWarmupSets.isNotEmpty() && nonWarmupSets.all { it.setType.equals("recovery", ignoreCase = true) }) ||
                        allWorkoutSets.all { it.setType.equals("recovery", ignoreCase = true) }
                    )
                val isRecovery = (workoutById[w.id]?.isRecovery == true) || inferredRecovery
                val resolvedSource = workoutById[w.id]?.source
                    ?: if (w.id.startsWith("local_wk_")) "LOCAL" else "HEVY"

                WorkoutLogRow(
                    workoutId = w.id,
                    startEpochMs = w.startMs,
                    startIso = w.startIso,
                    title = w.title,
                    minutes = minutes,
                    workingSets = w.workingSets,
                    volumeLb = w.volumeLb.roundToLong(),
                    avgHr = avgHr,
                    maxHr = maxHr,
                    hrSource = hrSource,
                    hrDetail = bleDetail,
                    topSetsSummary = topSummary,
                    exercises = exercises,
                    exerciseOverlayBands = overlayBands,
                    source = resolvedSource,
                    isRecovery = isRecovery
                )
            }
    }

    /**
     * Aligns completed sets (via `completedAtEpochMs`) onto the workout's 1 Hz BLE heart-rate
     * timeline to produce shaded exercise bands, set completion markers, and per-exercise HR stats.
     */
    fun computeWorkoutExerciseHrOverlay(
        workoutSets: List<WorkoutSetEntity>,
        hrDetail: WorkoutHrDetail
    ): List<com.traininghub.app.domain.model.WorkoutExerciseTimelineBand> {
        val points = hrDetail.points
        if (points.isEmpty()) return emptyList()
        val maxT = max(1, hrDetail.durationSec)
        val stampedSets = workoutSets.filter { it.isCompleted && it.completedAtEpochMs != null }
        if (stampedSets.isEmpty()) return emptyList()

        return stampedSets
            .groupBy { it.exerciseIndex }
            .entries
            .sortedBy { it.key }
            .mapNotNull { (exIdx, exSets) ->
                val sorted = exSets.sortedBy { it.completedAtEpochMs ?: 0L }
                val title = sorted.first().exerciseTitle
                val markers = sorted.map { st ->
                    val rawSec = (((st.completedAtEpochMs ?: hrDetail.startEpochMs) - hrDetail.startEpochMs) / 1_000L)
                        .toInt()
                        .coerceIn(0, maxT)
                    val nearestBpm = points.minByOrNull { abs(it.tSec - rawSec) }?.bpm
                    val wLb = st.weightKg?.takeIf { it > 0.0 }?.let { it * TrainingConfig.LB_PER_KG }
                    val label = buildString {
                        when {
                            st.setType.equals("warmup", true) -> append("W ")
                            st.setType.equals("recovery", true) -> append("R ")
                        }
                        if (!st.side.isNullOrBlank()) append("${st.side} ")
                        if (wLb != null) {
                            val r = (wLb * 2.0).roundToInt() / 2.0
                            append(if (r % 1.0 == 0.0) "${r.toInt()}lb" else "${"%.1f".format(r)}lb")
                        } else {
                            append("BW")
                        }
                        if (st.reps != null && st.reps > 0) append("×${st.reps}")
                        else if (st.durationSeconds != null && st.durationSeconds > 0) append(" ${st.durationSeconds}s")
                    }
                    com.traininghub.app.domain.model.WorkoutSetMarker(
                        tSec = rawSec,
                        setLabel = label,
                        bpmAtSet = nearestBpm
                    )
                }
                if (markers.isEmpty()) return@mapNotNull null

                // Give the first set a 25-second lead-in (active set effort) and 5-second tail
                val firstSec = markers.minOf { it.tSec }
                val lastSec = markers.maxOf { it.tSec }
                val bandStart = (firstSec - 25).coerceAtLeast(0)
                val bandEnd = (lastSec + 5).coerceAtMost(maxT).coerceAtLeast(bandStart + 1)

                val bandPoints = points.filter { it.tSec in bandStart..bandEnd }
                val bandAvgHr = if (bandPoints.isNotEmpty()) {
                    bandPoints.map { it.bpm }.average().roundToInt()
                } else {
                    markers.mapNotNull { it.bpmAtSet }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
                }
                val bandMaxHr = bandPoints.maxOfOrNull { it.bpm }
                    ?: markers.mapNotNull { it.bpmAtSet }.maxOrNull()

                com.traininghub.app.domain.model.WorkoutExerciseTimelineBand(
                    exerciseIndex = exIdx,
                    exerciseTitle = title,
                    startSec = bandStart,
                    endSec = bandEnd,
                    avgHr = bandAvgHr,
                    maxHr = bandMaxHr,
                    setMarkers = markers
                )
            }
    }

    /**
     * Auto-attaches a recorded BLE HR session to a synced Hevy workout by explicit link
     * or by overlapping start/end timestamps (picking the session with the strongest overlap).
     */
    fun matchHrSessionForWorkout(
        workoutId: String,
        workoutStartMs: Long,
        workoutEndMs: Long,
        hrSessions: List<HrSessionEntity>
    ): HrSessionEntity? {
        val eligible = hrSessions.filter { !it.isInProgress && it.sampleCount > 0 }
        if (eligible.isEmpty()) return null

        eligible.firstOrNull { it.linkedWorkoutId == workoutId }?.let { return it }

        val wEnd = max(workoutEndMs, workoutStartMs)
        val wDur = wEnd - workoutStartMs
        val bufferMs = TrainingConfig.BLE_HR_WORKOUT_MATCH_BUFFER_MS

        var bestSession: HrSessionEntity? = null
        var bestOverlapMs = -1L
        var bestStartDiffMs = Long.MAX_VALUE

        for (s in eligible) {
            if (!s.linkedWorkoutId.isNullOrBlank() && s.linkedWorkoutId != workoutId) continue
            val sEnd = max(s.endEpochMs, s.startEpochMs)
            val sDur = sEnd - s.startEpochMs

            val directOverlap = min(wEnd, sEnd) - max(workoutStartMs, s.startEpochMs)
            val bufferedOverlap = min(wEnd + bufferMs, sEnd) - max(workoutStartMs - bufferMs, s.startEpochMs)
            val startDiff = abs(s.startEpochMs - workoutStartMs)

            val minShortDur = min(wDur, sDur)
            val matches = when {
                directOverlap >= 30_000L -> true
                directOverlap > 0L && minShortDur > 0L && directOverlap >= (minShortDur * 0.25).toLong() -> true
                bufferedOverlap > 0L && startDiff <= bufferMs -> true
                else -> false
            }

            if (matches) {
                val effectiveOverlap = max(0L, directOverlap)
                if (effectiveOverlap > bestOverlapMs ||
                    (effectiveOverlap == bestOverlapMs && startDiff < bestStartDiffMs)
                ) {
                    bestOverlapMs = effectiveOverlap
                    bestStartDiffMs = startDiff
                    bestSession = s
                }
            }
        }
        return bestSession
    }

    /**
     * Standard 5-zone HR classification based on % of configured Max HR:
     * Z1 <60%, Z2 60–70%, Z3 70–80%, Z4 80–90%, Z5 >=90%.
     */
    fun hrZoneForBpm(bpm: Int, maxHrBpm: Int = TrainingConfig.DEFAULT_MAX_HR_BPM): Int {
        val safeMax = maxHrBpm.coerceIn(
            TrainingConfig.MIN_CONFIGURABLE_MAX_HR_BPM,
            TrainingConfig.MAX_CONFIGURABLE_MAX_HR_BPM
        )
        val z2Start = (safeMax * 0.60).roundToInt()
        val z3Start = (safeMax * 0.70).roundToInt()
        val z4Start = (safeMax * 0.80).roundToInt()
        val z5Start = (safeMax * 0.90).roundToInt()
        return when {
            bpm < z2Start -> 1
            bpm < z3Start -> 2
            bpm < z4Start -> 3
            bpm < z5Start -> 4
            else -> 5
        }
    }

    fun hrZoneLabel(zone: Int): String = when (zone) {
        1 -> "Recovery"
        2 -> "Aerobic"
        3 -> "Tempo"
        4 -> "Threshold"
        else -> "Peak"
    }

    /**
     * Builds full lifting HR curve, 5-zone time breakdown, and recovery/peak metrics
     * from a stored [HrSessionEntity].
     */
    fun buildWorkoutHrDetail(
        session: HrSessionEntity,
        maxHrBpm: Int = TrainingConfig.DEFAULT_MAX_HR_BPM
    ): WorkoutHrDetail? {
        val times = decodeIntList(session.timeSecJson)
        val bpms = decodeIntList(session.bpmJson)
        val n = min(times.size, bpms.size)
        if (n == 0) return null

        val points = ArrayList<HrStreamPoint>(n)
        for (i in 0 until n) {
            val b = bpms[i]
            if (b > 0) {
                points += HrStreamPoint(tSec = times[i].coerceAtLeast(0), bpm = b)
            }
        }
        if (points.isEmpty()) return null
        points.sortBy { it.tSec }

        val safeMaxHr = maxHrBpm.coerceIn(
            TrainingConfig.MIN_CONFIGURABLE_MAX_HR_BPM,
            TrainingConfig.MAX_CONFIGURABLE_MAX_HR_BPM
        )

        var sumBpm = 0L
        var peakPoint = points.first()
        var minBpm = points.first().bpm
        for (p in points) {
            sumBpm += p.bpm
            if (p.bpm > peakPoint.bpm) peakPoint = p
            if (p.bpm < minBpm) minBpm = p.bpm
        }
        val avgBpm = (sumBpm.toDouble() / points.size).roundToInt()

        // Between-set recovery floor: 20th percentile BPM when enough samples exist
        val recoveryFloor = if (points.size >= 10) {
            val sortedBpms = points.map { it.bpm }.sorted()
            sortedBpms[(sortedBpms.lastIndex * 0.20).toInt().coerceIn(0, sortedBpms.lastIndex)]
        } else null

        // 1-minute post-peak HR recovery drop (HRR-60s): peak BPM minus min BPM 45–75s after peak
        val postPeakDrop1Min = computePostPeakDrop1Min(points, peakPoint)

        // Time-in-zone calculation (capped gap per tick so sensor drops don't distort totals)
        val zoneSec = IntArray(6) // 1..5 used
        for (i in points.indices) {
            val dt = if (i < points.lastIndex) {
                (points[i + 1].tSec - points[i].tSec).coerceIn(1, TrainingConfig.BLE_HR_MAX_SAMPLE_GAP_SEC)
            } else {
                1
            }
            val z = hrZoneForBpm(points[i].bpm, safeMaxHr)
            zoneSec[z] += dt
        }
        val totalZoneSec = (1..5).sumOf { zoneSec[it] }.coerceAtLeast(1)

        val z2Start = (safeMaxHr * 0.60).roundToInt()
        val z3Start = (safeMaxHr * 0.70).roundToInt()
        val z4Start = (safeMaxHr * 0.80).roundToInt()
        val z5Start = (safeMaxHr * 0.90).roundToInt()

        val bounds = listOf(
            Triple(1, 0, z2Start - 1),
            Triple(2, z2Start, z3Start - 1),
            Triple(3, z3Start, z4Start - 1),
            Triple(4, z4Start, z5Start - 1),
            Triple(5, z5Start, null)
        )

        val zones = bounds.map { (z, lo, hi) ->
            val sec = zoneSec[z]
            HrZoneBreakdown(
                zone = z,
                label = hrZoneLabel(z),
                minBpm = lo,
                maxBpm = hi,
                seconds = sec,
                percent = ((sec * 100.0) / totalZoneSec).roundToInt()
            )
        }

        val durationSec = max(
            points.last().tSec - points.first().tSec + 1,
            ((session.endEpochMs - session.startEpochMs) / 1_000L).toInt().coerceAtLeast(points.size)
        )

        return WorkoutHrDetail(
            sessionId = session.id,
            deviceName = session.deviceName,
            startEpochMs = session.startEpochMs,
            endEpochMs = session.endEpochMs,
            avgHr = avgBpm,
            maxHr = peakPoint.bpm,
            minHr = minBpm,
            sampleCount = points.size,
            durationSec = durationSec,
            peakAtSec = peakPoint.tSec,
            recoveryFloorBpm = recoveryFloor,
            postPeakDrop1MinBpm = postPeakDrop1Min,
            maxHrConfigBpm = safeMaxHr,
            zones = zones,
            points = points
        )
    }

    private fun computePostPeakDrop1Min(
        points: List<HrStreamPoint>,
        peakPoint: HrStreamPoint
    ): Int? {
        val windowPrimary = points.filter { it.tSec in (peakPoint.tSec + 45)..(peakPoint.tSec + 75) }
        val chosen = if (windowPrimary.isNotEmpty()) {
            windowPrimary
        } else {
            points.filter { it.tSec in (peakPoint.tSec + 30)..(peakPoint.tSec + 90) }
        }
        val lowestAfterPeak = chosen.minOfOrNull { it.bpm } ?: return null
        return (peakPoint.bpm - lowestAfterPeak).coerceAtLeast(0)
    }

    fun buildHealthConnectSummary(
        daily: List<HealthConnectDailyEntity>,
        exercises: List<HealthConnectExerciseEntity>,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HealthConnectRecoverySummary {
        if (daily.isEmpty() && exercises.isEmpty()) return HealthConnectRecoverySummary()

        val sorted = daily.sortedByDescending { it.date }
        val cutoff7d = epochToLocalDate(nowEpochMs, zoneId).minusDays(6).toString()
        val last7 = sorted.filter { it.date >= cutoff7d }

        val latestSleep = sorted.firstOrNull { (it.sleepDurationMin ?: 0) > 0 }
        val sleep7Vals = last7.mapNotNull { it.sleepDurationMin?.takeIf { m -> m > 0 } }
        val avg7Sleep = if (sleep7Vals.isNotEmpty()) sleep7Vals.average().roundToInt() else null

        val latestRhr = sorted.firstOrNull { (it.restingHrBpm ?: 0) > 0 }
        val rhr7Vals = last7.mapNotNull { it.restingHrBpm?.takeIf { b -> b > 0 } }
        val avg7Rhr = if (rhr7Vals.isNotEmpty()) rhr7Vals.average().roundToInt() else null

        val latestHrv = sorted.firstOrNull { (it.hrvRmssdMs ?: 0.0) > 0.0 }
        val hrv7Vals = last7.mapNotNull { it.hrvRmssdMs?.takeIf { h -> h > 0.0 } }
        val avg7Hrv = if (hrv7Vals.isNotEmpty()) (hrv7Vals.average() * 10.0).roundToInt() / 10.0 else null

        val latestSteps = sorted.firstOrNull { (it.steps ?: 0L) > 0L }
        val steps7Vals = last7.mapNotNull { it.steps?.takeIf { s -> s > 0L } }
        val avg7Steps = if (steps7Vals.isNotEmpty()) steps7Vals.average().roundToLong() else null

        val latestActiveCal = sorted.firstOrNull { (it.activeCaloriesKcal ?: 0) > 0 }?.activeCaloriesKcal
        val latestWeight = sorted.firstOrNull { (it.weightLb ?: 0.0) > 0.0 }
        val latestBodyFat = sorted.firstOrNull { (it.bodyFatPercent ?: 0.0) > 0.0 }

        val recentDayRows = sorted.take(7).map { d ->
            HealthConnectDayRow(
                date = d.date,
                sleepDurationMin = d.sleepDurationMin,
                deepSleepMin = d.deepSleepMin,
                remSleepMin = d.remSleepMin,
                restingHrBpm = d.restingHrBpm,
                hrvRmssdMs = d.hrvRmssdMs,
                steps = d.steps,
                activeCaloriesKcal = d.activeCaloriesKcal
            )
        }

        val recentExercises = exercises
            .sortedByDescending { it.startEpochMs }
            .take(8)
            .map { e ->
                HealthConnectExerciseRow(
                    id = e.id,
                    title = e.title,
                    typeLabel = e.exerciseTypeLabel,
                    startEpochMs = e.startEpochMs,
                    durationMin = e.durationMin,
                    avgHr = e.avgHr,
                    maxHr = e.maxHr,
                    activeCaloriesKcal = e.activeCaloriesKcal,
                    sourceLabel = friendlyHealthConnectSourceLabel(e.sourcePackage)
                )
            }

        val hasAny = latestSleep != null || latestRhr != null || latestHrv != null ||
            latestSteps != null || latestWeight != null || latestBodyFat != null ||
            recentExercises.isNotEmpty()

        return HealthConnectRecoverySummary(
            hasAnyData = hasAny,
            latestSleepMin = latestSleep?.sleepDurationMin,
            latestSleepDeepMin = latestSleep?.deepSleepMin,
            latestSleepRemMin = latestSleep?.remSleepMin,
            latestSleepDate = latestSleep?.date,
            avg7dSleepMin = avg7Sleep,
            latestRestingHrBpm = latestRhr?.restingHrBpm,
            latestRestingHrDate = latestRhr?.date,
            avg7dRestingHrBpm = avg7Rhr,
            latestHrvMs = latestHrv?.hrvRmssdMs,
            latestHrvDate = latestHrv?.date,
            avg7dHrvMs = avg7Hrv,
            latestSteps = latestSteps?.steps,
            latestStepsDate = latestSteps?.date,
            avg7dSteps = avg7Steps,
            latestActiveCaloriesKcal = latestActiveCal,
            latestWeightLb = latestWeight?.weightLb,
            latestWeightDate = latestWeight?.date,
            latestBodyFatPercent = latestBodyFat?.bodyFatPercent,
            latestBodyFatDate = latestBodyFat?.date,
            recentDays = recentDayRows,
            recentExternalExercises = recentExercises
        )
    }

    fun friendlyHealthConnectSourceLabel(packageName: String): String = when {
        packageName.contains("fitbit", ignoreCase = true) ||
            packageName.contains("google.android.apps.health", ignoreCase = true) -> "Google Health"
        packageName.contains("garmin", ignoreCase = true) -> "Garmin"
        packageName.contains("hevy", ignoreCase = true) -> "Hevy"
        packageName.contains("strava", ignoreCase = true) -> "Strava"
        packageName.contains("shealth", ignoreCase = true) -> "Samsung Health"
        packageName.contains("ouraring", ignoreCase = true) -> "Oura"
        packageName.contains("withings", ignoreCase = true) -> "Withings"
        packageName.isBlank() -> "Health Connect"
        else -> packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }

    // --- Exercise Library PRs, e1RM Trends & History Engine ---

    /**
     * Strictly matches sets to an exercise template by `exerciseTemplateId` so distinct
     * equipment variants sharing the same title (e.g. Tonal vs. Gym Cable) never mix.
     * Falls back to exact title match only for legacy sets missing a template ID.
     */
    fun setMatchesTemplate(set: WorkoutSetEntity, template: ExerciseTemplateEntity): Boolean {
        val setTplId = set.exerciseTemplateId?.takeIf { it.isNotBlank() }
        if (setTplId != null) return setTplId == template.id
        return set.exerciseTitle.equals(template.title, ignoreCase = true)
    }

    /**
     * Computes Epley e1RM (lb) for a single working set (1..10 reps).
     * For per-hand dumbbells/handles, returns per-hand e1RM so it stays in the same intuitive
     * units as Max Weight; for bodyweight/weighted-bodyweight, uses total effective load.
     */
    fun computeSetE1rmLb(
        set: WorkoutSetEntity,
        sortedBodyweights: List<BodyMeasurementEntity>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        isRecoveryWorkout: Boolean = false
    ): Double? {
        if (!set.isCompleted) return null
        if (set.setType.equals("warmup", ignoreCase = true)) return null
        if (isRecoveryWorkout || set.setType.equals("recovery", ignoreCase = true)) return null
        val reps = set.reps ?: return null
        if (reps < 1 || reps > TrainingConfig.MAX_E1RM_REPS) return null

        val loggedWeightLb = (set.weightKg ?: 0.0) * TrainingConfig.LB_PER_KG
        val basis = LoadBasis.fromRaw(set.loadBasis)
        val effectiveLoadLb: Double = when (basis) {
            LoadBasis.LEGACY_HEVY -> {
                if (set.exerciseType.equals("bodyweight_weighted", ignoreCase = true)) {
                    val bwFactor = com.traininghub.app.data.repository.ExerciseCatalogClassifier
                        .inferBodyweightFactor(set.exerciseTitle.lowercase())
                    if (bwFactor > 0.0) {
                        val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                        if (bw > 0.0) bw + max(0.0, loggedWeightLb) else loggedWeightLb
                    } else {
                        loggedWeightLb
                    }
                } else {
                    loggedWeightLb
                }
            }
            LoadBasis.TOTAL_LOAD,
            LoadBasis.PER_HAND_BILATERAL,
            LoadBasis.UNILATERAL_SINGLE_SIDE -> loggedWeightLb
            LoadBasis.BODYWEIGHT_ONLY -> {
                val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                bw * set.bodyweightFactor.coerceAtLeast(0.0)
            }
            LoadBasis.BODYWEIGHT_WEIGHTED -> {
                val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                val base = bw * set.bodyweightFactor.coerceAtLeast(0.0)
                if (base > 0.0) base + max(0.0, loggedWeightLb) else loggedWeightLb
            }
            LoadBasis.BODYWEIGHT_ASSISTED -> {
                val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                max(0.0, bw * set.bodyweightFactor.coerceAtLeast(0.0) - max(0.0, loggedWeightLb))
            }
            LoadBasis.REPS_ONLY,
            LoadBasis.DURATION_ONLY,
            LoadBasis.WEIGHT_DURATION -> 0.0
        }

        if (effectiveLoadLb <= 0.0) return null
        return if (reps == 1) effectiveLoadLb else effectiveLoadLb * (1.0 + reps / 30.0)
    }

    fun computeExercisePrSummary(
        template: ExerciseTemplateEntity,
        allSets: List<WorkoutSetEntity>,
        sortedBodyweights: List<BodyMeasurementEntity>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        recoveryWorkoutIds: Set<String> = emptySet()
    ): ExercisePrSummary {
        val matching = allSets.filter { it.isCompleted && setMatchesTemplate(it, template) }
        return computePrSummaryForMatchedSets(
            exerciseKey = template.id,
            templateId = template.id,
            title = template.title,
            matchingSets = matching,
            sortedBodyweights = sortedBodyweights,
            zoneId = zoneId,
            recoveryWorkoutIds = recoveryWorkoutIds
        )
    }

    fun computeAllExercisePrSummaries(
        templates: List<ExerciseTemplateEntity>,
        allSets: List<WorkoutSetEntity>,
        sortedBodyweights: List<BodyMeasurementEntity>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        recoveryWorkoutIds: Set<String> = emptySet()
    ): Map<String, ExercisePrSummary> {
        val completed = allSets.filter { it.isCompleted }
        val byTemplateId = completed
            .filter { !it.exerciseTemplateId.isNullOrBlank() }
            .groupBy { it.exerciseTemplateId!! }
        val legacyByTitle = completed
            .filter { it.exerciseTemplateId.isNullOrBlank() }
            .groupBy { it.exerciseTitle.lowercase() }

        val out = LinkedHashMap<String, ExercisePrSummary>(templates.size)
        for (tpl in templates) {
            val matched = byTemplateId[tpl.id].orEmpty() +
                legacyByTitle[tpl.title.lowercase()].orEmpty()
            if (matched.isNotEmpty()) {
                out[tpl.id] = computePrSummaryForMatchedSets(
                    exerciseKey = tpl.id,
                    templateId = tpl.id,
                    title = tpl.title,
                    matchingSets = matched,
                    sortedBodyweights = sortedBodyweights,
                    zoneId = zoneId,
                    recoveryWorkoutIds = recoveryWorkoutIds
                )
            }
        }
        return out
    }

    fun computeExerciseDetail(
        template: ExerciseTemplateEntity,
        allSets: List<WorkoutSetEntity>,
        sortedBodyweights: List<BodyMeasurementEntity>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        recoveryWorkoutIds: Set<String> = emptySet()
    ): ExerciseDetailData {
        val matching = allSets.filter { it.isCompleted && setMatchesTemplate(it, template) }
        val prSummary = computePrSummaryForMatchedSets(
            exerciseKey = template.id,
            templateId = template.id,
            title = template.title,
            matchingSets = matching,
            sortedBodyweights = sortedBodyweights,
            zoneId = zoneId,
            recoveryWorkoutIds = recoveryWorkoutIds
        )

        val byWorkout = matching.groupBy { it.workoutId }
        val sessions = mutableListOf<ExerciseHistorySession>()
        val e1rmPoints = mutableListOf<ExerciseE1rmPoint>()

        for ((workoutId, wSets) in byWorkout) {
            val sorted = wSets.sortedWith(compareBy<WorkoutSetEntity> { it.exerciseIndex }.thenBy { it.setIndex })
            val first = sorted.first()
            val isRecoveryWorkout = workoutId in recoveryWorkoutIds
            val nonWarmup = sorted.filter { !it.setType.equals("warmup", ignoreCase = true) }
            val isRecoverySession = isRecoveryWorkout || (
                sorted.isNotEmpty() && (
                    (nonWarmup.isNotEmpty() && nonWarmup.all { it.setType.equals("recovery", ignoreCase = true) }) ||
                        sorted.all { it.setType.equals("recovery", ignoreCase = true) }
                    )
                )
            var sessionVol = 0.0
            var bestSessionE1rm: Double? = null
            var bestTopWeight = 0.0
            var bestTopReps = 0

            val setItems = sorted.map { s ->
                val vol = computeSetVolumeLb(s, sortedBodyweights, zoneId)
                sessionVol += vol
                val wLb = s.weightKg?.takeIf { it > 0.0 }?.let { it * TrainingConfig.LB_PER_KG }
                val e1rm = computeSetE1rmLb(
                    set = s,
                    sortedBodyweights = sortedBodyweights,
                    zoneId = zoneId,
                    isRecoveryWorkout = isRecoveryWorkout
                )
                if (e1rm != null && (bestSessionE1rm == null || e1rm > bestSessionE1rm!!)) {
                    bestSessionE1rm = e1rm
                    bestTopWeight = wLb ?: 0.0
                    bestTopReps = s.reps ?: 0
                }
                ExerciseHistorySetItem(
                    setIndex = s.setIndex,
                    setType = s.setType,
                    weightLb = wLb,
                    reps = s.reps,
                    rpe = s.rpe,
                    durationSeconds = s.durationSeconds,
                    side = s.side,
                    loadBasis = s.loadBasis,
                    volumeLb = vol.roundToLong()
                )
            }

            if (bestSessionE1rm != null) {
                e1rmPoints += ExerciseE1rmPoint(
                    workoutId = workoutId,
                    startEpochMs = first.startEpochMs,
                    e1rmLb = bestSessionE1rm!!.roundToInt(),
                    topWeightLb = bestTopWeight,
                    topReps = bestTopReps
                )
            }

            sessions += ExerciseHistorySession(
                workoutId = workoutId,
                workoutTitle = first.workoutTitle,
                startEpochMs = first.startEpochMs,
                notes = sorted.firstNotNullOfOrNull { it.exerciseNotes?.takeIf { n -> n.isNotBlank() } },
                totalVolumeLb = sessionVol.roundToLong(),
                bestE1rmLb = bestSessionE1rm?.roundToInt(),
                sets = setItems,
                isRecovery = isRecoverySession
            )
        }

        return ExerciseDetailData(
            template = template,
            prSummary = prSummary,
            e1rmHistory = e1rmPoints.sortedBy { it.startEpochMs },
            sessions = sessions.sortedByDescending { it.startEpochMs }
        )
    }

    /**
     * Evaluates whether a newly completed working set beats any historical PR for that exercise.
     * Returns an empty set for warm-ups, recovery sets/workouts, incomplete sets, or when no prior
     * baseline exists yet (set `requirePriorBaseline = false` to also award first-ever records).
     */
    fun detectNewPrsForSet(
        previousPrs: ExercisePrSummary?,
        candidateSet: WorkoutSetEntity,
        currentSessionVolumeLb: Long? = null,
        sortedBodyweights: List<BodyMeasurementEntity>,
        requirePriorBaseline: Boolean = true,
        zoneId: ZoneId = ZoneId.systemDefault(),
        isRecoveryWorkout: Boolean = false
    ): Set<PrCategory> {
        if (!candidateSet.isCompleted) return emptySet()
        if (candidateSet.setType.equals("warmup", ignoreCase = true)) return emptySet()
        if (isRecoveryWorkout || candidateSet.setType.equals("recovery", ignoreCase = true)) return emptySet()
        if (requirePriorBaseline && (previousPrs == null || previousPrs.totalWorkingSets == 0)) {
            return emptySet()
        }

        val beaten = linkedSetOf<PrCategory>()
        val reps = candidateSet.reps ?: 0
        val weightLb = (candidateSet.weightKg ?: 0.0) * TrainingConfig.LB_PER_KG
        val setVolLb = computeSetVolumeLb(candidateSet, sortedBodyweights, zoneId).roundToLong()
        val e1rmLb = computeSetE1rmLb(
            set = candidateSet,
            sortedBodyweights = sortedBodyweights,
            zoneId = zoneId,
            isRecoveryWorkout = isRecoveryWorkout
        )?.roundToInt()

        if (weightLb > 0.0 && reps > 0) {
            val prevMax = previousPrs?.heaviestWeightLb ?: 0.0
            if (weightLb > prevMax + 0.05) {
                beaten += PrCategory.HEAVIEST_WEIGHT
            }
        }
        if (e1rmLb != null && e1rmLb > 0) {
            val prevE1rm = previousPrs?.bestE1rmLb ?: 0
            if (e1rmLb > prevE1rm) {
                beaten += PrCategory.BEST_E1RM
            }
        }
        if (setVolLb > 0L) {
            val prevSetVol = previousPrs?.bestSetVolumeLb ?: 0L
            if (setVolLb > prevSetVol) {
                beaten += PrCategory.BEST_SET_VOLUME
            }
        }
        if (currentSessionVolumeLb != null && currentSessionVolumeLb > 0L) {
            val prevSessVol = previousPrs?.bestSessionVolumeLb ?: 0L
            if (currentSessionVolumeLb > prevSessVol) {
                beaten += PrCategory.BEST_SESSION_VOLUME
            }
        }
        if (reps > 0) {
            val prevReps = previousPrs?.bestReps ?: 0
            if (reps > prevReps) {
                beaten += PrCategory.BEST_REPS
            }
        }
        return beaten
    }

    private fun computePrSummaryForMatchedSets(
        exerciseKey: String,
        templateId: String?,
        title: String,
        matchingSets: List<WorkoutSetEntity>,
        sortedBodyweights: List<BodyMeasurementEntity>,
        zoneId: ZoneId,
        recoveryWorkoutIds: Set<String> = emptySet()
    ): ExercisePrSummary {
        if (matchingSets.isEmpty()) {
            return ExercisePrSummary(
                exerciseKey = exerciseKey,
                exerciseTemplateId = templateId,
                exerciseTitle = title
            )
        }

        var heaviestWeight: Double? = null
        var heaviestReps: Int? = null
        var heaviestDateMs: Long? = null

        var bestE1rm: Double? = null
        var bestE1rmLabel: String? = null
        var bestE1rmDateMs: Long? = null

        var bestSetVol: Long? = null
        var bestSetVolLabel: String? = null
        var bestSetVolDateMs: Long? = null

        var bestReps: Int? = null
        var bestRepsDateMs: Long? = null

        var workingSetCount = 0
        var lastPerformedMs: Long? = null
        val allSessionWorkoutIds = linkedSetOf<String>()
        val sessionVolByWorkout = linkedMapOf<String, Pair<Long, Double>>() // workoutId -> (startMs, vol)

        for (s in matchingSets) {
            allSessionWorkoutIds += s.workoutId
            if (lastPerformedMs == null || s.startEpochMs > lastPerformedMs!!) {
                lastPerformedMs = s.startEpochMs
            }
            val isRecovery = s.workoutId in recoveryWorkoutIds || s.setType.equals("recovery", ignoreCase = true)
            if (isRecovery) continue

            val vol = computeSetVolumeLb(s, sortedBodyweights, zoneId)
            val prevSess = sessionVolByWorkout[s.workoutId]
            sessionVolByWorkout[s.workoutId] = (prevSess?.first ?: s.startEpochMs) to ((prevSess?.second ?: 0.0) + vol)

            if (s.setType.equals("warmup", ignoreCase = true)) continue
            workingSetCount++

            val reps = s.reps ?: 0
            val wLb = (s.weightKg ?: 0.0) * TrainingConfig.LB_PER_KG
            val roundedW = if (wLb > 0.0) ((wLb * 2.0).roundToInt() / 2.0) else 0.0

            if (roundedW > 0.0 && reps > 0) {
                val isHeavier = heaviestWeight == null ||
                    roundedW > heaviestWeight!! + 0.05 ||
                    (abs(roundedW - heaviestWeight!!) <= 0.05 && reps > (heaviestReps ?: 0))
                if (isHeavier) {
                    heaviestWeight = roundedW
                    heaviestReps = reps
                    heaviestDateMs = s.startEpochMs
                }
            }

            val e1rm = computeSetE1rmLb(s, sortedBodyweights, zoneId)
            if (e1rm != null && (bestE1rm == null || e1rm > bestE1rm!!)) {
                bestE1rm = e1rm
                bestE1rmLabel = formatPrSetLabel(roundedW, reps)
                bestE1rmDateMs = s.startEpochMs
            }

            val volLong = vol.roundToLong()
            if (volLong > 0L && (bestSetVol == null || volLong > bestSetVol!!)) {
                bestSetVol = volLong
                bestSetVolLabel = formatPrSetLabel(roundedW, reps)
                bestSetVolDateMs = s.startEpochMs
            }

            if (reps > 0 && (bestReps == null || reps > bestReps!!)) {
                bestReps = reps
                bestRepsDateMs = s.startEpochMs
            }
        }

        val bestSessEntry = sessionVolByWorkout.values
            .filter { it.second > 0.0 }
            .maxByOrNull { it.second }

        return ExercisePrSummary(
            exerciseKey = exerciseKey,
            exerciseTemplateId = templateId,
            exerciseTitle = title,
            heaviestWeightLb = heaviestWeight,
            heaviestWeightReps = heaviestReps,
            heaviestWeightDateMs = heaviestDateMs,
            bestE1rmLb = bestE1rm?.roundToInt(),
            bestE1rmSetLabel = bestE1rmLabel,
            bestE1rmDateMs = bestE1rmDateMs,
            bestSetVolumeLb = bestSetVol,
            bestSetVolumeLabel = bestSetVolLabel,
            bestSetVolumeDateMs = bestSetVolDateMs,
            bestSessionVolumeLb = bestSessEntry?.second?.roundToLong(),
            bestSessionVolumeDateMs = bestSessEntry?.first,
            bestReps = bestReps,
            bestRepsDateMs = bestRepsDateMs,
            totalSessions = allSessionWorkoutIds.size,
            totalWorkingSets = workingSetCount,
            lastPerformedMs = lastPerformedMs
        )
    }

    private fun formatPrSetLabel(weightLb: Double, reps: Int): String {
        val wStr = if (weightLb <= 0.0) {
            "BW"
        } else if (weightLb % 1.0 == 0.0) {
            "${weightLb.toInt()} lb"
        } else {
            "${"%.1f".format(weightLb)} lb"
        }
        return if (reps > 0) "$wStr × $reps" else wStr
    }

    private fun decodeIntList(raw: String): List<Int> =
        runCatching { json.decodeFromString<List<Int>>(raw) }.getOrDefault(emptyList())

    private fun epochToLocalDate(epochMs: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()

    private fun parseLocalDate(localIso: String, fallbackEpochMs: Long, zoneId: ZoneId): LocalDate {
        return runCatching { LocalDate.parse(localIso.take(10)) }
            .getOrElse { epochToLocalDate(fallbackEpochMs, zoneId) }
    }

    private fun parseLocalMs(localIso: String, zoneId: ZoneId): Long {
        return runCatching {
            LocalDateTime.parse(localIso.removeSuffix("Z").take(19))
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
        }.getOrDefault(0L)
    }
}
