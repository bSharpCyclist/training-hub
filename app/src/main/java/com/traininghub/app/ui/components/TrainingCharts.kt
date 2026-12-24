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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

/**
 * Interactive second-by-second Air-Bike Ride Profile Chart:
 * Shaded sprint windows, Power (W) line, and optional Cadence (rpm) / HR (bpm) overlays.
 */
@Composable
fun RideStreamProfileChart(
    points: List<RideStreamPoint>,
    sprints: List<SprintDetail>,
    thresholdWatts: Int,
    showCadence: Boolean,
    showHeartRate: Boolean,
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
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()

    val maxT = max(1, points.last().tSec)
    val maxW = max(250, (points.maxOf { it.watts } * 1.12).roundToInt())
    val maxRpm = max(100, (points.mapNotNull { it.cadence }.maxOrNull() ?: 95) + 10)
    val maxHr = max(190, (points.mapNotNull { it.heartRate }.maxOrNull() ?: 180) + 10)

    Column(modifier = modifier.fillMaxWidth()) {
        scrubbedPoint?.let { pt ->
            val min = pt.tSec / 60
            val sec = pt.tSec % 60
            val hrStr = pt.heartRate?.let { " · $it bpm" } ?: ""
            val rpmStr = pt.cadence?.let { " · $it rpm" } ?: ""
            val tag = if (pt.isSprint) " [SPRINT]" else ""
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            ) {
                Text(
                    text = "${"%d:%02d".format(min, sec)} — ${pt.watts} W$rpmStr$hrStr$tag",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .pointerInput(points) {
                    fun pick(x: Float) {
                        val leftPad = 86f
                        val rightPad = 18f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val frac = ((x - leftPad) / plotW).coerceIn(0f, 1f)
                        val targetT = (frac * maxT).roundToInt()
                        scrubbedPoint = points.minByOrNull { abs(it.tSec - targetT) }
                    }
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(points) {
                    detectHorizontalDragGestures { change, _ ->
                        val leftPad = 86f
                        val rightPad = 18f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val frac = ((change.position.x - leftPad) / plotW).coerceIn(0f, 1f)
                        val targetT = (frac * maxT).roundToInt()
                        scrubbedPoint = points.minByOrNull { abs(it.tSec - targetT) }
                    }
                }
        ) {
            val leftPad = 86f
            val rightPad = 18f
            val topPad = 18f
            val bottomPad = 52f
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            fun xOf(t: Int): Float = leftPad + (t.toFloat() / maxT.toFloat()) * plotW
            fun yWatts(w: Int): Float = topPad + (1f - (w.toFloat() / maxW.toFloat()).coerceIn(0f, 1f)) * plotH
            fun yRpm(rpm: Int): Float = topPad + (1f - (rpm.toFloat() / maxRpm.toFloat()).coerceIn(0f, 1f)) * plotH
            fun yHr(hr: Int): Float = topPad + (1f - (hr.toFloat() / maxHr.toFloat()).coerceIn(0f, 1f)) * plotH

            // Shaded sprint windows
            sprints.forEach { sp ->
                val x1 = xOf(sp.startSec)
                val x2 = xOf(sp.endSec).coerceAtLeast(x1 + 4f)
                drawRect(
                    color = ChartPalette.SprintShade,
                    topLeft = Offset(x1, topPad),
                    size = Size(x2 - x1, plotH)
                )
            }

            val textPaint = Paint().apply {
                color = labelColor
                textSize = 26f
                isAntiAlias = true
            }

            // Gridlines for watts
            for (i in 0..3) {
                val frac = i / 3f
                val wVal = (maxW * frac).roundToInt()
                val py = topPad + (1f - frac) * plotH
                drawLine(gridColor, Offset(leftPad, py), Offset(size.width - rightPad, py), strokeWidth = 1.5f)
                textPaint.textAlign = Paint.Align.RIGHT
                drawContext.canvas.nativeCanvas.drawText("${wVal}W", leftPad - 10f, py + 8f, textPaint)
            }

            // Threshold dashed line
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            val thY = yWatts(thresholdWatts)
            drawLine(
                color = ChartPalette.ReferenceLine,
                start = Offset(leftPad, thY),
                end = Offset(size.width - rightPad, thY),
                strokeWidth = 2f,
                pathEffect = dash
            )

            // X-axis minute markers
            textPaint.textAlign = Paint.Align.CENTER
            val xMarks = listOf(0, maxT / 3, (maxT * 2) / 3, maxT)
            xMarks.forEach { sec ->
                drawContext.canvas.nativeCanvas.drawText(
                    "%d:%02d".format(sec / 60, sec % 60),
                    xOf(sec),
                    size.height - 12f,
                    textPaint
                )
            }

            // Downsample slightly only if stream has > 600 points for buttery drawing
            val stride = max(1, points.size / 450)
            val sampled = points.filterIndexed { i, _ -> i % stride == 0 || i == points.lastIndex }

            // Power line
            val wattsPath = Path().apply {
                moveTo(xOf(sampled.first().tSec), yWatts(sampled.first().watts))
                for (i in 1 until sampled.size) {
                    lineTo(xOf(sampled[i].tSec), yWatts(sampled[i].watts))
                }
            }
            drawPath(wattsPath, ChartPalette.SeriesOrange, style = Stroke(width = 3.5f))

            if (showCadence) {
                val cadPts = sampled.filter { it.cadence != null }
                if (cadPts.size >= 2) {
                    val cadPath = Path().apply {
                        moveTo(xOf(cadPts.first().tSec), yRpm(cadPts.first().cadence!!))
                        for (i in 1 until cadPts.size) {
                            lineTo(xOf(cadPts[i].tSec), yRpm(cadPts[i].cadence!!))
                        }
                    }
                    drawPath(cadPath, ChartPalette.SeriesBlue, style = Stroke(width = 3f))
                }
            }

            if (showHeartRate) {
                val hrPts = sampled.filter { it.heartRate != null }
                if (hrPts.size >= 2) {
                    val hrPath = Path().apply {
                        moveTo(xOf(hrPts.first().tSec), yHr(hrPts.first().heartRate!!))
                        for (i in 1 until hrPts.size) {
                            lineTo(xOf(hrPts[i].tSec), yHr(hrPts[i].heartRate!!))
                        }
                    }
                    drawPath(hrPath, ChartPalette.SeriesRose, style = Stroke(width = 3f))
                }
            }

            // Scrubber cursor
            scrubbedPoint?.let { pt ->
                val sx = xOf(pt.tSec)
                drawLine(
                    color = ChartPalette.SeriesBlue,
                    start = Offset(sx, topPad),
                    end = Offset(sx, topPad + plotH),
                    strokeWidth = 2.5f
                )
                drawCircle(ChartPalette.SeriesOrange, 8f, Offset(sx, yWatts(pt.watts)))
            }
        }
    }
}
