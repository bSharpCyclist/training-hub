package com.traininghub.app.data.ble

enum class AirBikeRideMode {
    INTERVALS,
    FREE_RIDE
}

enum class IntervalPhase {
    FREE_RIDE,
    WARMUP,
    SPRINT,
    EASY,
    COOLDOWN,
    COMPLETED
}

enum class IntervalBeepEvent {
    COUNTDOWN_TICK,
    START_SPRINT,
    START_EASY,
    START_COOLDOWN,
    WORKOUT_DONE
}

data class AirBikeIntervalConfig(
    val mode: AirBikeRideMode = AirBikeRideMode.INTERVALS,
    val intervalsCount: Int = 8,
    val sprintSec: Int = 20,
    val easySec: Int = 60,
    val warmupSec: Int = 180,
    val cooldownSec: Int = 120,
    val audioCuesEnabled: Boolean = true
) {
    val totalPlannedSec: Int
        get() {
            if (mode == AirBikeRideMode.FREE_RIDE) return 0
            val n = intervalsCount.coerceAtLeast(1)
            val sprint = sprintSec.coerceAtLeast(5)
            val easy = easySec.coerceAtLeast(5)
            val warm = warmupSec.coerceAtLeast(0)
            val cool = cooldownSec.coerceAtLeast(0)
            // After the last sprint, go directly into cooldown (no trailing easy rest before cooldown)
            return warm + n * sprint + (n - 1).coerceAtLeast(0) * easy + cool
        }

    fun summaryLabel(): String = when (mode) {
        AirBikeRideMode.FREE_RIDE -> "Free Ride"
        AirBikeRideMode.INTERVALS -> "$intervalsCount × ${sprintSec}s/${easySec}s"
    }
}

data class IntervalProgress(
    val phase: IntervalPhase,
    val currentInterval: Int,
    val totalIntervals: Int,
    val phaseRemainingSec: Int,
    val phaseDurationSec: Int,
    val phaseProgress: Float,
    val totalPlannedSec: Int,
    val beepEvent: IntervalBeepEvent? = null
) {
    val phaseTitle: String
        get() = when (phase) {
            IntervalPhase.FREE_RIDE -> "FREE RIDE"
            IntervalPhase.WARMUP -> "WARM-UP"
            IntervalPhase.SPRINT -> "SPRINT $currentInterval / $totalIntervals"
            IntervalPhase.EASY -> "EASY $currentInterval / $totalIntervals"
            IntervalPhase.COOLDOWN -> "COOL-DOWN"
            IntervalPhase.COMPLETED -> "COMPLETE"
        }
}

/**
 * Pure-Kotlin interval workout state machine for the REP Strive Air Bike.
 * Supports arbitrary N × sprintSec / easySec intervals, optional warm-up & cool-down,
 * mid-ride +1 interval / skip phase, and 3-2-1 audio countdown cue events.
 */
object AirBikeIntervalEngine {

    private data class Segment(
        val phase: IntervalPhase,
        val intervalIndex: Int,
        val startSec: Int,
        val durationSec: Int
    ) {
        val endSec: Int get() = startSec + durationSec
    }

    private fun buildSchedule(config: AirBikeIntervalConfig): List<Segment> {
        if (config.mode == AirBikeRideMode.FREE_RIDE) return emptyList()
        val n = config.intervalsCount.coerceAtLeast(1)
        val sprint = config.sprintSec.coerceAtLeast(5)
        val easy = config.easySec.coerceAtLeast(5)
        val warm = config.warmupSec.coerceAtLeast(0)
        val cool = config.cooldownSec.coerceAtLeast(0)

        val segments = mutableListOf<Segment>()
        var cursor = 0

        if (warm > 0) {
            segments += Segment(IntervalPhase.WARMUP, 0, cursor, warm)
            cursor += warm
        }
        for (i in 1..n) {
            segments += Segment(IntervalPhase.SPRINT, i, cursor, sprint)
            cursor += sprint
            if (i < n && easy > 0) {
                segments += Segment(IntervalPhase.EASY, i, cursor, easy)
                cursor += easy
            }
        }
        if (cool > 0) {
            segments += Segment(IntervalPhase.COOLDOWN, n, cursor, cool)
        }
        return segments
    }

    fun evaluate(
        config: AirBikeIntervalConfig,
        timerSec: Int,
        prevTimerSec: Int? = null
    ): IntervalProgress {
        val n = config.intervalsCount.coerceAtLeast(1)
        if (config.mode == AirBikeRideMode.FREE_RIDE) {
            return IntervalProgress(
                phase = IntervalPhase.FREE_RIDE,
                currentInterval = 0,
                totalIntervals = 0,
                phaseRemainingSec = 0,
                phaseDurationSec = 0,
                phaseProgress = 0f,
                totalPlannedSec = 0,
                beepEvent = null
            )
        }

        val schedule = buildSchedule(config)
        val totalPlanned = schedule.lastOrNull()?.endSec ?: 0
        val clamped = timerSec.coerceAtLeast(0)

        val currentSeg = schedule.firstOrNull { clamped < it.endSec }
        if (currentSeg == null) {
            val prevInProgress = prevTimerSec != null && prevTimerSec < totalPlanned
            return IntervalProgress(
                phase = IntervalPhase.COMPLETED,
                currentInterval = n,
                totalIntervals = n,
                phaseRemainingSec = 0,
                phaseDurationSec = 0,
                phaseProgress = 1f,
                totalPlannedSec = totalPlanned,
                beepEvent = if (prevInProgress) IntervalBeepEvent.WORKOUT_DONE else null
            )
        }

        val elapsedInPhase = (clamped - currentSeg.startSec).coerceAtLeast(0)
        val remaining = (currentSeg.endSec - clamped).coerceAtLeast(0)
        val progress = if (currentSeg.durationSec > 0) {
            (elapsedInPhase.toFloat() / currentSeg.durationSec.toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }

        val beep: IntervalBeepEvent? = if (prevTimerSec != null && prevTimerSec < clamped) {
            val prevSeg = schedule.firstOrNull { prevTimerSec < it.endSec }
            when {
                prevSeg != null && (prevSeg.phase != currentSeg.phase || prevSeg.intervalIndex != currentSeg.intervalIndex) -> {
                    when (currentSeg.phase) {
                        IntervalPhase.SPRINT -> IntervalBeepEvent.START_SPRINT
                        IntervalPhase.EASY -> IntervalBeepEvent.START_EASY
                        IntervalPhase.COOLDOWN -> IntervalBeepEvent.START_COOLDOWN
                        else -> null
                    }
                }
                remaining in 1..3 -> IntervalBeepEvent.COUNTDOWN_TICK
                else -> null
            }
        } else {
            null
        }

        return IntervalProgress(
            phase = currentSeg.phase,
            currentInterval = currentSeg.intervalIndex,
            totalIntervals = n,
            phaseRemainingSec = remaining,
            phaseDurationSec = currentSeg.durationSec,
            phaseProgress = progress,
            totalPlannedSec = totalPlanned,
            beepEvent = beep
        )
    }

    /**
     * Returns the timer second at the start of the next segment after [timerSec], so "Skip Phase"
     * jumps cleanly to the next Sprint / Easy / Cooldown block.
     */
    fun nextPhaseStartSec(config: AirBikeIntervalConfig, timerSec: Int): Int {
        val schedule = buildSchedule(config)
        val clamped = timerSec.coerceAtLeast(0)
        val currentSeg = schedule.firstOrNull { clamped < it.endSec }
        return currentSeg?.endSec ?: (schedule.lastOrNull()?.endSec ?: clamped)
    }
}
