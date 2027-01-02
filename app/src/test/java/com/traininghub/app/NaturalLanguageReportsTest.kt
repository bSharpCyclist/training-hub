package com.traininghub.app

import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.remote.gemini.GeminiApiService
import com.traininghub.app.data.remote.gemini.GeminiCandidate
import com.traininghub.app.data.remote.gemini.GeminiContent
import com.traininghub.app.data.remote.gemini.GeminiFunctionCall
import com.traininghub.app.data.remote.gemini.GeminiGenerateRequest
import com.traininghub.app.data.remote.gemini.GeminiGenerateResponse
import com.traininghub.app.data.remote.gemini.GeminiModelsResponse
import com.traininghub.app.data.remote.gemini.GeminiPart
import com.traininghub.app.data.remote.gemini.GeminiTool
import com.traininghub.app.data.reporting.ExerciseSearchHit
import com.traininghub.app.data.reporting.ReportChartSpec
import com.traininghub.app.data.reporting.ReportHydrator
import com.traininghub.app.data.reporting.ReportKpi
import com.traininghub.app.data.reporting.ReportSeriesColumnSpec
import com.traininghub.app.data.reporting.ReportSessionFactory
import com.traininghub.app.data.reporting.ReportSpec
import com.traininghub.app.data.reporting.ReportingDatasetBuilder
import com.traininghub.app.data.reporting.ReportingSqlSession
import com.traininghub.app.data.reporting.SqlCell
import com.traininghub.app.data.reporting.SqlGuardrails
import com.traininghub.app.data.reporting.SqlQueryResult
import com.traininghub.app.data.repository.GeminiCoachRepository
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class NaturalLanguageReportsTest {

    // --- SqlGuardrails ---

    @Test
    fun `SqlGuardrails allows read-only SELECT, CTE, comments, trailing semicolon, and safe literals`() {
        val select = SqlGuardrails.validateReadOnlySelect("SELECT month, SUM(volume_lb) FROM rpt_sets GROUP BY month;")
        assertTrue(select.isSuccess)
        assertEquals("SELECT month, SUM(volume_lb) FROM rpt_sets GROUP BY month", select.getOrThrow())

        val cte = SqlGuardrails.validateReadOnlySelect(
            """
            -- Monthly summary comment with DROP word ignored
            /* Multi-line delete comment ignored */
            WITH base AS (
                SELECT month, volume_lb FROM rpt_sets WHERE exercise_notes LIKE '%drop set%'
            )
            SELECT month, SUM(volume_lb) AS vol FROM base GROUP BY month ORDER BY month ASC
            """.trimIndent()
        )
        assertTrue("Expected CTE with safe literal/comments to pass: $cte", cte.isSuccess)
    }

    @Test
    fun `SqlGuardrails rejects destructive statements, PRAGMAs, ATTACH, and multi-statement injection`() {
        val badQueries = listOf(
            "",
            "   ",
            "DELETE FROM rpt_sets",
            "UPDATE rpt_sets SET volume_lb = 0",
            "INSERT INTO rpt_sets VALUES (1)",
            "DROP TABLE rpt_sets",
            "ALTER TABLE rpt_sets ADD COLUMN x INT",
            "CREATE TABLE hack (a INT)",
            "PRAGMA table_info(rpt_sets)",
            "ATTACH DATABASE '/data/data/x.db' AS secret",
            "SELECT * FROM rpt_sets; DROP TABLE rpt_sets"
        )
        badQueries.forEach { sql ->
            val res = SqlGuardrails.validateReadOnlySelect(sql)
            assertTrue("Expected SQL to be rejected: '$sql'", res.isFailure)
        }
    }

    @Test
    fun `SqlGuardrails enforces JSON char budget with truncated flag`() {
        val rows = (1..200).map { i ->
            listOf(
                SqlCell.TextValue("2026-01-${"%02d".format((i % 28) + 1)}"),
                SqlCell.TextValue("A".repeat(180))
            )
        }
        val result = SqlQueryResult(
            columns = listOf("date", "payload"),
            rows = rows,
            totalRowCount = 200,
            truncated = false
        )
        val jsonObj = SqlGuardrails.toToolResponseJson(result, maxChars = 2_000)
        assertEquals("true", jsonObj["truncated"].toString())
        assertTrue(jsonObj["row_count"].toString().toInt() < 200)
        assertNotNull(jsonObj["hint"])
    }

    // --- ReportingDatasetBuilder ---

    @Test
    fun `ReportingDatasetBuilder matches TrainingAnalyticsEngine volume and e1RM formulas`() {
        val zone = ZoneId.of("UTC")
        val dayMs = LocalDate.of(2026, 6, 15).atStartOfDay(zone).toInstant().toEpochMilli() + 3600_000L
        val bodyweights = listOf(
            BodyMeasurementEntity(date = "2026-06-01", weightKg = 80.0, weightLb = 176.4, source = "LOCAL")
        )
        val workouts = listOf(
            WorkoutEntity(
                id = "w1",
                title = "Upper",
                description = null,
                startTimeIso = "2026-06-15T01:00:00Z",
                endTimeIso = "2026-06-15T02:00:00Z",
                startEpochMs = dayMs,
                endEpochMs = dayMs + 3600_000L,
                updatedAtIso = null,
                source = "LOCAL"
            ),
            WorkoutEntity(
                id = "w_live",
                title = "Live Draft",
                description = null,
                startTimeIso = "2026-06-15T03:00:00Z",
                endTimeIso = "2026-06-15T03:30:00Z",
                startEpochMs = dayMs + 7200_000L,
                endEpochMs = dayMs + 9000_000L,
                updatedAtIso = null,
                source = "LOCAL",
                isInProgress = true
            )
        )
        val templates = listOf(
            ExerciseTemplateEntity(id = "t_bench", title = "Bench Press (Barbell)", type = "weight_reps", primaryMuscleGroup = "chest", equipment = "barbell", isCustom = false, loadBasis = "TOTAL_LOAD"),
            ExerciseTemplateEntity(id = "t_db", title = "Incline Dumbbell Press", type = "weight_reps", primaryMuscleGroup = "chest", equipment = "dumbbell", isCustom = false, loadBasis = "PER_HAND_BILATERAL"),
            ExerciseTemplateEntity(id = "t_pull", title = "Pull Up", type = "bodyweight_weighted", primaryMuscleGroup = "lats", equipment = "none", isCustom = false, loadBasis = "BODYWEIGHT_WEIGHTED", bodyweightFactor = 1.0)
        )
        val sets = listOf(
            WorkoutSetEntity(
                id = "s1", workoutId = "w1", workoutTitle = "Upper",
                startTimeIso = "2026-06-15T01:00:00Z", endTimeIso = "2026-06-15T02:00:00Z",
                startEpochMs = dayMs, endEpochMs = dayMs + 3600_000L,
                exerciseIndex = 0, exerciseTitle = "Bench Press (Barbell)", exerciseTemplateId = "t_bench",
                exerciseType = "weight_reps", exerciseNotes = null,
                setIndex = 0, setType = "normal", weightKg = 100.0 * TrainingConfig.KG_PER_LB, reps = 5,
                rpe = 8.0, durationSeconds = null, distanceMeters = null, loadBasis = "TOTAL_LOAD"
            ),
            WorkoutSetEntity(
                id = "s2", workoutId = "w1", workoutTitle = "Upper",
                startTimeIso = "2026-06-15T01:00:00Z", endTimeIso = "2026-06-15T02:00:00Z",
                startEpochMs = dayMs, endEpochMs = dayMs + 3600_000L,
                exerciseIndex = 1, exerciseTitle = "Incline Dumbbell Press", exerciseTemplateId = "t_db",
                exerciseType = "weight_reps", exerciseNotes = null,
                setIndex = 0, setType = "warmup", weightKg = 30.0 * TrainingConfig.KG_PER_LB, reps = 12,
                rpe = null, durationSeconds = null, distanceMeters = null, loadBasis = "PER_HAND_BILATERAL"
            ),
            WorkoutSetEntity(
                id = "s3", workoutId = "w1", workoutTitle = "Upper",
                startTimeIso = "2026-06-15T01:00:00Z", endTimeIso = "2026-06-15T02:00:00Z",
                startEpochMs = dayMs, endEpochMs = dayMs + 3600_000L,
                exerciseIndex = 2, exerciseTitle = "Pull Up", exerciseTemplateId = "t_pull",
                exerciseType = "bodyweight_weighted", exerciseNotes = null,
                setIndex = 0, setType = "normal", weightKg = 20.0 * TrainingConfig.KG_PER_LB, reps = 8,
                rpe = 9.0, durationSeconds = null, distanceMeters = null, loadBasis = "BODYWEIGHT_WEIGHTED",
                bodyweightFactor = 1.0
            ),
            // Should be excluded (in-progress workout)
            WorkoutSetEntity(
                id = "s_live", workoutId = "w_live", workoutTitle = "Live Draft",
                startTimeIso = "2026-06-15T03:00:00Z", endTimeIso = "2026-06-15T03:30:00Z",
                startEpochMs = dayMs + 7200_000L, endEpochMs = dayMs + 9000_000L,
                exerciseIndex = 0, exerciseTitle = "Bench Press (Barbell)", exerciseTemplateId = "t_bench",
                exerciseType = "weight_reps", exerciseNotes = null,
                setIndex = 0, setType = "normal", weightKg = 100.0, reps = 5,
                rpe = null, durationSeconds = null, distanceMeters = null, loadBasis = "TOTAL_LOAD"
            )
        )

        val snapshot = ReportingDatasetBuilder.buildSnapshot(
            workouts = workouts,
            sets = sets,
            templates = templates,
            bodyweights = bodyweights,
            rides = emptyList(),
            streams = emptyList(),
            liftHr = emptyList(),
            hrSessions = emptyList(),
            hcDaily = emptyList(),
            hcExercises = emptyList(),
            localRides = emptyList(),
            zoneId = zone,
            nowEpochMs = dayMs + 10_000_000L
        )

        assertEquals(3, snapshot.sets.size)
        val bench = snapshot.sets.first { it.exerciseTemplateId == "t_bench" }
        val db = snapshot.sets.first { it.exerciseTemplateId == "t_db" }
        val pull = snapshot.sets.first { it.exerciseTemplateId == "t_pull" }

        assertEquals("2026-06", bench.month)
        assertEquals("2026-06-15", bench.localDate)
        assertEquals("2026-06-15", bench.weekStart) // Monday

        val mergedBw = TrainingAnalyticsEngine.mergeBodyweights(bodyweights)
        assertEquals(
            TrainingAnalyticsEngine.computeSetVolumeLb(sets[0], mergedBw, zone),
            bench.volumeLb,
            0.01
        )
        assertEquals(
            TrainingAnalyticsEngine.computeSetVolumeLb(sets[1], mergedBw, zone),
            db.volumeLb,
            0.01
        )
        assertEquals(720.0, db.volumeLb, 0.5) // 30 lb/hand * 2 * 12 reps
        assertNull("Warmup set must have null e1RM", db.e1rmLb)
        assertEquals((176.4 + 20.0) * 8.0, pull.volumeLb, 0.5)
        assertEquals(
            TrainingAnalyticsEngine.computeSetE1rmLb(sets[2], mergedBw, zone)!!,
            pull.e1rmLb!!,
            0.01
        )

        // searchExercises ranks logged matches and finds fuzzy tokens
        val hits = ReportingDatasetBuilder.searchExercises(snapshot, "incline dumbbell")
        assertTrue(hits.isNotEmpty())
        assertEquals("Incline Dumbbell Press", hits.first().title)
        assertEquals(1, hits.first().sessionCount)
        assertEquals("2026-06-15", hits.first().lastDate)
    }

    // --- ReportHydrator ---

    @Test
    fun `ReportHydrator hydrates grouped series, KPI aggregations, and updates cleanly on offline refresh`() {
        val template = ReportSpec(
            title = "Monthly Volume by Equipment",
            summary = "Strong upward trend.",
            sql = "SELECT month, equipment, vol FROM monthly_eq",
            kpis = listOf(
                ReportKpi(label = "Total Volume", column = "vol", agg = "sum", unit = "lb"),
                ReportKpi(label = "Peak Month", column = "vol", agg = "max", unit = "lb", detailColumn = "month"),
                ReportKpi(label = "Avg Row", column = "vol", agg = "avg", unit = "lb"),
                ReportKpi(label = "Change", column = "vol", agg = "delta_pct", detailColumn = "month")
            ),
            chart = ReportChartSpec(
                type = "bar",
                xColumn = "month",
                seriesGroupColumn = "equipment",
                seriesColumns = listOf(ReportSeriesColumnSpec(column = "vol", label = "Volume")),
                yUnit = "lb"
            )
        )

        val result1 = SqlQueryResult(
            columns = listOf("month", "equipment", "vol"),
            rows = listOf(
                listOf(SqlCell.TextValue("2026-04"), SqlCell.TextValue("Barbell"), SqlCell.RealValue(10_000.0)),
                listOf(SqlCell.TextValue("2026-04"), SqlCell.TextValue("Tonal"), SqlCell.RealValue(4_000.0)),
                listOf(SqlCell.TextValue("2026-05"), SqlCell.TextValue("Barbell"), SqlCell.RealValue(12_000.0))
            ),
            totalRowCount = 3,
            truncated = false
        )

        val hydrated = ReportHydrator.hydrate(template, result1, nowMs = 100L)
        assertEquals("stacked_bar", hydrated.chart?.type)
        assertEquals(listOf("2026-04", "2026-05"), hydrated.chart?.xCategories)
        assertEquals(2, hydrated.chart?.series?.size)
        assertEquals("Barbell", hydrated.chart?.series?.first()?.name)
        assertEquals("26,000 lb", hydrated.kpis[0].value)
        assertEquals("12,000 lb", hydrated.kpis[1].value)
        assertEquals("2026-05", hydrated.kpis[1].detail)
        assertEquals("8,667 lb", hydrated.kpis[2].value)
        assertEquals("+20.0%", hydrated.kpis[3].value)

        // Simulate offline refresh with a newly logged workout increasing May volume
        val result2 = result1.copy(
            rows = result1.rows + listOf(
                listOf(SqlCell.TextValue("2026-06"), SqlCell.TextValue("Barbell"), SqlCell.RealValue(15_000.0))
            ),
            totalRowCount = 4
        )
        val refreshed = ReportHydrator.hydrate(hydrated, result2, nowMs = 200L)
        assertEquals("41,000 lb", refreshed.kpis[0].value)
        assertEquals("2026-06", refreshed.kpis[1].detail)
        assertEquals(3, refreshed.chart?.xCategories?.size)

        val plainText = ReportHydrator.formatReportAsPlainText(refreshed)
        assertTrue(plainText.contains("Monthly Volume by Equipment"))
        assertTrue(plainText.contains("41,000 lb"))
        assertTrue(plainText.contains("2026-06"))
        assertTrue(plainText.contains("Month"))
        assertTrue(plainText.contains("Volume"))
    }

    @Test
    fun `ReportHydrator formats friendly headers and computes compact widths while preserving raw SQL bindings`() {
        assertEquals("Date", ReportHydrator.formatColumnHeader("local_date"))
        assertEquals("Week", ReportHydrator.formatColumnHeader("week_start"))
        assertEquals("Muscle Group", ReportHydrator.formatColumnHeader("primary_muscle_group"))
        assertEquals("HRV (ms)", ReportHydrator.formatColumnHeader("hrv_rmssd_ms"))
        assertEquals("Body Fat (%)", ReportHydrator.formatColumnHeader("body_fat_pct"))
        assertEquals("Avg Sprint RPM", ReportHydrator.formatColumnHeader("avg_sprint_rpm"))
        assertEquals("Total Volume (lb)", ReportHydrator.formatColumnHeader("total_volume_lb"))
        assertEquals("Peak e1RM (lb)", ReportHydrator.formatColumnHeader("peakE1rmLb"))
        assertEquals("Resting HR (bpm)", ReportHydrator.formatColumnHeader("restingHrBpm"))
        assertEquals("Volume (lb)", ReportHydrator.formatColumnHeader("Volume (lb)"))
        assertEquals("Avg VPR Level", ReportHydrator.formatColumnHeader("avg_vpr_level"))

        val widths = ReportHydrator.computeColumnWidthsDp(
            columns = listOf("month", "exercise_title", "total_sets"),
            rows = listOf(
                listOf("2026-05", "Bulgarian Split Squat (Dumbbell)", "4"),
                listOf("2026-06", "Incline Dumbbell Press", "12")
            ),
            numericColumnIndices = listOf(2)
        )
        assertEquals(3, widths.size)
        assertTrue("Month width should be 80..100: ${widths[0]}", widths[0] in 80..100)
        assertTrue("Exercise width should be 92..156: ${widths[1]}", widths[1] in 92..156)
        assertTrue("Sets width should be 72..104: ${widths[2]}", widths[2] in 72..104)
        assertTrue("Numeric column should be narrower than long text column: $widths", widths[2] < widths[1])

        // Verify hydrate maps table headers to display names while still resolving raw snake_case columns for KPIs/chart
        val spec = ReportSpec(
            title = "Top Exercises",
            sql = "SELECT exercise_title, total_volume_lb FROM rpt_sets",
            kpis = listOf(ReportKpi(label = "Total", column = "total_volume_lb", agg = "sum", unit = "lb")),
            chart = ReportChartSpec(
                type = "bar",
                xColumn = "exercise_title",
                seriesColumns = listOf(ReportSeriesColumnSpec(column = "total_volume_lb", label = "Volume")),
                yUnit = "lb"
            )
        )
        val res = SqlQueryResult(
            columns = listOf("exercise_title", "total_volume_lb"),
            rows = listOf(
                listOf(SqlCell.TextValue("Bench Press"), SqlCell.RealValue(8_000.0)),
                listOf(SqlCell.TextValue("Squat"), SqlCell.RealValue(10_000.0))
            ),
            totalRowCount = 2,
            truncated = false
        )
        val hydrated = ReportHydrator.hydrate(spec, res, nowMs = 1L)
        assertEquals(listOf("Exercise", "Total Volume (lb)"), hydrated.table?.columns)
        assertEquals("18,000 lb", hydrated.kpis.single().value)
        assertEquals(listOf("Bench Press", "Squat"), hydrated.chart?.xCategories)
        assertEquals(listOf(8_000.0, 10_000.0), hydrated.chart?.series?.single()?.values)
    }

    // --- GeminiCoachRepository multi-turn tool loop ---

    private class FakeGeminiApi(private val responses: List<GeminiGenerateResponse>) : GeminiApiService {
        val capturedRequests = mutableListOf<GeminiGenerateRequest>()
        private var idx = 0

        override suspend fun listModels(apiKey: String, pageSize: Int): GeminiModelsResponse =
            GeminiModelsResponse()

        override suspend fun generateContent(
            model: String,
            apiKey: String,
            request: GeminiGenerateRequest
        ): GeminiGenerateResponse {
            capturedRequests += request
            return responses.getOrElse(idx++) { responses.last() }
        }
    }

    private class FakeReportSession(
        private val sqlHandler: (String) -> Result<SqlQueryResult>
    ) : ReportingSqlSession {
        var closed = false
        val executedSql = mutableListOf<String>()

        override fun searchExercises(query: String, limit: Int): List<ExerciseSearchHit> =
            listOf(
                ExerciseSearchHit(
                    templateId = "t_bench",
                    title = "Bench Press (Barbell)",
                    equipment = "barbell",
                    primaryMuscleGroup = "chest",
                    loadBasis = "TOTAL_LOAD",
                    sessionCount = 12,
                    setCount = 48,
                    firstDate = "2026-01-05",
                    lastDate = "2026-06-20"
                )
            )

        override fun runSql(sql: String): Result<SqlQueryResult> {
            executedSql += sql
            return sqlHandler(sql)
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun `runToolLoop handles multi-turn search, SQL self-healing, thoughtSignature pass-through, and render_report`() = runTest {
        val sig1 = "opaque_sig_round_1"
        val sig2 = "opaque_sig_round_2"
        val fakeApi = FakeGeminiApi(
            listOf(
                // Round 1: search_exercises with thoughtSignature
                GeminiGenerateResponse(
                    candidates = listOf(
                        GeminiCandidate(
                            content = GeminiContent(
                                role = "model",
                                parts = listOf(
                                    GeminiPart(
                                        thoughtSignature = sig1,
                                        functionCall = GeminiFunctionCall(
                                            id = "c1",
                                            name = GeminiCoachRepository.TOOL_SEARCH_EXERCISES,
                                            args = buildJsonObject { put("query", "bench") }
                                        )
                                    )
                                )
                            )
                        )
                    )
                ),
                // Round 2: bad SQL -> app returns error -> Gemini self-heals in Round 3
                GeminiGenerateResponse(
                    candidates = listOf(
                        GeminiCandidate(
                            content = GeminiContent(
                                role = "model",
                                parts = listOf(
                                    GeminiPart(
                                        thoughtSignature = sig2,
                                        functionCall = GeminiFunctionCall(
                                            id = "c2",
                                            name = GeminiCoachRepository.TOOL_RUN_REPORT_SQL,
                                            args = buildJsonObject { put("sql", "SELECT bad_col FROM rpt_sets") }
                                        )
                                    )
                                )
                            )
                        )
                    )
                ),
                // Round 3: render_report with good SQL + coaching text
                GeminiGenerateResponse(
                    candidates = listOf(
                        GeminiCandidate(
                            content = GeminiContent(
                                role = "model",
                                parts = listOf(
                                    GeminiPart(text = "Your bench volume jumped 20% in February."),
                                    GeminiPart(
                                        functionCall = GeminiFunctionCall(
                                            id = "c3",
                                            name = GeminiCoachRepository.TOOL_RENDER_REPORT,
                                            args = buildJsonObject {
                                                put("title", "Monthly Bench Volume")
                                                put("summary", "Steady climb across Q1.")
                                                put("sql", "SELECT month, SUM(volume_lb) AS vol FROM rpt_sets GROUP BY month")
                                                put("kpis", buildJsonArray {
                                                    add(buildJsonObject {
                                                        put("label", "Total")
                                                        put("column", "vol")
                                                        put("agg", "sum")
                                                        put("unit", "lb")
                                                    })
                                                })
                                                put("chart", buildJsonObject {
                                                    put("type", "bar")
                                                    put("x_column", "month")
                                                    put("y_unit", "lb")
                                                })
                                            }
                                        )
                                    )
                                )
                            )
                        )
                    )
                )
            )
        )

        val session = FakeReportSession { sql ->
            if (sql.contains("bad_col")) {
                Result.failure(IllegalArgumentException("no such column: bad_col"))
            } else {
                Result.success(
                    SqlQueryResult(
                        columns = listOf("month", "vol"),
                        rows = listOf(
                            listOf(SqlCell.TextValue("2026-01"), SqlCell.RealValue(5_000.0)),
                            listOf(SqlCell.TextValue("2026-02"), SqlCell.RealValue(6_000.0))
                        ),
                        totalRowCount = 2,
                        truncated = false
                    )
                )
            }
        }
        val statusEvents = mutableListOf<String>()
        val tools = listOf(
            GeminiTool(
                listOf(
                    GeminiCoachRepository.searchExercisesDeclaration(),
                    GeminiCoachRepository.runReportSqlDeclaration(),
                    GeminiCoachRepository.renderReportDeclaration()
                )
            )
        )

        val outcome = GeminiCoachRepository.runToolLoop(
            model = "gemini-4-hydrogen",
            apiKey = "test-key",
            systemPrompt = "sys",
            initialContents = listOf(GeminiContent(role = "user", parts = listOf(GeminiPart(text = "Monthly bench volume")))),
            tools = tools,
            geminiApi = fakeApi,
            reportSessionFactory = ReportSessionFactory { session },
            templates = emptyList(),
            folders = emptyList(),
            userPrompt = "Monthly bench volume",
            onStatusUpdate = { statusEvents += it }
        )

        assertTrue("Session must always be closed", session.closed)
        assertEquals(3, fakeApi.capturedRequests.size)
        // Verify thoughtSignature sig1 was preserved verbatim when echoed into request 2
        val req2Parts = fakeApi.capturedRequests[1].contents.flatMap { it.parts }
        assertTrue(req2Parts.any { it.thoughtSignature == sig1 })
        // Verify SQL error was sent back in request 3's functionResponse
        val req3Responses = fakeApi.capturedRequests[2].contents.flatMap { it.parts }.mapNotNull { it.functionResponse }
        assertTrue(req3Responses.any { it.response["error"]?.toString()?.contains("bad_col") == true })
        assertTrue(statusEvents.isNotEmpty())

        assertNotNull(outcome.report)
        assertEquals("Monthly Bench Volume", outcome.report!!.title)
        assertEquals("11,000 lb", outcome.report!!.kpis.first().value)
        assertEquals(listOf("2026-01", "2026-02"), outcome.report!!.chart?.xCategories)
        assertTrue(outcome.replyText.contains("20%"))
        assertNull(outcome.draft)
    }

    @Test
    fun `runToolLoop terminates safely at maxRounds on repeated lookup calls`() = runTest {
        val endlessLookup = GeminiGenerateResponse(
            candidates = listOf(
                GeminiCandidate(
                    content = GeminiContent(
                        role = "model",
                        parts = listOf(
                            GeminiPart(
                                functionCall = GeminiFunctionCall(
                                    name = GeminiCoachRepository.TOOL_SEARCH_EXERCISES,
                                    args = buildJsonObject { put("query", "squat") }
                                )
                            )
                        )
                    ),
                    finishReason = "STOP"
                )
            )
        )
        val fakeApi = FakeGeminiApi(listOf(endlessLookup))
        val session = FakeReportSession { Result.failure(IllegalStateException("unused")) }

        val outcome = GeminiCoachRepository.runToolLoop(
            model = "gemini-3.8-flash",
            apiKey = "test-key",
            systemPrompt = "sys",
            initialContents = listOf(GeminiContent(role = "user", parts = listOf(GeminiPart(text = "loop")))),
            tools = emptyList(),
            geminiApi = fakeApi,
            reportSessionFactory = ReportSessionFactory { session },
            templates = emptyList(),
            folders = emptyList(),
            userPrompt = "loop",
            maxRounds = 3
        )

        assertEquals(3, fakeApi.capturedRequests.size)
        assertTrue(session.closed)
        assertFalse(outcome.replyText.isBlank())
    }

    @Test
    fun `reporting schema, prompt, and dataset builder expose is_recovery and null e1rm with preserved volume`() {
        val ddl = com.traininghub.app.data.reporting.ReportingSchemaSql.CREATE_STATEMENTS.joinToString("\n")
        val rptSetsDdl = com.traininghub.app.data.reporting.ReportingSchemaSql.CREATE_STATEMENTS
            .first { it.contains("rpt_sets") }
        val rptWorkoutsDdl = com.traininghub.app.data.reporting.ReportingSchemaSql.CREATE_STATEMENTS
            .first { it.contains("rpt_workouts") }
        assertTrue("rpt_sets must include is_recovery", rptSetsDdl.contains("is_recovery INTEGER NOT NULL"))
        assertTrue("rpt_workouts must include is_recovery", rptWorkoutsDdl.contains("is_recovery INTEGER NOT NULL"))
        assertTrue(ddl.contains("rpt_sets"))

        val promptSection = com.traininghub.app.data.reporting.ReportSchemaPrompt.buildPromptSection("2026-12-28")
        assertTrue("Prompt must document is_recovery", promptSection.contains("is_recovery"))
        assertTrue("Prompt must document 'recovery' set type", promptSection.contains("'recovery'"))

        val zone = ZoneId.of("UTC")
        val dayMs = LocalDate.of(2026, 12, 28).atStartOfDay(zone).toInstant().toEpochMilli() + 3600_000L
        val workouts = listOf(
            WorkoutEntity(
                id = "w_rec",
                title = "Deload Session",
                description = null,
                startTimeIso = "2026-12-28T01:00:00Z",
                endTimeIso = "2026-12-28T01:40:00Z",
                startEpochMs = dayMs,
                endEpochMs = dayMs + 2400_000L,
                updatedAtIso = null,
                source = "LOCAL",
                isRecovery = true
            )
        )
        val sets = listOf(
            WorkoutSetEntity(
                id = "s_rec",
                workoutId = "w_rec",
                workoutTitle = "Deload Session",
                startTimeIso = "2026-12-28T01:00:00Z",
                endTimeIso = "2026-12-28T01:40:00Z",
                startEpochMs = dayMs,
                endEpochMs = dayMs + 2400_000L,
                exerciseIndex = 0,
                exerciseTitle = "Bench Press (Barbell)",
                exerciseTemplateId = "t_bench",
                exerciseType = "weight_reps",
                exerciseNotes = null,
                setIndex = 0,
                setType = "recovery",
                weightKg = 135.0 * TrainingConfig.KG_PER_LB,
                reps = 8,
                rpe = 5.0,
                durationSeconds = null,
                distanceMeters = null,
                loadBasis = "TOTAL_LOAD"
            )
        )
        val snapshot = ReportingDatasetBuilder.buildSnapshot(
            workouts = workouts,
            sets = sets,
            templates = emptyList(),
            bodyweights = emptyList(),
            rides = emptyList(),
            streams = emptyList(),
            liftHr = emptyList(),
            hrSessions = emptyList(),
            hcDaily = emptyList(),
            hcExercises = emptyList(),
            localRides = emptyList(),
            zoneId = zone,
            nowEpochMs = dayMs + 10_000_000L
        )
        assertTrue(snapshot.workouts.single().isRecovery)
        val recSet = snapshot.sets.single()
        assertTrue(recSet.isRecovery)
        assertEquals("recovery", recSet.setType)
        assertTrue("Recovery set volume must be preserved", recSet.volumeLb > 0.0)
        assertNull("Recovery set e1rmLb must be null", recSet.e1rmLb)
    }
}
