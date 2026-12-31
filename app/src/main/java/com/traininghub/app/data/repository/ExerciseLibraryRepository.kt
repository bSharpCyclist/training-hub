package com.traininghub.app.data.repository

import android.content.Context
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.local.TrainingDao
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.MuscleGroup
import com.traininghub.app.domain.model.SeedExerciseDto
import com.traininghub.app.domain.model.TonalAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

data class SaveExerciseResult(
    val template: ExerciseTemplateEntity,
    val updatedSetsVolumeCount: Int = 0,
    val renamedSetsCount: Int = 0,
    val updatedRoutinesCount: Int = 0
)

data class MergeExerciseResult(
    val targetTemplate: ExerciseTemplateEntity,
    val sourceTitle: String,
    val migratedSetsCount: Int,
    val updatedRoutinesCount: Int
)

data class CleanTonalTitlesResult(
    val renamedExercisesCount: Int,
    val updatedSetsCount: Int,
    val updatedRoutinesCount: Int
)

/**
 * Local-first Exercise Library & Bodyweight repository.
 *
 * On first startup (or catalog version bump):
 * 1. Runs a one-time smart classifier over existing Hevy-imported templates without
 *    modifying their IDs, titles, or historical workout set volumes.
 * 2. Seeds non-duplicate curated exercises from `assets/seed_exercises.json`.
 */
