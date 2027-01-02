package com.traininghub.app.data.repository

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.hevy.HevyRoutineExerciseDto
import com.traininghub.app.domain.model.DashboardData
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.RoutineExerciseDraft
import com.traininghub.app.domain.model.RoutineSetDraft
import com.traininghub.app.domain.model.TonalAttachment
import com.traininghub.app.domain.model.equipmentBadgeLabel
import com.traininghub.app.domain.model.equipmentEnum
import com.traininghub.app.domain.model.loadBasisEnum
import com.traininghub.app.domain.model.tonalAttachmentEnum
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

enum class AiCoachPromptMode(val label: String, val defaultAsk: String) {
    NEW_ROUTINE(
        label = "Build New Routine",
        defaultAsk = "Design a new strength routine tailored to my recent training history, PRs, and recovery. Recommend concrete target weights (lb), warm-up + working sets, rep targets/ranges, and rest times."
    ),
    ADJUST_ROUTINE(
        label = "Adjust Existing Routine",
        defaultAsk = "Review the target routine below against my recent workouts, PRs, and recovery, then propose an updated version with recommended weights (lb), sets, and reps."
    ),
    WEEKLY_REVIEW(
        label = "Review Week & Recovery",
        defaultAsk = "Analyze my recent lifting progression, air-bike sprint performance, and Health Connect recovery trends (sleep/HRV/RHR). Recommend next week's load adjustments and output an updated routine JSON if changes are warranted."
    )
}

data class RoutineImportResult(
    val draft: RoutineDraft,
    val matchedCount: Int,
    val unmatchedCount: Int
)

/**
 * Pure-Kotlin bridge for Option A (Phone Share & Import Loop with Claude, Gemini, or ChatGPT
 * consumer subscriptions—no API keys required) and shared equipment-aware template matching.
 */
object AiCoachBridge {

    private val json = NetworkModule.json
    private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd (EEE)", Locale.US)

