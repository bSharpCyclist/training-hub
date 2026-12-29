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
        } else if (prevSeedVer < 2) {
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

        // 2. Seed curated starter exercises (always idempotent; skips IDs & normalized duplicates)
        val refreshedExisting = dao.getAllExerciseTemplates()
        val seedDtos = loadSeedExercises()
        val seedEntities = seedDtos.map { ExerciseCatalogClassifier.seedDtoToEntity(it) }
        val toInsert = ExerciseCatalogClassifier.filterNonDuplicateSeeds(refreshedExisting, seedEntities)
        if (toInsert.isNotEmpty()) {
            dao.upsertExerciseTemplates(toInsert)
            changes += toInsert.size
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
    ): Result<Pair<ExerciseTemplateEntity, Int>> = withContext(Dispatchers.IO) {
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
            val updatedSetsCount = if (applyToPastSets) {
                dao.updateSetVolumeRuleForExercise(
                    templateId = entity.id,
                    exerciseTitle = existing?.title ?: entity.title,
                    loadBasis = entity.loadBasis,
                    bodyweightFactor = entity.bodyweightFactor
                )
            } else {
                0
            }
            entity to updatedSetsCount
        }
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
        const val CURRENT_SEED_VERSION = 2
    }
}
