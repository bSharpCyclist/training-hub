package com.traininghub.app.ui.reports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.traininghub.app.data.reporting.ReportChartSpec
import com.traininghub.app.data.reporting.ReportHydrator
import com.traininghub.app.data.reporting.ReportSpec
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Renders any [ReportSpec] into a crisp 1080px-wide branded PNG graphic suitable for sharing
 * to social media, Messages, or Quick Share via Android's `FileProvider`.
 */
object ReportCardImageRenderer {
    const val SHARE_SUBDIR = "shared_reports"
    const val MIME_PNG = "image/png"

    private const val WIDTH = 1080
    private const val PADDING = 56f
    private const val CONTENT_W = WIDTH - PADDING * 2f

    private val BG_COLOR = Color.parseColor("#0B1120")
    private val CARD_COLOR = Color.parseColor("#111827")
    private val ELEVATED_COLOR = Color.parseColor("#1E293B")
    private val BORDER_COLOR = Color.parseColor("#334155")
    private val EMERALD = Color.parseColor("#10B981")
    private val EMERALD_LIGHT = Color.parseColor("#34D399")
    private val TEXT_PRIMARY = Color.parseColor("#F1F5F9")
    private val TEXT_SECONDARY = Color.parseColor("#94A3B8")
    private val TEXT_MUTED = Color.parseColor("#64748B")

    private val SERIES_COLORS = intArrayOf(
        Color.parseColor("#0284C7"), // Blue
        Color.parseColor("#EA580C"), // Orange
        Color.parseColor("#10B981"), // Emerald
        Color.parseColor("#7C3AED"), // Violet
        Color.parseColor("#E11D48"), // Rose
        Color.parseColor("#0D9488")  // Teal
    )

    private val DATE_FMT = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    fun renderToShareFile(context: Context, report: ReportSpec): File {
        val bitmap = renderBitmap(report)
        val dir = File(context.cacheDir, SHARE_SUBDIR).apply { mkdirs() }
        // Clean up stale shared report PNGs so cache stays tiny
        dir.listFiles()?.forEach { runCatching { it.delete() } }

        val slug = report.title
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(40)
            .ifBlank { "report" }
        val file = File(dir, "training-hub-$slug.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.flush()
        }
        bitmap.recycle()
        return file
    }

    fun renderBitmap(report: ReportSpec): Bitmap {
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 46f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_SECONDARY
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val summaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_SECONDARY
            textSize = 25f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        val titleLayout = buildStaticLayout(report.title, titlePaint, CONTENT_W.toInt(), maxLines = 2)
        val subtitleLayout = report.subtitle?.takeIf { it.isNotBlank() }?.let {
            buildStaticLayout(it, subtitlePaint, CONTENT_W.toInt(), maxLines = 2)
        }
        val summaryLayout = report.summary.takeIf { it.isNotBlank() }?.let {
            buildStaticLayout(it.trim(), summaryPaint, (CONTENT_W - 48f).toInt(), maxLines = 5)
        }

        val visibleKpis = report.kpis.take(4)
        val kpiRows = if (visibleKpis.isEmpty()) 0 else ceil(visibleKpis.size / 2.0).toInt()
        val kpiHeight = if (kpiRows > 0) (kpiRows * 124f + (kpiRows - 1) * 18f) else 0f

        val chart = report.chart?.takeIf {
            it.type.lowercase() != "none" && it.xCategories.isNotEmpty() && it.series.isNotEmpty()
        }
        val chartBlockHeight = if (chart != null) {
            val legendExtra = if (chart.series.size > 1) 46f else 0f
            420f + legendExtra
        } else 0f

        val tableFallback = if (chart == null) {
            report.table?.takeIf { it.columns.isNotEmpty() && it.rows.isNotEmpty() }
        } else null
        val tableRowsCount = tableFallback?.rows?.size?.coerceAtMost(10) ?: 0
        val tableHeight = if (tableFallback != null) {
            62f + tableRowsCount * 48f + 28f
        } else 0f

        // Compute dynamic canvas height so graphics stay tight and crisp on social feeds
        var yCursor = 0f
        yCursor += 14f // emerald top accent bar
        yCursor += 44f // top padding
        yCursor += 42f // eyebrow row
        yCursor += 22f
        yCursor += titleLayout.height
        if (subtitleLayout != null) {
            yCursor += 12f + subtitleLayout.height
        }
        if (kpiRows > 0) {
            yCursor += 30f + kpiHeight
        }
        if (chart != null) {
            yCursor += 30f + chartBlockHeight
        } else if (tableFallback != null) {
            yCursor += 30f + tableHeight
        }
        if (summaryLayout != null) {
            yCursor += 28f + summaryLayout.height + 36f
        }
        yCursor += 34f + 50f + 40f // footer spacing

        val totalHeight = yCursor.toInt().coerceAtLeast(640)
        val bitmap = Bitmap.createBitmap(WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Background
        canvas.drawColor(BG_COLOR)

        // Emerald top accent bar
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = EMERALD }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 14f, accentPaint)