    fun buildCoachContextPrompt(
        mode: AiCoachPromptMode,
        dashboard: DashboardData,
        templates: List<ExerciseTemplateEntity>,
        prSummaries: Map<String, ExercisePrSummary>,
        folders: List<RoutineFolderEntity>,
        routines: List<RoutineEntity>,
        athleteNotes: String,
        maxHrBpm: Int,
        targetRoutine: RoutineEntity? = null,
        customRequest: String = "",
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val folderMap = folders.associateBy { it.id }
        val activeTemplates = templates.filter { !it.isArchived }

        return buildString {
            appendLine("You are my personal strength & conditioning coach. Below is my live training context exported from my Android app Training Hub.")
            appendLine()
            appendLine("## My Request")
            appendLine(customRequest.trim().ifBlank { mode.defaultAsk })
            appendLine()

            if (targetRoutine != null) {
                val fName = targetRoutine.folderId?.let { folderMap[it]?.title } ?: "My Routines"
                val typeTag = if (targetRoutine.isRecovery) " | Type: Recovery / Deload" else ""
                appendLine("## Target Routine to Update")
                appendLine("- Routine ID: `${targetRoutine.id}` | Title: **${targetRoutine.title}** | Folder: $fName$typeTag")
                targetRoutine.notes?.takeIf { it.isNotBlank() }?.let { appendLine("- Notes: $it") }
                val exDtos = runCatching {
                    json.decodeFromString<List<HevyRoutineExerciseDto>>(targetRoutine.exercisesJson)
                }.getOrDefault(emptyList())
                exDtos.forEachIndexed { idx, ex ->
                    val setSummary = ex.sets.joinToString(", ") { s ->
                        val pfx = when {
                            s.type.equals("warmup", true) -> "W:"
                            s.type.equals("recovery", true) -> "R:"
                            else -> ""
                        }
                        val w = s.weightKg?.takeIf { it > 0.0 }
                            ?.let { "${(it * TrainingConfig.LB_PER_KG).roundToInt()}lb" } ?: "BW"
                        val r = when {
                            s.repRange != null -> "×${s.repRange.start}-${s.repRange.end}"
                            s.reps != null -> "×${s.reps}"
                            s.durationSeconds != null -> "${s.durationSeconds}s"
                            else -> ""
                        }
                        "$pfx$w$r"
                    }
                    val ss = ex.supersetId?.let { " [SS $it]" }.orEmpty()
                    val rest = ex.restSeconds?.let { " (${it}s rest)" }.orEmpty()
                    appendLine("  ${idx + 1}. ${ex.title} [id=${ex.exerciseTemplateId}]$ss$rest: $setSummary")
                }
                appendLine()
            }

            appendLine("## Athlete, Equipment & Weight Rules")
            appendLine(athleteNotes.ifBlank { TrainingConfig.DEFAULT_ATHLETE_NOTES })
            appendLine("- Always specify lifting weights in pounds (lb).")
            appendLine("- Weight entry conventions by exercise type:")
            appendLine("  - Barbell / Trap Bar / EZ-Bar / Tonal Smart Bar / Tonal Rope / Cable: enter **total lb** (include bar weight, e.g. 56 lb Rogue TB-3 trap bar).")
            appendLine("  - Bilateral Dumbbells & Tonal Dual Handles (`lb / hand (×2)`): enter **weight per hand/arm** as shown on the dumbbell or Tonal screen.")
            appendLine("  - Unilateral / Single-Arm (`lb (L/R set)`): log left and right sides as separate sets.")
            appendLine("  - Weighted Bodyweight (`BW + lb`): enter added weight in lb; pure Bodyweight (`BW`) omit or 0.")
            appendLine("- Configured Max HR: $maxHrBpm bpm.")
            appendLine()

            if (dashboard.latestBodyweightLb != null) {
                val bf = dashboard.healthConnect.latestBodyFatPercent?.let {
                    ", Body Fat ${"%.1f".format(it)}% (${dashboard.healthConnect.latestBodyFatDate})"
                }.orEmpty()
                appendLine("## Latest Body Metrics")
                appendLine("${"%.1f".format(dashboard.latestBodyweightLb)} lb (${dashboard.latestBodyweightDate})$bf")
                appendLine()
            }

            val hc = dashboard.healthConnect
            if (hc.hasAnyData) {
                appendLine("## Recovery & Activity (Health Connect)")
                hc.latestSleepMin?.let { sMin ->
                    val avg = hc.avg7dSleepMin?.let { "; 7d avg ${it / 60}h ${it % 60}m" }.orEmpty()
                    appendLine("- Sleep (${hc.latestSleepDate}): ${sMin / 60}h ${sMin % 60}m$avg")
                }
                hc.latestRestingHrBpm?.let { rhr ->
                    val avg = hc.avg7dRestingHrBpm?.let { "; 7d avg $it bpm" }.orEmpty()
                    appendLine("- Resting HR (${hc.latestRestingHrDate}): $rhr bpm$avg")
                }
                hc.latestHrvMs?.let { hrv ->
                    val avg = hc.avg7dHrvMs?.let { "; 7d avg ${"%.1f".format(it)} ms" }.orEmpty()
                    appendLine("- Overnight HRV RMSSD (${hc.latestHrvDate}): ${"%.1f".format(hrv)} ms$avg")
                }
                hc.latestSteps?.let { steps ->
                    val avg = hc.avg7dSteps?.let { "; 7d avg $it/day" }.orEmpty()
                    appendLine("- Steps (${hc.latestStepsDate}): $steps$avg")
                }
                appendLine()
            }

            val cadenceSummary = buildRecoveryCadenceSummary(dashboard, zoneId)
            if (cadenceSummary.isNotBlank()) {
                appendLine(cadenceSummary)
                appendLine()
            }

            if (dashboard.mainLiftSummaries.isNotEmpty()) {
                appendLine("## Main Lift Progress (e1RM)")
                dashboard.mainLiftSummaries.forEach { m ->
                    appendLine("- ${m.lift}: Best ${m.bestE1rmLb} lb (${m.bestSet}), Latest ${m.latestE1rmLb} lb (${m.latestSet})")
                }
                appendLine()
            }

            val topPrs = activeTemplates
                .mapNotNull { tpl -> prSummaries[tpl.id]?.takeIf { it.totalSessions > 0 }?.let { tpl to it } }
                .sortedByDescending { it.second.lastPerformedMs ?: 0L }
                .take(20)
            if (topPrs.isNotEmpty()) {
                appendLine("## Recent Exercise PRs")
                topPrs.forEach { (tpl, pr) ->
                    val basis = tpl.loadBasisEnum()
                    val suffix = if (basis == LoadBasis.PER_HAND_BILATERAL) "/hand" else ""
                    val parts = buildList {
                        pr.heaviestWeightLb?.let { add("Max ${formatLb(it)}$suffix") }
                        pr.bestE1rmLb?.let { add("e1RM ${it}lb$suffix") }
                        if (pr.heaviestWeightLb == null && pr.bestReps != null) add("Max ${pr.bestReps} reps")
                    }
                    if (parts.isNotEmpty()) {
                        appendLine("- ${tpl.title} (${tpl.equipmentBadgeLabel()}): ${parts.joinToString(", ")}")
                    }
                }
                appendLine()
            }

            if (dashboard.recentWorkouts.isNotEmpty()) {
                appendLine("## Recent Workouts (newest first)")
                dashboard.recentWorkouts.take(8).forEach { w ->
                    val dStr = Instant.ofEpochMilli(w.startEpochMs).atZone(zoneId).format(dateFmt)
                    val hrStr = when {
                        w.hrDetail != null -> ", HR ${w.hrDetail.avgHr}/${w.hrDetail.maxHr} bpm"
                        w.avgHr != null -> ", HR ${w.avgHr}/${w.maxHr ?: "-"} bpm"
                        else -> ""
                    }
                    val recTag = if (w.isRecovery) " [RECOVERY]" else ""
                    appendLine("### $dStr — ${w.title}$recTag (${w.minutes}m, ${w.workingSets} sets, ${w.volumeLb} lb vol$hrStr)")
                    w.exercises.forEach { ex ->
                        val setStr = ex.sets.joinToString(", ") { s ->
                            val pfx = when {
                                s.setType.equals("warmup", true) -> "W:"
                                s.setType.equals("recovery", true) -> "R:"
                                else -> ""
                            }
                            val wLb = s.weightLb?.let { "${formatLb(it)}lb" } ?: "BW"
                            val rStr = when {
                                s.reps != null -> "×${s.reps}"
                                s.durationSeconds != null -> "${s.durationSeconds}s"
                                else -> ""
                            }
                            val rpe = s.rpe?.let { " @RPE$it" } ?: ""
                            "$pfx$wLb$rStr$rpe"
                        }
                        val note = ex.notes?.takeIf { it.isNotBlank() }?.let { " [note: $it]" }.orEmpty()
                        appendLine("  - ${ex.title}: $setStr$note")
                    }
                }
                appendLine()
            }

            if (dashboard.rideRows.isNotEmpty()) {
                appendLine("## Recent Air-Bike Intervals")
                dashboard.rideRows.take(5).forEach { r ->
                    val vpr = r.vprLevelSummary?.let { ", VPR $it" }.orEmpty()
                    appendLine("- ${r.startLocalIso.take(10)} (${r.movingMinutes}m$vpr): ${r.sprints ?: "?"} sprints, ${r.sprintRpm ?: "?"} rpm avg, ${r.sprintWatts ?: "?"} W avg, HR ${r.avgHr ?: "?"}/${r.maxHr ?: "?"}")
                }
                appendLine()
            }

            if (folders.isNotEmpty()) {
                appendLine("## Routine Folders")
                appendLine(folders.joinToString(", ") { it.title })
                appendLine()
            }

            if (routines.isNotEmpty()) {
                appendLine("## Existing Routines")
                routines.take(16).forEach { r ->
                    val fName = r.folderId?.let { folderMap[it]?.title } ?: "My Routines"
                    val recTag = if (r.isRecovery) " | [RECOVERY]" else ""
                    appendLine("- id=`${r.id}` | folder=$fName | ${r.title}$recTag")
                }
                appendLine()
            }

            // Exercise library subset: prioritize used exercises, custom/Tonal, then staples (keep prompt compact)
            val usedIds = topPrs.map { it.first.id }.toSet()
            val prioritizedExercises = (
                activeTemplates.filter { it.id in usedIds } +
                    activeTemplates.filter { it.id !in usedIds && (it.isCustom || it.equipmentEnum() == ExerciseEquipment.TONAL) } +
                    activeTemplates.filter { it.id !in usedIds && !it.isCustom && it.equipmentEnum() != ExerciseEquipment.TONAL }
                ).distinctBy { it.id }.take(75)

            if (prioritizedExercises.isNotEmpty()) {
                appendLine("## My Exercise Library (prefer these exact titles & template_id values)")
                prioritizedExercises.forEach { t ->
                    appendLine("- `${t.id}` | ${t.title} | ${t.equipmentBadgeLabel()} | input: ${t.loadBasisEnum().inputHint}")
                }
                appendLine()
            }

            appendLine("## Output Format (Required to Import Back Into Training Hub)")
            appendLine("Explain your recommendations briefly, then include ONE fenced ```json block using this exact structure so I can import it into Training Hub with one tap:")
            appendLine("```json")
            appendLine("{")
            appendLine("  \"mode\": \"create\",")
            appendLine("  \"existing_routine_id\": null,")
            appendLine("  \"title\": \"Routine Title\",")
            appendLine("  \"folder_name\": \"Saturday\",")
            appendLine("  \"is_recovery\": false,")
            appendLine("  \"notes\": \"Overall session cues\",")
            appendLine("  \"rationale\": \"Why these exercises, weights, and rep ranges were chosen\",")
            appendLine("  \"exercises\": [")
            appendLine("    {")
            appendLine("      \"exercise_template_id\": \"optional exact id from Exercise Library above\",")
            appendLine("      \"title\": \"Exercise Name\",")
            appendLine("      \"equipment\": \"BARBELL | DUMBBELL | TONAL | BODYWEIGHT | CABLE | MACHINE | TRAP_BAR\",")
            appendLine("      \"tonal_attachment\": \"HANDLES | SMART_BAR | ROPE | ANKLE_STRAP (only if TONAL)\",")
            appendLine("      \"rest_seconds\": 120,")
            appendLine("      \"superset_id\": null,")
            appendLine("      \"notes\": \"Setup or form cues\",")
            appendLine("      \"sets\": [")
            appendLine("        { \"type\": \"warmup\", \"weight_lb\": 115, \"reps\": 6 },")
            appendLine("        { \"type\": \"normal\", \"weight_lb\": 185, \"reps\": 6 },")
            appendLine("        { \"type\": \"normal\", \"weight_lb\": 165, \"rep_range_start\": 8, \"rep_range_end\": 10 }")
            appendLine("      ]")
            appendLine("    }")
            appendLine("  ]")
            appendLine("}")
            appendLine("```")
            appendLine("Set types supported: `warmup`, `normal`, `failure`, `dropset`, `recovery`. For Recovery / deload routines, set `\"is_recovery\": true` and use `\"type\": \"recovery\"` on sets so Training Hub counts volume while excluding them from e1RM & PRs.")
            appendLine("For `mode: \"update\"`, include `\"existing_routine_id\"` from the Existing Routines list above. Omit `weight_lb` (or set null) for unweighted bodyweight sets.")
        }
    }

