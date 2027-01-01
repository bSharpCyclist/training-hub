package com.traininghub.app.data.reporting

import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure-Kotlin hydrator that converts a [ReportSpec] template + fresh [SqlQueryResult]
 * into fully populated KPI cards, chart series, and formatted table rows.
 * Used both when Gemini calls `render_report` and during offline Saved Report refresh.
 */
object ReportHydrator {
    private const val MAX_GROUPED_SERIES = 6
    private val integerFmt = DecimalFormat("#,##0")
    private val oneDecFmt = DecimalFormat("#,##0.0")

    fun hydrate(
        template: ReportSpec,
        queryResult: SqlQueryResult,
        nowMs: Long = System.currentTimeMillis()
    ): ReportSpec {
        val colIndexByLower = queryResult.columns
            .mapIndexed { idx, col -> col.lowercase() to idx }
            .toMap()

        val numericColIndices = queryResult.columns.indices.filter { colIdx ->
            val nonNull = queryResult.rows.mapNotNull { it.getOrNull(colIdx)?.takeUnless { c -> c is SqlCell.NullValue } }
            nonNull.isNotEmpty() && nonNull.all { it.isNumeric() }
        }

        val formattedRows = queryResult.rows.map { row ->
            row.mapIndexed { idx, cell ->
                formatCell(cell, isNumericCol = idx in numericColIndices)
            }
        }
        val table = if (queryResult.columns.isNotEmpty()) {
            ReportTableSpec(
                columns = queryResult.columns.map { formatColumnHeader(it) },
                rows = formattedRows,
                numericColumnIndices = numericColIndices
            )
        } else {
            template.table
        }

        val hydratedChart = template.chart?.let { chartSpec ->
            hydrateChart(chartSpec, queryResult, colIndexByLower, numericColIndices)
        }

        val hydratedKpis = template.kpis.map { kpi ->
            hydrateKpi(kpi, queryResult, colIndexByLower)
        }

        return template.copy(
            kpis = hydratedKpis,
            chart = hydratedChart,
            table = table,
            generatedAtMs = nowMs,
            rowCount = queryResult.totalRowCount,
            truncated = queryResult.truncated
        )
    }

    private fun hydrateChart(
        spec: ReportChartSpec,
        result: SqlQueryResult,
        colIndexByLower: Map<String, Int>,
        numericColIndices: List<Int>
    ): ReportChartSpec {
        val normalizedType = spec.type.lowercase().trim().ifBlank { "bar" }
        if (normalizedType == "none" || result.rows.isEmpty() || result.columns.isEmpty()) {
            return spec.copy(type = normalizedType, xCategories = emptyList(), series = emptyList())
        }

        val xColIdx = spec.xColumn?.lowercase()?.let { colIndexByLower[it] }
            ?: result.columns.indices.firstOrNull { it !in numericColIndices }
            ?: 0

        val groupColIdx = spec.seriesGroupColumn?.lowercase()?.let { colIndexByLower[it] }

        // Mode 1: Long-format grouped query (xColumn, seriesGroupColumn, valueColumn)
        if (groupColIdx != null && groupColIdx != xColIdx) {
            val valColSpec = spec.seriesColumns.firstOrNull()
            val valColIdx = valColSpec?.column?.lowercase()?.let { colIndexByLower[it] }
                ?: numericColIndices.firstOrNull { it != xColIdx && it != groupColIdx }

            if (valColIdx != null) {
                val xCategories = linkedSetOf<String>()
                val groupNames = linkedSetOf<String>()
                val matrix = mutableMapOf<Pair<String, String>, Double>()

                for (row in result.rows) {
                    val xKey = row.getOrNull(xColIdx)?.asRawText()?.takeIf { it.isNotBlank() } ?: continue
                    val gKey = row.getOrNull(groupColIdx)?.asRawText()?.ifBlank { "Other" } ?: "Other"
                    val v = row.getOrNull(valColIdx)?.asDoubleOrNull()
                    xCategories += xKey
                    groupNames += gKey
                    if (v != null) {
                        matrix[xKey to gKey] = (matrix[xKey to gKey] ?: 0.0) + v
                    }
                }

                // Keep top series by total magnitude if > 6 distinct groups
                val orderedGroups = groupNames
                    .sortedByDescending { g -> xCategories.sumOf { x -> abs(matrix[x to g] ?: 0.0) } }
                    .take(MAX_GROUPED_SERIES)
                val xList = xCategories.toList()
                val pivotedSeries = orderedGroups.map { g ->
                    ReportChartSeries(
                        name = g,
                        values = xList.map { x -> matrix[x to g] }
                    )
                }
                return spec.copy(
                    type = if (normalizedType == "bar" && pivotedSeries.size > 1) "stacked_bar" else normalizedType,
                    xCategories = xList,
                    series = pivotedSeries
                )
            }
        }

        // Mode 2: Wide-format query (xColumn + 1..N numeric series columns)
        val resolvedSeriesSpecs: List<Pair<Int, String>> = if (spec.seriesColumns.isNotEmpty()) {
            spec.seriesColumns.mapNotNull { sc ->
                val idx = colIndexByLower[sc.column.lowercase()] ?: return@mapNotNull null
                idx to sc.label.ifBlank { result.columns[idx] }
            }
        } else {
            numericColIndices
                .filter { it != xColIdx }
                .take(MAX_GROUPED_SERIES)
                .map { idx -> idx to result.columns[idx] }
        }

        if (resolvedSeriesSpecs.isEmpty()) {
            // Preserve pre-supplied static series if SQL columns did not map
            return spec.copy(type = normalizedType)
        }

        val xCategories = result.rows.map { row ->
            row.getOrNull(xColIdx)?.let { formatXCategory(it) }.orEmpty()
        }
        val builtSeries = resolvedSeriesSpecs.map { (colIdx, label) ->
            ReportChartSeries(
                name = label,
                values = result.rows.map { row -> row.getOrNull(colIdx)?.asDoubleOrNull() }
            )
        }
        return spec.copy(
            type = normalizedType,
            xCategories = xCategories,
            series = builtSeries
        )
    }

