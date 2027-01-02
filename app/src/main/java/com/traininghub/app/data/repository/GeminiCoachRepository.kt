package com.traininghub.app.data.repository

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.CoachMessageEntity
import com.traininghub.app.data.local.CoachThreadEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.local.TrainingDao
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.gemini.GeminiApiService
import com.traininghub.app.data.remote.gemini.GeminiContent
import com.traininghub.app.data.remote.gemini.GeminiFunctionDeclaration
import com.traininghub.app.data.remote.gemini.GeminiFunctionResponse
import com.traininghub.app.data.remote.gemini.GeminiGenerateRequest
import com.traininghub.app.data.remote.gemini.GeminiGenerationConfig
import com.traininghub.app.data.remote.gemini.GeminiPart
import com.traininghub.app.data.remote.gemini.GeminiThinkingConfig
import com.traininghub.app.data.remote.gemini.GeminiTool
import com.traininghub.app.data.reporting.ReportChartSeries
import com.traininghub.app.data.reporting.ReportChartSpec
import com.traininghub.app.data.reporting.ReportHydrator
import com.traininghub.app.data.reporting.ReportKpi
import com.traininghub.app.data.reporting.ReportSchemaPrompt
import com.traininghub.app.data.reporting.ReportSeriesColumnSpec
import com.traininghub.app.data.reporting.ReportSessionFactory
import com.traininghub.app.data.reporting.ReportSpec
import com.traininghub.app.data.reporting.ReportingSqlSession
import com.traininghub.app.data.reporting.SqlGuardrails
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.equipmentBadgeLabel
import com.traininghub.app.domain.model.equipmentEnum
import com.traininghub.app.domain.model.loadBasisEnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

data class CoachToolLoopResult(
    val replyText: String,
    val draft: RoutineDraft? = null,
    val report: ReportSpec? = null
)