    /**
     * Builds a compact summary of recent Recovery/deload workout cadence plus 6-week volume,
     * session counts, and average logged RPE for AI Coach context.
     */
    fun buildRecoveryCadenceSummary(
        dashboard: DashboardData,
        zoneId: ZoneId = ZoneId.systemDefault(),
        nowEpochMs: Long = System.currentTimeMillis()
    ): String {
        val workouts = dashboard.allWorkouts
        val recentWeeks = dashboard.weeklyStats.takeLast(6)
        if (workouts.isEmpty() && recentWeeks.isEmpty()) return ""

        val since90dMs = nowEpochMs - 90L * 86_400_000L
        val recoveryWorkouts = workouts.filter { it.isRecovery }.sortedByDescending { it.startEpochMs }
        val recovery90dCount = recoveryWorkouts.count { it.startEpochMs >= since90dMs }
        val latestRecovery = recoveryWorkouts.firstOrNull()

        val workoutsByWeek = workouts.groupBy { w ->
            Instant.ofEpochMilli(w.startEpochMs).atZone(zoneId).toLocalDate()
                .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                .toString()
        }

        return buildString {
            appendLine("## Weekly Load, RPE & Recovery Workout History")
            if (latestRecovery != null) {
                val recDate = Instant.ofEpochMilli(latestRecovery.startEpochMs).atZone(zoneId).toLocalDate()
                val daysSince = ((nowEpochMs - latestRecovery.startEpochMs) / 86_400_000L).coerceAtLeast(0L)
                appendLine("- Recovery/deload workouts (last 90d): $recovery90dCount | Most recent: $recDate — ${latestRecovery.title} (${daysSince}d ago)")
            } else {
                appendLine("- Recovery/deload workouts (last 90d): 0 | Most recent: None logged yet")
            }
            if (recentWeeks.isNotEmpty()) {
                appendLine("- Last ${recentWeeks.size} weeks (Mon-start; recovery workouts count in volume & sessions):")
                recentWeeks.forEach { w ->
                    val weekWorkouts = workoutsByWeek[w.weekStartIso].orEmpty()
                    val recCount = weekWorkouts.count { it.isRecovery }
                    val recNote = if (recCount > 0) " ($recCount recovery)" else ""
                    val rpeVals = weekWorkouts.flatMap { wk -> wk.exercises.flatMap { ex -> ex.sets.mapNotNull { it.rpe } } }
                    val rpeNote = if (rpeVals.isNotEmpty()) ", avg RPE ${"%.1f".format(rpeVals.average())}" else ""
                    appendLine("  - ${w.weekStartIso}: ${w.liftingSessions} lifts$recNote, ${w.rides} rides, ${w.workingSets} sets, ${w.volumeLb} lb vol$rpeNote")
                }
            }
        }.trimEnd()
    }

