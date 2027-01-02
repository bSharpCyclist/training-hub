package com.traininghub.app.data.reporting

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import android.os.CancellationSignal
import com.traininghub.app.data.local.SavedReportEntity
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.local.TrainingDao
import com.traininghub.app.data.remote.NetworkModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Schema DDL and runtime engine that populates a disposable, air-gapped in-memory SQLite database
 * from [TrainingDao] + [com.traininghub.app.domain.analytics.TrainingAnalyticsEngine] for
 * read-only natural-language SQL queries and offline saved-report refreshes.
 */
object ReportingSchemaSql {
    val CREATE_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE rpt_sets (
            workout_id TEXT NOT NULL,
            workout_title TEXT NOT NULL,
            local_date TEXT NOT NULL,
            month TEXT NOT NULL,
            week_start TEXT NOT NULL,
            day_of_week TEXT NOT NULL,
            exercise_template_id TEXT,
            exercise_title TEXT NOT NULL,
            primary_muscle_group TEXT,
            secondary_muscles TEXT NOT NULL,
            equipment TEXT,
            tonal_attachment TEXT,
            set_type TEXT NOT NULL,
            side TEXT,
            weight_lb REAL,
            reps INTEGER,
            rpe REAL,
            duration_seconds INTEGER,
            distance_meters REAL,
            load_basis TEXT NOT NULL,
            volume_lb REAL NOT NULL,
            e1rm_lb REAL,
            exercise_notes TEXT,
            is_recovery INTEGER NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX idx_rpt_sets_date ON rpt_sets(local_date)",
        "CREATE INDEX idx_rpt_sets_month ON rpt_sets(month)",
        "CREATE INDEX idx_rpt_sets_exercise ON rpt_sets(exercise_title)",
        """
        CREATE TABLE rpt_workouts (
            workout_id TEXT NOT NULL,
            title TEXT NOT NULL,
            local_date TEXT NOT NULL,
            month TEXT NOT NULL,
            week_start TEXT NOT NULL,
            duration_min INTEGER NOT NULL,
            working_sets INTEGER NOT NULL,
            total_sets INTEGER NOT NULL,
            volume_lb REAL NOT NULL,
            avg_hr INTEGER,
            max_hr INTEGER,
            hr_source TEXT,
            z1_pct INTEGER,
            z2_pct INTEGER,
            z3_pct INTEGER,
            z4_pct INTEGER,
            z5_pct INTEGER,
            recovery_floor_bpm INTEGER,
            post_peak_drop_1m_bpm INTEGER,
            source TEXT NOT NULL,
            is_recovery INTEGER NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX idx_rpt_workouts_date ON rpt_workouts(local_date)",
        """
        CREATE TABLE rpt_rides (
            ride_id TEXT NOT NULL,
            name TEXT NOT NULL,
            local_date TEXT NOT NULL,
            month TEXT NOT NULL,
            moving_min REAL NOT NULL,
            distance_km REAL NOT NULL,
            calories_kcal INTEGER,
            avg_cadence_rpm REAL,
            avg_watts REAL,
            max_watts INTEGER,
            avg_hr INTEGER,
            max_hr INTEGER,
            vpr_summary TEXT,
            avg_vpr_level REAL,
            interval_label TEXT,
            sprint_count INTEGER,
            avg_sprint_rpm REAL,
            min_sprint_rpm REAL,
            avg_sprint_watts REAL,
            best_sprint_watts INTEGER,
            is_local_ble INTEGER NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX idx_rpt_rides_date ON rpt_rides(local_date)",
        """
        CREATE TABLE rpt_daily_recovery (
            local_date TEXT NOT NULL,
            month TEXT NOT NULL,
            bodyweight_lb REAL,
            body_fat_pct REAL,
            sleep_min INTEGER,
            deep_sleep_min INTEGER,
            rem_sleep_min INTEGER,
            light_sleep_min INTEGER,
            awake_sleep_min INTEGER,
            resting_hr_bpm INTEGER,
            hrv_rmssd_ms REAL,
            steps INTEGER,
            active_kcal INTEGER,
            total_kcal INTEGER
        )
        """.trimIndent(),
        "CREATE INDEX idx_rpt_daily_date ON rpt_daily_recovery(local_date)",
        """
        CREATE TABLE rpt_external_exercises (
            local_date TEXT NOT NULL,
            month TEXT NOT NULL,
            title TEXT NOT NULL,
            exercise_type TEXT NOT NULL,
            duration_min INTEGER NOT NULL,
            avg_hr INTEGER,
            max_hr INTEGER,
            active_kcal INTEGER,
            distance_meters REAL,
            source_package TEXT NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE rpt_exercises (
            id TEXT NOT NULL,
            title TEXT NOT NULL,
            primary_muscle_group TEXT,
            secondary_muscles TEXT NOT NULL,
            equipment TEXT,
            tonal_attachment TEXT,
            load_basis TEXT NOT NULL,
            is_custom INTEGER NOT NULL,
            is_archived INTEGER NOT NULL
        )
        """.trimIndent()
    )
}

class ReportingEngine(
    private val dao: TrainingDao,
    private val credentials: SecureCredentialStore
) : ReportSessionFactory {
    private val json = NetworkModule.json

    override suspend fun openSession(): ReportingSqlSession = withContext(Dispatchers.IO) {
        val snapshot = ReportingDatasetBuilder.buildSnapshot(
            workouts = dao.getAllWorkouts(),
            sets = dao.getAllSets(),
            templates = dao.getAllExerciseTemplates(),
            bodyweights = dao.getAllBodyMeasurements(),
            rides = dao.getAllStravaRides(),
            streams = dao.getAllStravaRideStreams(),
            liftHr = dao.getAllStravaLiftHr(),
            hrSessions = dao.getAllHrSessions(),
            hcDaily = dao.getAllHealthConnectDaily(),
            hcExercises = dao.getAllHealthConnectExercises(),
            localRides = dao.getAllLocalRides(),
            maxHrBpm = credentials.userMaxHrBpm
        )
        AndroidInMemorySqlSession.create(snapshot)
    }

    /**
     * Re-executes a saved report's SQL query locally against a fresh in-memory snapshot with zero
     * Gemini API calls and re-hydrates KPIs, chart series, and formatted table rows.
     */
    suspend fun refreshSavedReport(saved: SavedReportEntity): Result<ReportSpec> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseSpec = json.decodeFromString<ReportSpec>(saved.reportSpecJson)
                val sql = saved.sqlQuery.ifBlank { baseSpec.sql.orEmpty() }.trim()
                require(sql.isNotBlank()) { "This saved report has no SQL query to refresh." }

                openSession().use { session ->
                    val queryResult = session.runSql(sql).getOrThrow()
                    ReportHydrator.hydrate(
                        template = baseSpec.copy(
                            title = saved.title,
                            prompt = saved.prompt,
                            sql = sql
                        ),
                        queryResult = queryResult
                    )
                }
            }
        }

    /**
     * Re-executes multiple saved reports inside ONE in-memory SQLite snapshot (zero Gemini calls),
     * used for automatic offline refresh of reports pinned to the Dashboard.
     */
    suspend fun refreshSavedReportsBatch(
        reports: List<SavedReportEntity>
    ): Map<String, Result<ReportSpec>> = withContext(Dispatchers.IO) {
        if (reports.isEmpty()) return@withContext emptyMap()
        val outcomes = linkedMapOf<String, Result<ReportSpec>>()
        openSession().use { session ->
            for (saved in reports) {
                outcomes[saved.id] = runCatching {
                    val baseSpec = json.decodeFromString<ReportSpec>(saved.reportSpecJson)
                    val sql = saved.sqlQuery.ifBlank { baseSpec.sql.orEmpty() }.trim()
                    require(sql.isNotBlank()) { "This saved report has no SQL query to refresh." }
                    val queryResult = session.runSql(sql).getOrThrow()
                    ReportHydrator.hydrate(
                        template = baseSpec.copy(
                            title = saved.title,
                            prompt = saved.prompt,
                            sql = sql
                        ),
                        queryResult = queryResult
                    )
                }
            }
        }
        outcomes
    }
}