    private fun hydrateKpi(
        kpi: ReportKpi,
        result: SqlQueryResult,
        colIndexByLower: Map<String, Int>
    ): ReportKpi {
        val agg = kpi.agg?.lowercase()?.trim()
        val colName = kpi.column?.lowercase()?.trim()
        if (agg.isNullOrBlank()) return kpi

        if (agg == "count") {
            val countVal = if (colName != null && colIndexByLower.containsKey(colName)) {
                val idx = colIndexByLower[colName]!!
                result.rows.count { row ->
                    val cell = row.getOrNull(idx)
                    cell != null && cell !is SqlCell.NullValue && cell.asRawText().isNotBlank()
                }
            } else {
                result.rows.size
            }
            return kpi.copy(value = formatMetric(countVal.toDouble(), kpi.unit))
        }

        val colIdx = colName?.let { colIndexByLower[it] } ?: return kpi
        val detailIdx = kpi.detailColumn?.lowercase()?.trim()?.let { colIndexByLower[it] }

        val numericPoints = result.rows.mapNotNull { row ->
            val v = row.getOrNull(colIdx)?.asDoubleOrNull() ?: return@mapNotNull null
            val detail = detailIdx?.let { dIdx -> row.getOrNull(dIdx)?.asRawText()?.takeIf { it.isNotBlank() } }
            v to detail
        }
        if (numericPoints.isEmpty()) {
            return kpi.copy(value = "—")
        }

        return when (agg) {
            "sum" -> {
                val sum = numericPoints.sumOf { it.first }
                kpi.copy(value = formatMetric(sum, kpi.unit))
            }
            "avg" -> {
                val avg = numericPoints.map { it.first }.average()
                kpi.copy(value = formatMetric(avg, kpi.unit))
            }
            "max" -> {
                val best = numericPoints.maxBy { it.first }
                kpi.copy(
                    value = formatMetric(best.first, kpi.unit),
                    detail = best.second ?: kpi.detail
                )
            }
            "min" -> {
                val best = numericPoints.minBy { it.first }
                kpi.copy(
                    value = formatMetric(best.first, kpi.unit),
                    detail = best.second ?: kpi.detail
                )
            }
            "latest" -> {
                val last = numericPoints.last()
                kpi.copy(
                    value = formatMetric(last.first, kpi.unit),
                    detail = last.second ?: kpi.detail
                )
            }
            "delta_pct" -> {
                val first = numericPoints.first().first
                val last = numericPoints.last().first
                if (first == 0.0) {
                    kpi.copy(value = "—")
                } else {
                    val pct = ((last - first) / abs(first)) * 100.0
                    val sign = if (pct > 0) "+" else ""
                    val detail = kpi.detail ?: if (numericPoints.first().second != null && numericPoints.last().second != null) {
                        "${numericPoints.first().second} → ${numericPoints.last().second}"
                    } else null
                    kpi.copy(
                        value = "$sign${oneDecFmt.format(pct)}%",
                        detail = detail
                    )
                }
            }
            else -> kpi
        }
    }