    /**
     * Parses a routine JSON payload pasted or shared back from Claude, Gemini, or ChatGPT
     * (handles prose around fenced ```json blocks or bare JSON objects) and matches exercises
     * against the local Exercise Library with equipment/Tonal awareness.
     */
    fun parseRoutineImportText(
        rawText: String,
        templates: List<ExerciseTemplateEntity>,
        folders: List<RoutineFolderEntity>
    ): Result<RoutineImportResult> = runCatching {
        val cleaned = rawText.trim()
        require(cleaned.isNotBlank()) { "Paste or share a routine JSON block from your AI coach first." }

        val rootObj = extractRoutineJsonObject(cleaned)
            ?: error("Could not find a valid routine JSON block with an \"exercises\" list. Ask your AI coach to output the routine in the ```json format.")

        val payloadObj = (rootObj["routine"] as? JsonObject)
            ?: (rootObj["proposal"] as? JsonObject)
            ?: rootObj

        val draft = parseRoutineObject(payloadObj, templates, folders)
        require(draft.exercises.isNotEmpty()) {
            "The imported JSON didn't contain any exercises."
        }

        val matched = draft.exercises.count { it.exerciseTemplateId.isNotBlank() }
        val unmatched = draft.exercises.size - matched
        RoutineImportResult(
            draft = draft,
            matchedCount = matched,
            unmatchedCount = unmatched
        )
    }

