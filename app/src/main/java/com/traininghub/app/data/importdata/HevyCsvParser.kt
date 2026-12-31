package com.traininghub.app.data.importdata

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.repository.ExerciseCatalogClassifier
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.LoadBasis
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale
import kotlin.math.abs

enum class CsvWeightUnit(val label: String) {
    LBS("lb"),
    KG("kg")
}

enum class CsvImportKind {
    WORKOUTS,
    MEASUREMENTS
}

data class ParsedCsvSet(
    val exerciseIndex: Int,
    val exerciseTitle: String,
    val exerciseNotes: String?,
    val setIndex: Int,
    val setType: String,
    val rawWeight: Double?,
    val reps: Int?,
    val rpe: Double?,
    val durationSeconds: Int?,
    val distanceMeters: Double?
)

data class ParsedCsvWorkout(
    val deterministicId: String,
    val title: String,
    val description: String?,
    val startTimeIso: String,
    val endTimeIso: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val sets: List<ParsedCsvSet>
)

data class ParsedCsvMeasurement(
    val dateIso: String,
    val rawWeight: Double
)

data class ParsedHevyCsvDocument(
    val kind: CsvImportKind,
    val detectedWeightUnit: CsvWeightUnit,
    val workouts: List<ParsedCsvWorkout> = emptyList(),
    val measurements: List<ParsedCsvMeasurement> = emptyList(),
    val skippedRows: Int = 0
)

data class HevyCsvImportPreview(
    val sourceFileName: String,
    val kind: CsvImportKind,
    val detectedWeightUnit: CsvWeightUnit,
    val selectedWeightUnit: CsvWeightUnit,
    val totalWorkoutsInFile: Int = 0,
    val newWorkoutsCount: Int = 0,
    val duplicateWorkoutsCount: Int = 0,
    val newSetsCount: Int = 0,
    val matchedExercisesCount: Int = 0,
    val newCustomExercisesCount: Int = 0,
    val newCustomExerciseTitles: List<String> = emptyList(),
    val totalMeasurementsInFile: Int = 0,
    val newMeasurementsCount: Int = 0,
    val earliestDateIso: String? = null,
    val latestDateIso: String? = null,
    val skippedRows: Int = 0
)

data class HevyCsvImportResult(
    val kind: CsvImportKind,
    val workoutsImported: Int = 0,
    val workoutsSkippedDuplicate: Int = 0,
    val setsImported: Int = 0,
    val customExercisesCreated: Int = 0,
    val measurementsImported: Int = 0
) {
    fun toSummaryString(): String = when (kind) {
        CsvImportKind.WORKOUTS -> buildString {
            append("Imported $workoutsImported workout")
            if (workoutsImported != 1) append("s")
            append(" ($setsImported sets)")
            if (customExercisesCreated > 0) {
                append(", $customExercisesCreated new exercise")
                if (customExercisesCreated != 1) append("s")
            }
            if (workoutsSkippedDuplicate > 0) {
                append(" · $workoutsSkippedDuplicate duplicate")
                if (workoutsSkippedDuplicate != 1) append("s")
                append(" skipped")
            }
        }
        CsvImportKind.MEASUREMENTS -> "Imported $measurementsImported bodyweight measurement${if (measurementsImported == 1) "" else "s"}."
    }
}

data class HevyCsvImportPlan(
    val workoutsToInsert: List<WorkoutEntity>,
    val setsToInsert: List<WorkoutSetEntity>,
    val newTemplatesToInsert: List<ExerciseTemplateEntity>,
    val measurementsToInsert: List<BodyMeasurementEntity>,
    val preview: HevyCsvImportPreview
)

/**
 * Pure-JVM RFC-4180 CSV parser & import planner for Hevy (and Strong-compatible) CSV exports.
 * Works for both Hevy Free and Hevy Pro accounts without requiring an API key.
 */
object HevyCsvParser {

    private const val DUPLICATE_TIME_WINDOW_MS = 120_000L

