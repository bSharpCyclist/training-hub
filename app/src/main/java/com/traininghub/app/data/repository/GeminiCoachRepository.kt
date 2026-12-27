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
import com.traininghub.app.data.remote.gemini.GeminiGenerateRequest
import com.traininghub.app.data.remote.gemini.GeminiGenerationConfig
import com.traininghub.app.data.remote.gemini.GeminiPart
import com.traininghub.app.data.remote.gemini.GeminiTool
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.RoutineExerciseDraft
import com.traininghub.app.domain.model.RoutineSetDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

class GeminiCoachRepository(
    private val dao: TrainingDao,
    private val credentials: SecureCredentialStore,
    private val geminiApi: GeminiApiService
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

    suspend fun sendMessage(threadId: String, userPrompt: String): Result<CoachMessageEntity> =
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
                    }
                    GeminiContent(role = role, parts = listOf(GeminiPart(text = fullText)))
                }

                val thinkingConfig = if (model.startsWith("gemini-4", ignoreCase = true)) {
                    com.traininghub.app.data.remote.gemini.GeminiThinkingConfig(thinkingLevel = "medium")
                } else null

                val request = GeminiGenerateRequest(
                    systemInstruction = GeminiContent(parts = listOf(GeminiPart(text = systemPrompt))),
                    contents = contents,
                    tools = listOf(GeminiTool(functionDeclarations = listOf(proposeRoutineDeclaration()))),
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

                val candidate = response.candidates.firstOrNull()
                val parts = candidate?.content?.parts.orEmpty()
                val textParts = parts
                    .filter { it.thought != true }
                    .mapNotNull { it.text?.takeIf { t -> t.isNotBlank() } }
                val fnCall = parts.firstNotNullOfOrNull { it.functionCall }

                var draft: RoutineDraft? = null
                if (fnCall != null && fnCall.name == TOOL_PROPOSE_ROUTINE && fnCall.args != null) {
                    draft = parseRoutineProposal(fnCall.args, templates, folders)
                }

                val replyText = when {
                    textParts.isNotEmpty() -> textParts.joinToString("\n\n")
                    draft != null -> buildString {
                        append("I've put together **${draft.title}**")
                        if (!draft.folderNameHint.isNullOrBlank()) {
                            append(" for your **${draft.folderNameHint}** folder")
                        }
                        append(" (${draft.exercises.size} exercises).")
                        if (draft.rationale.isNotBlank()) {
                            append("\n\n${draft.rationale}")
                        }
                        append("\n\nTap **Review & Approve** below to inspect or tweak weights, sets, and rep ranges before saving to Hevy.")
                    }
                    else -> {
                        val reason = candidate?.finishReason ?: response.promptFeedback?.blockReason
                        val reasonDetail = reason?.let { " (reason: $it)" }.orEmpty()
                        "I didn't receive a response from $model$reasonDetail. Try rephrasing or switching models in Settings."
                    }
                }

                val replyMs = System.currentTimeMillis()
                val savedMsg = CoachMessageEntity(
                    threadId = threadId,
                    role = "model",
                    text = replyText,
                    proposalJson = draft?.let { json.encodeToString(it) },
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
            localRides = localRides
        )
        val zone = ZoneId.systemDefault()

        return buildString {
            appendLine("You are the user's personal strength and conditioning coach inside their Android app Training Hub.")
            appendLine("You have live access to their combined Hevy (lifting, bodyweight, routines), Strava (REP Strive Airbike intervals & lifting HR), direct Garmin BLE 1 Hz heart rate strap recordings, and Google Health / Health Connect recovery & daily activity metrics below.")
            appendLine("Be concise, direct, data-driven, and practical. Always express lifting weights in pounds (lb).")
            appendLine()
            appendLine("## Routine Proposal Rule")
            appendLine("Whenever the user asks you to suggest, create, build, adjust, or update a Hevy workout routine, ALWAYS call the `propose_hevy_routine` tool with exact exercises, warm-up and working sets, suggested weights in lb, rest times, and notes. Also include a brief plain-text coaching note explaining your choices.")
            appendLine("Use exact Hevy exercise titles from the athlete's exercise library whenever possible.")
            appendLine("If an exercise uses any rep range (e.g. 10-12 on a back-off set), set `rep_range_start` and `rep_range_end` on every set of that exercise (for fixed sets like 6 reps, use start=6, end=6).")
            appendLine()
            appendLine("## Athlete & Equipment Notes")
            appendLine(credentials.athleteNotes.ifBlank { TrainingConfig.DEFAULT_ATHLETE_NOTES })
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
                    appendLine("### $dStr — ${w.title} (${w.minutes}m, ${w.workingSets} working sets, ${w.volumeLb} lb vol$hrStr)")
                    w.exercises.forEach { ex ->
                        val setStr = ex.sets.joinToString(", ") { s ->
                            val prefix = if (s.setType == "warmup") "W:" else ""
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
                appendLine("## Hevy Routine Folders")
                folders.forEach { f -> appendLine("- id=${f.id}: ${f.title}") }
                appendLine()
            }

            if (routines.isNotEmpty()) {
                appendLine("## Existing Hevy Routines")
                val folderMap = folders.associateBy { it.id }
                routines.take(20).forEach { r ->
                    val fName = r.folderId?.let { folderMap[it]?.title } ?: "My Routines"
                    appendLine("- id=${r.id} | folder=$fName | title=${r.title}")
                }
                appendLine()
            }

            val recentExerciseNames = sets.map { it.exerciseTitle }.distinct().take(60)
            val customExerciseNames = templates.filter { it.isCustom }.map { it.title }
            val knownExercises = (recentExerciseNames + customExerciseNames).distinct()
            if (knownExercises.isNotEmpty()) {
                appendLine("## Athlete's Used & Custom Hevy Exercises (prefer these exact titles)")
                appendLine(knownExercises.joinToString("; "))
            }
        }
    }

    private fun proposeRoutineDeclaration(): GeminiFunctionDeclaration {
        val params = buildJsonObject {
            put("type", "OBJECT")
            put("properties", buildJsonObject {
                put("mode", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Either 'create' for a new routine or 'update' to modify an existing Hevy routine.")
                })
                put("existing_routine_id", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Required only when mode is 'update'. Exact Hevy routine id.")
                })
                put("title", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Routine title, e.g. 'Saturday – Squat & Incline'.")
                })
                put("folder_name", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Target Hevy folder name, e.g. 'Saturday', 'Wednesday', 'Ab Workouts'.")
                })
                put("notes", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Overall routine notes or coaching cues.")
                })
                put("rationale", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Short summary of why you chose these exercises and weights.")
                })
                put("exercises", buildJsonObject {
                    put("type", "ARRAY")
                    put("items", buildJsonObject {
                        put("type", "OBJECT")
                        put("properties", buildJsonObject {
                            put("title", buildJsonObject {
                                put("type", "STRING")
                                put("description", "Exact Hevy exercise title.")
                            })
                            put("rest_seconds", buildJsonObject {
                                put("type", "INTEGER")
                                put("description", "Rest timer between sets in seconds, e.g. 90, 120, 180.")
                            })
                            put("notes", buildJsonObject {
                                put("type", "STRING")
                                put("description", "Exercise notes, e.g. bar weight or form cue.")
                            })
                            put("sets", buildJsonObject {
                                put("type", "ARRAY")
                                put("items", buildJsonObject {
                                    put("type", "OBJECT")
                                    put("properties", buildJsonObject {
                                        put("type", buildJsonObject {
                                            put("type", "STRING")
                                            put("description", "One of: warmup, normal, failure, dropset")
                                        })
                                        put("weight_lb", buildJsonObject {
                                            put("type", "NUMBER")
                                            put("description", "Suggested load in pounds (lb). Omit or 0 for unweighted bodyweight.")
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
            description = "Proposes a structured Hevy workout routine (create or update) for the athlete to review, edit, and approve before saving to Hevy.",
            parameters = params
        )
    }

    private fun parseRoutineProposal(
        args: JsonObject,
        templates: List<ExerciseTemplateEntity>,
        folders: List<RoutineFolderEntity>
    ): RoutineDraft {
        val mode = args["mode"]?.jsonPrimitive?.content ?: "create"
        val existingId = if (mode.equals("update", ignoreCase = true)) {
            args["existing_routine_id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        } else null
        val title = args["title"]?.jsonPrimitive?.content ?: "Suggested Routine"
        val folderHint = args["folder_name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val matchedFolder = folderHint?.let { hint ->
            folders.find { it.title.equals(hint, ignoreCase = true) }
                ?: folders.find { it.title.contains(hint, ignoreCase = true) }
        }
        val notes = args["notes"]?.jsonPrimitive?.content.orEmpty()
        val rationale = args["rationale"]?.jsonPrimitive?.content.orEmpty()

        val rawExercises = (args["exercises"] as? JsonArray)?.mapNotNull { el ->
            runCatching { el.jsonObject }.getOrNull()
        }.orEmpty()

        val exercises = rawExercises.map { exObj ->
            val exTitle = exObj["title"]?.jsonPrimitive?.content ?: "Exercise"
            val matchedTemplate = resolveTemplate(exTitle, templates)
            val restSec = exObj["rest_seconds"]?.jsonPrimitive?.intOrNull ?: 90
            val exNotes = exObj["notes"]?.jsonPrimitive?.content.orEmpty()

            val rawSets = (exObj["sets"] as? JsonArray)?.mapNotNull { el ->
                runCatching { el.jsonObject }.getOrNull()
            }.orEmpty()

            val sets = rawSets.map { sObj ->
                val sType = sObj["type"]?.jsonPrimitive?.content?.lowercase()
                    ?.takeIf { it in setOf("warmup", "normal", "failure", "dropset") }
                    ?: "normal"
                val wLb = sObj["weight_lb"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0.0 }
                val reps = sObj["reps"]?.jsonPrimitive?.intOrNull
                val rStart = sObj["rep_range_start"]?.jsonPrimitive?.intOrNull
                val rEnd = sObj["rep_range_end"]?.jsonPrimitive?.intOrNull
                val dur = sObj["duration_seconds"]?.jsonPrimitive?.intOrNull
                RoutineSetDraft(
                    type = sType,
                    weightLb = wLb,
                    reps = reps ?: rStart,
                    repRangeStart = rStart,
                    repRangeEnd = rEnd,
                    durationSeconds = dur
                )
            }

            val usesRange = sets.any { it.repRangeStart != null && it.repRangeEnd != null && it.repRangeStart != it.repRangeEnd }
            RoutineExerciseDraft(
                exerciseTemplateId = matchedTemplate?.id.orEmpty(),
                title = matchedTemplate?.title ?: exTitle,
                restSeconds = restSec,
                notes = exNotes,
                useRepRanges = usesRange,
                sets = sets
            )
        }

        return RoutineDraft(
            existingRoutineId = existingId,
            title = title,
            folderId = matchedFolder?.id,
            folderNameHint = folderHint,
            notes = notes,
            rationale = rationale,
            exercises = exercises
        )
    }

    private fun resolveTemplate(
        title: String,
        templates: List<ExerciseTemplateEntity>
    ): ExerciseTemplateEntity? {
        val clean = title.trim()
        templates.find { it.title.equals(clean, ignoreCase = true) }?.let { return it }
        val normalized = normalizeName(clean)
        templates.find { normalizeName(it.title) == normalized }?.let { return it }
        return templates.firstOrNull {
            val tNorm = normalizeName(it.title)
            tNorm.contains(normalized) || normalized.contains(tNorm)
        }
    }

    private fun normalizeName(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    companion object {
        const val TOOL_PROPOSE_ROUTINE = "propose_hevy_routine"
        const val DEFAULT_NEW_THREAD_TITLE = "New Chat"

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