    fun formatMetric(value: Double, unit: String?): String {
        if (!value.isFinite()) return "—"
        val numStr = when {
            abs(value) >= 100.0 || abs(value - value.roundToLong()) < 1e-6 -> integerFmt.format(value.roundToLong())
            else -> oneDecFmt.format(value)
        }
        val cleanUnit = unit?.trim().orEmpty()
        return when {
            cleanUnit.isEmpty() -> numStr
            cleanUnit == "%" -> "$numStr%"
            else -> "$numStr $cleanUnit"
        }
    }

    fun formatCompactAxisValue(value: Double, unit: String = ""): String {
        if (!value.isFinite()) return ""
        val absVal = abs(value)
        val base = when {
            absVal >= 1_000_000.0 -> "${oneDecFmt.format(value / 1_000_000.0)}M"
            absVal >= 10_000.0 -> "${integerFmt.format((value / 1_000.0).roundToLong())}k"
            absVal >= 1_000.0 -> "${oneDecFmt.format(value / 1_000.0)}k"
            absVal >= 10.0 || abs(value - value.roundToLong()) < 1e-6 -> integerFmt.format(value.roundToLong())
            else -> oneDecFmt.format(value)
        }
        return if (unit.trim() == "%") "$base%" else base
    }

    private fun formatXCategory(cell: SqlCell): String = when (cell) {
        SqlCell.NullValue -> ""
        is SqlCell.IntValue -> cell.value.toString()
        is SqlCell.RealValue -> oneDecFmt.format(cell.value)
        is SqlCell.TextValue -> cell.value
    }

    private fun formatCell(cell: SqlCell, isNumericCol: Boolean): String = when (cell) {
        SqlCell.NullValue -> "—"
        is SqlCell.IntValue -> integerFmt.format(cell.value)
        is SqlCell.RealValue -> {
            if (!cell.value.isFinite()) "—"
            else if (abs(cell.value) >= 100.0 || abs(cell.value - cell.value.roundToLong()) < 1e-6) {
                integerFmt.format(cell.value.roundToLong())
            } else {
                oneDecFmt.format(cell.value)
            }
        }
        is SqlCell.TextValue -> if (isNumericCol) cell.value else cell.value
    }

    /**
     * Converts raw SQL column names (e.g. `working_sets`, `volume_lb`, `best_e1rm_lb`) into
     * compact human-readable headers without underscores while preserving author-formatted SQL
     * aliases (e.g. `"Volume (lb)"`).
     */
    fun formatColumnHeader(rawColumn: String): String {
        val trimmed = rawColumn.trim()
        if (trimmed.isEmpty()) return ""

        // Preserve already human-formatted aliases that contain spaces or parentheses
        if (trimmed.contains(' ') || trimmed.contains('(') || trimmed.contains(')')) {
            return trimmed.replace('_', ' ').replace(Regex("\\s+"), " ").trim()
        }

        val lower = trimmed.lowercase()
        EXACT_HEADER_MAP[lower]?.let { return it }

        // Split snake_case and camelCase boundaries into tokens
        val expanded = trimmed
            .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2")
            .replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1_$2")
        val rawTokens = expanded.split(Regex("[_\\-]+")).filter { it.isNotBlank() }
        if (rawTokens.isEmpty()) return trimmed

        var unitSuffix = ""
        val wordTokens = if (rawTokens.size >= 2) {
            val maybeUnit = UNIT_SUFFIX_MAP[rawTokens.last().lowercase()]
            if (maybeUnit != null) {
                unitSuffix = " ($maybeUnit)"
                rawTokens.dropLast(1)
            } else {
                rawTokens
            }
        } else {
            rawTokens
        }

        val formattedWords = wordTokens.joinToString(" ") { formatHeaderToken(it) }
        return "$formattedWords$unitSuffix".trim()
    }