    private val HEVY_DATE_FORMATTERS: List<DateTimeFormatter> = listOf(
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d MMM yyyy, HH:mm").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("dd MMM yyyy, HH:mm").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d MMM yyyy, H:mm").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d MMM yyyy, h:mm a").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("MMM d, yyyy, HH:mm").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d MMM yyyy, HH:mm").toFormatter(Locale.getDefault()),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
    )

    private val MEASUREMENT_DATE_FORMATTERS: List<DateTimeFormatter> = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d MMM yyyy").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("MMM d, yyyy").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d MMM yyyy").toFormatter(Locale.getDefault()),
        DateTimeFormatter.ofPattern("M/d/yyyy"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd")
    )

    fun parseCsvText(
        csvText: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ParsedHevyCsvDocument {
        val rows = parseRfc4180Rows(csvText)
        if (rows.size < 2) {
            throw IllegalArgumentException("CSV file is empty or missing data rows.")
        }
        val headers = rows.first().map { normalizeHeader(it) }
        val headerIndex = headers.withIndex().associate { (idx, name) -> name to idx }

        val hasWorkoutCols = ("exercise_title" in headerIndex || "exercise_name" in headerIndex) &&
            ("start_time" in headerIndex || "date" in headerIndex)
        val hasMeasurementCols = "date" in headerIndex &&
            ("weight_lbs" in headerIndex || "weight_kg" in headerIndex || "weight" in headerIndex) &&
            !hasWorkoutCols

        return when {
            hasWorkoutCols -> parseWorkouts(rows.drop(1), headerIndex, zoneId)
            hasMeasurementCols -> parseMeasurements(rows.drop(1), headerIndex, zoneId)
            else -> throw IllegalArgumentException(
                "Unrecognized CSV format. Export workouts.csv or measurements.csv from Hevy (Settings → Export & Import Data → Export Data)."
            )
        }
    }

    fun buildImportPlan(
        document: ParsedHevyCsvDocument,
        sourceFileName: String,
        weightUnit: CsvWeightUnit = document.detectedWeightUnit,
        existingWorkouts: List<WorkoutEntity>,
        existingTemplates: List<ExerciseTemplateEntity>,
        existingBodyMeasurements: List<BodyMeasurementEntity> = emptyList()
    ): HevyCsvImportPlan {
        if (document.kind == CsvImportKind.MEASUREMENTS) {
            val localDates = existingBodyMeasurements
                .filter { it.source.equals(ExerciseSource.LOCAL, ignoreCase = true) }
                .map { it.date }
                .toSet()
            val existingDates = existingBodyMeasurements.map { it.date }.toSet()
            val toInsert = mutableListOf<BodyMeasurementEntity>()
            for (m in document.measurements) {
                if (m.rawWeight <= 0.0 || m.dateIso in localDates) continue
                val weightLb = if (weightUnit == CsvWeightUnit.LBS) m.rawWeight else m.rawWeight * TrainingConfig.LB_PER_KG
                val weightKg = if (weightUnit == CsvWeightUnit.KG) m.rawWeight else m.rawWeight * TrainingConfig.KG_PER_LB
                if (m.dateIso !in existingDates) {
                    toInsert += BodyMeasurementEntity(
                        date = m.dateIso,
                        weightKg = weightKg,
                        weightLb = weightLb,
                        source = ExerciseSource.HEVY
                    )
                }
            }
            val dates = document.measurements.map { it.dateIso }.sorted()
            val preview = HevyCsvImportPreview(
                sourceFileName = sourceFileName,
                kind = CsvImportKind.MEASUREMENTS,
                detectedWeightUnit = document.detectedWeightUnit,
                selectedWeightUnit = weightUnit,
                totalMeasurementsInFile = document.measurements.size,
                newMeasurementsCount = toInsert.size,
                earliestDateIso = dates.firstOrNull(),
                latestDateIso = dates.lastOrNull(),
                skippedRows = document.skippedRows
            )
            return HevyCsvImportPlan(
                workoutsToInsert = emptyList(),
                setsToInsert = emptyList(),
                newTemplatesToInsert = emptyList(),
                measurementsToInsert = toInsert,
                preview = preview
            )
        }

        val existingIds = existingWorkouts.map { it.id }.toSet()
        val templateByExactLower = existingTemplates.associateBy { it.title.trim().lowercase() }.toMutableMap()
        val templateByNormalized = existingTemplates.associateBy { normalizeTitleForMatch(it.title) }.toMutableMap()

        val workoutsToInsert = mutableListOf<WorkoutEntity>()
        val setsToInsert = mutableListOf<WorkoutSetEntity>()
        val newTemplates = linkedMapOf<String, ExerciseTemplateEntity>()
        val matchedExerciseNames = linkedSetOf<String>()
        var duplicateCount = 0

        for (w in document.workouts) {
            val isDup = w.deterministicId in existingIds || existingWorkouts.any { existing ->
                abs(existing.startEpochMs - w.startEpochMs) <= DUPLICATE_TIME_WINDOW_MS &&
                    (existing.title.equals(w.title, ignoreCase = true) ||
                        abs(existing.startEpochMs - w.startEpochMs) <= 60_000L)
            }
            if (isDup) {
                duplicateCount++
                continue
            }

            workoutsToInsert += WorkoutEntity(
                id = w.deterministicId,
                title = w.title,
                description = w.description,
                startTimeIso = w.startTimeIso,
                endTimeIso = w.endTimeIso,
                startEpochMs = w.startEpochMs,
                endEpochMs = w.endEpochMs,
                updatedAtIso = w.endTimeIso,
                source = ExerciseSource.HEVY,
                routineId = null,
                isInProgress = false
            )

            for (s in w.sets) {
                val cleanTitle = s.exerciseTitle.trim()
                val lowerKey = cleanTitle.lowercase()
                val normKey = normalizeTitleForMatch(cleanTitle)
                var tpl = templateByExactLower[lowerKey] ?: templateByNormalized[normKey]
                if (tpl != null) {
                    matchedExerciseNames += tpl.title
                } else {
                    tpl = newTemplates[lowerKey] ?: run {
                        val inferredType = inferHevyExerciseType(cleanTitle, s)
                        val raw = ExerciseTemplateEntity(
                            id = "local_hevy_${sha256Hex(lowerKey).take(12)}",
                            title = cleanTitle,
                            type = inferredType,
                            primaryMuscleGroup = null,
                            equipment = null,
                            isCustom = true,
                            source = ExerciseSource.LOCAL
                        )
                        val classified = ExerciseCatalogClassifier.classifyLegacyTemplate(raw)
                            .copy(isCustom = true, source = ExerciseSource.LOCAL)
                        newTemplates[lowerKey] = classified
                        templateByExactLower[lowerKey] = classified
                        templateByNormalized[normKey] = classified
                        classified
                    }
                }

                val weightKg = s.rawWeight?.let { rawW ->
                    if (weightUnit == CsvWeightUnit.LBS) rawW * TrainingConfig.KG_PER_LB else rawW
                }

                setsToInsert += WorkoutSetEntity(
                    id = "${w.deterministicId}_${s.exerciseIndex}_${s.setIndex}",
                    workoutId = w.deterministicId,
                    workoutTitle = w.title,
                    startTimeIso = w.startTimeIso,
                    endTimeIso = w.endTimeIso,
                    startEpochMs = w.startEpochMs,
                    endEpochMs = w.endEpochMs,
                    exerciseIndex = s.exerciseIndex,
                    exerciseTitle = tpl.title,
                    exerciseTemplateId = tpl.id,
                    exerciseType = tpl.type,
                    exerciseNotes = s.exerciseNotes,
                    setIndex = s.setIndex,
                    setType = s.setType,
                    weightKg = weightKg,
                    reps = s.reps,
                    rpe = s.rpe,
                    durationSeconds = s.durationSeconds,
                    distanceMeters = s.distanceMeters,
                    loadBasis = LoadBasis.LEGACY_HEVY.key,
                    bodyweightFactor = tpl.bodyweightFactor,
                    isCompleted = true
                )
            }
        }

        val sortedStarts = document.workouts.map { it.startTimeIso.take(10) }.sorted()
        val newTemplateList = newTemplates.values.toList()
        val preview = HevyCsvImportPreview(
            sourceFileName = sourceFileName,
            kind = CsvImportKind.WORKOUTS,
            detectedWeightUnit = document.detectedWeightUnit,
            selectedWeightUnit = weightUnit,
            totalWorkoutsInFile = document.workouts.size,
            newWorkoutsCount = workoutsToInsert.size,
            duplicateWorkoutsCount = duplicateCount,
            newSetsCount = setsToInsert.size,
            matchedExercisesCount = matchedExerciseNames.size,
            newCustomExercisesCount = newTemplateList.size,
            newCustomExerciseTitles = newTemplateList.map { it.title },
            earliestDateIso = sortedStarts.firstOrNull(),
            latestDateIso = sortedStarts.lastOrNull(),
            skippedRows = document.skippedRows
        )

        return HevyCsvImportPlan(
            workoutsToInsert = workoutsToInsert,
            setsToInsert = setsToInsert,
            newTemplatesToInsert = newTemplateList,
            measurementsToInsert = emptyList(),
            preview = preview
        )
    }

    private fun parseWorkouts(
        dataRows: List<List<String>>,
        headerIndex: Map<String, Int>,
        zoneId: ZoneId
    ): ParsedHevyCsvDocument {
        val titleCol = headerIndex["title"] ?: headerIndex["workout_name"]
        val startCol = headerIndex["start_time"] ?: headerIndex["date"]
        val endCol = headerIndex["end_time"]
        val descCol = headerIndex["description"] ?: headerIndex["workout_notes"]
        val exTitleCol = headerIndex["exercise_title"] ?: headerIndex["exercise_name"]
        val exNotesCol = headerIndex["exercise_notes"] ?: headerIndex["notes"]
        val setIdxCol = headerIndex["set_index"] ?: headerIndex["set_order"]
        val setTypeCol = headerIndex["set_type"]
        val weightLbsCol = headerIndex["weight_lbs"]
        val weightKgCol = headerIndex["weight_kg"]
        val weightGenericCol = headerIndex["weight"]
        val repsCol = headerIndex["reps"]
        val distMilesCol = headerIndex["distance_miles"]
        val distKmCol = headerIndex["distance_km"]
        val distGenericCol = headerIndex["distance"]
        val durationCol = headerIndex["duration_seconds"] ?: headerIndex["seconds"]
        val rpeCol = headerIndex["rpe"]

        val detectedUnit = when {
            weightKgCol != null && weightLbsCol == null -> CsvWeightUnit.KG
            else -> CsvWeightUnit.LBS
        }
        val weightCol = weightLbsCol ?: weightKgCol ?: weightGenericCol
        val distCol = distMilesCol ?: distKmCol ?: distGenericCol
        val distIsMiles = distMilesCol != null

        data class WorkoutGroupKey(val title: String, val startRaw: String, val endRaw: String)
        data class MutableWorkoutGroup(
            val title: String,
            var description: String?,
            val startEpochMs: Long,
            val endEpochMs: Long,
            val startIso: String,
            val endIso: String,
            val exerciseOrder: MutableList<String> = mutableListOf(),
            val setCountPerExercise: MutableMap<Int, Int> = mutableMapOf(),
            val sets: MutableList<ParsedCsvSet> = mutableListOf()
        )

        val groups = linkedMapOf<WorkoutGroupKey, MutableWorkoutGroup>()
        var skippedRows = 0

        for (row in dataRows) {
            if (row.all { it.isBlank() }) continue
            val exTitle = row.cell(exTitleCol)?.trim().orEmpty()
            val startRaw = row.cell(startCol)?.trim().orEmpty()
            if (exTitle.isBlank() || startRaw.isBlank()) {
                skippedRows++
                continue
            }
            val startMs = parseTimestampToEpochMs(startRaw, zoneId)
            if (startMs == null) {
                skippedRows++
                continue
            }
            val endRaw = row.cell(endCol)?.trim().orEmpty()
            val endMs = endRaw.takeIf { it.isNotBlank() }?.let { parseTimestampToEpochMs(it, zoneId) }
                ?.takeIf { it >= startMs }
                ?: (startMs + 45L * 60_000L)

            val title = row.cell(titleCol)?.trim().takeUnless { it.isNullOrBlank() } ?: "Workout"
            val desc = row.cell(descCol)?.trim()?.takeIf { it.isNotBlank() }
            val key = WorkoutGroupKey(title = title, startRaw = startRaw, endRaw = endRaw)

            val group = groups.getOrPut(key) {
                MutableWorkoutGroup(
                    title = title,
                    description = desc,
                    startEpochMs = startMs,
                    endEpochMs = endMs,
                    startIso = Instant.ofEpochMilli(startMs).toString(),
                    endIso = Instant.ofEpochMilli(endMs).toString()
                )
            }
            if (group.description.isNullOrBlank() && desc != null) {
                group.description = desc
            }

            // Preserve exercise appearance order within the workout (allowing consecutive sets of same exercise)
            val exIndex = if (group.exerciseOrder.lastOrNull()?.equals(exTitle, ignoreCase = true) == true) {
                group.exerciseOrder.lastIndex
            } else {
                val existingIdx = group.exerciseOrder.indexOfFirst { it.equals(exTitle, ignoreCase = true) }
                if (existingIdx >= 0 && row.cell(setIdxCol)?.toIntOrNull() != 0) {
                    existingIdx
                } else {
                    group.exerciseOrder += exTitle
                    group.exerciseOrder.lastIndex
                }
            }

            val nextAutoIdx = group.setCountPerExercise[exIndex] ?: 0
            val rawSetOrder = row.cell(setIdxCol)?.trim()
            val parsedSetType = normalizeSetType(row.cell(setTypeCol), rawSetOrder)
            val setIndex = nextAutoIdx
            group.setCountPerExercise[exIndex] = nextAutoIdx + 1

            val rawWeight = row.cell(weightCol)?.toDoubleOrNull()?.takeIf { it >= 0.0 }
            val reps = row.cell(repsCol)?.toDoubleOrNull()?.toInt()?.takeIf { it > 0 }
            val rpe = row.cell(rpeCol)?.toDoubleOrNull()?.takeIf { it in 1.0..10.0 }
            val durationSec = row.cell(durationCol)?.toDoubleOrNull()?.toInt()?.takeIf { it > 0 }
            val rawDist = row.cell(distCol)?.toDoubleOrNull()?.takeIf { it > 0.0 }
            val distMeters = rawDist?.let { d ->
                when {
                    distIsMiles -> d * 1609.344
                    distKmCol != null -> d * 1000.0
                    else -> d
                }
            }
            val exNotes = row.cell(exNotesCol)?.trim()?.takeIf { it.isNotBlank() }

            group.sets += ParsedCsvSet(
                exerciseIndex = exIndex,
                exerciseTitle = exTitle,
                exerciseNotes = exNotes,
                setIndex = setIndex,
                setType = parsedSetType,
                rawWeight = rawWeight,
                reps = reps,
                rpe = rpe,
                durationSeconds = durationSec,
                distanceMeters = distMeters
            )
        }

        val parsedWorkouts = groups.values
            .filter { it.sets.isNotEmpty() }
            .map { g ->
                val startMin = g.startEpochMs / 60_000L
                val idSeed = "$startMin|${g.title.trim().lowercase()}"
                ParsedCsvWorkout(
                    deterministicId = "hevy_csv_${sha256Hex(idSeed).take(12)}",
                    title = g.title,
                    description = g.description,
                    startTimeIso = g.startIso,
                    endTimeIso = g.endIso,
                    startEpochMs = g.startEpochMs,
                    endEpochMs = g.endEpochMs,
                    sets = g.sets
                )
            }
            .sortedByDescending { it.startEpochMs }

        return ParsedHevyCsvDocument(
            kind = CsvImportKind.WORKOUTS,
            detectedWeightUnit = detectedUnit,
            workouts = parsedWorkouts,
            skippedRows = skippedRows
        )
    }

    private fun parseMeasurements(
        dataRows: List<List<String>>,
        headerIndex: Map<String, Int>,
        zoneId: ZoneId
    ): ParsedHevyCsvDocument {
        val dateCol = headerIndex["date"]
        val weightLbsCol = headerIndex["weight_lbs"]
        val weightKgCol = headerIndex["weight_kg"]
        val weightGenericCol = headerIndex["weight"]
        val detectedUnit = if (weightKgCol != null && weightLbsCol == null) CsvWeightUnit.KG else CsvWeightUnit.LBS
        val weightCol = weightLbsCol ?: weightKgCol ?: weightGenericCol

        val measurements = linkedMapOf<String, ParsedCsvMeasurement>()
        var skipped = 0
        for (row in dataRows) {
            if (row.all { it.isBlank() }) continue
            val rawDate = row.cell(dateCol)?.trim().orEmpty()
            val rawWeight = row.cell(weightCol)?.toDoubleOrNull()
            if (rawDate.isBlank() || rawWeight == null || rawWeight <= 0.0) {
                skipped++
                continue
            }
            val dateIso = parseDateOnlyIso(rawDate, zoneId)
            if (dateIso == null) {
                skipped++
                continue
            }
            measurements[dateIso] = ParsedCsvMeasurement(dateIso = dateIso, rawWeight = rawWeight)
        }
        return ParsedHevyCsvDocument(
            kind = CsvImportKind.MEASUREMENTS,
            detectedWeightUnit = detectedUnit,
            measurements = measurements.values.sortedBy { it.dateIso },
            skippedRows = skipped
        )
    }

    private fun normalizeSetType(setTypeCell: String?, setOrderCell: String?): String {
        val raw = setTypeCell?.trim()?.lowercase().orEmpty()
        if (raw.isNotBlank()) {
            return when {
                raw.contains("warm") -> "warmup"
                raw.contains("drop") -> "dropset"
                raw.contains("fail") -> "failure"
                else -> "normal"
            }
        }
        val order = setOrderCell?.trim()?.uppercase().orEmpty()
        return when (order) {
            "W" -> "warmup"
            "D" -> "dropset"
            "F" -> "failure"
            else -> "normal"
        }
    }

    private fun inferHevyExerciseType(title: String, sample: ParsedCsvSet): String {
        val lower = title.lowercase()
        return when {
            sample.durationSeconds != null && sample.reps == null -> "duration"
            lower.contains("weighted") -> "bodyweight_weighted"
            lower.contains("assisted") -> "bodyweight_assisted"
            (sample.rawWeight == null || sample.rawWeight == 0.0) && sample.reps != null -> "bodyweight_reps"
            else -> "weight_reps"
        }
    }

    internal fun parseTimestampToEpochMs(raw: String, zoneId: ZoneId): Long? {
        val clean = raw.trim().trim('"')
        if (clean.isBlank()) return null

        runCatching { return Instant.parse(clean).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(clean).toInstant().toEpochMilli() }
        runCatching { return ZonedDateTime.parse(clean).toInstant().toEpochMilli() }
        runCatching { return LocalDateTime.parse(clean).atZone(zoneId).toInstant().toEpochMilli() }

        for (fmt in HEVY_DATE_FORMATTERS) {
            runCatching {
                val ldt = LocalDateTime.parse(clean, fmt)
                return ldt.atZone(zoneId).toInstant().toEpochMilli()
            }
        }
        return null
    }

    internal fun parseDateOnlyIso(raw: String, zoneId: ZoneId): String? {
        val clean = raw.trim().trim('"')
        if (clean.isBlank()) return null
        if (clean.length >= 10 && Regex("""^\d{4}-\d{2}-\d{2}""").containsMatchIn(clean)) {
            return clean.take(10)
        }
        for (fmt in MEASUREMENT_DATE_FORMATTERS) {
            runCatching {
                return LocalDate.parse(clean, fmt).toString()
            }
        }
        val ts = parseTimestampToEpochMs(clean, zoneId) ?: return null
        return Instant.ofEpochMilli(ts).atZone(zoneId).toLocalDate().toString()
    }

    internal fun parseRfc4180Rows(input: String): List<List<String>> {
        val text = input.removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val n = text.length

        while (i < n) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < n && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        rows += currentRow
                        currentRow = mutableListOf()
                        if (i + 1 < n && text[i + 1] == '\n') i++
                    }
                    '\n' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        rows += currentRow
                        currentRow = mutableListOf()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += field.toString()
            rows += currentRow
        }
        return rows
    }

    private fun normalizeHeader(raw: String): String =
        raw.trim().removePrefix("\uFEFF").lowercase().replace(' ', '_')

    private fun normalizeTitleForMatch(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun List<String>.cell(index: Int?): String? =
        if (index == null || index !in indices) null else this[index]

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
