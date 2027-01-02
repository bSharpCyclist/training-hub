package com.traininghub.app.data.reporting

import kotlinx.serialization.Serializable

/**
 * Typed SQLite query cell preserved for deterministic KPI/chart hydration and clean formatting.
 */
@Serializable
sealed interface SqlCell {
    @Serializable
    data object NullValue : SqlCell

    @Serializable
    data class IntValue(val value: Long) : SqlCell

    @Serializable
    data class RealValue(val value: Double) : SqlCell

    @Serializable
    data class TextValue(val value: String) : SqlCell

    fun asDoubleOrNull(): Double? = when (this) {
        is IntValue -> value.toDouble()
        is RealValue -> value.takeIf { it.isFinite() }
        is TextValue -> value.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
        NullValue -> null
    }

    fun isNumeric(): Boolean = when (this) {
        is IntValue, is RealValue -> true
        else -> false
    }

    fun asRawText(): String = when (this) {
        NullValue -> ""
        is IntValue -> value.toString()
        is RealValue -> value.toString()
        is TextValue -> value
    }
}

@Serializable
data class SqlQueryResult(
    val columns: List<String>,
    val rows: List<List<SqlCell>>,
    val totalRowCount: Int,
    val truncated: Boolean
)

@Serializable
data class ReportKpi(
    val label: String,
    val value: String = "",
    val detail: String? = null,
    val column: String? = null,
    val agg: String? = null, // sum, avg, max, min, latest, count, delta_pct
    val unit: String? = null,
    val detailColumn: String? = null
)

@Serializable
data class ReportSeriesColumnSpec(
    val column: String,
    val label: String
)

@Serializable
data class ReportChartSeries(
    val name: String,
    val values: List<Double?>
)

@Serializable
data class ReportChartSpec(
    val type: String = "bar", // bar, grouped_bar, stacked_bar, line, none
    val xLabel: String? = null,
    val yLabel: String? = null,
    val yUnit: String = "",
    val xColumn: String? = null,
    val seriesGroupColumn: String? = null,
    val seriesColumns: List<ReportSeriesColumnSpec> = emptyList(),
    val referenceValue: Double? = null,
    val referenceLabel: String? = null,
    val xCategories: List<String> = emptyList(),
    val series: List<ReportChartSeries> = emptyList()
)

@Serializable
data class ReportTableSpec(
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val numericColumnIndices: List<Int> = emptyList()
)

@Serializable
data class ReportSpec(
    val title: String,
    val subtitle: String? = null,
    val summary: String = "",
    val prompt: String = "",
    val sql: String? = null,
    val kpis: List<ReportKpi> = emptyList(),
    val chart: ReportChartSpec? = null,
    val table: ReportTableSpec? = null,
    val generatedAtMs: Long = System.currentTimeMillis(),
    val rowCount: Int = 0,
    val truncated: Boolean = false
)

@Serializable
data class ExerciseSearchHit(
    val templateId: String?,
    val title: String,
    val equipment: String?,
    val primaryMuscleGroup: String?,
    val loadBasis: String?,
    val sessionCount: Int,
    val setCount: Int,
    val firstDate: String?,
    val lastDate: String?
)

// --- Pure-Kotlin denormalized rows mirroring the 6 in-memory SQLite reporting tables ---

data class ReportingSetRow(
    val workoutId: String,
    val workoutTitle: String,
    val localDate: String,
    val month: String,
    val weekStart: String,
    val dayOfWeek: String,
    val exerciseTemplateId: String?,
    val exerciseTitle: String,
    val primaryMuscleGroup: String?,
    val secondaryMuscles: String,
    val equipment: String?,
    val tonalAttachment: String?,
    val setType: String,
    val side: String?,
    val weightLb: Double?,
    val reps: Int?,
    val rpe: Double?,
    val durationSeconds: Int?,
    val distanceMeters: Double?,
    val loadBasis: String,
    val volumeLb: Double,
    val e1rmLb: Double?,
    val exerciseNotes: String?,
    val isRecovery: Boolean = false
)

data class ReportingWorkoutRow(
    val workoutId: String,
    val title: String,
    val localDate: String,
    val month: String,
    val weekStart: String,
    val durationMin: Int,
    val workingSets: Int,
    val totalSets: Int,
    val volumeLb: Double,
    val avgHr: Int?,
    val maxHr: Int?,
    val hrSource: String?,
    val z1Pct: Int?,
    val z2Pct: Int?,
    val z3Pct: Int?,
    val z4Pct: Int?,
    val z5Pct: Int?,
    val recoveryFloorBpm: Int?,
    val postPeakDrop1mBpm: Int?,
    val source: String,
    val isRecovery: Boolean = false
)

data class ReportingRideRow(
    val rideId: String,
    val name: String,
    val localDate: String,
    val month: String,
    val movingMin: Double,
    val distanceKm: Double,
    val caloriesKcal: Int?,
    val avgCadenceRpm: Double?,
    val avgWatts: Double?,
    val maxWatts: Int?,
    val avgHr: Int?,
    val maxHr: Int?,
    val vprSummary: String?,
    val avgVprLevel: Double?,
    val intervalLabel: String?,
    val sprintCount: Int?,
    val avgSprintRpm: Double?,
    val minSprintRpm: Double?,
    val avgSprintWatts: Double?,
    val bestSprintWatts: Int?,
    val isLocalBle: Boolean
)

data class ReportingDailyRecoveryRow(
    val localDate: String,
    val month: String,
    val bodyweightLb: Double?,
    val bodyFatPct: Double?,
    val sleepMin: Int?,
    val deepSleepMin: Int?,
    val remSleepMin: Int?,
    val lightSleepMin: Int?,
    val awakeSleepMin: Int?,
    val restingHrBpm: Int?,
    val hrvRmssdMs: Double?,
    val steps: Long?,
    val activeKcal: Int?,
    val totalKcal: Int?
)

data class ReportingExternalExerciseRow(
    val localDate: String,
    val month: String,
    val title: String,
    val exerciseType: String,
    val durationMin: Int,
    val avgHr: Int?,
    val maxHr: Int?,
    val activeKcal: Int?,
    val distanceMeters: Double?,
    val sourcePackage: String
)

data class ReportingExerciseRow(
    val id: String,
    val title: String,
    val primaryMuscleGroup: String?,
    val secondaryMuscles: String,
    val equipment: String?,
    val tonalAttachment: String?,
    val loadBasis: String,
    val isCustom: Boolean,
    val isArchived: Boolean
)

data class ReportingSnapshot(
    val sets: List<ReportingSetRow> = emptyList(),
    val workouts: List<ReportingWorkoutRow> = emptyList(),
    val rides: List<ReportingRideRow> = emptyList(),
    val dailyRecovery: List<ReportingDailyRecoveryRow> = emptyList(),
    val externalExercises: List<ReportingExternalExerciseRow> = emptyList(),
    val exercises: List<ReportingExerciseRow> = emptyList()
)

/**
 * Abstraction over a disposable read-only reporting session so JVM tests can fake SQL execution
 * without requiring Android SQLite runtime or Robolectric.
 */
interface ReportingSqlSession : AutoCloseable {
    fun searchExercises(query: String, limit: Int = 25): List<ExerciseSearchHit>
    fun runSql(sql: String): Result<SqlQueryResult>
    override fun close() {}
}

fun interface ReportSessionFactory {
    suspend fun openSession(): ReportingSqlSession
}
