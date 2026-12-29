package com.traininghub.app.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.ble.FtmsIndoorBikeParser
import com.traininghub.app.domain.model.RideStreamPoint
import com.traininghub.app.domain.model.SprintDetail
import com.traininghub.app.ui.theme.ChartPalette
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

data class LineChartPoint(
    val x: Long,
    val y: Double,
    val tooltipLines: List<String>
)

data class LineChartSeries(
    val name: String,
    val color: Color,
    val points: List<LineChartPoint>
)

data class ChartReferenceLine(
    val y: Double,
    val label: String,
    val color: Color = ChartPalette.ReferenceLine
)

data class StackedBarEntry(
    val label: String,
    val values: List<Double>,
    val tooltipLines: List<String>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChartLegend(
    items: List<Pair<String, Color>>,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(color, RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun InteractiveLineChart(
    series: List<LineChartSeries>,
    xLabelFormatter: (Long) -> String,
    yLabelFormatter: (Double) -> String = { it.roundToInt().toString() },
    referenceLines: List<ChartReferenceLine> = emptyList(),
    emptyMessage: String = "No data yet.",
    chartHeight: Dp = 210.dp,
    modifier: Modifier = Modifier
) {
    val allPoints = remember(series) {
        series.flatMap { s -> s.points.map { p -> Triple(s, p, p.x) } }
    }
    if (allPoints.isEmpty()) {
        Text(
            text = emptyMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 24.dp)
        )
        return
    }

    var selectedPoint by remember(series) { mutableStateOf<Pair<LineChartSeries, LineChartPoint>?>(null) }

    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()

    Column(modifier = modifier.fillMaxWidth()) {
        selectedPoint?.let { (selSeries, pt) ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(selSeries.color, RoundedCornerShape(4.dp))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = pt.tooltipLines.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        val yVals = allPoints.map { it.second.y } + referenceLines.map { it.y }
        val minYRaw = yVals.min()
        val maxYRaw = yVals.max()
        val yPad = ((maxYRaw - minYRaw) * 0.14).let { if (it <= 0.0) 5.0 else it }
        val yMin = minYRaw - yPad
        val yMax = maxYRaw + yPad

        val minXRaw = allPoints.minOf { it.third }
        val maxXRaw = allPoints.maxOf { it.third }
        val xSpan = if (maxXRaw == minXRaw) 86_400_000L * 4 else (maxXRaw - minXRaw)
        val xMin = if (maxXRaw == minXRaw) minXRaw - 86_400_000L * 2 else minXRaw
        val xMax = xMin + xSpan

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .pointerInput(series) {
                    fun selectAt(offset: Offset) {
                        val leftPad = 92f
                        val rightPad = if (referenceLines.isNotEmpty()) 110f else 24f
                        val topPad = 20f
                        val bottomPad = 56f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                        var best: Pair<LineChartSeries, LineChartPoint>? = null
                        var bestDist = Float.MAX_VALUE
                        for ((s, p, _) in allPoints) {
                            val px = leftPad + ((p.x - xMin).toFloat() / xSpan.toFloat()) * plotW
                            val py = topPad + (1f - ((p.y - yMin) / (yMax - yMin)).toFloat()) * plotH
                            val dist = hypot(px - offset.x, (py - offset.y) * 0.4f)
                            if (dist < bestDist) {
                                bestDist = dist
                                best = s to p
                            }
                        }
                        selectedPoint = best
                    }

                    detectTapGestures { offset -> selectAt(offset) }
                }
                .pointerInput(series) {
                    detectHorizontalDragGestures { change, _ ->
                        val offset = change.position
                        val leftPad = 92f
                        val rightPad = if (referenceLines.isNotEmpty()) 110f else 24f
                        val topPad = 20f
                        val bottomPad = 56f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                        var best: Pair<LineChartSeries, LineChartPoint>? = null
                        var bestDist = Float.MAX_VALUE
                        for ((s, p, _) in allPoints) {
                            val px = leftPad + ((p.x - xMin).toFloat() / xSpan.toFloat()) * plotW
                            val py = topPad + (1f - ((p.y - yMin) / (yMax - yMin)).toFloat()) * plotH
                            val dist = hypot(px - offset.x, (py - offset.y) * 0.4f)
                            if (dist < bestDist) {
                                bestDist = dist
                                best = s to p
                            }
                        }
                        selectedPoint = best
                    }
                }
        ) {
            val leftPad = 92f
            val rightPad = if (referenceLines.isNotEmpty()) 110f else 24f
            val topPad = 20f
            val bottomPad = 56f
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            fun xOf(v: Long): Float = leftPad + ((v - xMin).toFloat() / xSpan.toFloat()) * plotW
            fun yOf(v: Double): Float = topPad + (1f - ((v - yMin) / (yMax - yMin)).toFloat()) * plotH

            val textPaint = Paint().apply {
                color = labelColor
                textSize = 28f
                isAntiAlias = true
            }

            // Horizontal gridlines + Y labels (4 ticks)
            val tickCount = 4
            for (i in 0..tickCount) {
                val frac = i.toDouble() / tickCount
                val yVal = yMin + (yMax - yMin) * frac
                val py = yOf(yVal)
                drawLine(gridColor, Offset(leftPad, py), Offset(size.width - rightPad, py), strokeWidth = 1.5f)
                textPaint.textAlign = Paint.Align.RIGHT
                drawContext.canvas.nativeCanvas.drawText(
                    yLabelFormatter(yVal),
                    leftPad - 12f,
                    py + 9f,
                    textPaint
                )
            }

            // X labels (start, mid, end)
            val xTicks = listOf(xMin, xMin + xSpan / 2, xMax)
            textPaint.textAlign = Paint.Align.CENTER
            xTicks.forEach { xv ->
                drawContext.canvas.nativeCanvas.drawText(
                    xLabelFormatter(xv),
                    xOf(xv),
                    size.height - 14f,
                    textPaint
                )
            }

            // Reference lines (e.g. 80 rpm target, 85 rpm level up)
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            referenceLines.forEach { ref ->
                val py = yOf(ref.y)
                drawLine(
                    color = ref.color,
                    start = Offset(leftPad, py),
                    end = Offset(size.width - rightPad, py),
                    strokeWidth = 2.5f,
                    pathEffect = dash
                )
                textPaint.textAlign = Paint.Align.LEFT
                drawContext.canvas.nativeCanvas.drawText(
                    ref.label,
                    size.width - rightPad + 8f,
                    py + 9f,
                    textPaint
                )
            }

            // Series paths and points
            series.forEach { s ->
                if (s.points.isEmpty()) return@forEach
                val sorted = s.points.sortedBy { it.x }
                if (sorted.size >= 2) {
                    val path = Path().apply {
                        moveTo(xOf(sorted.first().x), yOf(sorted.first().y))
                        for (k in 1 until sorted.size) {
                            lineTo(xOf(sorted[k].x), yOf(sorted[k].y))
                        }
                    }
                    drawPath(
                        path = path,
                        color = s.color,
                        style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                sorted.forEach { p ->
                    drawCircle(color = s.color, radius = 7.5f, center = Offset(xOf(p.x), yOf(p.y)))
                }
            }

            // Highlight selected point
            selectedPoint?.let { (selS, selP) ->
                val cx = xOf(selP.x)
                val cy = yOf(selP.y)
                drawCircle(
                    color = selS.color,
                    radius = 13f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 4f)
                )
            }
        }
    }
}

@Composable
fun InteractiveStackedBarChart(
    entries: List<StackedBarEntry>,
    seriesColors: List<Color>,
    yLabelFormatter: (Double) -> String = { it.roundToInt().toString() },
    emptyMessage: String = "No data yet.",
    chartHeight: Dp = 195.dp,
    modifier: Modifier = Modifier
) {
    if (entries.isEmpty()) {
        Text(
            text = emptyMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 24.dp)
        )
        return
    }

    var selectedIdx by remember(entries) { mutableStateOf<Int?>(null) }
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()

    val maxTotal = max(1.0, entries.maxOf { it.values.sum() }) * 1.12

    Column(modifier = modifier.fillMaxWidth()) {
        selectedIdx?.let { idx ->
            entries.getOrNull(idx)?.let { e ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    Text(
                        text = e.tooltipLines.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .pointerInput(entries) {
                    detectTapGestures { offset ->
                        val leftPad = 92f
                        val rightPad = 16f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val idx = (((offset.x - leftPad) / plotW) * entries.size).toInt()
                            .coerceIn(0, entries.lastIndex)
                        selectedIdx = idx
                    }
                }
        ) {
            val leftPad = 92f
            val rightPad = 16f
            val topPad = 18f
            val bottomPad = 54f
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            val textPaint = Paint().apply {
                color = labelColor
                textSize = 28f
                isAntiAlias = true
            }

            for (i in 0..3) {
                val frac = i / 3.0
                val yVal = maxTotal * frac
                val py = topPad + (1f - frac.toFloat()) * plotH
                drawLine(gridColor, Offset(leftPad, py), Offset(size.width - rightPad, py), strokeWidth = 1.5f)
                textPaint.textAlign = Paint.Align.RIGHT
                drawContext.canvas.nativeCanvas.drawText(
                    yLabelFormatter(yVal),
                    leftPad - 12f,
                    py + 9f,
                    textPaint
                )
            }

            val stepW = plotW / entries.size
            val barW = (stepW * 0.72f).coerceAtLeast(4f)
            val labelStep = max(1, ceil(entries.size / 5.0).toInt())

            entries.forEachIndexed { idx, entry ->
                val bx = leftPad + idx * stepW + (stepW - barW) / 2f
                if (selectedIdx == idx) {
                    drawRect(
                        color = gridColor.copy(alpha = 0.45f),
                        topLeft = Offset(leftPad + idx * stepW, topPad),
                        size = Size(stepW, plotH)
                    )
                }
                var acc = 0.0
                entry.values.forEachIndexed { sIdx, v ->
                    if (v > 0.0) {
                        val yBottom = topPad + (1f - (acc / maxTotal).toFloat()) * plotH
                        val yTop = topPad + (1f - ((acc + v) / maxTotal).toFloat()) * plotH
                        val h = (yBottom - yTop).coerceAtLeast(2f)
                        drawRoundRect(
                            color = seriesColors.getOrElse(sIdx) { ChartPalette.SeriesBlue },
                            topLeft = Offset(bx, yTop),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                    acc += v
                }

                if ((entries.lastIndex - idx) % labelStep == 0) {
                    textPaint.textAlign = Paint.Align.CENTER
                    drawContext.canvas.nativeCanvas.drawText(
                        entry.label,
                        bx + barW / 2f,
                        size.height - 14f,
                        textPaint
                    )
                }
            }
        }
    }
}

private enum class RideProfileLaneType {
    POWER,
    CADENCE,
    HEART_RATE,
    VPR
}

/**
 * Interactive second-by-second Air-Bike Ride Profile Chart with Synchronized Stacked Lanes:
 * 1. Power (W) — soft filled violet area chart with rounded ticks & sprint threshold line
 * 2. Cadence (rpm) — crisp blue line with rounded ticks & dashed 80 rpm target line
 * 3. Heart Rate (bpm) — crisp crimson line auto-ranged to the ride's HR band
 * 4. VPR Level (1–8) — compact teal step-line lane when local BLE resistance stream data is present
 *
 * All visible lanes share one synchronized time X-axis, aligned shaded sprint bands, and a single
 * tap/drag scrub cursor reporting exact values for every active metric.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RideStreamProfileChart(
    points: List<RideStreamPoint>,
    sprints: List<SprintDetail>,
    thresholdWatts: Int,
    showCadence: Boolean,
    showHeartRate: Boolean,
    showVpr: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) {
        Text(
            text = "Second-by-second stream not cached for this ride yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 20.dp)
        )
        return
    }

    var scrubbedPoint by remember(points) { mutableStateOf<RideStreamPoint?>(null) }
    val density = LocalDensity.current
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val titleColor = onSurfaceColor.toArgb()

    val hasCadenceData = remember(points) { points.any { it.cadence != null } }
    val hasHrData = remember(points) { points.any { it.heartRate != null } }
    val hasVprData = remember(points) { points.any { it.resistanceLevel != null } }

    val cadenceActive = showCadence && hasCadenceData
    val hrActive = showHeartRate && hasHrData
    val vprActive = showVpr && hasVprData

    val activeLanes = remember(cadenceActive, hrActive, vprActive) {
        buildList {
            add(RideProfileLaneType.POWER)
            if (cadenceActive) add(RideProfileLaneType.CADENCE)
            if (hrActive) add(RideProfileLaneType.HEART_RATE)
            if (vprActive) add(RideProfileLaneType.VPR)
        }
    }

    val maxT = remember(points) { max(1, points.last().tSec) }
    val peakWatts = remember(points) { points.maxOf { it.watts } }
    val powerScale = remember(peakWatts, thresholdWatts) {
        RideChartScaling.powerScale(peakWatts = peakWatts, thresholdWatts = thresholdWatts)
    }

    val peakRpm = remember(points) { points.mapNotNull { it.cadence }.maxOrNull() ?: 95 }
    val cadenceScale = remember(peakRpm) {
        RideChartScaling.cadenceScale(peakRpm = peakRpm, targetRpm = TrainingConfig.AIRBIKE_TARGET_RPM)
    }

    val hrBounds = remember(points) {
        val hrs = points.mapNotNull { it.heartRate }
        if (hrs.isEmpty()) 100 to 180 else hrs.min() to hrs.max()
    }
    val hrScale = remember(hrBounds) {
        RideChartScaling.heartRateScale(minHrBpm = hrBounds.first, maxHrBpm = hrBounds.second)
    }

    val maxVpr = remember(points) {
        points.mapNotNull { it.resistanceLevel }.maxOrNull() ?: 8.0
    }
    val vprScale = remember(maxVpr) {
        RideChartScaling.vprScale(maxVprObserved = maxVpr)
    }

    val laneHeightsDp = remember(activeLanes) {
        activeLanes.map { lane ->
            when (lane) {
                RideProfileLaneType.POWER -> 108.dp
                RideProfileLaneType.CADENCE -> 92.dp
                RideProfileLaneType.HEART_RATE -> 92.dp
                RideProfileLaneType.VPR -> 78.dp
            }
        }
    }
    val laneGapDp = 8.dp
    val xAxisHeightDp = 24.dp
    val totalHeightDp = remember(laneHeightsDp) {
        val lanesSum = laneHeightsDp.fold(0.dp) { acc, h -> acc + h }
        val gapsSum = laneGapDp * (laneHeightsDp.size - 1).coerceAtLeast(0)
        lanesSum + gapsSum + xAxisHeightDp
    }

    val leftPadDp = 38.dp
    val rightPadDp = 8.dp

    val powerColor = ChartPalette.SeriesViolet
    val cadenceColor = ChartPalette.SeriesBlue
    val hrColor = ChartPalette.SeriesRose
    val vprColor = ChartPalette.SeriesTeal
    val sprintBandColor = Color(0x22F59E0B)

    // Preserve full fidelity up to ~900 points; keep VPR step transitions exact via change-point compression
    val sampled = remember(points) {
        val stride = max(1, points.size / 900)
        if (stride == 1) points
        else points.filterIndexed { i, _ -> i % stride == 0 || i == points.lastIndex }
    }
    val vprSegments = remember(points) {
        val valid = points.filter { it.resistanceLevel != null }
        if (valid.isEmpty()) emptyList()
        else buildList {
            var prev = valid.first()
            add(prev)
            for (i in 1 until valid.size) {
                val cur = valid[i]
                if (cur.resistanceLevel != prev.resistanceLevel || i == valid.lastIndex) {
                    add(cur)
                    prev = cur
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        scrubbedPoint?.let { pt ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = Formatters.mmss(pt.tSec),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = onSurfaceColor
                    )
                    if (pt.isSprint) {
                        Text(
                            text = "SPRINT",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ChartPalette.SeriesGold
                        )
                    }
                    ScrubMetricChip(dotColor = powerColor, text = "${pt.watts} W")
                    if (cadenceActive && pt.cadence != null) {
                        ScrubMetricChip(dotColor = cadenceColor, text = "${pt.cadence} rpm")
                    }
                    if (hrActive && pt.heartRate != null) {
                        ScrubMetricChip(dotColor = hrColor, text = "${pt.heartRate} bpm")
                    }
                    if (vprActive && pt.resistanceLevel != null) {
                        ScrubMetricChip(
                            dotColor = vprColor,
                            text = "VPR ${FtmsIndoorBikeParser.formatResistanceValue(pt.resistanceLevel)}"
                        )
                    }
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeightDp)
                .pointerInput(points, maxT, density) {
                    val leftPadPx = with(density) { leftPadDp.toPx() }
                    val rightPadPx = with(density) { rightPadDp.toPx() }
                    fun pick(x: Float) {
                        val plotW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)
                        val frac = ((x - leftPadPx) / plotW).coerceIn(0f, 1f)
                        val targetT = (frac * maxT).roundToInt()
                        scrubbedPoint = points.minByOrNull { abs(it.tSec - targetT) }
                    }
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(points, maxT, density) {
                    val leftPadPx = with(density) { leftPadDp.toPx() }
                    val rightPadPx = with(density) { rightPadDp.toPx() }
                    detectHorizontalDragGestures { change, _ ->
                        val plotW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)
                        val frac = ((change.position.x - leftPadPx) / plotW).coerceIn(0f, 1f)
                        val targetT = (frac * maxT).roundToInt()
                        scrubbedPoint = points.minByOrNull { abs(it.tSec - targetT) }
                    }
                }
        ) {
            val leftPad = leftPadDp.toPx()
            val rightPad = rightPadDp.toPx()
            val plotRight = size.width - rightPad
            val plotW = (plotRight - leftPad).coerceAtLeast(1f)
            val laneGapPx = laneGapDp.toPx()
            val headerHeightPx = 16.dp.toPx()
            val plotTopInsetPx = 4.dp.toPx()
            val plotBottomInsetPx = 4.dp.toPx()
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()), 0f)

            fun xOf(t: Int): Float = leftPad + (t.toFloat() / maxT.toFloat()).coerceIn(0f, 1f) * plotW

            val tickPaint = Paint().apply {
                color = labelColor
                textSize = 9.5.sp.toPx()
                isAntiAlias = true
                textAlign = Paint.Align.RIGHT
            }
            val laneTitlePaint = Paint().apply {
                color = titleColor
                textSize = 10.5.sp.toPx()
                isAntiAlias = true
                isFakeBoldText = true
                textAlign = Paint.Align.LEFT
            }
            val laneHintPaint = Paint().apply {
                color = labelColor
                textSize = 9.5.sp.toPx()
                isAntiAlias = true
                textAlign = Paint.Align.RIGHT
            }
            val xAxisPaint = Paint().apply {
                color = labelColor
                textSize = 10.sp.toPx()
                isAntiAlias = true
                textAlign = Paint.Align.CENTER
            }

            var cursorTopY = Float.MAX_VALUE
            var cursorBottomY = 0f
            val scrubDots = mutableListOf<Pair<Color, Offset>>()

            var laneTop = 0f
            activeLanes.forEachIndexed { idx, lane ->
                val laneH = laneHeightsDp[idx].toPx()
                val plotTop = laneTop + headerHeightPx + plotTopInsetPx
                val plotBottom = (laneTop + laneH - plotBottomInsetPx).coerceAtLeast(plotTop + 12f)
                val plotH = plotBottom - plotTop

                if (plotTop < cursorTopY) cursorTopY = plotTop
                if (plotBottom > cursorBottomY) cursorBottomY = plotBottom

                val (laneTitle, laneColor, laneHint, scale) = when (lane) {
                    RideProfileLaneType.POWER -> Quadruple(
                        "Power (W)",
                        powerColor,
                        "Sprint ≥ ${thresholdWatts} W",
                        powerScale
                    )
                    RideProfileLaneType.CADENCE -> Quadruple(
                        "Cadence (rpm)",
                        cadenceColor,
                        "Target ${TrainingConfig.AIRBIKE_TARGET_RPM} rpm",
                        cadenceScale
                    )
                    RideProfileLaneType.HEART_RATE -> Quadruple(
                        "Heart Rate (bpm)",
                        hrColor,
                        "${hrBounds.first}–${hrBounds.second} bpm",
                        hrScale
                    )
                    RideProfileLaneType.VPR -> Quadruple(
                        "VPR Level",
                        vprColor,
                        "1–${vprScale.ticks.last().roundToInt()}",
                        vprScale
                    )
                }

                // Inline lane header (dot + title on left, subtle reference hint on right)
                val headerBaselineY = laneTop + headerHeightPx - 3.dp.toPx()
                drawCircle(
                    color = laneColor,
                    radius = 3.5.dp.toPx(),
                    center = Offset(leftPad + 3.5.dp.toPx(), headerBaselineY - 3.5.dp.toPx())
                )
                drawContext.canvas.nativeCanvas.drawText(
                    laneTitle,
                    leftPad + 11.dp.toPx(),
                    headerBaselineY,
                    laneTitlePaint
                )
                drawContext.canvas.nativeCanvas.drawText(
                    laneHint,
                    plotRight,
                    headerBaselineY,
                    laneHintPaint
                )

                fun yFor(value: Double): Float {
                    val norm = ((value - scale.min) / scale.span).toFloat().coerceIn(0f, 1f)
                    return plotBottom - norm * plotH
                }

                // Subtle lane plot backdrop border at bottom
                drawRect(
                    color = gridColor.copy(alpha = 0.14f),
                    topLeft = Offset(leftPad, plotTop),
                    size = Size(plotW, plotH)
                )

                // Shaded sprint bands aligned across every lane
                sprints.forEach { sp ->
                    val x1 = xOf(sp.startSec)
                    val x2 = xOf(sp.endSec).coerceAtLeast(x1 + 2.dp.toPx())
                    drawRect(
                        color = sprintBandColor,
                        topLeft = Offset(x1, plotTop),
                        size = Size(x2 - x1, plotH)
                    )
                }

                // Horizontal gridlines + clean rounded Y-axis ticks
                scale.ticks.forEach { tick ->
                    val py = yFor(tick)
                    drawLine(
                        color = gridColor.copy(alpha = 0.7f),
                        start = Offset(leftPad, py),
                        end = Offset(plotRight, py),
                        strokeWidth = 0.8.dp.toPx()
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        tick.roundToInt().toString(),
                        leftPad - 6.dp.toPx(),
                        py + 3.dp.toPx(),
                        tickPaint
                    )
                }

                // Lane-specific reference line & series curve
                when (lane) {
                    RideProfileLaneType.POWER -> {
                        // Dashed sprint threshold line
                        val thY = yFor(thresholdWatts.toDouble())
                        drawLine(
                            color = ChartPalette.ReferenceLine.copy(alpha = 0.85f),
                            start = Offset(leftPad, thY),
                            end = Offset(plotRight, thY),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = dashEffect
                        )
                        if (sampled.size >= 2) {
                            val linePath = Path().apply {
                                moveTo(xOf(sampled.first().tSec), yFor(sampled.first().watts.toDouble()))
                                for (i in 1 until sampled.size) {
                                    lineTo(xOf(sampled[i].tSec), yFor(sampled[i].watts.toDouble()))
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(linePath)
                                lineTo(xOf(sampled.last().tSec), plotBottom)
                                lineTo(xOf(sampled.first().tSec), plotBottom)
                                close()
                            }
                            drawPath(fillPath, powerColor.copy(alpha = 0.18f))
                            drawPath(
                                path = linePath,
                                color = powerColor,
                                style = Stroke(
                                    width = 1.8.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                        scrubbedPoint?.let { pt ->
                            scrubDots += powerColor to Offset(xOf(pt.tSec), yFor(pt.watts.toDouble()))
                        }
                    }

                    RideProfileLaneType.CADENCE -> {
                        // Dashed 80 rpm target reference line
                        val targetY = yFor(TrainingConfig.AIRBIKE_TARGET_RPM.toDouble())
                        drawLine(
                            color = ChartPalette.SeriesEmerald.copy(alpha = 0.8f),
                            start = Offset(leftPad, targetY),
                            end = Offset(plotRight, targetY),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = dashEffect
                        )
                        val cadPts = sampled.filter { it.cadence != null }
                        if (cadPts.size >= 2) {
                            val cadPath = Path().apply {
                                moveTo(xOf(cadPts.first().tSec), yFor(cadPts.first().cadence!!.toDouble()))
                                for (i in 1 until cadPts.size) {
                                    lineTo(xOf(cadPts[i].tSec), yFor(cadPts[i].cadence!!.toDouble()))
                                }
                            }
                            drawPath(
                                path = cadPath,
                                color = cadenceColor,
                                style = Stroke(
                                    width = 1.8.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                        scrubbedPoint?.let { pt ->
                            pt.cadence?.let { c ->
                                scrubDots += cadenceColor to Offset(xOf(pt.tSec), yFor(c.toDouble()))
                            }
                        }
                    }

                    RideProfileLaneType.HEART_RATE -> {
                        val hrPts = sampled.filter { it.heartRate != null }
                        if (hrPts.size >= 2) {
                            val hrPath = Path().apply {
                                moveTo(xOf(hrPts.first().tSec), yFor(hrPts.first().heartRate!!.toDouble()))
                                for (i in 1 until hrPts.size) {
                                    lineTo(xOf(hrPts[i].tSec), yFor(hrPts[i].heartRate!!.toDouble()))
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(hrPath)
                                lineTo(xOf(hrPts.last().tSec), plotBottom)
                                lineTo(xOf(hrPts.first().tSec), plotBottom)
                                close()
                            }
                            drawPath(fillPath, hrColor.copy(alpha = 0.08f))
                            drawPath(
                                path = hrPath,
                                color = hrColor,
                                style = Stroke(
                                    width = 1.8.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                        scrubbedPoint?.let { pt ->
                            pt.heartRate?.let { hr ->
                                scrubDots += hrColor to Offset(xOf(pt.tSec), yFor(hr.toDouble()))
                            }
                        }
                    }

                    RideProfileLaneType.VPR -> {
                        if (vprSegments.isNotEmpty()) {
                            val first = vprSegments.first()
                            val firstX = xOf(first.tSec)
                            var prevY = yFor(first.resistanceLevel!!)
                            val stepPath = Path().apply {
                                moveTo(firstX, prevY)
                                for (i in 1 until vprSegments.size) {
                                    val cur = vprSegments[i]
                                    val cx = xOf(cur.tSec)
                                    val cy = yFor(cur.resistanceLevel!!)
                                    // Hold previous level until timestamp of change, then step vertically
                                    lineTo(cx, prevY)
                                    lineTo(cx, cy)
                                    prevY = cy
                                }
                                val endX = xOf(points.last().tSec)
                                if (endX > xOf(vprSegments.last().tSec)) {
                                    lineTo(endX, prevY)
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(stepPath)
                                lineTo(xOf(points.last().tSec), plotBottom)
                                lineTo(firstX, plotBottom)
                                close()
                            }
                            drawPath(fillPath, vprColor.copy(alpha = 0.14f))
                            drawPath(
                                path = stepPath,
                                color = vprColor,
                                style = Stroke(
                                    width = 2.dp.toPx(),
                                    cap = StrokeCap.Butt,
                                    join = StrokeJoin.Miter
                                )
                            )
                        }
                        scrubbedPoint?.let { pt ->
                            pt.resistanceLevel?.let { v ->
                                scrubDots += vprColor to Offset(xOf(pt.tSec), yFor(v))
                            }
                        }
                    }
                }

                laneTop += laneH + laneGapPx
            }

            // Shared bottom time X-axis markers
            val xAxisY = size.height - 6.dp.toPx()
            val xMarks = listOf(0, maxT / 3, (maxT * 2) / 3, maxT)
            xMarks.forEachIndexed { idx, sec ->
                xAxisPaint.textAlign = when (idx) {
                    0 -> Paint.Align.LEFT
                    xMarks.lastIndex -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                val labelX = when (idx) {
                    0 -> leftPad
                    xMarks.lastIndex -> plotRight
                    else -> xOf(sec)
                }
                drawContext.canvas.nativeCanvas.drawText(
                    Formatters.mmss(sec),
                    labelX,
                    xAxisY,
                    xAxisPaint
                )
            }

            // Unified synchronized vertical scrub cursor across every active lane
            scrubbedPoint?.let { pt ->
                val sx = xOf(pt.tSec)
                if (cursorBottomY > cursorTopY) {
                    drawLine(
                        color = onSurfaceColor.copy(alpha = 0.55f),
                        start = Offset(sx, cursorTopY),
                        end = Offset(sx, cursorBottomY),
                        strokeWidth = 1.25.dp.toPx()
                    )
                }
                scrubDots.forEach { (dotColor, center) ->
                    drawCircle(color = surfaceColor, radius = 5.dp.toPx(), center = center)
                    drawCircle(color = dotColor, radius = 3.5.dp.toPx(), center = center)
                }
            }
        }
    }
}

@Composable
private fun ScrubMetricChip(
    dotColor: Color,
    text: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(dotColor, RoundedCornerShape(3.5.dp))
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

/**
 * Scrubbable 1 Hz Lifting Heart Rate Curve + optional Exercise Timeline Overlay + Time-in-Zone Breakdown
 * for expanded workouts, Post-Workout Summary, and standalone BLE HR sessions.
 */
@Composable
fun WorkoutHrZonesSection(
    detail: com.traininghub.app.domain.model.WorkoutHrDetail,
    exerciseBands: List<com.traininghub.app.domain.model.WorkoutExerciseTimelineBand> = emptyList(),
    modifier: Modifier = Modifier
) {
    val bandPalette = remember {
        listOf(
            ChartPalette.SeriesBlue,
            ChartPalette.SeriesViolet,
            ChartPalette.SeriesTeal,
            ChartPalette.SeriesOrange,
            ChartPalette.SeriesEmerald,
            ChartPalette.SeriesGold
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (exerciseBands.isNotEmpty()) {
                    "Heart Rate + Exercise Overlay (1 Hz BLE)"
                } else {
                    "Heart Rate Curve (1 Hz BLE)"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = detail.deviceName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Compact recovery & peak metrics row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HrMetricPill("Avg", "${detail.avgHr} bpm", Modifier.weight(1f))
            HrMetricPill(
                "Peak",
                "${detail.maxHr} @ ${Formatters.mmss(detail.peakAtSec)}",
                Modifier.weight(1.25f)
            )
            detail.recoveryFloorBpm?.let { floor ->
                HrMetricPill("Floor", "$floor bpm", Modifier.weight(1f))
            }
            detail.postPeakDrop1MinBpm?.let { drop ->
                HrMetricPill("1m Drop", "-$drop bpm", Modifier.weight(1f))
            }
        }

        WorkoutHrProfileChart(
            detail = detail,
            exerciseBands = exerciseBands,
            bandPalette = bandPalette
        )

        // Per-exercise HR breakdown when exercise timeline bands are available
        if (exerciseBands.isNotEmpty()) {
            Text(
                text = "Heart Rate by Exercise",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                exerciseBands.forEachIndexed { idx, band ->
                    val bandColor = bandPalette[idx % bandPalette.size]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .background(bandColor.copy(alpha = 0.22f), RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = bandColor
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = band.exerciseTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${band.setMarkers.size} sets",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        val hrLabel = when {
                            band.avgHr != null && band.maxHr != null -> "Avg ${band.avgHr} / Pk ${band.maxHr}"
                            band.avgHr != null -> "Avg ${band.avgHr} bpm"
                            else -> "—"
                        }
                        Text(
                            text = hrLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ChartPalette.SeriesRose
                        )
                    }
                }
            }
        }

        // Stacked 5-zone proportion bar
        Text(
            text = "Time in HR Zones (Max HR ${detail.maxHrConfigBpm} bpm)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val totalSec = detail.zones.sumOf { it.seconds }.coerceAtLeast(1)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp)),
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            detail.zones.forEach { z ->
                if (z.seconds > 0) {
                    val weight = (z.seconds.toFloat() / totalSec.toFloat()).coerceAtLeast(0.02f)
                    Box(
                        modifier = Modifier
                            .weight(weight)
                            .height(10.dp)
                            .background(ChartPalette.hrZoneColor(z.zone), RoundedCornerShape(3.dp))
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            detail.zones.forEach { z ->
                val rangeText = if (z.maxBpm != null) {
                    if (z.minBpm == 0) "<${z.maxBpm + 1}" else "${z.minBpm}–${z.maxBpm}"
                } else {
                    "${z.minBpm}+"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(ChartPalette.hrZoneColor(z.zone), RoundedCornerShape(2.dp))
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Z${z.zone} ${z.label} ($rangeText)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = Formatters.mmss(z.seconds),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${z.percent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(34.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HrMetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
fun WorkoutHrProfileChart(
    detail: com.traininghub.app.domain.model.WorkoutHrDetail,
    exerciseBands: List<com.traininghub.app.domain.model.WorkoutExerciseTimelineBand> = emptyList(),
    bandPalette: List<Color> = listOf(
        ChartPalette.SeriesBlue,
        ChartPalette.SeriesViolet,
        ChartPalette.SeriesTeal,
        ChartPalette.SeriesOrange,
        ChartPalette.SeriesEmerald,
        ChartPalette.SeriesGold
    ),
    chartHeight: Dp = 195.dp,
    modifier: Modifier = Modifier
) {
    val points = detail.points
    if (points.isEmpty()) return

    var scrubbedPoint by remember(detail.sessionId, points.size) {
        mutableStateOf<com.traininghub.app.domain.model.HrStreamPoint?>(null)
    }
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val surfaceColor = MaterialTheme.colorScheme.surface

    val maxT = max(1, points.last().tSec)
    val minHrRaw = points.minOf { it.bpm }
    val maxHrRaw = points.maxOf { it.bpm }
    val yMin = ((minHrRaw - 10) / 10 * 10).coerceAtLeast(40)
    val yMax = max(yMin + 30, ((maxHrRaw + 14) / 10) * 10)

    Column(modifier = modifier.fillMaxWidth()) {
        scrubbedPoint?.let { pt ->
            val zone = com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
                .hrZoneForBpm(pt.bpm, detail.maxHrConfigBpm)
            val zoneLabel = com.traininghub.app.domain.analytics.TrainingAnalyticsEngine.hrZoneLabel(zone)
            val activeBand = exerciseBands.firstOrNull { pt.tSec in it.startSec..it.endSec }
            val nearestMarker = activeBand?.setMarkers
                ?.minByOrNull { abs(it.tSec - pt.tSec) }
                ?.takeIf { abs(it.tSec - pt.tSec) <= 20 }
            val exPart = activeBand?.let { b ->
                val setStr = nearestMarker?.let { " (${it.setLabel})" }.orEmpty()
                " · ${b.exerciseTitle}$setStr"
            }.orEmpty()

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(ChartPalette.hrZoneColor(zone), RoundedCornerShape(4.dp))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${Formatters.mmss(pt.tSec)} · ${pt.bpm} bpm · Z$zone $zoneLabel$exPart",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .pointerInput(detail.sessionId, points.size) {
                    fun pick(x: Float) {
                        val leftPad = 78f
                        val rightPad = 18f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val frac = ((x - leftPad) / plotW).coerceIn(0f, 1f)
                        val targetT = (frac * maxT).roundToInt()
                        scrubbedPoint = points.minByOrNull { abs(it.tSec - targetT) }
                    }
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(detail.sessionId, points.size) {
                    detectHorizontalDragGestures { change, _ ->
                        val leftPad = 78f
                        val rightPad = 18f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val frac = ((change.position.x - leftPad) / plotW).coerceIn(0f, 1f)
                        val targetT = (frac * maxT).roundToInt()
                        scrubbedPoint = points.minByOrNull { abs(it.tSec - targetT) }
                    }
                }
        ) {
            val leftPad = 78f
            val rightPad = 18f
            val topPad = if (exerciseBands.isNotEmpty()) 30f else 16f
            val bottomPad = 46f
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            fun xOf(t: Int): Float = leftPad + (t.toFloat() / maxT.toFloat()) * plotW
            fun yOf(bpm: Int): Float =
                topPad + (1f - ((bpm - yMin).toFloat() / (yMax - yMin).toFloat()).coerceIn(0f, 1f)) * plotH

            val textPaint = Paint().apply {
                color = labelColor
                textSize = 24f
                isAntiAlias = true
            }

            // Shaded vertical exercise overlay bands behind the HR curve
            if (exerciseBands.isNotEmpty()) {
                val bandNumPaint = Paint().apply {
                    textSize = 22f
                    isAntiAlias = true
                    isFakeBoldText = true
                    textAlign = Paint.Align.CENTER
                }
                exerciseBands.forEachIndexed { idx, band ->
                    val bandColor = bandPalette[idx % bandPalette.size]
                    val x1 = xOf(band.startSec)
                    val x2 = xOf(band.endSec).coerceAtLeast(x1 + 6f)
                    drawRoundRect(
                        color = bandColor.copy(alpha = 0.13f),
                        topLeft = Offset(x1, topPad),
                        size = Size(x2 - x1, plotH),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    // Top cap bar & index number for each exercise block
                    drawLine(
                        color = bandColor.copy(alpha = 0.75f),
                        start = Offset(x1, topPad),
                        end = Offset(x2, topPad),
                        strokeWidth = 4f
                    )
                    bandNumPaint.color = bandColor.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        "${idx + 1}",
                        (x1 + x2) / 2f,
                        topPad - 7f,
                        bandNumPaint
                    )
                }
            }

            // Horizontal gridlines
            for (i in 0..3) {
                val frac = i / 3f
                val bpmVal = (yMin + (yMax - yMin) * frac).roundToInt()
                val py = topPad + (1f - frac) * plotH
                drawLine(gridColor, Offset(leftPad, py), Offset(size.width - rightPad, py), strokeWidth = 1.5f)
                textPaint.textAlign = Paint.Align.RIGHT
                drawContext.canvas.nativeCanvas.drawText("$bpmVal", leftPad - 10f, py + 8f, textPaint)
            }

            // Average HR dashed line
            val avgY = yOf(detail.avgHr)
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            drawLine(
                color = ChartPalette.ReferenceLine,
                start = Offset(leftPad, avgY),
                end = Offset(size.width - rightPad, avgY),
                strokeWidth = 2f,
                pathEffect = dash
            )

            // X-axis time ticks
            textPaint.textAlign = Paint.Align.CENTER
            val xMarks = listOf(0, maxT / 3, (maxT * 2) / 3, maxT)
            xMarks.forEach { sec ->
                drawContext.canvas.nativeCanvas.drawText(
                    Formatters.mmss(sec),
                    xOf(sec),
                    size.height - 10f,
                    textPaint
                )
            }

            // Downsample gracefully if long session (> 450 samples)
            val stride = max(1, points.size / 450)
            val sampled = points.filterIndexed { i, _ -> i % stride == 0 || i == points.lastIndex }

            if (sampled.size >= 2) {
                val linePath = Path().apply {
                    moveTo(xOf(sampled.first().tSec), yOf(sampled.first().bpm))
                    for (i in 1 until sampled.size) {
                        lineTo(xOf(sampled[i].tSec), yOf(sampled[i].bpm))
                    }
                }
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(xOf(sampled.last().tSec), topPad + plotH)
                    lineTo(xOf(sampled.first().tSec), topPad + plotH)
                    close()
                }
                drawPath(fillPath, ChartPalette.SeriesRose.copy(alpha = 0.14f))
                drawPath(
                    path = linePath,
                    color = ChartPalette.SeriesRose,
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            } else {
                val p = sampled.first()
                drawCircle(ChartPalette.SeriesRose, 6f, Offset(xOf(p.tSec), yOf(p.bpm)))
            }

            // Set completion markers directly on the HR line
            exerciseBands.forEachIndexed { idx, band ->
                val markerColor = bandPalette[idx % bandPalette.size]
                band.setMarkers.forEach { m ->
                    val mx = xOf(m.tSec)
                    val my = yOf(m.bpmAtSet ?: detail.avgHr)
                    drawCircle(color = surfaceColor, radius = 6.5f, center = Offset(mx, my))
                    drawCircle(color = markerColor, radius = 4.5f, center = Offset(mx, my))
                }
            }

            // Highlight peak point
            drawCircle(
                color = ChartPalette.SeriesRose,
                radius = 5.5f,
                center = Offset(xOf(detail.peakAtSec), yOf(detail.maxHr))
            )

            // Scrubber cursor
            scrubbedPoint?.let { pt ->
                val sx = xOf(pt.tSec)
                drawLine(
                    color = ChartPalette.SeriesRose,
                    start = Offset(sx, topPad),
                    end = Offset(sx, topPad + plotH),
                    strokeWidth = 2.5f
                )
                drawCircle(ChartPalette.SeriesRose, 8f, Offset(sx, yOf(pt.bpm)))
            }
        }
    }
}