class ExerciseLibraryRepository(
    private val context: Context,
    private val dao: TrainingDao,
    private val credentials: SecureCredentialStore
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun ensureSeededAndClassified(): Int = withContext(Dispatchers.IO) {
        var changes = 0
        val existing = dao.getAllExerciseTemplates()

        // 1. One-time smart classification of legacy Hevy templates (preserving IDs & titles)
        val prevSeedVer = credentials.exerciseCatalogSeedVersion
        if (prevSeedVer < 1) {
            val classifiedLegacy = existing
                .filter { it.source == ExerciseSource.HEVY }
                .map { ExerciseCatalogClassifier.classifyLegacyTemplate(it) }
            if (classifiedLegacy.isNotEmpty()) {
                dao.upsertExerciseTemplates(classifiedLegacy)
                changes += classifiedLegacy.size
            }
        } else {
            if (prevSeedVer < 2) {
                // Gently upgrade v1 zero-BW core templates (e.g. Hanging Leg/Oblique Raise) to explicit REPS_ONLY
                val upgradedCore = existing
                    .filter {
                        (it.source == ExerciseSource.HEVY || it.source == ExerciseSource.SEED) &&
                            ExerciseCatalogClassifier.inferBodyweightFactor(it.title.lowercase()) == 0.0 &&
                            (it.loadBasis == LoadBasis.BODYWEIGHT_ONLY.key || it.loadBasis == LoadBasis.BODYWEIGHT_WEIGHTED.key)
                    }
                    .map { it.copy(loadBasis = LoadBasis.REPS_ONLY.key, bodyweightFactor = 0.0) }
                if (upgradedCore.isNotEmpty()) {
                    dao.upsertExerciseTemplates(upgradedCore)
                    changes += upgradedCore.size
                }
            }
            if (prevSeedVer < 3) {
                // Gently upgrade newly recognized unilateral movements (e.g., Meadows Rows (Barbell))
                val latestTemplates = dao.getAllExerciseTemplates()
                val upgradedUnilateral = latestTemplates
                    .filter {
                        (it.source == ExerciseSource.HEVY || it.source == ExerciseSource.SEED) &&
                            it.loadBasis == LoadBasis.TOTAL_LOAD.key &&
                            ExerciseCatalogClassifier.isUnilateralTitle(it.title)
                    }
                    .map { it.copy(loadBasis = LoadBasis.UNILATERAL_SINGLE_SIDE.key) }
                if (upgradedUnilateral.isNotEmpty()) {
                    dao.upsertExerciseTemplates(upgradedUnilateral)
                    changes += upgradedUnilateral.size
                }
            }
        }

        // 1b. Backfill any exercise templates referenced in past workouts that are missing from the library
        // (e.g., custom exercises created in Hevy after initial template sync).
        val afterClassify = dao.getAllExerciseTemplates()
        val allSets = dao.getAllSets()
        val backfilled = ExerciseCatalogClassifier.backfillMissingTemplatesFromSets(afterClassify, allSets)
        if (backfilled.isNotEmpty()) {
            dao.upsertExerciseTemplates(backfilled)
            changes += backfilled.size
        }

        // 2. Seed curated starter exercises (always idempotent; skips IDs & normalized duplicates)
        val refreshedExisting = dao.getAllExerciseTemplates()
        val seedDtos = loadSeedExercises()
        val seedEntities = seedDtos.map { ExerciseCatalogClassifier.seedDtoToEntity(it) }
        val toInsert = ExerciseCatalogClassifier.filterNonDuplicateSeeds(refreshedExisting, seedEntities)
        if (toInsert.isNotEmpty()) {
            dao.upsertExerciseTemplates(toInsert)
            changes += toInsert.size
        }

        // 3. Auto-detect Tonal equipment pack for existing users who already have Tonal history
        if (!credentials.hasExplicitTonalPackPreference) {
            val allAfterSeed = dao.getAllExerciseTemplates()
            val tonalTemplateIds = allAfterSeed
                .filter { it.equipment.equals(ExerciseEquipment.TONAL.key, ignoreCase = true) }
                .map { it.id }
                .toSet()
            val hasTonalHistory = allSets.any { s ->
                (s.exerciseTemplateId != null && s.exerciseTemplateId in tonalTemplateIds) ||
                    s.exerciseTitle.contains("tonal", ignoreCase = true)
            } || allAfterSeed.any {
                it.source != ExerciseSource.SEED && it.equipment.equals(ExerciseEquipment.TONAL.key, ignoreCase = true)
            }
            if (hasTonalHistory) {
                credentials.showTonalEquipmentPack = true
            }
        }

        if (credentials.exerciseCatalogSeedVersion < CURRENT_SEED_VERSION) {
            credentials.exerciseCatalogSeedVersion = CURRENT_SEED_VERSION
        }
        changes
    }

    fun loadSeedExercises(): List<SeedExerciseDto> {
        return runCatching {
            context.assets.open(SEED_ASSET_FILE).bufferedReader().use { reader ->
                json.decodeFromString<List<SeedExerciseDto>>(reader.readText())
            }
        }.getOrDefault(emptyList())
    }

    suspend fun saveExercise(
        existingId: String?,
        title: String,
        equipment: ExerciseEquipment,
        tonalAttachment: TonalAttachment?,
        variantTag: String?,
        primaryMuscle: MuscleGroup,
        loadBasis: LoadBasis,
        bodyweightFactor: Double,
        implementWeightLb: Double?,
        defaultRestSeconds: Int,
        notes: String?,
        applyToPastSets: Boolean = false
    ): Result<SaveExerciseResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = title.trim()
            require(cleanTitle.isNotBlank()) { "Exercise name cannot be empty." }

            val existing = existingId?.let { dao.getExerciseTemplateById(it) }
            val resolvedAttachment = if (equipment == ExerciseEquipment.TONAL) {
                (tonalAttachment ?: TonalAttachment.HANDLES).key
            } else {
                null
            }
            val cleanBwFactor = bodyweightFactor.coerceIn(0.0, 1.5)
            val entity = ExerciseTemplateEntity(
                id = existing?.id ?: "local_ex_${UUID.randomUUID()}",
                title = cleanTitle,
                type = loadBasis.toLegacyExerciseType(),
                primaryMuscleGroup = primaryMuscle.key,
                equipment = equipment.key,
                isCustom = existing?.isCustom ?: true,
                loadBasis = loadBasis.key,
                bodyweightFactor = cleanBwFactor,
                implementWeightLb = implementWeightLb?.takeIf { it > 0.0 },
                tonalAttachment = resolvedAttachment,
                variantTag = variantTag?.trim()?.takeIf { it.isNotBlank() },
                secondaryMusclesJson = existing?.secondaryMusclesJson ?: "[]",
                defaultRestSeconds = defaultRestSeconds.coerceIn(15, 600),
                notes = notes?.trim()?.takeIf { it.isNotBlank() },
                isArchived = existing?.isArchived ?: false,
                source = existing?.source ?: ExerciseSource.LOCAL
            )
            dao.upsertExerciseTemplate(entity)

            var renamedSetsCount = 0
            var updatedRoutinesCount = 0
            if (existing != null && existing.title != cleanTitle) {
                renamedSetsCount = dao.renameExerciseInWorkoutSets(
                    templateId = entity.id,
                    oldTitle = existing.title,
                    newTitle = cleanTitle
                )
                updatedRoutinesCount = rewriteRoutinesForExerciseChange(
                    matchTemplateId = entity.id,
                    matchOldTitle = existing.title,
                    newTemplateId = entity.id,
                    newTitle = cleanTitle
                )
            }

            val updatedSetsCount = if (applyToPastSets) {
                dao.updateSetVolumeRuleForExercise(
                    templateId = entity.id,
                    exerciseTitle = cleanTitle,
                    loadBasis = entity.loadBasis,
                    bodyweightFactor = entity.bodyweightFactor
                )
            } else {
                0
            }
            SaveExerciseResult(
                template = entity,
                updatedSetsVolumeCount = updatedSetsCount,
                renamedSetsCount = renamedSetsCount,
                updatedRoutinesCount = updatedRoutinesCount
            )
        }
    }

    /**
     * Merges [sourceId] into [targetId], migrating 100% of past workout sets (without altering
     * historical set volume rules) and updating all routines to point to [targetId], then removes
     * the redundant [sourceId] template.
     */
    suspend fun mergeExercises(
        sourceId: String,
        targetId: String
    ): Result<MergeExerciseResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceId != targetId) { "Choose a different exercise to merge into." }
            val source = dao.getExerciseTemplateById(sourceId) ?: error("Source exercise not found.")
            var target = dao.getExerciseTemplateById(targetId) ?: error("Target exercise not found.")

            val migratedSets = dao.reassignWorkoutSetsToTemplate(
                fromTemplateId = source.id,
                fromTitle = source.title,
                toTemplateId = target.id,
                toTitle = target.title
            )
            val updatedRoutines = rewriteRoutinesForExerciseChange(
                matchTemplateId = source.id,
                matchOldTitle = source.title,
                newTemplateId = target.id,
                newTitle = target.title
            )

            // Preserve setup notes from source if target didn't have any
            if (target.notes.isNullOrBlank() && !source.notes.isNullOrBlank()) {
                target = target.copy(notes = source.notes)
                dao.upsertExerciseTemplate(target)
            }

            // Unarchive target if it was archived so the merged history stays visible
            if (target.isArchived) {
                target = target.copy(isArchived = false)
                dao.upsertExerciseTemplate(target)
            }

            dao.deleteExerciseTemplate(source.id)

            MergeExerciseResult(
                targetTemplate = target,
                sourceTitle = source.title,
                migratedSetsCount = migratedSets,
                updatedRoutinesCount = updatedRoutines
            )
        }
    }

    /**
     * Cleans legacy "- Tonal" / "(Tonal)" markers from all active Tonal exercises and cascades
     * the cleaned titles across past workout sets and saved routines.
     */
    suspend fun cleanLegacyTonalTitles(): Result<CleanTonalTitlesResult> = withContext(Dispatchers.IO) {
        runCatching {
            val candidates = dao.getAllExerciseTemplates()
                .filter { ExerciseCatalogClassifier.hasLegacyTonalSuffix(it) }
            if (candidates.isEmpty()) {
                return@runCatching CleanTonalTitlesResult(0, 0, 0)
            }

            var renamedCount = 0
            var totalSets = 0
            var totalRoutines = 0
            for (tpl in candidates) {
                val cleanTitle = ExerciseCatalogClassifier.cleanLegacyTonalTitle(tpl.title)
                if (cleanTitle == tpl.title.trim()) continue
                dao.upsertExerciseTemplate(tpl.copy(title = cleanTitle))
                totalSets += dao.renameExerciseInWorkoutSets(
                    templateId = tpl.id,
                    oldTitle = tpl.title,
                    newTitle = cleanTitle
                )
                totalRoutines += rewriteRoutinesForExerciseChange(
                    matchTemplateId = tpl.id,
                    matchOldTitle = tpl.title,
                    newTemplateId = tpl.id,
                    newTitle = cleanTitle
                )
                renamedCount++
            }
            CleanTonalTitlesResult(
                renamedExercisesCount = renamedCount,
                updatedSetsCount = totalSets,
                updatedRoutinesCount = totalRoutines
            )
        }
    }

    private suspend fun rewriteRoutinesForExerciseChange(
        matchTemplateId: String,
        matchOldTitle: String?,
        newTemplateId: String,
        newTitle: String
    ): Int {
        val routines = dao.getAllRoutines()
        var updatedCount = 0
        for (routine in routines) {
            val (newJson, changed) = ExerciseCatalogClassifier.rewriteRoutineExercisesJson(
                exercisesJson = routine.exercisesJson,
                matchTemplateId = matchTemplateId,
                matchOldTitle = matchOldTitle,
                newTemplateId = newTemplateId,
                newTitle = newTitle
            )
            if (changed) {
                dao.upsertRoutine(routine.copy(exercisesJson = newJson))
                updatedCount++
            }
        }
        return updatedCount
    }

    suspend fun recalculatePastSetsForExercise(templateId: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val template = dao.getExerciseTemplateById(templateId)
                ?: error("Exercise not found.")
            dao.updateSetVolumeRuleForExercise(
                templateId = template.id,
                exerciseTitle = template.title,
                loadBasis = template.loadBasis,
                bodyweightFactor = template.bodyweightFactor
            )
        }
    }

    suspend fun cloneExerciseForEquipment(
        sourceId: String,
        newEquipment: ExerciseEquipment,
        newTonalAttachment: TonalAttachment?,
        newVariantTag: String?,
        newLoadBasis: LoadBasis?,
        newTitle: String? = null
    ): Result<ExerciseTemplateEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val source = dao.getExerciseTemplateById(sourceId)
                ?: error("Source exercise not found.")
            val cloned = ExerciseCatalogClassifier.cloneForEquipment(
                source = source,
                newEquipment = newEquipment,
                newTonalAttachment = newTonalAttachment,
                newVariantTag = newVariantTag,
                newLoadBasis = newLoadBasis,
                newTitle = newTitle
            )
            dao.upsertExerciseTemplate(cloned)
            cloned
        }
    }

    suspend fun setArchived(id: String, archived: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { dao.setExerciseTemplateArchived(id, archived) }
    }

    suspend fun logBodyweight(
        weightLb: Double,
        dateIso: String = LocalDate.now().toString()
    ): Result<BodyMeasurementEntity> = withContext(Dispatchers.IO) {
        runCatching {
            require(weightLb in 40.0..700.0) { "Enter a valid bodyweight in lb (40–700)." }
            val cleanDate = runCatching { LocalDate.parse(dateIso.trim()).toString() }
                .getOrElse { throw IllegalArgumentException("Date must be YYYY-MM-DD.") }
            val entity = BodyMeasurementEntity(
                date = cleanDate,
                weightKg = weightLb * TrainingConfig.KG_PER_LB,
                weightLb = weightLb,
                source = ExerciseSource.LOCAL
            )
            dao.upsertBodyMeasurement(entity)
            entity
        }
    }

    suspend fun deleteBodyweight(dateIso: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { dao.deleteBodyMeasurement(dateIso) }
    }

    companion object {
        const val SEED_ASSET_FILE = "seed_exercises.json"
        const val CURRENT_SEED_VERSION = 3

        /**
         * Filters out unused seeded Tonal exercises when [showTonalPack] is disabled.
         * Never hides custom/imported Tonal exercises or any exercise with logged history.
         */
        fun filterVisibleTemplates(
            templates: List<ExerciseTemplateEntity>,
            showTonalPack: Boolean,
            usedTemplateIds: Set<String> = emptySet()
        ): List<ExerciseTemplateEntity> {
            if (showTonalPack) return templates
            return templates.filterNot { tpl ->
                tpl.source == ExerciseSource.SEED &&
                    tpl.equipment.equals(ExerciseEquipment.TONAL.key, ignoreCase = true) &&
                    tpl.id !in usedTemplateIds
            }
        }
    }
}
