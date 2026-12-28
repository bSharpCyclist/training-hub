package com.traininghub.app.domain.analytics

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.ble.FtmsIndoorBikeParser
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.HealthConnectExportEntity
import com.traininghub.app.data.local.HrSessionEntity
import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.StravaLiftHrEntity
import com.traininghub.app.data.local.StravaRideEntity
import com.traininghub.app.data.local.StravaRideStreamEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.domain.model.DashboardData
import com.traininghub.app.domain.model.DashboardKpis
import com.traininghub.app.domain.model.HealthConnectDayRow
import com.traininghub.app.domain.model.HealthConnectExerciseRow
import com.traininghub.app.domain.model.HealthConnectRecoverySummary
import com.traininghub.app.domain.model.HrDataSource
import com.traininghub.app.domain.model.HrStreamPoint
import com.traininghub.app.domain.model.HrZoneBreakdown
import com.traininghub.app.domain.model.MainLiftPoint
import com.traininghub.app.domain.model.MainLiftSummary
import com.traininghub.app.domain.model.RideDetailData
import com.traininghub.app.domain.model.RideIntervalSummary
import com.traininghub.app.domain.model.RideStreamPoint
import com.traininghub.app.domain.model.RideSummaryRow
import com.traininghub.app.domain.model.SprintDetail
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
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): DashboardData {
        val sortedBw = bodyweights.filter { it.weightLb > 0.0 }.sortedBy { it.date }
        val liftPoints = computeMainLifts(sets)
        val liftSummaries = computeMainLiftSummaries(liftPoints)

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

        val weekly = computeWeeklyStats(sets, combinedRides, sortedBw, nowEpochMs, zoneId)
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
        val kpis = computeKpis(sets, combinedRides, rideIntervals, nowEpochMs)
        val allWorkouts = computeWorkoutLog(
            sets = sets,
            sortedBodyweights = sortedBw,
            liftHr = liftHr,
            zoneId = zoneId,
            hrSessions = hrSessions,
            maxHrBpm = maxHrBpm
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
            mainLiftPoints = liftPoints,
            mainLiftSummaries = liftSummaries,
            weeklyStats = weekly,
            rideIntervals = rideIntervals,
            rideRows = rideRows,
            recentWorkouts = recentWorkouts,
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
     * Epley e1RM = weight * (1 + reps / 30), with singles counted at actual weight.
     * Excludes warm-ups and sets over 10 reps. Tracks barbell main lifts from TrainingConfig.
     */
    fun computeMainLifts(sets: List<WorkoutSetEntity>): List<MainLiftPoint> {
        val bestBySessionLift = linkedMapOf<String, Pair<Double, MainLiftPoint>>()
        for (s in sets) {
            val liftLabel = TrainingConfig.MAIN_LIFTS[s.exerciseTitle] ?: continue
            if (s.setType.equals("warmup", ignoreCase = true)) continue
            val kg = s.weightKg ?: continue
            val reps = s.reps ?: continue
            if (kg <= 0.0 || reps < 1 || reps > TrainingConfig.MAX_E1RM_REPS) continue

            val lb = kg * TrainingConfig.LB_PER_KG
            val e1rm = if (reps == 1) lb else lb * (1.0 + reps / 30.0)
            val key = "${s.workoutId}|$liftLabel"
            val existing = bestBySessionLift[key]
            if (existing == null || e1rm > existing.first) {
                bestBySessionLift[key] = e1rm to MainLiftPoint(
                    workoutId = s.workoutId,
                    startEpochMs = s.startEpochMs,
                    startIso = s.startTimeIso,
                    lift = liftLabel,
                    topWeightLb = lb.roundToInt(),
                    topReps = reps,
                    e1rmLb = e1rm.roundToInt()
                )
            }
        }
        return bestBySessionLift.values
            .map { it.second }
            .sortedBy { it.startEpochMs }
    }

    fun computeMainLiftSummaries(points: List<MainLiftPoint>): List<MainLiftSummary> {
        return TrainingConfig.MAIN_LIFTS.values.mapNotNull { lift ->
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
     * Looks up the latest Hevy bodyweight entry dated on or before the workout date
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
     * Exact Hevy volume calculation:
     * - Includes warm-ups and working sets.
     * - `bodyweight_weighted`: (bodyweightLb + addedWeightLb) * reps
     * - `bodyweight_assisted`: max(0, bodyweightLb - assistWeightLb) * reps
     * - Plain `reps_only` bodyweight sets: 0 volume (weightKg is null/0).
     */
    fun computeSetVolumeLb(
        set: WorkoutSetEntity,
        sortedBodyweights: List<BodyMeasurementEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Double {
        val reps = set.reps ?: return 0.0
        if (reps <= 0) return 0.0
        val weightLb = (set.weightKg ?: 0.0) * TrainingConfig.LB_PER_KG
        val type = set.exerciseType?.lowercase()
        return when (type) {
            "bodyweight_weighted", "bodyweight_reps" -> {
                // Note: Hevy's public API uses 'bodyweight_weighted' for weighted dips/pull-ups;
                // plain bodyweight_reps without added weight has 0 volume unless Hevy classifies it weighted.
                if (type == "bodyweight_weighted") {
                    val bw = bodyweightOn(epochToLocalDate(set.startEpochMs, zoneId), sortedBodyweights)
                    (bw + weightLb) * reps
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
        maxHrBpm: Int = TrainingConfig.DEFAULT_MAX_HR_BPM
    ): List<WorkoutLogRow> {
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
                    // Direct BLE 1 Hz strap stream takes priority over Strava summary-only HR
                    avgHr = bleDetail.avgHr
                    maxHr = bleDetail.maxHr
                    hrSource = HrDataSource.BLE_STRAP
                } else {
                    val (sAvg, sMax) = matchStravaHr(w.startMs)
                    avgHr = sAvg
                    maxHr = sMax
                    hrSource = if (sAvg != null || sMax != null) HrDataSource.STRAVA else HrDataSource.NONE
                }

                val minutes = (((w.endMs - w.startMs).coerceAtLeast(0L)) / 60_000.0).roundToInt()
                val topSummary = w.topByExerciseIdx.entries
                    .sortedBy { it.key }
                    .joinToString(" · ") { formatTop(it.value) }
                val exercises = w.exercisesByIdx.entries
                    .sortedBy { it.key }
                    .map { (_, exSets) ->
                        val sorted = exSets.sortedBy { it.setIndex }
                        WorkoutExerciseDetail(
                            title = sorted.first().exerciseTitle,
                            notes = sorted.first().exerciseNotes,
                            sets = sorted.map { st ->
                                WorkoutSetDetail(
                                    setType = st.setType,
                                    weightLb = st.weightKg?.takeIf { it > 0.0 }?.let { it * TrainingConfig.LB_PER_KG },
                                    reps = st.reps,
                                    rpe = st.rpe,
                                    durationSeconds = st.durationSeconds
                                )
                            }
                        )
                    }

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
                    exercises = exercises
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