    /**
     * Computes compact per-column widths (in dp) accounting for 2-line wrapped headers and
     * sampled data cell lengths so numeric columns stay tight and text columns remain readable.
     */
    fun computeColumnWidthsDp(
        columns: List<String>,
        rows: List<List<String>>,
        numericColumnIndices: List<Int>
    ): List<Int> {
        val sampleRows = rows.take(20)
        return columns.mapIndexed { idx, rawHeader ->
            val header = formatColumnHeader(rawHeader)
            val words = header.split(Regex("\\s+")).filter { it.isNotBlank() }
            val longestWord = words.maxOfOrNull { it.length } ?: header.length
            val wrappedHeaderChars = max(longestWord, ceil(header.length / 2.0).toInt())
            val maxCellChars = sampleRows.maxOfOrNull { row -> row.getOrElse(idx) { "" }.length } ?: 0
            val isNumeric = idx in numericColumnIndices

            val estimatedDp = when {
                isNumeric -> max(wrappedHeaderChars * 7.2 + 20.0, maxCellChars * 7.8 + 18.0)
                    .roundToInt()
                    .coerceIn(72, 104)
                maxCellChars <= 10 && wrappedHeaderChars <= 10 ->
                    max(wrappedHeaderChars * 7.2 + 20.0, maxCellChars * 7.6 + 20.0)
                        .roundToInt()
                        .coerceIn(80, 100)
                else -> max(wrappedHeaderChars * 7.2 + 22.0, minOf(maxCellChars, 22) * 6.8 + 20.0)
                    .roundToInt()
                    .coerceIn(92, 156)
            }
            estimatedDp
        }
    }

    private fun formatHeaderToken(token: String): String {
        val lower = token.lowercase()
        TOKEN_MAP[lower]?.let { return it }
        return lower.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase() else ch.toString()
        }
    }

    private val EXACT_HEADER_MAP = mapOf(
        "local_date" to "Date",
        "week_start" to "Week",
        "day_of_week" to "Day",
        "primary_muscle_group" to "Muscle Group",
        "secondary_muscles" to "Secondary Muscles",
        "exercise_title" to "Exercise",
        "workout_title" to "Workout",
        "tonal_attachment" to "Attachment",
        "hrv_rmssd_ms" to "HRV (ms)",
        "resting_hr_bpm" to "Resting HR",
        "body_fat_pct" to "Body Fat (%)",
        "bodyweight_lb" to "Bodyweight (lb)"
    )

    private val UNIT_SUFFIX_MAP = mapOf(
        "lb" to "lb",
        "lbs" to "lb",
        "kg" to "kg",
        "km" to "km",
        "min" to "min",
        "mins" to "min",
        "sec" to "sec",
        "secs" to "sec",
        "pct" to "%",
        "percent" to "%",
        "kcal" to "kcal",
        "bpm" to "bpm",
        "ms" to "ms"
    )

    private val TOKEN_MAP = mapOf(
        "e1rm" to "e1RM",
        "rpm" to "RPM",
        "hr" to "HR",
        "hrv" to "HRV",
        "vpr" to "VPR",
        "rpe" to "RPE",
        "ble" to "BLE",
        "id" to "ID",
        "bw" to "BW",
        "avg" to "Avg",
        "max" to "Max",
        "min" to "Min",
        "pct" to "%",
        "vol" to "Volume",
        "watts" to "Watts"
    )

    /**
     * Generates clean copyable plain-text summary of a [ReportSpec] for clipboard sharing.
     */
    fun formatReportAsPlainText(report: ReportSpec): String = buildString {
        appendLine(report.title)
        if (!report.subtitle.isNullOrBlank()) {
            appendLine(report.subtitle)
        }
        if (report.kpis.isNotEmpty()) {
            appendLine()
            report.kpis.forEach { kpi ->
                val detail = kpi.detail?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                appendLine("• ${kpi.label}: ${kpi.value}$detail")
            }
        }
        if (report.summary.isNotBlank()) {
            appendLine()
            appendLine(report.summary.trim())
        }
        val table = report.table
        if (table != null && table.columns.isNotEmpty() && table.rows.isNotEmpty()) {
            val friendlyCols = table.columns.map { formatColumnHeader(it) }
            appendLine()
            appendLine(friendlyCols.joinToString(" | "))
            appendLine(friendlyCols.joinToString(" | ") { "---" })
            table.rows.take(30).forEach { row ->
                appendLine(row.joinToString(" | "))
            }
            if (table.rows.size > 30) {
                appendLine("… (${table.rows.size - 30} more rows)")
            }
        }
    }.trim()
}
