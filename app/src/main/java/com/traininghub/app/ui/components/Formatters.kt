package com.traininghub.app.ui.components

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

object Formatters {
    private val numFmt = NumberFormat.getIntegerInstance(Locale.US)
    private val shortDayFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val dayWithDowFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val timeStampFmt = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)

    fun commaInt(v: Int?): String = if (v == null) "—" else numFmt.format(v)
    fun commaLong(v: Long?): String = if (v == null) "—" else numFmt.format(v)

    fun compactVolume(v: Double): String = when {
        v >= 1_000_000 -> "${"%.1f".format(v / 1_000_000.0)}M"
        v >= 1_000 -> "${(v / 1_000.0).roundToInt()}k"
        else -> v.roundToInt().toString()
    }

    fun shortDate(epochMs: Long): String =
        runCatching { Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(shortDayFmt) }
            .getOrDefault("—")

    fun dayWithDow(epochMs: Long): String =
        runCatching { Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(dayWithDowFmt) }
            .getOrDefault("—")

    fun localIsoDayWithDow(localIso: String): String =
        runCatching {
            LocalDateTime.parse(localIso.removeSuffix("Z").take(19)).format(dayWithDowFmt)
        }.getOrElse {
            runCatching { LocalDate.parse(localIso.take(10)).format(dayWithDowFmt) }
                .getOrDefault(localIso.take(10))
        }

    fun weekLabel(mondayIso: String): String =
        runCatching { LocalDate.parse(mondayIso).format(shortDayFmt) }.getOrDefault(mondayIso)

    fun syncTimestamp(epochMs: Long): String =
        if (epochMs <= 0L) "Never synced"
        else Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(timeStampFmt)

    fun mmss(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)

    fun hoursMinutes(totalMinutes: Int?): String {
        if (totalMinutes == null || totalMinutes <= 0) return "—"
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    fun weightLb(lb: Double?): String {
        if (lb == null || lb <= 0.0) return "BW"
        val rounded = (lb * 2.0).roundToInt() / 2.0
        return if (rounded % 1.0 == 0.0) "${rounded.toInt()} lb" else "${"%.1f".format(rounded)} lb"
    }
}