    /**
     * Shared parser used by both Option A (Clipboard/Share JSON import) and Option D (Gemini tool call).
     */
    fun parseRoutineObject(
        args: JsonObject,
        templates: List<ExerciseTemplateEntity>,
        folders: List<RoutineFolderEntity>
    ): RoutineDraft {
        val mode = args.str("mode") ?: "create"
        val rawExistingId = args.str("existing_routine_id") ?: args.str("existingRoutineId") ?: args.str("routine_id")
        val existingId = if (mode.equals("update", ignoreCase = true) || (!rawExistingId.isNullOrBlank() && mode.isBlank())) {
            rawExistingId?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        } else {
            null
        }
        val title = args.str("title") ?: args.str("name") ?: "AI Suggested Routine"
        val folderHint = (args.str("folder_name") ?: args.str("folderName") ?: args.str("folder"))
            ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        val matchedFolder = folderHint?.let { hint ->
            folders.find { it.title.equals(hint, ignoreCase = true) }
                ?: folders.find { it.title.contains(hint, ignoreCase = true) }
        }
        val notes = args.str("notes").orEmpty()
        val rationale = args.str("rationale").orEmpty()
        val rawIsRecovery = args.boolVal("is_recovery") ?: args.boolVal("isRecovery") ?: false

        val rawExercises = (args["exercises"] as? JsonArray)?.mapNotNull { el ->
            runCatching { el.jsonObject }.getOrNull()
        }.orEmpty()

        val exercises = rawExercises.map { exObj ->
            val exTitle = exObj.str("title") ?: exObj.str("name") ?: "Exercise"
            val explicitId = exObj.str("exercise_template_id")
                ?: exObj.str("exerciseTemplateId")
                ?: exObj.str("template_id")
            val equipHint = exObj.str("equipment")
            val tonalHint = exObj.str("tonal_attachment") ?: exObj.str("tonalAttachment")

            val matchedTemplate = resolveTemplate(
                title = exTitle,
                templates = templates,
                explicitTemplateId = explicitId,
                equipmentHint = equipHint,
                tonalAttachmentHint = tonalHint
            )

            val restSec = exObj.intVal("rest_seconds")
                ?: exObj.intVal("restSeconds")
                ?: matchedTemplate?.defaultRestSeconds
                ?: 90
            val supersetId = parseSupersetId(exObj["superset_id"] ?: exObj["supersetId"] ?: exObj["superset_group"])
            val exNotes = exObj.str("notes").orEmpty()

            val rawSets = (exObj["sets"] as? JsonArray)?.mapNotNull { el ->
                runCatching { el.jsonObject }.getOrNull()
            }.orEmpty()

            val sets = rawSets.map { sObj ->
                val parsedType = (sObj.str("type") ?: "normal").lowercase()
                    .takeIf { it in setOf("warmup", "normal", "failure", "dropset", "recovery") }
                    ?: "normal"
                val sType = if (rawIsRecovery && parsedType != "warmup") "recovery" else parsedType
                val wLb = (sObj.doubleVal("weight_lb") ?: sObj.doubleVal("weightLb") ?: sObj.doubleVal("weight"))
                    ?.takeIf { it > 0.0 }
                val dur = (sObj.intVal("duration_seconds") ?: sObj.intVal("durationSeconds"))
                    ?.takeIf { it > 0 }

                var reps = sObj.intVal("reps")
                var rStart = sObj.intVal("rep_range_start") ?: sObj.intVal("repRangeStart")
                var rEnd = sObj.intVal("rep_range_end") ?: sObj.intVal("repRangeEnd")

                // Also gracefully parse `"rep_range": "8-10"`, `[8, 10]`, or `{"start":8,"end":10}`
                val repRangeEl = sObj["rep_range"] ?: sObj["repRange"]
                if (rStart == null && repRangeEl != null) {
                    val (parsedStart, parsedEnd) = parseRepRangeElement(repRangeEl)
                    rStart = parsedStart
                    rEnd = parsedEnd
                }
                if (reps == null && rStart != null) reps = rStart

                RoutineSetDraft(
                    type = sType,
                    weightLb = wLb,
                    reps = reps,
                    repRangeStart = rStart,
                    repRangeEnd = rEnd,
                    durationSeconds = dur
                )
            }

            val usesRange = sets.any {
                it.repRangeStart != null && it.repRangeEnd != null && it.repRangeStart != it.repRangeEnd
            }

            val defaultSetType = if (rawIsRecovery) "recovery" else "normal"
            RoutineExerciseDraft(
                exerciseTemplateId = matchedTemplate?.id.orEmpty(),
                title = matchedTemplate?.title ?: exTitle,
                restSeconds = restSec,
                notes = exNotes,
                supersetId = supersetId,
                useRepRanges = usesRange,
                sets = sets.ifEmpty { listOf(RoutineSetDraft(type = defaultSetType, reps = 8)) }
            )
        }

        val allNonWarmupSets = exercises.flatMap { it.sets }.filter { it.type != "warmup" }
        val resolvedIsRecovery = rawIsRecovery ||
            (allNonWarmupSets.isNotEmpty() && allNonWarmupSets.all { it.type == "recovery" })

        return RoutineDraft(
            existingRoutineId = existingId,
            title = title,
            folderId = matchedFolder?.id,
            folderNameHint = folderHint,
            notes = notes,
            rationale = rationale,
            exercises = exercises,
            isRecovery = resolvedIsRecovery
        )
    }

