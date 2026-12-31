package com.traininghub.app.data.importdata

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.traininghub.app.data.local.TrainingDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * Android repository reading user-selected Hevy CSV exports via SAF (OpenDocument)
 * and executing deduplicated local Room imports.
 */
class HevyImportRepository(
    private val context: Context,
    private val dao: TrainingDao
) {
    suspend fun parseCsvUri(uri: Uri): Result<Pair<String, ParsedHevyCsvDocument>> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveDisplayName(uri) ?: "hevy_export.csv"
            val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).readText()
            } ?: throw IllegalStateException("Could not open selected CSV file.")
            val doc = HevyCsvParser.parseCsvText(text)
            fileName to doc
        }
    }

    suspend fun previewImport(
        fileName: String,
        document: ParsedHevyCsvDocument,
        weightUnit: CsvWeightUnit = document.detectedWeightUnit
    ): HevyCsvImportPlan = withContext(Dispatchers.IO) {
        val existingWorkouts = dao.getAllWorkouts()
        val existingTemplates = dao.getAllExerciseTemplates()
        val existingMeasurements = dao.getAllBodyMeasurements()
        HevyCsvParser.buildImportPlan(
            document = document,
            sourceFileName = fileName,
            weightUnit = weightUnit,
            existingWorkouts = existingWorkouts,
            existingTemplates = existingTemplates,
            existingBodyMeasurements = existingMeasurements
        )
    }

    suspend fun commitImportPlan(plan: HevyCsvImportPlan): Result<HevyCsvImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (plan.newTemplatesToInsert.isNotEmpty()) {
                dao.upsertExerciseTemplates(plan.newTemplatesToInsert)
            }
            if (plan.workoutsToInsert.isNotEmpty()) {
                dao.replaceWorkoutsAndSets(plan.workoutsToInsert, plan.setsToInsert)
            }
            if (plan.measurementsToInsert.isNotEmpty()) {
                dao.upsertBodyMeasurements(plan.measurementsToInsert)
            }
            HevyCsvImportResult(
                kind = plan.preview.kind,
                workoutsImported = plan.workoutsToInsert.size,
                workoutsSkippedDuplicate = plan.preview.duplicateWorkoutsCount,
                setsImported = plan.setsToInsert.size,
                customExercisesCreated = plan.newTemplatesToInsert.size,
                measurementsImported = plan.measurementsToInsert.size
            )
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }
}