class GeminiCoachRepository(
    private val dao: TrainingDao,
    private val credentials: SecureCredentialStore,
    private val geminiApi: GeminiApiService,
    private val reportSessionFactory: ReportSessionFactory? = null
) {
    private val json = NetworkModule.json
    private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd (EEE)")

    suspend fun fetchAvailableModels(apiKey: String = credentials.geminiApiKey): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = apiKey.trim()
                require(trimmed.isNotBlank()) { "Enter your Gemini API key first." }
                val resp = geminiApi.listModels(trimmed)
                val models = resp.models
                    .filter { m ->
                        "generateContent" in m.supportedGenerationMethods &&
                            m.name.contains("gemini", ignoreCase = true) &&
                            !m.name.contains("embedding", ignoreCase = true) &&
                            !m.name.contains("imagen", ignoreCase = true) &&
                            !m.name.contains("tts", ignoreCase = true)
                    }
                    .map { it.name.removePrefix("models/") }
                    .distinct()
                    .sortedDescending()
                models.ifEmpty { TrainingConfig.FALLBACK_GEMINI_MODELS }
            }
        }

    suspend fun sendMessage(
        threadId: String,
        userPrompt: String,
        onStatusUpdate: (String) -> Unit = {}
    ): Result<CoachMessageEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val apiKey = credentials.geminiApiKey.trim()
                require(apiKey.isNotBlank()) { "Add your Gemini API key in Settings first." }
                val model = credentials.geminiModel.trim().ifBlank { TrainingConfig.DEFAULT_GEMINI_MODEL }

                val nowMs = System.currentTimeMillis()
                val existingThread = dao.getCoachThread(threadId)
                val derivedTitle = deriveThreadTitle(userPrompt)
                val threadToSave = when {
                    existingThread == null -> CoachThreadEntity(
                        id = threadId,
                        title = derivedTitle,
                        createdAtMs = nowMs,
                        updatedAtMs = nowMs
                    )
                    existingThread.title == DEFAULT_NEW_THREAD_TITLE -> existingThread.copy(
                        title = derivedTitle,
                        updatedAtMs = nowMs
                    )
                    else -> existingThread.copy(updatedAtMs = nowMs)
                }
                dao.upsertCoachThread(threadToSave)

                // 1. Save user message
                dao.insertCoachMessage(
                    CoachMessageEntity(
                        threadId = threadId,
                        role = "user",
                        text = userPrompt.trim(),
                        createdAtMs = nowMs
                    )
                )

                // 2. Build fresh grounded training context + conversation history
                onStatusUpdate("Loading training context…")
                val templates = dao.getAllExerciseTemplates()
                val folders = dao.getAllRoutineFolders()
                val systemPrompt = buildSystemInstruction(templates, folders)
                val history = dao.getCoachMessages(threadId).takeLast(16)

                val contents = history.map { msg ->
                    val role = if (msg.role == "user") "user" else "model"
                    val fullText = buildString {
                        append(msg.text)
                        if (!msg.proposalJson.isNullOrBlank()) {
                            append("\n[Previously proposed routine JSON: ")
                            append(msg.proposalJson)
                            append("]")
                        }
                        if (!msg.reportJson.isNullOrBlank()) {
                            runCatching { json.decodeFromString<ReportSpec>(msg.reportJson) }
                                .getOrNull()
                                ?.let { r ->
                                    append("\n[Previously generated report: \"")
                                    append(r.title)
                                    append("\"")
                                    if (!r.sql.isNullOrBlank()) {
                                        append(" | SQL: ")
                                        append(r.sql)
                                    }
                                    append("]")
                                }
                        }
                    }
                    GeminiContent(role = role, parts = listOf(GeminiPart(text = fullText)))
                }

                val declarations = buildList {
                    add(proposeRoutineDeclaration())
                    if (reportSessionFactory != null) {
                        add(searchExercisesDeclaration())
                        add(runReportSqlDeclaration())
                        add(renderReportDeclaration())
                    }
                }

                val outcome = runToolLoop(
                    model = model,
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    initialContents = contents,
                    tools = listOf(GeminiTool(functionDeclarations = declarations)),
                    geminiApi = geminiApi,
                    reportSessionFactory = reportSessionFactory,
                    templates = templates,
                    folders = folders,
                    userPrompt = userPrompt.trim(),
                    onStatusUpdate = onStatusUpdate
                )

                val replyMs = System.currentTimeMillis()
                val savedMsg = CoachMessageEntity(
                    threadId = threadId,
                    role = "model",
                    text = outcome.replyText,
                    proposalJson = outcome.draft?.let { json.encodeToString(it) },
                    reportJson = outcome.report?.let { json.encodeToString(it) },
                    createdAtMs = replyMs
                )
                val insertedId = dao.insertCoachMessage(savedMsg)
                dao.upsertCoachThread(threadToSave.copy(updatedAtMs = replyMs))
                savedMsg.copy(id = insertedId)
            }
        }

    private suspend fun buildSystemInstruction(
        templates: List<ExerciseTemplateEntity>,
        folders: List<RoutineFolderEntity>
    ): String {
        val workouts = dao.getAllWorkouts()
        val sets = dao.getAllSets()
        val bodyweights = dao.getAllBodyMeasurements()
        val rides = dao.getAllStravaRides()
        val streams = dao.getAllStravaRideStreams()
        val localRides = dao.getAllLocalRides()
        val liftHr = dao.getAllStravaLiftHr()
        val hrSessions = dao.getAllHrSessions()
        val hcDaily = dao.getAllHealthConnectDaily()
        val hcExercises = dao.getAllHealthConnectExercises()
        val routines = dao.getAllRoutines()
        val maxHrBpm = credentials.userMaxHrBpm

        val dashboard = TrainingAnalyticsEngine.buildDashboard(
            sets = sets,
            bodyweights = bodyweights,
            rides = rides,
            streams = streams,
            liftHr = liftHr,
            hrSessions = hrSessions,
            maxHrBpm = maxHrBpm,
            hcDaily = hcDaily,
            hcExercises = hcExercises,
            localRides = localRides,
            workouts = workouts
        )
        val zone = ZoneId.systemDefault()
        val todayIso = LocalDate.now(zone).toString()

        return buildString {
            appendLine("You are the user's personal strength and conditioning coach inside their Android app Training Hub.")
            appendLine("You have live access to their combined lifting workouts & routines, bodyweight, REP Strive Airbike intervals, direct Garmin BLE 1 Hz heart rate recordings, and Google Health / Health Connect recovery & daily activity metrics below.")
            appendLine("Be concise, direct, data-driven, and practical. Always express lifting weights in pounds (lb).")
            appendLine()
            if (reportSessionFactory != null) {
                append(ReportSchemaPrompt.buildPromptSection(todayIso))
                appendLine()
            }
            appendLine("## Routine Proposal Rule")
            appendLine("Whenever the user asks you to suggest, create, build, adjust, or update a workout routine, ALWAYS call the `propose_routine` tool with exact exercises, warm-up and working sets, suggested weights in lb, rest times, optional superset groups, and notes. Also include a brief plain-text coaching note explaining your choices.")
            appendLine("Prefer exact `exercise_template_id` and `title` values from the athlete's Exercise Library below. When an exercise has equipment variants (e.g., Tonal Rope vs Gym Cable), match the exact equipment and Tonal attachment.")
            appendLine("If an exercise uses any rep range (e.g. 10-12 on a back-off set), set `rep_range_start` and `rep_range_end` on every set of that exercise (for fixed sets like 6 reps, use start=6, end=6).")
            appendLine()
            appendLine("## Recovery & Deload Coaching Rule")
            appendLine("Workouts tagged `[RECOVERY]` and sets prefixed `R:` (`type = \"recovery\"`) are intentional recovery/deload work: they STILL count toward volume, working sets, minutes, and session frequency, but are EXCLUDED from e1RM progress and PRs.")
            appendLine("When the athlete asks about fatigue, deload timing, or whether to take a recovery day/week, synthesize their weekly volume trend, days since last recovery workout, recent RPEs, e1RM trajectory, Health Connect sleep/RHR/HRV trends, and BLE heart-rate recovery metrics.")
            appendLine("When proposing a recovery or deload routine via `propose_routine`, set `is_recovery: true` and use `type: \"recovery\"` on its working/recovery sets (preserving explicit `warmup` sets where appropriate).")
            appendLine()
            appendLine(AiCoachBridge.buildRecoveryCadenceSummary(dashboard, zone))
            appendLine()
            appendLine("## Athlete, Equipment & Weight Rules")
            appendLine(credentials.athleteNotes.ifBlank { TrainingConfig.DEFAULT_ATHLETE_NOTES })
            appendLine("- Weight entry conventions by exercise type:")
            appendLine("  - Barbell / Trap Bar / EZ-Bar / Tonal Smart Bar / Tonal Rope / Cable: specify **total lb** (include bar weight, e.g. 56 lb Rogue TB-3 trap bar).")
            appendLine("  - Bilateral Dumbbells & Tonal Dual Handles (`lb / hand (×2)`): specify **weight per hand/arm** as shown on the dumbbell or Tonal screen.")
            appendLine("  - Unilateral / Single-Arm (`lb (L/R set)`): log left and right sides as separate sets.")
            appendLine("  - Weighted Bodyweight (`BW + lb`): specify added weight in lb; pure Bodyweight (`BW`) omit or 0.")
            appendLine("- Configured Max HR for 5-zone breakdown: $maxHrBpm bpm.")
            appendLine()

            if (dashboard.latestBodyweightLb != null) {
                val bfNote = dashboard.healthConnect.latestBodyFatPercent?.let {
                    ", Body Fat ${"%.1f".format(it)}% (${dashboard.healthConnect.latestBodyFatDate})"
                }.orEmpty()
                appendLine("## Latest Body Metrics")
                appendLine("${"%.1f".format(dashboard.latestBodyweightLb)} lb (on ${dashboard.latestBodyweightDate})$bfNote")
                appendLine()
            }

            val hc = dashboard.healthConnect
            if (hc.hasAnyData) {
                appendLine("## Recovery & Daily Activity (Google Health / Health Connect)")
                hc.latestSleepMin?.let { sMin ->
                    val stages = listOfNotNull(
                        hc.latestSleepDeepMin?.let { "Deep ${it}m" },
                        hc.latestSleepRemMin?.let { "REM ${it}m" }
                    ).joinToString(", ").takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                    val avg7 = hc.avg7dSleepMin?.let { "; 7d avg ${it / 60}h ${it % 60}m" }.orEmpty()
                    appendLine("- Sleep (${hc.latestSleepDate}): ${sMin / 60}h ${sMin % 60}m$stages$avg7")
                }
                hc.latestRestingHrBpm?.let { rhr ->
                    val avg7 = hc.avg7dRestingHrBpm?.let { "; 7d avg $it bpm" }.orEmpty()
                    appendLine("- Resting HR (${hc.latestRestingHrDate}): $rhr bpm$avg7")
                }
                hc.latestHrvMs?.let { hrv ->
                    val avg7 = hc.avg7dHrvMs?.let { "; 7d avg ${"%.1f".format(it)} ms" }.orEmpty()
                    appendLine("- Overnight HRV RMSSD (${hc.latestHrvDate}): ${"%.1f".format(hrv)} ms$avg7")
                }
                hc.latestSteps?.let { steps ->
                    val avg7 = hc.avg7dSteps?.let { "; 7d avg $it/day" }.orEmpty()
                    val cal = hc.latestActiveCaloriesKcal?.let { ", $it active kcal" }.orEmpty()
                    appendLine("- Daily Activity (${hc.latestStepsDate}): $steps steps$cal$avg7")
                }
                if (hc.recentDays.isNotEmpty()) {
                    appendLine("Recent 7-day trend:")
                    hc.recentDays.forEach { d ->
                        val parts = buildList {
                            d.sleepDurationMin?.let { add("Sleep ${it / 60}h${"%02d".format(it % 60)}m") }
                            d.restingHrBpm?.let { add("RHR $it") }
                            d.hrvRmssdMs?.let { add("HRV ${"%.0f".format(it)}ms") }
                            d.steps?.let { add("${it} steps") }
                        }
                        if (parts.isNotEmpty()) {
                            appendLine("  - ${d.date}: ${parts.joinToString(" · ")}")
                        }
                    }
                }
                if (hc.recentExternalExercises.isNotEmpty()) {
                    appendLine("External workouts/cardio via Health Connect:")
                    hc.recentExternalExercises.take(6).forEach { ex ->
                        val dStr = Instant.ofEpochMilli(ex.startEpochMs).atZone(zone).format(dateFmt)
                        val hr = ex.avgHr?.let { ", HR $it/${ex.maxHr ?: "-"} bpm" }.orEmpty()
                        val kcal = ex.activeCaloriesKcal?.let { ", $it kcal" }.orEmpty()
                        appendLine("  - $dStr: ${ex.title} (${ex.typeLabel}, ${ex.durationMin}m$hr$kcal · ${ex.sourceLabel})")
                    }
                }
                appendLine()
            }

            if (dashboard.mainLiftSummaries.isNotEmpty()) {
                appendLine("## Main Lift Progress (e1RM)")
                dashboard.mainLiftSummaries.forEach { m ->
                    appendLine("- ${m.lift}: Best ${m.bestE1rmLb} lb (${m.bestSet}), Latest ${m.latestE1rmLb} lb (${m.latestSet}) across ${m.sessions} sessions")
                }
                appendLine()
            }

            if (dashboard.recentWorkouts.isNotEmpty()) {
                appendLine("## Recent Hevy Workouts (newest first)")
                dashboard.recentWorkouts.take(10).forEach { w ->
                    val dStr = Instant.ofEpochMilli(w.startEpochMs).atZone(zone).format(dateFmt)
                    val hrStr = when {
                        w.hrDetail != null -> {
                            val d = w.hrDetail
                            val peakTime = "%d:%02d".format(d.peakAtSec / 60, d.peakAtSec % 60)
                            val floor = d.recoveryFloorBpm?.let { ", recovery floor $it bpm" }.orEmpty()
                            val drop = d.postPeakDrop1MinBpm?.let { ", 1m post-peak drop -$it bpm" }.orEmpty()
                            val zoneStr = d.zones
                                .filter { it.percent > 0 }
                                .joinToString(" ") { "Z${it.zone}:${it.percent}%" }
                            ", HR ${d.avgHr}/${d.maxHr} bpm [BLE 1Hz (${d.deviceName}); peak @ $peakTime$floor$drop; zones $zoneStr]"
                        }
                        w.avgHr != null -> ", HR ${w.avgHr}/${w.maxHr ?: "-"} bpm (Strava)"
                        else -> ""
                    }
                    val recoveryTag = if (w.isRecovery) " [RECOVERY]" else ""
                    appendLine("### $dStr — ${w.title}$recoveryTag (${w.minutes}m, ${w.workingSets} working sets, ${w.volumeLb} lb vol$hrStr)")
                    w.exercises.forEach { ex ->
                        val setStr = ex.sets.joinToString(", ") { s ->
                            val prefix = when (s.setType.lowercase()) {
                                "warmup" -> "W:"
                                "recovery" -> "R:"
                                else -> ""
                            }
                            val wLb = s.weightLb?.let { "${it.roundToInt()}lb" } ?: "BW"
                            val rStr = when {
                                s.reps != null -> "×${s.reps}"
                                s.durationSeconds != null -> "${s.durationSeconds}s"
                                else -> ""
                            }
                            val rpe = s.rpe?.let { " @RPE$it" } ?: ""
                            "$prefix$wLb$rStr$rpe"
                        }
                        val note = ex.notes?.takeIf { it.isNotBlank() }?.let { " [note: $it]" } ?: ""
                        appendLine("  - ${ex.title}: $setStr$note")
                    }
                }
                appendLine()
            }

            if (dashboard.unmatchedHrSessions.isNotEmpty()) {
                appendLine("## Recent Standalone BLE Heart Rate Recordings (not yet matched to a synced Hevy workout)")
                dashboard.unmatchedHrSessions.take(3).forEach { d ->
                    val dStr = Instant.ofEpochMilli(d.startEpochMs).atZone(zone).format(dateFmt)
                    val durMin = (d.durationSec / 60.0).roundToInt().coerceAtLeast(1)
                    val floor = d.recoveryFloorBpm?.let { ", recovery floor $it bpm" }.orEmpty()
                    val drop = d.postPeakDrop1MinBpm?.let { ", 1m post-peak drop -$it bpm" }.orEmpty()
                    val zoneStr = d.zones.filter { it.percent > 0 }.joinToString(" ") { "Z${it.zone}:${it.percent}%" }
                    appendLine("- $dStr (${durMin}m, ${d.deviceName}): Avg ${d.avgHr} / Peak ${d.maxHr} bpm$floor$drop; zones $zoneStr")
                }
                appendLine()
            }

            if (dashboard.rideRows.isNotEmpty()) {
                appendLine("## Recent Air-Bike Rides (Direct BLE FTMS & Strava)")
                dashboard.rideRows.take(6).forEach { r ->
                    val vprPart = r.vprLevelSummary?.let { ", VPR $it" }.orEmpty()
                    val src = if (r.isLocalBleRide) " [Direct BLE]" else ""
                    appendLine(
                        "- ${r.startLocalIso.take(10)} (${r.movingMinutes}m$vprPart$src): " +
                            "${r.sprints ?: "?"} sprints, avg ${r.sprintRpm ?: "?"} rpm (min ${r.minSprintRpm ?: "?"}), " +
                            "avg ${r.sprintWatts ?: "?"} W (best ${r.bestSprintWatts ?: "?"} W), HR ${r.avgHr ?: "?"}/${r.maxHr ?: "?"}"
                    )
                }
                appendLine()
            }

            if (folders.isNotEmpty()) {
                appendLine("## Routine Folders")
                folders.forEach { f -> appendLine("- id=${f.id}: ${f.title}") }
                appendLine()
            }

            if (routines.isNotEmpty()) {
                appendLine("## Existing Routines")
                val folderMap = folders.associateBy { it.id }
                routines.take(20).forEach { r ->
                    val fName = r.folderId?.let { folderMap[it]?.title } ?: "My Routines"
                    val recTag = if (r.isRecovery) " | [RECOVERY]" else ""
                    appendLine("- id=${r.id} | folder=$fName | title=${r.title}$recTag")
                }
                appendLine()
            }

            val activeTemplates = templates.filter { !it.isArchived }
            val usedTemplateIds = sets.mapNotNull { it.exerciseTemplateId }.toSet()
            val prioritizedTemplates = (
                activeTemplates.filter { it.id in usedTemplateIds } +
                    activeTemplates.filter { it.id !in usedTemplateIds && (it.isCustom || it.equipmentEnum() == ExerciseEquipment.TONAL) } +
                    activeTemplates.filter { it.id !in usedTemplateIds && !it.isCustom && it.equipmentEnum() != ExerciseEquipment.TONAL }
                ).distinctBy { it.id }.take(80)

            if (prioritizedTemplates.isNotEmpty()) {
                appendLine("## Athlete's Exercise Library (prefer these exact `exercise_template_id` and `title` values)")
                prioritizedTemplates.forEach { t ->
                    appendLine("- id=`${t.id}` | ${t.title} | ${t.equipmentBadgeLabel()} | input: ${t.loadBasisEnum().inputHint}")
                }
            }
        }
    }

    private fun proposeRoutineDeclaration(): GeminiFunctionDeclaration {
        val params = buildJsonObject {
            put("type", "OBJECT")
            put("properties", buildJsonObject {
                put("mode", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Either 'create' for a new routine or 'update' to modify an existing routine.")
                })
                put("existing_routine_id", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Required only when mode is 'update'. Exact routine id from Existing Routines.")
                })
                put("title", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Routine title, e.g. 'Saturday – Squat & Incline'.")
                })
                put("folder_name", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Target folder name, e.g. 'Saturday', 'Wednesday', 'Ab Workouts'.")
                })
                put("is_recovery", buildJsonObject {
                    put("type", "BOOLEAN")
                    put("description", "Set true for recovery or deload routines so working sets are tagged 'recovery' and excluded from e1RM/PRs while still counting in volume.")
                })
                put("notes", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Overall routine notes or coaching cues.")
                })
                put("rationale", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Short summary of why you chose these exercises, weights, and rep targets.")
                })
                put("exercises", buildJsonObject {
                    put("type", "ARRAY")
                    put("items", buildJsonObject {
                        put("type", "OBJECT")
                        put("properties", buildJsonObject {
                            put("exercise_template_id", buildJsonObject {
                                put("type", "STRING")
                                put("description", "Optional exact exercise template id from the Exercise Library.")
                            })
                            put("title", buildJsonObject {
                                put("type", "STRING")
                                put("description", "Exact exercise title from the Exercise Library.")
                            })
                            put("equipment", buildJsonObject {
                                put("type", "STRING")
                                put("description", "Optional equipment hint: BARBELL, DUMBBELL, TONAL, BODYWEIGHT, CABLE, MACHINE, TRAP_BAR, EZ_BAR, KETTLEBELL.")
                            })
                            put("tonal_attachment", buildJsonObject {
                                put("type", "STRING")
                                put("description", "Only when equipment is TONAL: HANDLES, SMART_BAR, ROPE, or ANKLE_STRAP.")
                            })
                            put("rest_seconds", buildJsonObject {
                                put("type", "INTEGER")
                                put("description", "Rest timer between sets in seconds, e.g. 90, 120, 180.")
                            })
                            put("superset_id", buildJsonObject {
                                put("type", "INTEGER")
                                put("description", "Optional superset group integer (e.g. 1 for SS A, 2 for SS B) shared by paired exercises.")
                            })
                            put("notes", buildJsonObject {
                                put("type", "STRING")
                                put("description", "Exercise setup or form cues.")
                            })
                            put("sets", buildJsonObject {
                                put("type", "ARRAY")
                                put("items", buildJsonObject {
                                    put("type", "OBJECT")
                                    put("properties", buildJsonObject {
                                        put("type", buildJsonObject {
                                            put("type", "STRING")
                                            put("description", "One of: warmup, normal, failure, dropset, recovery")
                                        })
                                        put("weight_lb", buildJsonObject {
                                            put("type", "NUMBER")
                                            put("description", "Suggested load in pounds (lb) following the exercise's input convention (e.g. per hand for bilateral DB/Tonal handles). Omit or 0 for unweighted bodyweight.")
                                        })
                                        put("reps", buildJsonObject {
                                            put("type", "INTEGER")
                                            put("description", "Target fixed reps.")
                                        })
                                        put("rep_range_start", buildJsonObject {
                                            put("type", "INTEGER")
                                            put("description", "Lower bound of target rep range.")
                                        })
                                        put("rep_range_end", buildJsonObject {
                                            put("type", "INTEGER")
                                            put("description", "Upper bound of target rep range.")
                                        })
                                        put("duration_seconds", buildJsonObject {
                                            put("type", "INTEGER")
                                            put("description", "Target duration in seconds for timed exercises.")
                                        })
                                    })
                                    put("required", buildJsonArray { add(JsonPrimitive("type")) })
                                })
                            })
                        })
                        put("required", buildJsonArray {
                            add(JsonPrimitive("title"))
                            add(JsonPrimitive("sets"))
                        })
                    })
                })
            })
            put("required", buildJsonArray {
                add(JsonPrimitive("title"))
                add(JsonPrimitive("exercises"))
            })
        }

        return GeminiFunctionDeclaration(
            name = TOOL_PROPOSE_ROUTINE,
            description = "Proposes a structured workout routine (create or update) for the athlete to review, edit, and save locally in Training Hub.",
            parameters = params
        )
    }

    companion object {
        const val TOOL_PROPOSE_ROUTINE = "propose_routine"
        const val LEGACY_TOOL_PROPOSE_ROUTINE = "propose_hevy_routine"
        const val TOOL_SEARCH_EXERCISES = "search_exercises"
        const val TOOL_RUN_REPORT_SQL = "run_report_sql"
        const val TOOL_RENDER_REPORT = "render_report"
        const val DEFAULT_NEW_THREAD_TITLE = "New Chat"
        const val MAX_TOOL_ROUNDS = 6

        fun searchExercisesDeclaration(): GeminiFunctionDeclaration = GeminiFunctionDeclaration(
            name = TOOL_SEARCH_EXERCISES,
            description = "Fuzzy-searches the athlete's exercise library and logged workout history to find exact exercise titles, template IDs, equipment variants, session counts, and date spans.",
            parameters = buildJsonObject {
                put("type", "OBJECT")
                put("properties", buildJsonObject {
                    put("query", buildJsonObject {
                        put("type", "STRING")
                        put("description", "Search text such as 'incline bench', 'squat', 'tonal row', or empty string to list most-logged exercises.")
                    })
                    put("limit", buildJsonObject {
                        put("type", "INTEGER")
                        put("description", "Maximum matches to return (default 15, max 40).")
                    })
                })
                put("required", buildJsonArray { add(JsonPrimitive("query")) })
            }
        )

        fun runReportSqlDeclaration(): GeminiFunctionDeclaration = GeminiFunctionDeclaration(
            name = TOOL_RUN_REPORT_SQL,
            description = "Executes a single read-only SQLite SELECT or WITH (CTE) query against the pre-computed reporting tables (rpt_sets, rpt_workouts, rpt_rides, rpt_daily_recovery, rpt_external_exercises, rpt_exercises). Returns columns and up to 200 rows.",
            parameters = buildJsonObject {
                put("type", "OBJECT")
                put("properties", buildJsonObject {
                    put("sql", buildJsonObject {
                        put("type", "STRING")
                        put("description", "Single read-only SQLite SELECT or WITH query. Do not include destructive statements or semicolons inside.")
                    })
                    put("purpose", buildJsonObject {
                        put("type", "STRING")
                        put("description", "Brief description of what this query checks.")
                    })
                })
                put("required", buildJsonArray { add(JsonPrimitive("sql")) })
            }
        )

        fun renderReportDeclaration(): GeminiFunctionDeclaration = GeminiFunctionDeclaration(
            name = TOOL_RENDER_REPORT,
            description = "Renders a native interactive Training Hub report card with KPI metric tiles, optional chart (bar, grouped_bar, stacked_bar, line, or none), formatted data table, and coaching summary. Provide `sql` so the app hydrates exact live values and supports offline Refresh later.",
            parameters = buildJsonObject {
                put("type", "OBJECT")
                put("properties", buildJsonObject {
                    put("title", buildJsonObject {
                        put("type", "STRING")
                        put("description", "Concise report title, e.g. 'Monthly Bench Press Volume'.")
                    })
                    put("subtitle", buildJsonObject {
                        put("type", "STRING")
                        put("description", "Date range or filter note, e.g. 'Jan–Dec 2026 · Barbell working & warmup sets'.")
                    })
                    put("summary", buildJsonObject {
                        put("type", "STRING")
                        put("description", "1–3 concise sentences summarizing key trends and takeaways.")
                    })
                    put("sql", buildJsonObject {
                        put("type", "STRING")
                        put("description", "Exact read-only SQLite SELECT/WITH query that produces the report table and chart rows (typically 4–36 rows, ordered chronologically for time series).")
                    })
                    put("kpis", buildJsonObject {
                        put("type", "ARRAY")
                        put("description", "Optional 2–4 headline stat cards. Prefer `column` + `agg` so offline Refresh recalculates automatically.",
                        )
                        put("items", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("label", buildJsonObject { put("type", "STRING") })
                                put("value", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "Fallback formatted value when `agg` is omitted.")
                                })
                                put("detail", buildJsonObject { put("type", "STRING") })
                                put("column", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "SQL column name to aggregate.")
                                })
                                put("agg", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "One of: sum, avg, max, min, latest, count, delta_pct.")
                                })
                                put("unit", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "Optional unit suffix such as 'lb', 'sets', 'rpm', 'W', 'min', 'bpm', '%'.")
                                })
                                put("detail_column", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "Optional SQL column shown as context on max/min/latest/delta_pct (e.g. 'month').")
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("label")) })
                        })
                    })
                    put("chart", buildJsonObject {
                        put("type", "OBJECT")
                        put("properties", buildJsonObject {
                            put("type", buildJsonObject {
                                put("type", "STRING")
                                put("description", "One of: bar, grouped_bar, stacked_bar, line, none.")
                            })
                            put("x_column", buildJsonObject {
                                put("type", "STRING")
                                put("description", "SQL column for X-axis categories (e.g. 'month' or 'local_date').")
                            })
                            put("series_group_column", buildJsonObject {
                                put("type", "STRING")
                                put("description", "Optional SQL column to pivot long-format rows into multiple series (e.g. 'equipment').")
                            })
                            put("series_columns", buildJsonObject {
                                put("type", "ARRAY")
                                put("items", buildJsonObject {
                                    put("type", "OBJECT")
                                    put("properties", buildJsonObject {
                                        put("column", buildJsonObject { put("type", "STRING") })
                                        put("label", buildJsonObject { put("type", "STRING") })
                                    })
                                    put("required", buildJsonArray { add(JsonPrimitive("column")) })
                                })
                            })
                            put("x_label", buildJsonObject { put("type", "STRING") })
                            put("y_label", buildJsonObject { put("type", "STRING") })
                            put("y_unit", buildJsonObject { put("type", "STRING") })
                            put("reference_value", buildJsonObject { put("type", "NUMBER") })
                            put("reference_label", buildJsonObject { put("type", "STRING") })
                        })
                        put("required", buildJsonArray { add(JsonPrimitive("type")) })
                    })
                })
                put("required", buildJsonArray {
                    add(JsonPrimitive("title"))
                    add(JsonPrimitive("sql"))
                })
            }
        )

        internal suspend fun runToolLoop(
            model: String,
            apiKey: String,
            systemPrompt: String,
            initialContents: List<GeminiContent>,
            tools: List<GeminiTool>,
            geminiApi: GeminiApiService,
            reportSessionFactory: ReportSessionFactory?,
            templates: List<ExerciseTemplateEntity>,
            folders: List<RoutineFolderEntity>,
            userPrompt: String,
            onStatusUpdate: (String) -> Unit = {},
            maxRounds: Int = MAX_TOOL_ROUNDS
        ): CoachToolLoopResult {
            val thinkingConfig = if (model.startsWith("gemini-4", ignoreCase = true)) {
                GeminiThinkingConfig(thinkingLevel = "medium")
            } else null

            val turnContents = initialContents.toMutableList()
            var session: ReportingSqlSession? = null
            var draft: RoutineDraft? = null
            var report: ReportSpec? = null
            var latestTextParts: List<String> = emptyList()
            var lastFinishReason: String? = null
            var lastBlockReason: String? = null

            suspend fun ensureSession(): ReportingSqlSession =
                session ?: (reportSessionFactory ?: error("Reporting engine unavailable."))
                    .openSession()
                    .also { session = it }

            try {
                for (round in 0 until maxRounds) {
                    val request = GeminiGenerateRequest(
                        systemInstruction = GeminiContent(parts = listOf(GeminiPart(text = systemPrompt))),
                        contents = turnContents.toList(),
                        tools = tools,
                        generationConfig = GeminiGenerationConfig(
                            // Omit maxOutputTokens so Gemini 4 thinking models use their full native output budget (65k)
                            // instead of exhausting a small cap on hidden thinking tokens.
                            maxOutputTokens = null,
                            thinkingConfig = thinkingConfig
                        )
                    )

                    val response = geminiApi.generateContent(model = model, apiKey = apiKey, request = request)
                    if (response.error != null) {
                        error("Gemini API error: ${response.error.message ?: response.error.status}")
                    }

                    lastBlockReason = response.promptFeedback?.blockReason
                    val candidate = response.candidates.firstOrNull()
                    lastFinishReason = candidate?.finishReason
                    val modelContent = candidate?.content
                    val parts = modelContent?.parts.orEmpty()

                    val roundTextParts = parts
                        .filter { it.thought != true }
                        .mapNotNull { it.text?.takeIf { t -> t.isNotBlank() } }
                    if (roundTextParts.isNotEmpty()) {
                        latestTextParts = roundTextParts
                    }

                    val fnCalls = parts.mapNotNull { it.functionCall }
                    if (fnCalls.isEmpty()) {
                        break
                    }

                    val responseParts = mutableListOf<GeminiPart>()
                    var hasLookupCall = false
                    var roundHadError = false

                    for (fnCall in fnCalls) {
                        val args = fnCall.args ?: JsonObject(emptyMap())
                        val fnResponseObj: JsonObject = when (fnCall.name) {
                            TOOL_SEARCH_EXERCISES -> {
                                hasLookupCall = true
                                onStatusUpdate("Searching exercises…")
                                val query = args.optString("query").orEmpty()
                                val limit = (args.optInt("limit") ?: 15).coerceIn(1, 40)
                                val hits = runCatching { ensureSession().searchExercises(query, limit) }
                                hits.fold(
                                    onSuccess = { list ->
                                        buildJsonObject {
                                            put("count", list.size)
                                            put("exercises", buildJsonArray {
                                                list.forEach { h ->
                                                    add(buildJsonObject {
                                                        put("exercise_template_id", h.templateId ?: "")
                                                        put("title", h.title)
                                                        h.equipment?.let { put("equipment", it) }
                                                        h.primaryMuscleGroup?.let { put("primary_muscle_group", it) }
                                                        h.loadBasis?.let { put("load_basis", it) }
                                                        put("session_count", h.sessionCount)
                                                        put("set_count", h.setCount)
                                                        h.firstDate?.let { put("first_date", it) }
                                                        h.lastDate?.let { put("last_date", it) }
                                                    })
                                                }
                                            })
                                        }
                                    },
                                    onFailure = { err ->
                                        roundHadError = true
                                        buildJsonObject { put("error", err.message ?: "Failed to search exercises.") }
                                    }
                                )
                            }

                            TOOL_RUN_REPORT_SQL -> {
                                hasLookupCall = true
                                val sql = args.optString("sql").orEmpty()
                                onStatusUpdate("Querying training data…")
                                val res = runCatching { ensureSession().runSql(sql).getOrThrow() }
                                res.fold(
                                    onSuccess = { queryResult ->
                                        onStatusUpdate("Analyzing ${queryResult.rows.size} rows…")
                                        SqlGuardrails.toToolResponseJson(queryResult)
                                    },
                                    onFailure = { err ->
                                        roundHadError = true
                                        buildJsonObject {
                                            put("error", err.message ?: "SQL execution failed.")
                                        }
                                    }
                                )
                            }

                            TOOL_RENDER_REPORT -> {
                                onStatusUpdate("Building report & chart…")
                                val template = parseReportTemplate(args, userPrompt)
                                val sql = template.sql?.trim().orEmpty()
                                if (sql.isNotBlank()) {
                                    val exec = runCatching { ensureSession().runSql(sql).getOrThrow() }
                                    exec.fold(
                                        onSuccess = { queryResult ->
                                            report = ReportHydrator.hydrate(
                                                template = template.copy(sql = sql),
                                                queryResult = queryResult
                                            )
                                            buildJsonObject {
                                                put("status", "rendered")
                                                put("title", template.title)
                                                put("row_count", queryResult.rows.size)
                                                put("total_row_count", queryResult.totalRowCount)
                                                put("truncated", queryResult.truncated)
                                            }
                                        },
                                        onFailure = { err ->
                                            roundHadError = true
                                            buildJsonObject {
                                                put("error", err.message ?: "Report SQL failed.")
                                            }
                                        }
                                    )
                                } else {
                                    report = template
                                    buildJsonObject {
                                        put("status", "rendered")
                                        put("title", template.title)
                                        put("row_count", template.table?.rows?.size ?: 0)
                                    }
                                }
                            }

                            TOOL_PROPOSE_ROUTINE, LEGACY_TOOL_PROPOSE_ROUTINE -> {
                                onStatusUpdate("Preparing routine proposal…")
                                val parsed = AiCoachBridge.parseRoutineObject(args, templates, folders)
                                draft = parsed
                                buildJsonObject {
                                    put("status", "proposed")
                                    put("title", parsed.title)
                                    put("exercise_count", parsed.exercises.size)
                                }
                            }

                            else -> {
                                roundHadError = true
                                buildJsonObject {
                                    put("error", "Unknown tool: ${fnCall.name}")
                                }
                            }
                        }

                        responseParts += GeminiPart(
                            functionResponse = GeminiFunctionResponse(
                                id = fnCall.id,
                                name = fnCall.name,
                                response = fnResponseObj
                            )
                        )
                    }

                    // If all calls in this round were successful terminal actions, we can finish now.
                    if (!hasLookupCall && !roundHadError) {
                        break
                    }
                    if (round >= maxRounds - 1) {
                        break
                    }

                    // Echo back the EXACT model content (preserving thought & thoughtSignature verbatim!)
                    turnContents += (modelContent ?: GeminiContent(role = "model", parts = parts))
                        .copy(role = modelContent?.role ?: "model")
                    turnContents += GeminiContent(role = "user", parts = responseParts)
                }
            } finally {
                session?.close()
            }

            val replyText = when {
                latestTextParts.isNotEmpty() -> latestTextParts.joinToString("\n\n")
                report != null -> report!!.summary.takeIf { it.isNotBlank() }
                    ?: "Here is your **${report!!.title}** report. Tap **Save** to keep it for offline refreshes, or **Share Graphic** to export a chart image."
                draft != null -> buildString {
                    append("I've put together **${draft!!.title}**")
                    if (!draft!!.folderNameHint.isNullOrBlank()) {
                        append(" for your **${draft!!.folderNameHint}** folder")
                    }
                    append(" (${draft!!.exercises.size} exercises).")
                    if (draft!!.rationale.isNotBlank()) {
                        append("\n\n${draft!!.rationale}")
                    }
                    append("\n\nTap **Review & Save** below to inspect or tweak weights, sets, and rep ranges before saving locally.")
                }
                else -> {
                    val reason = lastFinishReason ?: lastBlockReason
                    val reasonDetail = reason?.let { " (reason: $it)" }.orEmpty()
                    "I didn't receive a response from $model$reasonDetail. Try rephrasing or switching models in Settings."
                }
            }

            return CoachToolLoopResult(
                replyText = replyText,
                draft = draft,
                report = report
            )
        }

        internal fun parseReportTemplate(args: JsonObject, userPrompt: String): ReportSpec {
            val title = args.optString("title")?.takeIf { it.isNotBlank() } ?: "Training Report"
            val subtitle = args.optString("subtitle")?.takeIf { it.isNotBlank() }
            val summary = args.optString("summary").orEmpty()
            val sql = args.optString("sql")?.takeIf { it.isNotBlank() }

            val kpis = args["kpis"]?.let { it as? JsonArray }?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val label = obj.optString("label")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                ReportKpi(
                    label = label,
                    value = obj.optString("value").orEmpty(),
                    detail = obj.optString("detail")?.takeIf { it.isNotBlank() },
                    column = obj.optString("column")?.takeIf { it.isNotBlank() },
                    agg = obj.optString("agg")?.takeIf { it.isNotBlank() },
                    unit = obj.optString("unit")?.takeIf { it.isNotBlank() },
                    detailColumn = (obj.optString("detail_column") ?: obj.optString("detailColumn"))
                        ?.takeIf { it.isNotBlank() }
                )
            }.orEmpty()

            val chartObj = args["chart"] as? JsonObject
            val chart = chartObj?.let { c ->
                val type = c.optString("type")?.lowercase()?.trim()?.ifBlank { "bar" } ?: "bar"
                val seriesCols = (c["series_columns"] ?: c["seriesColumns"])
                    ?.let { it as? JsonArray }
                    ?.mapNotNull { elem ->
                        val so = elem as? JsonObject ?: return@mapNotNull null
                        val col = so.optString("column")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        ReportSeriesColumnSpec(
                            column = col,
                            label = so.optString("label")?.takeIf { it.isNotBlank() } ?: col
                        )
                    }.orEmpty()
                val staticXCats = (c["x_categories"] ?: c["xCategories"])
                    ?.let { it as? JsonArray }
                    ?.mapNotNull { it.jsonPrimitiveOrNull()?.contentOrNull }
                    .orEmpty()
                val staticSeries = c["series"]
                    ?.let { it as? JsonArray }
                    ?.mapNotNull { elem ->
                        val so = elem as? JsonObject ?: return@mapNotNull null
                        val name = so.optString("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val vals = (so["values"] as? JsonArray)?.map { v ->
                            v.jsonPrimitiveOrNull()?.doubleOrNull
                        }.orEmpty()
                        ReportChartSeries(name = name, values = vals)
                    }.orEmpty()

                ReportChartSpec(
                    type = type,
                    xLabel = (c.optString("x_label") ?: c.optString("xLabel"))?.takeIf { it.isNotBlank() },
                    yLabel = (c.optString("y_label") ?: c.optString("yLabel"))?.takeIf { it.isNotBlank() },
                    yUnit = (c.optString("y_unit") ?: c.optString("yUnit")).orEmpty(),
                    xColumn = (c.optString("x_column") ?: c.optString("xColumn"))?.takeIf { it.isNotBlank() },
                    seriesGroupColumn = (c.optString("series_group_column") ?: c.optString("seriesGroupColumn"))
                        ?.takeIf { it.isNotBlank() },
                    seriesColumns = seriesCols,
                    referenceValue = c.optDouble("reference_value") ?: c.optDouble("referenceValue"),
                    referenceLabel = (c.optString("reference_label") ?: c.optString("referenceLabel"))
                        ?.takeIf { it.isNotBlank() },
                    xCategories = staticXCats,
                    series = staticSeries
                )
            }

            return ReportSpec(
                title = title,
                subtitle = subtitle,
                summary = summary,
                prompt = userPrompt,
                sql = sql,
                kpis = kpis,
                chart = chart
            )
        }

        private fun JsonObject.optString(key: String): String? =
            this[key]?.jsonPrimitiveOrNull()?.contentOrNull

        private fun JsonObject.optInt(key: String): Int? =
            this[key]?.jsonPrimitiveOrNull()?.intOrNull

        private fun JsonObject.optDouble(key: String): Double? =
            this[key]?.jsonPrimitiveOrNull()?.doubleOrNull

        private fun JsonElement.jsonPrimitiveOrNull(): JsonPrimitive? =
            this as? JsonPrimitive

        fun deriveThreadTitle(prompt: String): String {
            val firstLine = prompt.trim()
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
                .replace(Regex("\\s+"), " ")
            if (firstLine.isBlank()) return "Coaching Chat"
            val maxLen = 44
            if (firstLine.length <= maxLen) return firstLine
            val cut = firstLine.substring(0, maxLen)
            val lastSpace = cut.lastIndexOf(' ')
            val clean = if (lastSpace > 18) cut.substring(0, lastSpace) else cut
            return clean.trimEnd('.', ',', ':', ';', ' ') + "…"
        }
    }
}