    /**
     * Equipment- and Tonal-aware exercise template matcher.
     * Ensures e.g. "Bicep Curl" + TONAL/ROPE never accidentally maps to Gym Cable Bicep Curl.
     */
    fun resolveTemplate(
        title: String,
        templates: List<ExerciseTemplateEntity>,
        explicitTemplateId: String? = null,
        equipmentHint: String? = null,
        tonalAttachmentHint: String? = null
    ): ExerciseTemplateEntity? {
        // 1. Exact ID match
        explicitTemplateId?.trim()?.takeIf { it.isNotBlank() }?.let { id ->
            templates.find { it.id == id }?.let { return it }
        }

        val ordered = templates.sortedBy { it.isArchived } // active exercises first
        val cleanTitle = title.trim()

        // Infer equipment/Tonal hints either from explicit JSON fields or parenthetical/suffix cues in the title
        val inferredEquip: ExerciseEquipment? = equipmentHint?.takeIf { it.isNotBlank() }
            ?.let { ExerciseEquipment.fromRaw(it) }
            ?: inferEquipmentFromTitle(cleanTitle)
        val inferredTonalAtt: TonalAttachment? = tonalAttachmentHint?.takeIf { it.isNotBlank() }
            ?.let { TonalAttachment.fromRaw(it) }
            ?: if (inferredEquip == ExerciseEquipment.TONAL) inferTonalAttachmentFromTitle(cleanTitle) else null

        val strippedNorm = ExerciseCatalogClassifier.stripEquipmentNoise(cleanTitle)
        val rawNorm = normalizeName(cleanTitle)

        // 2. If equipment hint is present, strongly prefer a matching equipment (+ Tonal attachment) candidate
        if (inferredEquip != null) {
            val equipCandidates = ordered.filter { it.equipmentEnum() == inferredEquip }
            val attCandidates = if (inferredTonalAtt != null) {
                equipCandidates.filter { it.tonalAttachmentEnum() == inferredTonalAtt }
            } else {
                emptyList()
            }
            val pools = listOf(attCandidates, equipCandidates)
            for (pool in pools) {
                if (pool.isEmpty()) continue
                pool.find { it.title.equals(cleanTitle, ignoreCase = true) }?.let { return it }
                pool.find { ExerciseCatalogClassifier.stripEquipmentNoise(it.title) == strippedNorm }?.let { return it }
                pool.find {
                    val tNorm = ExerciseCatalogClassifier.stripEquipmentNoise(it.title)
                    tNorm.isNotBlank() && strippedNorm.isNotBlank() &&
                        (tNorm.contains(strippedNorm) || strippedNorm.contains(tNorm))
                }?.let { return it }
            }
        }

        // 3. Exact case-insensitive title match across all templates
        ordered.find { it.title.equals(cleanTitle, ignoreCase = true) }?.let { return it }

        // 4. Normalized title match
        ordered.find { normalizeName(it.title) == rawNorm }?.let { return it }
        if (strippedNorm.isNotBlank()) {
            ordered.find { ExerciseCatalogClassifier.stripEquipmentNoise(it.title) == strippedNorm }?.let { return it }
        }

        // 5. Fuzzy containment match
        return ordered.firstOrNull {
            val tNorm = normalizeName(it.title)
            tNorm.isNotBlank() && rawNorm.isNotBlank() &&
                (tNorm.contains(rawNorm) || rawNorm.contains(tNorm))
        }
    }