private class AndroidInMemorySqlSession private constructor(
    private val db: SQLiteDatabase,
    private val snapshot: ReportingSnapshot
) : ReportingSqlSession {
    private val closed = AtomicBoolean(false)

    override fun searchExercises(query: String, limit: Int): List<ExerciseSearchHit> =
        ReportingDatasetBuilder.searchExercises(snapshot, query, limit)

    override fun runSql(sql: String): Result<SqlQueryResult> {
        if (closed.get()) {
            return Result.failure(IllegalStateException("Reporting session is closed."))
        }
        val validatedSql = SqlGuardrails.validateReadOnlySelect(sql).getOrElse {
            return Result.failure(it)
        }

        val signal = CancellationSignal()
        val timeoutFuture = timeoutExecutor.schedule(
            { signal.cancel() },
            SqlGuardrails.QUERY_TIMEOUT_MS,
            TimeUnit.MILLISECONDS
        )

        return try {
            db.rawQuery(validatedSql, null, signal).use { cursor ->
                val colNames = cursor.columnNames.toList()
                val rows = mutableListOf<List<SqlCell>>()
                var totalRows = 0
                var truncated = false
                while (cursor.moveToNext()) {
                    totalRows++
                    if (rows.size < SqlGuardrails.MAX_QUERY_ROWS) {
                        rows += readRow(cursor, colNames.size)
                    } else {
                        truncated = true
                        // Cap total count scan at 2,000 so pathological cross-joins stop fast.
                        if (totalRows >= 2_000) break
                    }
                }
                Result.success(
                    SqlQueryResult(
                        columns = colNames,
                        rows = rows,
                        totalRowCount = totalRows,
                        truncated = truncated
                    )
                )
            }
        } catch (t: Throwable) {
            Result.failure(
                IllegalArgumentException("SQL error: ${t.message ?: t.javaClass.simpleName}", t)
            )
        } finally {
            timeoutFuture.cancel(false)
        }
    }

    private fun readRow(cursor: Cursor, colCount: Int): List<SqlCell> =
        List(colCount) { idx ->
            when (cursor.getType(idx)) {
                Cursor.FIELD_TYPE_NULL -> SqlCell.NullValue
                Cursor.FIELD_TYPE_INTEGER -> SqlCell.IntValue(cursor.getLong(idx))
                Cursor.FIELD_TYPE_FLOAT -> SqlCell.RealValue(cursor.getDouble(idx))
                Cursor.FIELD_TYPE_STRING -> SqlCell.TextValue(cursor.getString(idx) ?: "")
                Cursor.FIELD_TYPE_BLOB -> SqlCell.TextValue("[blob]")
                else -> SqlCell.NullValue
            }
        }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { db.close() }
        }
    }

    companion object {
        private val timeoutExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "reporting-sql-timeout").apply { isDaemon = true }
        }

        fun create(snapshot: ReportingSnapshot): AndroidInMemorySqlSession {
            val db = SQLiteDatabase.create(null)
            try {
                db.beginTransaction()
                try {
                    ReportingSchemaSql.CREATE_STATEMENTS.forEach { db.execSQL(it) }
                    populateSets(db, snapshot.sets)
                    populateWorkouts(db, snapshot.workouts)
                    populateRides(db, snapshot.rides)
                    populateDailyRecovery(db, snapshot.dailyRecovery)
                    populateExternalExercises(db, snapshot.externalExercises)
                    populateExercises(db, snapshot.exercises)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                // Defense-in-depth: lock the ephemeral DB to read-only after population
                db.rawQuery("PRAGMA query_only = ON", null).use { it.moveToFirst() }
                return AndroidInMemorySqlSession(db, snapshot)
            } catch (t: Throwable) {
                runCatching { db.close() }
                throw t
            }
        }

        private fun populateSets(db: SQLiteDatabase, rows: List<ReportingSetRow>) {
            if (rows.isEmpty()) return
            val sql = """
                INSERT INTO rpt_sets (
                    workout_id, workout_title, local_date, month, week_start, day_of_week,
                    exercise_template_id, exercise_title, primary_muscle_group, secondary_muscles,
                    equipment, tonal_attachment, set_type, side, weight_lb, reps, rpe,
                    duration_seconds, distance_meters, load_basis, volume_lb, e1rm_lb, exercise_notes,
                    is_recovery
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """.trimIndent()
            db.compileStatement(sql).use { stmt ->
                for (r in rows) {
                    stmt.clearBindings()
                    stmt.bindString(1, r.workoutId)
                    stmt.bindString(2, r.workoutTitle)
                    stmt.bindString(3, r.localDate)
                    stmt.bindString(4, r.month)
                    stmt.bindString(5, r.weekStart)
                    stmt.bindString(6, r.dayOfWeek)
                    stmt.bindOptString(7, r.exerciseTemplateId)
                    stmt.bindString(8, r.exerciseTitle)
                    stmt.bindOptString(9, r.primaryMuscleGroup)
                    stmt.bindString(10, r.secondaryMuscles)
                    stmt.bindOptString(11, r.equipment)
                    stmt.bindOptString(12, r.tonalAttachment)
                    stmt.bindString(13, r.setType)
                    stmt.bindOptString(14, r.side)
                    stmt.bindOptDouble(15, r.weightLb)
                    stmt.bindOptLong(16, r.reps?.toLong())
                    stmt.bindOptDouble(17, r.rpe)
                    stmt.bindOptLong(18, r.durationSeconds?.toLong())
                    stmt.bindOptDouble(19, r.distanceMeters)
                    stmt.bindString(20, r.loadBasis)
                    stmt.bindDouble(21, r.volumeLb)
                    stmt.bindOptDouble(22, r.e1rmLb)
                    stmt.bindOptString(23, r.exerciseNotes)
                    stmt.bindLong(24, if (r.isRecovery) 1L else 0L)
                    stmt.executeInsert()
                }
            }
        }

        private fun populateWorkouts(db: SQLiteDatabase, rows: List<ReportingWorkoutRow>) {
            if (rows.isEmpty()) return
            val sql = """
                INSERT INTO rpt_workouts (
                    workout_id, title, local_date, month, week_start, duration_min,
                    working_sets, total_sets, volume_lb, avg_hr, max_hr, hr_source,
                    z1_pct, z2_pct, z3_pct, z4_pct, z5_pct,
                    recovery_floor_bpm, post_peak_drop_1m_bpm, source, is_recovery
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """.trimIndent()
            db.compileStatement(sql).use { stmt ->
                for (r in rows) {
                    stmt.clearBindings()
                    stmt.bindString(1, r.workoutId)
                    stmt.bindString(2, r.title)
                    stmt.bindString(3, r.localDate)
                    stmt.bindString(4, r.month)
                    stmt.bindString(5, r.weekStart)
                    stmt.bindLong(6, r.durationMin.toLong())
                    stmt.bindLong(7, r.workingSets.toLong())
                    stmt.bindLong(8, r.totalSets.toLong())
                    stmt.bindDouble(9, r.volumeLb)
                    stmt.bindOptLong(10, r.avgHr?.toLong())
                    stmt.bindOptLong(11, r.maxHr?.toLong())
                    stmt.bindOptString(12, r.hrSource)
                    stmt.bindOptLong(13, r.z1Pct?.toLong())
                    stmt.bindOptLong(14, r.z2Pct?.toLong())
                    stmt.bindOptLong(15, r.z3Pct?.toLong())
                    stmt.bindOptLong(16, r.z4Pct?.toLong())
                    stmt.bindOptLong(17, r.z5Pct?.toLong())
                    stmt.bindOptLong(18, r.recoveryFloorBpm?.toLong())
                    stmt.bindOptLong(19, r.postPeakDrop1mBpm?.toLong())
                    stmt.bindString(20, r.source)
                    stmt.bindLong(21, if (r.isRecovery) 1L else 0L)
                    stmt.executeInsert()
                }
            }
        }

        private fun populateRides(db: SQLiteDatabase, rows: List<ReportingRideRow>) {
            if (rows.isEmpty()) return
            val sql = """
                INSERT INTO rpt_rides (
                    ride_id, name, local_date, month, moving_min, distance_km, calories_kcal,
                    avg_cadence_rpm, avg_watts, max_watts, avg_hr, max_hr,
                    vpr_summary, avg_vpr_level, interval_label, sprint_count,
                    avg_sprint_rpm, min_sprint_rpm, avg_sprint_watts, best_sprint_watts, is_local_ble
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """.trimIndent()
            db.compileStatement(sql).use { stmt ->
                for (r in rows) {
                    stmt.clearBindings()
                    stmt.bindString(1, r.rideId)
                    stmt.bindString(2, r.name)
                    stmt.bindString(3, r.localDate)
                    stmt.bindString(4, r.month)
                    stmt.bindDouble(5, r.movingMin)
                    stmt.bindDouble(6, r.distanceKm)
                    stmt.bindOptLong(7, r.caloriesKcal?.toLong())
                    stmt.bindOptDouble(8, r.avgCadenceRpm)
                    stmt.bindOptDouble(9, r.avgWatts)
                    stmt.bindOptLong(10, r.maxWatts?.toLong())
                    stmt.bindOptLong(11, r.avgHr?.toLong())
                    stmt.bindOptLong(12, r.maxHr?.toLong())
                    stmt.bindOptString(13, r.vprSummary)
                    stmt.bindOptDouble(14, r.avgVprLevel)
                    stmt.bindOptString(15, r.intervalLabel)
                    stmt.bindOptLong(16, r.sprintCount?.toLong())
                    stmt.bindOptDouble(17, r.avgSprintRpm)
                    stmt.bindOptDouble(18, r.minSprintRpm)
                    stmt.bindOptDouble(19, r.avgSprintWatts)
                    stmt.bindOptLong(20, r.bestSprintWatts?.toLong())
                    stmt.bindLong(21, if (r.isLocalBle) 1L else 0L)
                    stmt.executeInsert()
                }
            }
        }

        private fun populateDailyRecovery(db: SQLiteDatabase, rows: List<ReportingDailyRecoveryRow>) {
            if (rows.isEmpty()) return
            val sql = """
                INSERT INTO rpt_daily_recovery (
                    local_date, month, bodyweight_lb, body_fat_pct,
                    sleep_min, deep_sleep_min, rem_sleep_min, light_sleep_min, awake_sleep_min,
                    resting_hr_bpm, hrv_rmssd_ms, steps, active_kcal, total_kcal
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """.trimIndent()
            db.compileStatement(sql).use { stmt ->
                for (r in rows) {
                    stmt.clearBindings()
                    stmt.bindString(1, r.localDate)
                    stmt.bindString(2, r.month)
                    stmt.bindOptDouble(3, r.bodyweightLb)
                    stmt.bindOptDouble(4, r.bodyFatPct)
                    stmt.bindOptLong(5, r.sleepMin?.toLong())
                    stmt.bindOptLong(6, r.deepSleepMin?.toLong())
                    stmt.bindOptLong(7, r.remSleepMin?.toLong())
                    stmt.bindOptLong(8, r.lightSleepMin?.toLong())
                    stmt.bindOptLong(9, r.awakeSleepMin?.toLong())
                    stmt.bindOptLong(10, r.restingHrBpm?.toLong())
                    stmt.bindOptDouble(11, r.hrvRmssdMs)
                    stmt.bindOptLong(12, r.steps)
                    stmt.bindOptLong(13, r.activeKcal?.toLong())
                    stmt.bindOptLong(14, r.totalKcal?.toLong())
                    stmt.executeInsert()
                }
            }
        }

        private fun populateExternalExercises(db: SQLiteDatabase, rows: List<ReportingExternalExerciseRow>) {
            if (rows.isEmpty()) return
            val sql = """
                INSERT INTO rpt_external_exercises (
                    local_date, month, title, exercise_type, duration_min,
                    avg_hr, max_hr, active_kcal, distance_meters, source_package
                ) VALUES (?,?,?,?,?,?,?,?,?,?)
            """.trimIndent()
            db.compileStatement(sql).use { stmt ->
                for (r in rows) {
                    stmt.clearBindings()
                    stmt.bindString(1, r.localDate)
                    stmt.bindString(2, r.month)
                    stmt.bindString(3, r.title)
                    stmt.bindString(4, r.exerciseType)
                    stmt.bindLong(5, r.durationMin.toLong())
                    stmt.bindOptLong(6, r.avgHr?.toLong())
                    stmt.bindOptLong(7, r.maxHr?.toLong())
                    stmt.bindOptLong(8, r.activeKcal?.toLong())
                    stmt.bindOptDouble(9, r.distanceMeters)
                    stmt.bindString(10, r.sourcePackage)
                    stmt.executeInsert()
                }
            }
        }

        private fun populateExercises(db: SQLiteDatabase, rows: List<ReportingExerciseRow>) {
            if (rows.isEmpty()) return
            val sql = """
                INSERT INTO rpt_exercises (
                    id, title, primary_muscle_group, secondary_muscles,
                    equipment, tonal_attachment, load_basis, is_custom, is_archived
                ) VALUES (?,?,?,?,?,?,?,?,?)
            """.trimIndent()
            db.compileStatement(sql).use { stmt ->
                for (r in rows) {
                    stmt.clearBindings()
                    stmt.bindString(1, r.id)
                    stmt.bindString(2, r.title)
                    stmt.bindOptString(3, r.primaryMuscleGroup)
                    stmt.bindString(4, r.secondaryMuscles)
                    stmt.bindOptString(5, r.equipment)
                    stmt.bindOptString(6, r.tonalAttachment)
                    stmt.bindString(7, r.loadBasis)
                    stmt.bindLong(8, if (r.isCustom) 1L else 0L)
                    stmt.bindLong(9, if (r.isArchived) 1L else 0L)
                    stmt.executeInsert()
                }
            }
        }

        private fun SQLiteStatement.bindOptString(index: Int, value: String?) {
            if (value == null) bindNull(index) else bindString(index, value)
        }

        private fun SQLiteStatement.bindOptLong(index: Int, value: Long?) {
            if (value == null) bindNull(index) else bindLong(index, value)
        }

        private fun SQLiteStatement.bindOptDouble(index: Int, value: Double?) {
            if (value == null || !value.isFinite()) bindNull(index) else bindDouble(index, value)
        }
    }
}
