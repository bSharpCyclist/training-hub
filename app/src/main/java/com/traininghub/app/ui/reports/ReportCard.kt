package com.traininghub.app.ui.reports

import android.graphics.Paint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.traininghub.app.data.reporting.ReportChartSpec
import com.traininghub.app.data.reporting.ReportHydrator
import com.traininghub.app.data.reporting.ReportSpec
import com.traininghub.app.ui.components.ChartLegend
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.theme.ChartPalette
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private val ReportSeriesColors = ChartPalette.MainLiftColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportCard(
    report: ReportSpec,
    modifier: Modifier = Modifier,
    lastRunAtMs: Long? = null,
    isSaved: Boolean = false,
    isSavedLibraryMode: Boolean = false,
    isDashboardMode: Boolean = false,
    isPinnedToDashboard: Boolean = false,
    tableInitiallyCollapsed: Boolean = false,
    isRefreshing: Boolean = false,
    onSave: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onTogglePin: (() -> Unit)? = null,
    onMovePinnedUp: (() -> Unit)? = null,
    onMovePinnedDown: (() -> Unit)? = null,
    onShareGraphic: () -> Unit,
    onCopySummary: () -> Unit,
    onRefineInCoach: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val hasChart = report.chart?.let {
        it.type.lowercase() != "none" && it.xCategories.isNotEmpty() && it.series.isNotEmpty()
    } == true
    var showSql by remember(report.sql) { mutableStateOf(false) }
    var showTable by remember(report.sql, tableInitiallyCollapsed, hasChart) {
        mutableStateOf(!(tableInitiallyCollapsed && hasChart))
    }
    var showAllRows by remember(report.table) { mutableStateOf(false) }
    var copiedRecently by remember(report.title, report.generatedAtMs) { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1800)
            copiedRecently = false
        }
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Top badge + optional saved/pinned actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = when {
                            isDashboardMode -> "PINNED REPORT"
                            isSavedLibraryMode -> "SAVED REPORT"
                            else -> "REPORT"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = lastRunAtMs?.let { "Updated ${Formatters.syncTimestamp(it)}" }
                        ?: "${report.rowCount} rows",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isDashboardMode && onMovePinnedUp != null) {
                    IconButton(onClick = onMovePinnedUp, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Default.KeyboardArrowUp,
                            contentDescription = "Move report up",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isDashboardMode && onMovePinnedDown != null) {
                    IconButton(onClick = onMovePinnedDown, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "Move report down",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isSavedLibraryMode && onRename != null) {
                    IconButton(onClick = onRename, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "Rename report",
                            modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isSavedLibraryMode && onDelete != null) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete report",
                            modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = report.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (!report.subtitle.isNullOrBlank()) {
                Text(
                    text = report.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // KPI grid (2 per row)
            if (report.kpis.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                val kpiRows = report.kpis.take(4).chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    kpiRows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { kpi ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                        Text(
                                            text = kpi.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = kpi.value.ifBlank { "—" },
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        kpi.detail?.takeIf { it.isNotBlank() }?.let { d ->
                                            Text(
                                                text = d,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Chart
            val chart = report.chart?.takeIf {
                it.type.lowercase() != "none" && it.xCategories.isNotEmpty() && it.series.isNotEmpty()
            }
            if (chart != null) {
                Spacer(Modifier.height(12.dp))
                if (chart.series.size > 1) {
                    ChartLegend(
                        items = chart.series.mapIndexed { idx, s ->
                            s.name to ReportSeriesColors[idx % ReportSeriesColors.size]
                        },
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                if (chart.type.equals("line", ignoreCase = true)) {
                    ReportLineChart(chart = chart)
                } else {
                    ReportBarChart(chart = chart)
                }
            }

            // Table (optionally collapsible when a chart is present, and truncated after 8 rows)
            val table = report.table?.takeIf { it.columns.isNotEmpty() && it.rows.isNotEmpty() }
            if (table != null) {
                val displayColumns = remember(table.columns) {
                    table.columns.map { ReportHydrator.formatColumnHeader(it) }
                }
                val colWidths = remember(displayColumns, table.rows, table.numericColumnIndices) {
                    ReportHydrator.computeColumnWidthsDp(
                        columns = displayColumns,
                        rows = table.rows,
                        numericColumnIndices = table.numericColumnIndices
                    )
                }
                val visibleRows = if (showAllRows) table.rows else table.rows.take(8)

                Spacer(Modifier.height(if (tableInitiallyCollapsed && hasChart) 8.dp else 12.dp))
                if (tableInitiallyCollapsed && hasChart) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showTable = !showTable }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showTable) "Hide data table" else "Show data table (${table.rows.size} rows)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = if (showTable) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = showTable) {
                    Column {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    displayColumns.forEachIndexed { idx, header ->
                                        val isNum = idx in table.numericColumnIndices
                                        val colW = colWidths.getOrElse(idx) { 96 }.dp
                                        Text(
                                            text = header,
                                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp),
                                            fontWeight = FontWeight.Bold,
                                            textAlign = if (isNum) TextAlign.End else TextAlign.Start,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .width(colW)
                                                .padding(horizontal = 6.dp)
                                        )
                                    }
                                }
                                visibleRows.forEach { row ->
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    Row(
                                        modifier = Modifier.padding(vertical = 5.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        displayColumns.indices.forEach { idx ->
                                            val isNum = idx in table.numericColumnIndices
                                            val colW = colWidths.getOrElse(idx) { 96 }.dp
                                            Text(
                                                text = row.getOrElse(idx) { "" },
                                                style = MaterialTheme.typography.bodySmall,
                                                textAlign = if (isNum) TextAlign.End else TextAlign.Start,
                                                maxLines = if (isNum) 1 else 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .width(colW)
                                                    .padding(horizontal = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (table.rows.size > 8) {
                            TextButton(
                                onClick = { showAllRows = !showAllRows },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = if (showAllRows) "Show fewer rows" else "Show all ${table.rows.size} rows",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }

            if (report.truncated) {
                Text(
                    text = "Showing first ${report.table?.rows?.size ?: 200} rows (query truncated).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            // Collapsible SQL transparency drawer
            if (!report.sql.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showSql = !showSql }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (showSql) "Hide SQL" else "View SQL",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = if (showSql) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(visible = showSql) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                    ) {
                        Text(
                            text = report.sql,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // Action row
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if ((isSavedLibraryMode || isDashboardMode) && onRefresh != null) {
                    OutlinedButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(5.dp))
                        Text("Refresh", style = MaterialTheme.typography.labelMedium)
                    }
                } else if (!isSavedLibraryMode && !isDashboardMode && onSave != null) {
                    OutlinedButton(
                        onClick = onSave,
                        enabled = !isSaved,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = if (isSaved) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (isSaved) "Saved" else "Save",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                if (isSavedLibraryMode && onTogglePin != null) {
                    OutlinedButton(
                        onClick = onTogglePin,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (isPinnedToDashboard) "Pinned" else "Pin to Dashboard",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                } else if (isDashboardMode && onTogglePin != null) {
                    OutlinedButton(
                        onClick = onTogglePin,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Unpin", style = MaterialTheme.typography.labelMedium)
                    }
                }

                OutlinedButton(
                    onClick = onShareGraphic,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Share Graphic", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        onCopySummary()
                        copiedRecently = true
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = if (copiedRecently) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (copiedRecently) "Copied" else "Copy",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                if (isSavedLibraryMode && onRefineInCoach != null) {
                    OutlinedButton(
                        onClick = onRefineInCoach,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Refine in Coach", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportBarChart(
    chart: ReportChartSpec,
    chartHeight: Dp = 205.dp
) {
    var selectedIdx by remember(chart) { mutableStateOf<Int?>(null) }
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val refColor = MaterialTheme.colorScheme.primary

    val isStacked = chart.type.equals("stacked_bar", ignoreCase = true)
    val nCats = chart.xCategories.size
    val nSeries = chart.series.size

    val rawMin: Double
    val rawMax: Double
    if (isStacked) {
        val totals = (0 until nCats).map { i ->
            chart.series.sumOf { s -> max(0.0, s.values.getOrNull(i) ?: 0.0) }
        }
        rawMin = 0.0
        rawMax = max(1.0, (totals.maxOrNull() ?: 1.0) * 1.14)
    } else {
        val allVals = chart.series.flatMap { it.values.filterNotNull() } + listOfNotNull(chart.referenceValue)
        rawMin = min(0.0, allVals.minOrNull() ?: 0.0)
        rawMax = max(1.0, (allVals.maxOrNull() ?: 1.0) * 1.14)
    }
    val span = (rawMax - rawMin).coerceAtLeast(1e-6)

    Column(modifier = Modifier.fillMaxWidth()) {
        selectedIdx?.let { idx ->
            chart.xCategories.getOrNull(idx)?.let { xCat ->
                val detail = chart.series.joinToString(" · ") { s ->
                    val v = s.values.getOrNull(idx)
                    val formatted = if (v == null) "—" else ReportHydrator.formatMetric(v, chart.yUnit)
                    if (nSeries > 1) "${s.name}: $formatted" else formatted
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    Text(
                        text = "$xCat  ·  $detail",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .pointerInput(chart) {
                    detectTapGestures { offset ->
                        val leftPad = 86f
                        val rightPad = if (chart.referenceValue != null) 76f else 14f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val idx = (((offset.x - leftPad) / plotW) * nCats).toInt()
                            .coerceIn(0, (nCats - 1).coerceAtLeast(0))
                        selectedIdx = idx
                    }
                }
        ) {
            val leftPad = 86f
            val rightPad = if (chart.referenceValue != null) 76f else 14f
            val topPad = 18f
            val bottomPad = 50f
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            fun yOf(v: Double): Float = topPad + (1f - ((v - rawMin) / span).toFloat()) * plotH

            val textPaint = Paint().apply {
                color = labelColor
                textSize = 26f
                isAntiAlias = true
            }

            for (i in 0..3) {
                val frac = i / 3.0
                val yVal = rawMin + span * frac
                val py = topPad + (1f - frac.toFloat()) * plotH
                drawLine(gridColor, Offset(leftPad, py), Offset(size.width - rightPad, py), strokeWidth = 1.5f)
                textPaint.textAlign = Paint.Align.RIGHT
                drawContext.canvas.nativeCanvas.drawText(
                    ReportHydrator.formatCompactAxisValue(yVal, chart.yUnit),
                    leftPad - 10f,
                    py + 8f,
                    textPaint
                )
            }

            chart.referenceValue?.let { rv ->
                val ry = yOf(rv).coerceIn(topPad, topPad + plotH)
                drawLine(
                    color = refColor,
                    start = Offset(leftPad, ry),
                    end = Offset(size.width - rightPad, ry),
                    strokeWidth = 2.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f)
                )
                textPaint.textAlign = Paint.Align.LEFT
                drawContext.canvas.nativeCanvas.drawText(
                    chart.referenceLabel ?: ReportHydrator.formatCompactAxisValue(rv, chart.yUnit),
                    size.width - rightPad + 6f,
                    ry + 8f,
                    textPaint
                )
            }

            val stepW = plotW / max(1, nCats)
            val groupW = (stepW * 0.72f).coerceAtLeast(4f)
            val labelStep = max(1, ceil(nCats / 5.0).toInt())
            val zeroY = yOf(0.0).coerceIn(topPad, topPad + plotH)

            for (i in 0 until nCats) {
                val gx = leftPad + i * stepW + (stepW - groupW) / 2f
                if (selectedIdx == i) {
                    drawRect(
                        color = gridColor.copy(alpha = 0.45f),
                        topLeft = Offset(leftPad + i * stepW, topPad),
                        size = Size(stepW, plotH)
                    )
                }

                when {
                    isStacked -> {
                        var acc = 0.0
                        chart.series.forEachIndexed { sIdx, s ->
                            val v = max(0.0, s.values.getOrNull(i) ?: 0.0)
                            if (v > 0.0) {
                                val yb = yOf(acc)
                                val yt = yOf(acc + v)
                                drawRoundRect(
                                    color = ReportSeriesColors[sIdx % ReportSeriesColors.size],
                                    topLeft = Offset(gx, yt),
                                    size = Size(groupW, (yb - yt).coerceAtLeast(2f)),
                                    cornerRadius = CornerRadius(4f, 4f)
                                )
                                acc += v
                            }
                        }
                    }
                    nSeries > 1 -> {
                        val subGap = 3f
                        val subW = ((groupW - subGap * (nSeries - 1)) / nSeries).coerceAtLeast(3f)
                        chart.series.forEachIndexed { sIdx, s ->
                            val v = s.values.getOrNull(i) ?: return@forEachIndexed
                            val vy = yOf(v)
                            val bx = gx + sIdx * (subW + subGap)
                            drawRoundRect(
                                color = ReportSeriesColors[sIdx % ReportSeriesColors.size],
                                topLeft = Offset(bx, min(vy, zeroY)),
                                size = Size(subW, max(2f, kotlin.math.abs(vy - zeroY))),
                                cornerRadius = CornerRadius(3f, 3f)
                            )
                        }
                    }
                    else -> {
                        val v = chart.series.firstOrNull()?.values?.getOrNull(i) ?: 0.0
                        val vy = yOf(v)
                        drawRoundRect(
                            color = ReportSeriesColors[0],
                            topLeft = Offset(gx, min(vy, zeroY)),
                            size = Size(groupW, max(2f, kotlin.math.abs(vy - zeroY))),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                }

                if ((nCats - 1 - i) % labelStep == 0) {
                    textPaint.textAlign = Paint.Align.CENTER
                    drawContext.canvas.nativeCanvas.drawText(
                        shortChartLabel(chart.xCategories[i]),
                        gx + groupW / 2f,
                        size.height - 12f,
                        textPaint
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportLineChart(
    chart: ReportChartSpec,
    chartHeight: Dp = 205.dp
) {
    var selectedIdx by remember(chart) { mutableStateOf<Int?>(null) }
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val refColor = MaterialTheme.colorScheme.primary

    val nCats = chart.xCategories.size
    val allVals = chart.series.flatMap { it.values.filterNotNull() } + listOfNotNull(chart.referenceValue)
    val mn = allVals.minOrNull() ?: 0.0
    val mx = allVals.maxOrNull() ?: 1.0
    val pad = ((mx - mn) * 0.14).let { if (it <= 0.0) max(1.0, mx * 0.1) else it }
    val yMin = if (mn >= 0.0 && mn - pad < 0.0) 0.0 else mn - pad
    val yMax = mx + pad
    val span = (yMax - yMin).coerceAtLeast(1e-6)

    Column(modifier = Modifier.fillMaxWidth()) {
        selectedIdx?.let { idx ->
            chart.xCategories.getOrNull(idx)?.let { xCat ->
                val detail = chart.series.joinToString(" · ") { s ->
                    val v = s.values.getOrNull(idx)
                    val formatted = if (v == null) "—" else ReportHydrator.formatMetric(v, chart.yUnit)
                    if (chart.series.size > 1) "${s.name}: $formatted" else formatted
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    Text(
                        text = "$xCat  ·  $detail",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .pointerInput(chart) {
                    fun pick(x: Float) {
                        val leftPad = 86f
                        val rightPad = if (chart.referenceValue != null) 76f else 20f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val frac = ((x - leftPad) / plotW).coerceIn(0f, 1f)
                        selectedIdx = (frac * (nCats - 1).coerceAtLeast(0)).toInt()
                            .coerceIn(0, (nCats - 1).coerceAtLeast(0))
                    }
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(chart) {
                    detectHorizontalDragGestures { change, _ ->
                        val leftPad = 86f
                        val rightPad = if (chart.referenceValue != null) 76f else 20f
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val frac = ((change.position.x - leftPad) / plotW).coerceIn(0f, 1f)
                        selectedIdx = (frac * (nCats - 1).coerceAtLeast(0)).toInt()
                            .coerceIn(0, (nCats - 1).coerceAtLeast(0))
                    }
                }
        ) {
            val leftPad = 86f
            val rightPad = if (chart.referenceValue != null) 76f else 20f
            val topPad = 18f
            val bottomPad = 50f
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            fun xOf(i: Int): Float = if (nCats <= 1) leftPad + plotW / 2f else leftPad + (i.toFloat() / (nCats - 1)) * plotW
            fun yOf(v: Double): Float = topPad + (1f - ((v - yMin) / span).toFloat()) * plotH

            val textPaint = Paint().apply {
                color = labelColor
                textSize = 26f
                isAntiAlias = true
            }

            for (i in 0..3) {
                val frac = i / 3.0
                val yVal = yMin + span * frac
                val py = topPad + (1f - frac.toFloat()) * plotH
                drawLine(gridColor, Offset(leftPad, py), Offset(size.width - rightPad, py), strokeWidth = 1.5f)
                textPaint.textAlign = Paint.Align.RIGHT
                drawContext.canvas.nativeCanvas.drawText(
                    ReportHydrator.formatCompactAxisValue(yVal, chart.yUnit),
                    leftPad - 10f,
                    py + 8f,
                    textPaint
                )
            }

            chart.referenceValue?.let { rv ->
                val ry = yOf(rv).coerceIn(topPad, topPad + plotH)
                drawLine(
                    color = refColor,
                    start = Offset(leftPad, ry),
                    end = Offset(size.width - rightPad, ry),
                    strokeWidth = 2.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f)
                )
                textPaint.textAlign = Paint.Align.LEFT
                drawContext.canvas.nativeCanvas.drawText(
                    chart.referenceLabel ?: ReportHydrator.formatCompactAxisValue(rv, chart.yUnit),
                    size.width - rightPad + 6f,
                    ry + 8f,
                    textPaint
                )
            }

            selectedIdx?.let { idx ->
                val sx = xOf(idx)
                drawLine(
                    color = gridColor,
                    start = Offset(sx, topPad),
                    end = Offset(sx, topPad + plotH),
                    strokeWidth = 2f
                )
            }

            chart.series.forEachIndexed { sIdx, s ->
                val color = ReportSeriesColors[sIdx % ReportSeriesColors.size]
                val path = Path()
                var started = false
                for (i in 0 until nCats) {
                    val v = s.values.getOrNull(i) ?: continue
                    val px = xOf(i)
                    val py = yOf(v)
                    if (!started) {
                        path.moveTo(px, py)
                        started = true
                    } else {
                        path.lineTo(px, py)
                    }
                }
                if (started) {
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                for (i in 0 until nCats) {
                    val v = s.values.getOrNull(i) ?: continue
                    drawCircle(
                        color = color,
                        radius = if (selectedIdx == i) 8f else 5f,
                        center = Offset(xOf(i), yOf(v))
                    )
                }
            }

            val labelStep = max(1, ceil(nCats / 5.0).toInt())
            textPaint.textAlign = Paint.Align.CENTER
            for (i in 0 until nCats) {
                if ((nCats - 1 - i) % labelStep == 0) {
                    drawContext.canvas.nativeCanvas.drawText(
                        shortChartLabel(chart.xCategories[i]),
                        xOf(i),
                        size.height - 12f,
                        textPaint
                    )
                }
            }
        }
    }
}

private fun shortChartLabel(raw: String): String {
    val clean = raw.trim()
    return when {
        Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(clean) -> clean.substring(5)
        Regex("^\\d{4}-\\d{2}$").matches(clean) -> "${clean.substring(5, 7)}/${clean.substring(2, 4)}"
        clean.length > 9 -> clean.take(8) + "…"
        else -> clean
    }
}