    private fun extractRoutineJsonObject(text: String): JsonObject? {
        // 1. Look for fenced code blocks first (```json ... ``` or ``` ... ```)
        val fenceRegex = Regex("```(?:json)?\\s*\\n?([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        val fencedCandidates = fenceRegex.findAll(text).map { it.groupValues[1].trim() }.toList()
        for (block in fencedCandidates) {
            parseIfRoutineJson(block)?.let { return it }
        }

        // 2. Try parsing the entire trimmed string directly
        parseIfRoutineJson(text)?.let { return it }

        // 3. Scan for balanced top-level JSON objects embedded inside prose
        var depth = 0
        var startIdx = -1
        var inString = false
        var escape = false
        for (i in text.indices) {
            val c = text[i]
            if (escape) {
                escape = false
                continue
            }
            if (c == '\\' && inString) {
                escape = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (inString) continue
            if (c == '{') {
                if (depth == 0) startIdx = i
                depth++
            } else if (c == '}') {
                depth--
                if (depth == 0 && startIdx >= 0) {
                    val candidate = text.substring(startIdx, i + 1)
                    parseIfRoutineJson(candidate)?.let { return it }
                    startIdx = -1
                }
            }
        }
        return null
    }

    private fun parseIfRoutineJson(candidate: String): JsonObject? {
        val obj = runCatching { json.parseToJsonElement(candidate).jsonObject }.getOrNull() ?: return null
        if (obj.containsKey("exercises")) return obj
        val nested = (obj["routine"] as? JsonObject) ?: (obj["proposal"] as? JsonObject)
        if (nested != null && nested.containsKey("exercises")) return obj
        return null
    }

    private fun parseRepRangeElement(el: JsonElement): Pair<Int?, Int?> = when (el) {
        is JsonObject -> {
            val s = el.intVal("start") ?: el.intVal("min")
            val e = el.intVal("end") ?: el.intVal("max") ?: s
            s to e
        }
        is JsonArray -> {
            val s = el.getOrNull(0)?.jsonPrimitive?.intOrNull
            val e = el.getOrNull(1)?.jsonPrimitive?.intOrNull ?: s
            s to e
        }
        is JsonPrimitive -> {
            val nums = Regex("\\d+").findAll(el.content).mapNotNull { it.value.toIntOrNull() }.toList()
            when {
                nums.size >= 2 -> nums[0] to nums[1]
                nums.size == 1 -> nums[0] to nums[0]
                else -> null to null
            }
        }
    }

    private fun parseSupersetId(el: JsonElement?): Int? {
        val prim = el as? JsonPrimitive ?: return null
        prim.intOrNull?.takeIf { it >= 0 }?.let { return it }
        val text = prim.content.trim().uppercase()
        if (text.isBlank() || text == "NULL" || text == "NONE") return null
        return when {
            text.endsWith("A") -> 1
            text.endsWith("B") -> 2
            text.endsWith("C") -> 3
            text.endsWith("D") -> 4
            else -> Regex("\\d+").find(text)?.value?.toIntOrNull()
        }
    }

    private fun inferEquipmentFromTitle(title: String): ExerciseEquipment? {
        val lower = title.lowercase()
        return when {
            lower.contains("tonal") -> ExerciseEquipment.TONAL
            lower.contains("trap bar") || lower.contains("hex bar") -> ExerciseEquipment.TRAP_BAR
            lower.contains("ez bar") || lower.contains("ez-bar") -> ExerciseEquipment.EZ_BAR
            lower.contains("dumbbell") -> ExerciseEquipment.DUMBBELL
            lower.contains("kettlebell") -> ExerciseEquipment.KETTLEBELL
            lower.contains("barbell") -> ExerciseEquipment.BARBELL
            lower.contains("cable") -> ExerciseEquipment.CABLE
            lower.contains("machine") -> ExerciseEquipment.MACHINE
            lower.contains("bodyweight") -> ExerciseEquipment.BODYWEIGHT
            else -> null
        }
    }

    private fun inferTonalAttachmentFromTitle(title: String): TonalAttachment? {
        val lower = title.lowercase()
        return when {
            lower.contains("rope") -> TonalAttachment.ROPE
            lower.contains("smart bar") || lower.contains("bar") -> TonalAttachment.SMART_BAR
            lower.contains("handle") -> TonalAttachment.HANDLES
            lower.contains("ankle") -> TonalAttachment.ANKLE_STRAP
            else -> null
        }
    }

    private fun normalizeName(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun formatLb(lb: Double): String {
        val r = (lb * 2.0).roundToInt() / 2.0
        return if (r % 1.0 == 0.0) r.toInt().toString() else "%.1f".format(r)
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content

    private fun JsonObject.intVal(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull
            ?: (this[key] as? JsonPrimitive)?.doubleOrNull?.roundToInt()

    private fun JsonObject.doubleVal(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.boolVal(key: String): Boolean? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.booleanOrNull ?: when (prim.content.trim().lowercase()) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> null
        }
    }
}