        var y = 14f + 44f

        // Eyebrow + date row
        val eyebrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = EMERALD_LIGHT
            textSize = 22f
            letterSpacing = 0.14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("TRAINING HUB", PADDING, y + 24f, eyebrowPaint)

        val dateText = Instant.ofEpochMilli(report.generatedAtMs)
            .atZone(ZoneId.systemDefault())
            .format(DATE_FMT)
        val badgeText = "REPORT  ·  $dateText"
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_SECONDARY
            textSize = 21f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(badgeText, WIDTH - PADDING, y + 24f, datePaint)
        y += 42f + 22f

        // Title
        canvas.save()
        canvas.translate(PADDING, y)
        titleLayout.draw(canvas)
        canvas.restore()
        y += titleLayout.height

        // Subtitle
        if (subtitleLayout != null) {
            y += 12f
            canvas.save()
            canvas.translate(PADDING, y)
            subtitleLayout.draw(canvas)
            canvas.restore()
            y += subtitleLayout.height
        }

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CARD_COLOR }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BORDER_COLOR
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }

        // KPI Tiles (2 columns)
        if (visibleKpis.isNotEmpty()) {
            y += 30f
            val gap = 18f
            val tileW = (CONTENT_W - gap) / 2f
            val tileH = 124f
            val labelP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = TEXT_SECONDARY
                textSize = 20f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val valueP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = TEXT_PRIMARY
                textSize = 36f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val detailP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = EMERALD_LIGHT
                textSize = 19f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }

            visibleKpis.forEachIndexed { idx, kpi ->
                val row = idx / 2
                val col = idx % 2
                val isFullWidthLast = visibleKpis.size % 2 == 1 && idx == visibleKpis.lastIndex
                val x = PADDING + if (isFullWidthLast) 0f else col * (tileW + gap)
                val w = if (isFullWidthLast) CONTENT_W else tileW
                val ty = y + row * (tileH + gap)
                val rect = RectF(x, ty, x + w, ty + tileH)
                canvas.drawRoundRect(rect, 20f, 20f, cardPaint)
                canvas.drawRoundRect(rect, 20f, 20f, borderPaint)

                canvas.drawText(trimToWidth(kpi.label.uppercase(Locale.US), labelP, w - 44f), x + 24f, ty + 38f, labelP)
                canvas.drawText(trimToWidth(kpi.value.ifBlank { "—" }, valueP, w - 44f), x + 24f, ty + 82f, valueP)
                kpi.detail?.takeIf { it.isNotBlank() }?.let { d ->
                    canvas.drawText(trimToWidth(d, detailP, w - 44f), x + 24f, ty + 109f, detailP)
                }
            }
            y += kpiHeight
        }

        // Chart Card
        if (chart != null) {
            y += 30f
            val rect = RectF(PADDING, y, PADDING + CONTENT_W, y + chartBlockHeight)
            canvas.drawRoundRect(rect, 24f, 24f, cardPaint)
            canvas.drawRoundRect(rect, 24f, 24f, borderPaint)
            drawChart(canvas, rect, chart)
            y += chartBlockHeight
        } else if (tableFallback != null) {
            y += 30f
            val rect = RectF(PADDING, y, PADDING + CONTENT_W, y + tableHeight)
            canvas.drawRoundRect(rect, 24f, 24f, cardPaint)
            canvas.drawRoundRect(rect, 24f, 24f, borderPaint)
            drawTable(canvas, rect, tableFallback.columns, tableFallback.rows.take(tableRowsCount), tableFallback.numericColumnIndices)
            y += tableHeight
        }

        // Summary box
        if (summaryLayout != null) {
            y += 28f
            val boxH = summaryLayout.height + 36f
            val rect = RectF(PADDING, y, PADDING + CONTENT_W, y + boxH)
            val sumBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ELEVATED_COLOR }
            canvas.drawRoundRect(rect, 18f, 18f, sumBg)
            canvas.drawRoundRect(RectF(PADDING, y, PADDING + 6f, y + boxH), 3f, 3f, accentPaint)
            canvas.save()
            canvas.translate(PADDING + 28f, y + 18f)
            summaryLayout.draw(canvas)
            canvas.restore()
            y += boxH
        }

        // Footer
        y += 34f
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BORDER_COLOR
            strokeWidth = 1.5f
        }
        canvas.drawLine(PADDING, y, WIDTH - PADDING, y, divPaint)
        val footerLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 21f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText("Training Hub · Local-First Analytics", PADDING, y + 36f, footerLeft)
        val footerRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = EMERALD_LIGHT
            textSize = 21f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("${report.rowCount} rows", WIDTH - PADDING, y + 36f, footerRight)

        return bitmap
    }

    private fun drawChart(canvas: Canvas, bounds: RectF, chart: ReportChartSpec) {
        val innerLeft = bounds.left + 28f
        val innerTop = bounds.top + 26f
        val innerRight = bounds.right - 28f
        val innerBottom = bounds.bottom - 26f

        var plotTop = innerTop + 12f
        if (chart.series.size > 1) {
            var lx = innerLeft + 6f
            val ly = innerTop + 20f
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val legPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = TEXT_SECONDARY
                textSize = 20f
            }
            chart.series.forEachIndexed { idx, s ->
                val color = SERIES_COLORS[idx % SERIES_COLORS.size]
                dotPaint.color = color
                canvas.drawRoundRect(RectF(lx, ly - 14f, lx + 16f, ly + 2f), 4f, 4f, dotPaint)
                val label = s.name.take(18)
                canvas.drawText(label, lx + 24f, ly, legPaint)
                lx += 24f + legPaint.measureText(label) + 28f
                if (lx > innerRight - 80f) {
                    lx = innerLeft + 6f
                }
            }
            plotTop += 46f
        }

        val leftPad = 96f
        val rightPad = if (chart.referenceValue != null) 92f else 18f
        val bottomPad = 52f
        val plotLeft = innerLeft + leftPad
        val plotRight = innerRight - rightPad
        val plotBottom = innerBottom - bottomPad
        val plotW = (plotRight - plotLeft).coerceAtLeast(10f)
        val plotH = (plotBottom - plotTop).coerceAtLeast(10f)

        val chartType = chart.type.lowercase()
        val nCats = chart.xCategories.size
        val nSeries = chart.series.size

        val rawMin: Double
        val rawMax: Double
        if (chartType == "stacked_bar") {
            val totals = (0 until nCats).map { i ->
                chart.series.sumOf { s -> max(0.0, s.values.getOrNull(i) ?: 0.0) }
            }
            rawMin = 0.0
            rawMax = max(1.0, (totals.maxOrNull() ?: 1.0) * 1.15)
        } else {
            val allVals = chart.series.flatMap { it.values.filterNotNull() } + listOfNotNull(chart.referenceValue)
            val mn = allVals.minOrNull() ?: 0.0
            val mx = allVals.maxOrNull() ?: 1.0
            if (chartType == "line") {
                val pad = ((mx - mn) * 0.14).let { if (it <= 0.0) max(1.0, mx * 0.1) else it }
                rawMin = if (mn >= 0.0 && mn - pad < 0.0) 0.0 else mn - pad
                rawMax = mx + pad
            } else {
                rawMin = min(0.0, mn)
                rawMax = max(1.0, mx * 1.15)
            }
        }
        val span = (rawMax - rawMin).coerceAtLeast(1e-6)
        fun yOf(v: Double): Float = (plotBottom - ((v - rawMin) / span) * plotH).toFloat()

        // Gridlines & Y labels
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BORDER_COLOR
            strokeWidth = 1.5f
        }
        val axisLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 20f
        }
        for (i in 0..4) {
            val frac = i / 4.0
            val yVal = rawMin + span * frac
            val py = (plotBottom - frac * plotH).toFloat()
            canvas.drawLine(plotLeft, py, plotRight, py, gridPaint)
            axisLabelPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(
                ReportHydrator.formatCompactAxisValue(yVal, chart.yUnit),
                plotLeft - 14f,
                py + 7f,
                axisLabelPaint
            )
        }

        // Reference line
        chart.referenceValue?.let { refV ->
            val ry = yOf(refV).coerceIn(plotTop, plotBottom)
            val refPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = EMERALD_LIGHT
                strokeWidth = 2.5f
                pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
            }
            canvas.drawLine(plotLeft, ry, plotRight, ry, refPaint)
            val refTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = EMERALD_LIGHT
                textSize = 18f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(
                chart.referenceLabel ?: ReportHydrator.formatCompactAxisValue(refV, chart.yUnit),
                plotRight + 8f,
                ry + 6f,
                refTextPaint
            )
        }

        val labelStep = max(1, ceil(nCats / 6.0).toInt())
        val stepW = plotW / max(1, nCats)

        if (chartType == "line") {
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            chart.series.forEachIndexed { sIdx, s ->
                val color = SERIES_COLORS[sIdx % SERIES_COLORS.size]
                linePaint.color = color
                dotPaint.color = color
                val path = Path()
                var started = false
                for (i in 0 until nCats) {
                    val v = s.values.getOrNull(i) ?: continue
                    val px = if (nCats == 1) plotLeft + plotW / 2f else plotLeft + (i.toFloat() / (nCats - 1)) * plotW
                    val py = yOf(v)
                    if (!started) {
                        path.moveTo(px, py)
                        started = true
                    } else {
                        path.lineTo(px, py)
                    }
                }
                if (started) {
                    canvas.drawPath(path, linePaint)
                }
                for (i in 0 until nCats) {
                    val v = s.values.getOrNull(i) ?: continue
                    val px = if (nCats == 1) plotLeft + plotW / 2f else plotLeft + (i.toFloat() / (nCats - 1)) * plotW
                    val py = yOf(v)
                    canvas.drawCircle(px, py, 6.5f, dotPaint)
                }
            }
            axisLabelPaint.textAlign = Paint.Align.CENTER
            for (i in 0 until nCats) {
                if ((nCats - 1 - i) % labelStep == 0) {
                    val px = if (nCats == 1) plotLeft + plotW / 2f else plotLeft + (i.toFloat() / (nCats - 1)) * plotW
                    canvas.drawText(shortXLabel(chart.xCategories[i]), px, plotBottom + 34f, axisLabelPaint)
                }
            }
        } else {
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val valLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = TEXT_SECONDARY
                textSize = 17f
                textAlign = Paint.Align.CENTER
            }
            val groupW = (stepW * 0.72f).coerceAtLeast(6f)
            val zeroY = yOf(0.0).coerceIn(plotTop, plotBottom)

            for (i in 0 until nCats) {
                val gx = plotLeft + i * stepW + (stepW - groupW) / 2f
                when {
                    chartType == "stacked_bar" -> {
                        var acc = 0.0
                        chart.series.forEachIndexed { sIdx, s ->
                            val v = max(0.0, s.values.getOrNull(i) ?: 0.0)
                            if (v > 0.0) {
                                barPaint.color = SERIES_COLORS[sIdx % SERIES_COLORS.size]
                                val yBot = yOf(acc)
                                val yTop = yOf(acc + v)
                                canvas.drawRoundRect(
                                    RectF(gx, yTop, gx + groupW, yBot),
                                    5f, 5f, barPaint
                                )
                                acc += v
                            }
                        }
                        if (nCats <= 10 && acc > 0.0) {
                            canvas.drawText(
                                ReportHydrator.formatCompactAxisValue(acc, chart.yUnit),
                                gx + groupW / 2f,
                                yOf(acc) - 8f,
                                valLabelPaint
                            )
                        }
                    }
                    nSeries > 1 -> {
                        val subGap = 4f
                        val subW = ((groupW - subGap * (nSeries - 1)) / nSeries).coerceAtLeast(4f)
                        chart.series.forEachIndexed { sIdx, s ->
                            val v = s.values.getOrNull(i) ?: return@forEachIndexed
                            barPaint.color = SERIES_COLORS[sIdx % SERIES_COLORS.size]
                            val bx = gx + sIdx * (subW + subGap)
                            val vy = yOf(v)
                            canvas.drawRoundRect(
                                RectF(bx, min(vy, zeroY), bx + subW, max(vy, zeroY)),
                                4f, 4f, barPaint
                            )
                        }
                    }
                    else -> {
                        val v = chart.series.firstOrNull()?.values?.getOrNull(i) ?: 0.0
                        barPaint.color = SERIES_COLORS[0]
                        val vy = yOf(v)
                        canvas.drawRoundRect(
                            RectF(gx, min(vy, zeroY), gx + groupW, max(vy, zeroY)),
                            6f, 6f, barPaint
                        )
                        if (nCats <= 10) {
                            canvas.drawText(
                                ReportHydrator.formatCompactAxisValue(v, chart.yUnit),
                                gx + groupW / 2f,
                                min(vy, zeroY) - 8f,
                                valLabelPaint
                            )
                        }
                    }
                }

                if ((nCats - 1 - i) % labelStep == 0) {
                    axisLabelPaint.textAlign = Paint.Align.CENTER
                    canvas.drawText(
                        shortXLabel(chart.xCategories[i]),
                        gx + groupW / 2f,
                        plotBottom + 34f,
                        axisLabelPaint
                    )
                }
            }
        }
    }

    private fun drawTable(
        canvas: Canvas,
        bounds: RectF,
        columns: List<String>,
        rows: List<List<String>>,
        numericIndices: List<Int>
    ) {
        val visibleCols = columns.take(5).map { ReportHydrator.formatColumnHeader(it) }
        val colCount = visibleCols.size.coerceAtLeast(1)
        val innerLeft = bounds.left + 28f
        val availWidth = (bounds.width() - 56f).coerceAtLeast(100f)
        val weightDps = ReportHydrator.computeColumnWidthsDp(visibleCols, rows, numericIndices)
        val totalWeight = weightDps.sum().coerceAtLeast(1).toFloat()
        val colWidths = weightDps.map { (it / totalWeight) * availWidth }
        val colStarts = FloatArray(colCount)
        var accX = innerLeft
        for (i in 0 until colCount) {
            colStarts[i] = accX
            accX += colWidths[i]
        }
        var y = bounds.top + 20f

        val headerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ELEVATED_COLOR }
        canvas.drawRoundRect(RectF(innerLeft - 6f, y, bounds.right - 22f, y + 46f), 10f, 10f, headerBg)

        val hPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        visibleCols.forEachIndexed { cIdx, col ->
            val cw = colWidths[cIdx]
            val startX = colStarts[cIdx]
            hPaint.textAlign = if (cIdx in numericIndices) Paint.Align.RIGHT else Paint.Align.LEFT
            val x = if (cIdx in numericIndices) startX + cw - 8f else startX + 4f
            canvas.drawText(trimToWidth(col, hPaint, cw - 14f), x, y + 30f, hPaint)
        }
        y += 54f

        val rPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_SECONDARY
            textSize = 20f
        }
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BORDER_COLOR
            strokeWidth = 1f
        }
        rows.forEachIndexed { rIdx, row ->
            if (rIdx > 0) {
                canvas.drawLine(innerLeft, y, bounds.right - 28f, y, divPaint)
            }
            visibleCols.indices.forEach { cIdx ->
                val cw = colWidths[cIdx]
                val startX = colStarts[cIdx]
                val text = row.getOrElse(cIdx) { "" }
                rPaint.textAlign = if (cIdx in numericIndices) Paint.Align.RIGHT else Paint.Align.LEFT
                val x = if (cIdx in numericIndices) startX + cw - 8f else startX + 4f
                canvas.drawText(trimToWidth(text, rPaint, cw - 14f), x, y + 32f, rPaint)
            }
            y += 48f
        }
    }

    private fun shortXLabel(raw: String): String {
        val clean = raw.trim()
        return when {
            Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(clean) -> clean.substring(5) // MM-DD
            Regex("^\\d{4}-\\d{2}$").matches(clean) -> {
                val yr = clean.substring(2, 4)
                val mo = clean.substring(5, 7)
                "$mo/$yr"
            }
            clean.length > 10 -> clean.take(9) + "…"
            else -> clean
        }
    }

    private fun trimToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + "…"
    }

    private fun buildStaticLayout(
        text: String,
        paint: TextPaint,
        widthPx: Int,
        maxLines: Int
    ): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(4f, 1.0f)
            .setMaxLines(maxLines)
            .build()
}
