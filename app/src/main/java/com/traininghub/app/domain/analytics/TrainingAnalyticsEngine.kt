package com.traininghub.app.domain.analytics

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.StravaLiftHrEntity
import com.traininghub.app.data.local.StravaRideEntity
import com.traininghub.app.data.local.StravaRideStreamEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.domain.model.DashboardData
import com.traininghub.app.domain.model.DashboardKpis
import com.traininghub.app.domain.model.MainLiftPoint
import com.traininghub.app.domain.model.MainLiftSummary
import com.traininghub.app.domain.model.RideDetailData
import com.traininghub.app.domain.model.RideIntervalSummary
import com.traininghub.app.domain.model.RideStreamPoint
import com.traininghub.app.domain.model.RideSummaryRow
import com.traininghub.app.domain.model.SprintDetail
import com.traininghub.app.domain.model.WeeklyStat
import com.traininghub.app.domain.model.WorkoutExerciseDetail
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
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure-Kotlin analytics engine matching 100% of the Claude Training Dashboard formulas,
 * plus per-ride sprint-by-sprint breakdown.
 */
object TrainingAnalyticsEngine {

    private val json = NetworkModule.json

    fun buildDashboard(
        sets: List<WorkoutSetEntity>,
        bodyweights: List<BodyMeasurementEntity>,
        rides: List<StravaRideEntity>,
        streams: List<StravaRideStreamEntity>,
        liftHr: List<StravaLiftHrEntity>,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): DashboardData {
        val sortedBw = bodyweights.filter { it.weightLb > 0.0 }.sortedBy { it.date }
        val liftPoints = computeMainLifts(sets)
        val liftSummaries = computeMainLiftSummaries(liftPoints)
        val weekly = computeWeeklyStats(sets, rides, sortedBw, nowEpochMs, zoneId)
        val rideMap = rides.associateBy { it.rideId }
        val rideIntervals = streams.mapNotNull { st ->
            val r = rideMap[st.rideId]
            val startEpoch = r?.startEpochMs ?: parseLocalMs(st.startLocalIso, zoneId)
            detectRideSprints(
                rideId = st.rideId,
                startLocalIso = st.startLocalIso,
                startEpochMs = startEpoch,
                times = decodeIntList(st.timeJson),
                watts = decodeIntList(st.wattsJson),
                cadences = decodeIntList(st.cadenceJson),
                heartRates = decodeIntList(st.heartRateJson)
            )
        }.sortedByDescending { it.startLocalIso }

        val rideRows = buildRideTable(rides, rideIntervals)
        val kpis = computeKpis(sets, rides, rideIntervals, nowEpochMs)
        val recentWorkouts = computeWorkoutLog(sets, sortedBw, liftHr, zoneId)
            .take(TrainingConfig.RECENT_WORKOUTS_LIMIT)
        val latestBw = sortedBw.lastOrNull()

        return DashboardData(
            kpis = kpis,
            mainLiftPoints = liftPoints,
            mainLiftSummaries = liftSummaries,
            weeklyStats = weekly,
            rideIntervals = rideIntervals,
            rideRows = rideRows,
            recentWorkouts = recentWorkouts,
            latestBodyweightLb = latestBw?.weightLb,
            latestBodyweightDate = latestBw?.date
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
        heartRates: List<Int>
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
                maxHr = segHrs.maxOrNull()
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

    fun buildRideDetail(
        ride: StravaRideEntity,
        stream: StravaRideStreamEntity?
    ): RideDetailData {
        val times = stream?.let { decodeIntList(it.timeJson) } ?: emptyList()
        val watts = stream?.let { decodeIntList(it.wattsJson) } ?: emptyList()
        val cadences = stream?.let { decodeIntList(it.cadenceJson) } ?: emptyList()
        val hrs = stream?.let { decodeIntList(it.heartRateJson) } ?: emptyList()

        val interval = if (watts.isNotEmpty()) {
            detectRideSprints(ride.rideId, ride.startLocalIso, ride.startEpochMs, times, watts, cadences, hrs)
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
                isSprint = inSprint
            )
        }

        val row = RideSummaryRow(
            rideId = ride.rideId,
            name = ride.name,
            startLocalIso = ride.startLocalIso,
            startEpochMs = ride.startEpochMs,
            movingMinutes = (ride.movingTimeSec / 60.0).roundToInt(),
            sprints = interval?.sprintsCount,
            sprintRpm = interval?.sprintRpm,
            minSprintRpm = interval?.minSprintRpm,
            sprintWatts = interval?.sprintWatts,
            bestSprintWatts = interval?.bestSprintWatts,
            avgWatts = ride.avgWatts?.roundToInt(),
            avgHr = ride.avgHr?.roundToInt(),
            maxHr = ride.maxHr?.roundToInt(),
            hasStreams = stream != null
        )

        return RideDetailData(
            ride = row,
            thresholdWatts = threshold,
            sprints = sprints,
            streamPoints = points
        )
    }

    fun buildRideTable(
        rides: List<StravaRideEntity>,
        intervals: List<RideIntervalSummary>
    ): List<RideSummaryRow> {
        val byId = intervals.associateBy { it.rideId }
        return rides.map { r ->
            val iv = byId[r.rideId]
            RideSummaryRow(
                rideId = r.rideId,
                name = r.name,
                startLocalIso = r.startLocalIso,
                startEpochMs = r.startEpochMs,
                movingMinutes = (r.movingTimeSec / 60.0).roundToInt(),
                sprints = iv?.sprintsCount,
                sprintRpm = iv?.sprintRpm,
                minSprintRpm = iv?.minSprintRpm,
                sprintWatts = iv?.sprintWatts,
                bestSprintWatts = iv?.bestSprintWatts,
                avgWatts = r.avgWatts?.roundToInt(),
                avgHr = r.avgHr?.roundToInt(),
                maxHr = r.maxHr?.roundToInt(),
                hasStreams = r.hasStreams || iv != null
            )
        }.sortedByDescending { it.startLocalIso }
    }

    fun computeWorkoutLog(
        sets: List<WorkoutSetEntity>,
        sortedBodyweights: List<BodyMeasurementEntity>,
        liftHr: List<StravaLiftHrEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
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

        fun matchHr(startMs: Long): Pair<Int?, Int?> {
            val match = liftHr.minByOrNull { abs(it.startEpochMs - startMs) }
                ?.takeIf { abs(it.startEpochMs - startMs) <= TrainingConfig.STRAVA_HR_MATCH_WINDOW_MS }
            return Pair(match?.avgHr?.roundToInt(), match?.maxHr?.roundToInt())
        }

        return map.values
            .sortedByDescending { it.startMs }
            .map { w ->
                val (avgHr, maxHr) = matchHr(w.startMs)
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
                    topSetsSummary = topSummary,
                    exercises = exercises
                )
            }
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
