package com.traininghub.app.ui.components

import com.traininghub.app.TrainingConfig
import kotlin.math.ceil
import kotlin.math.max

/**
 * Axis bounds and clean rounded tick values for a single lane of the synchronized ride profile chart.
 */
data class AxisScale(
    val min: Double,
    val max: Double,
    val ticks: List<Double>
) {
    val span: Double get() = (max - min).coerceAtLeast(1e-6)
}

/**
 * Pure-Kotlin rounded axis scaling helpers for the stacked-lane ride profile chart
 * (Power, Cadence, Heart Rate, and VPR Level).
 */
object RideChartScaling {

    /**
     * Produces a 0-based Watts scale with 2–3 clean rounded intervals (e.g. `0 / 200 / 400 / 600 W`).
     */
    fun powerScale(peakWatts: Int, thresholdWatts: Int): AxisScale {
        val rawMax = max(250, max(peakWatts, thresholdWatts))
        val targetMax = rawMax * 1.05
        val candidateSteps = listOf(50, 100, 150, 200, 250, 300, 400, 500)
        val step = candidateSteps.firstOrNull { s ->
            ceil(targetMax / s.toDouble()).toInt() <= 3
        } ?: ((ceil(targetMax / 300.0).toInt()) * 100).coerceAtLeast(500)

        val intervals = ceil(targetMax / step.toDouble()).toInt().coerceIn(2, 4)
        val top = (step * intervals).toDouble()
        val ticks = (0..intervals).map { (it * step).toDouble() }
        return AxisScale(min = 0.0, max = top, ticks = ticks)
    }

    /**
     * Produces a 0-based Cadence (rpm) scale that always keeps the target line (80 rpm)
     * comfortably inside the plot with clean rounded ticks (e.g. `0 / 50 / 100 rpm`).
     */
    fun cadenceScale(peakRpm: Int, targetRpm: Int = TrainingConfig.AIRBIKE_TARGET_RPM): AxisScale {
        val rawMax = max(targetRpm + 15, peakRpm)
        return when {
            rawMax <= 100 -> AxisScale(min = 0.0, max = 100.0, ticks = listOf(0.0, 50.0, 100.0))
            rawMax <= 120 -> AxisScale(min = 0.0, max = 120.0, ticks = listOf(0.0, 40.0, 80.0, 120.0))
            else -> {
                val top = (ceil(rawMax / 50.0).toInt() * 50).toDouble()
                val step = if (top <= 150.0) 50.0 else top / 3.0
                val ticks = buildList {
                    var v = 0.0
                    while (v <= top + 0.01) {
                        add(v)
                        v += step
                    }
                }
                AxisScale(min = 0.0, max = top, ticks = ticks)
            }
        }
    }

    /**
     * Auto-ranges Heart Rate (bpm) to the ride's actual HR band (`min - 10` to `max + 10`)
     * with clean rounded ticks so interval spikes and 60s recovery drops stand out clearly.
     */
    fun heartRateScale(minHrBpm: Int, maxHrBpm: Int): AxisScale {
        val safeMin = minHrBpm.coerceAtLeast(35)
        val safeMax = max(safeMin, maxHrBpm)
        val desiredMin = (safeMin - 10).coerceAtLeast(40)
        val desiredMax = max(desiredMin + 20, safeMax + 10)

        val lo10 = (desiredMin / 10) * 10
        val candidateSteps = listOf(10, 15, 20, 25, 30, 40, 50, 60)

        for (step in candidateSteps) {
            val alignedLo = if (step in listOf(20, 25, 50)) {
                val snapped = (lo10 / step) * step
                if (lo10 - snapped <= 10 && snapped >= 40) snapped else lo10
            } else {
                lo10
            }
            val intervals = ceil((desiredMax - alignedLo) / step.toDouble()).toInt().coerceAtLeast(2)
            if (intervals <= 3) {
                val hi = alignedLo + step * intervals
                val ticks = (0..intervals).map { (alignedLo + it * step).toDouble() }
                return AxisScale(min = alignedLo.toDouble(), max = hi.toDouble(), ticks = ticks)
            }
        }

        val fallbackStep = 50
        val fallbackLo = (lo10 / fallbackStep) * fallbackStep
        val intervals = ceil((desiredMax - fallbackLo) / fallbackStep.toDouble()).toInt().coerceAtLeast(2)
        val ticks = (0..intervals).map { (fallbackLo + it * fallbackStep).toDouble() }
        return AxisScale(
            min = fallbackLo.toDouble(),
            max = (fallbackLo + fallbackStep * intervals).toDouble(),
            ticks = ticks
        )
    }

    /**
     * Produces a VPR resistance scale with integer ticks (`1 / 4 / 8` for standard REP Strive 1–8)
     * and half-unit vertical padding so level 1 and level 8 never clip against the lane borders.
     */
    fun vprScale(maxVprObserved: Double): AxisScale {
        val topInt = max(8, ceil(maxVprObserved).toInt())
        val midInt = if (topInt == 8) 4 else (topInt + 1) / 2
        val ticks = listOf(1.0, midInt.toDouble(), topInt.toDouble()).distinct()
        return AxisScale(
            min = 0.5,
            max = topInt.toDouble() + 0.5,
            ticks = ticks
        )
    }
}
