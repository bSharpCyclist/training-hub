package com.traininghub.app.data.repository

import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.MuscleGroup
import com.traininghub.app.domain.model.SeedExerciseDto
import com.traininghub.app.domain.model.TonalAttachment
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Pure-Kotlin exercise classifier, de-duplicator, and equipment-cloning helper.
 * Preserves legacy template IDs so all historical Hevy workouts remain linked.
 */
object ExerciseCatalogClassifier {

    private val json = Json { ignoreUnknownKeys = true }

    private val UNILATERAL_HINTS = listOf(
        "single arm", "single-arm", "one arm", "one-arm", "1-arm", "1 arm",
        "single leg", "single-leg", "one leg", "one-leg", "1-leg",
        "unilateral", "bulgarian", "split squat", "suitcase", "pallof",
        "woodchop", "rotational chop", "rotational lift", "concentration curl", "kickback",
        "meadows row", "meadow row", "kroc row", "cossack"
    )

    fun isUnilateralTitle(title: String): Boolean {
        val lower = title.lowercase()
        return UNILATERAL_HINTS.any { lower.contains(it) }
    }

    private val FULL_BW_HINTS = listOf(
        "pull up", "pull-up", "pullup", "chin up", "chin-up", "chinup",
        "dip", "muscle up", "muscle-up", "pistol squat", "nordic"
    )

    private val PUSHUP_BW_HINTS = listOf(
        "push up", "push-up", "pushup", "pike push"
    )

    private val INVERTED_ROW_HINTS = listOf(
        "inverted row", "australian pull", "ring row", "trx row"
    )

    private val ZERO_BW_CORE_HINTS = listOf(
        "crunch", "sit up", "sit-up", "leg raise", "knee raise", "oblique",
        "hip raise", "toes to bar", "ab wheel", "dead bug", "bird dog",
        "mountain climber", "bicycle", "flutter kick", "v-up", "v up",
        "russian twist", "plank", "hollow", "windshield", "dragon flag",
        "jackknife", "toe touch", "back extension", "hyperextension", "superman"
    )

    /**
     * Infers v6 structured equipment, Tonal attachment, loadBasis, bodyweightFactor,
     * implement weight, and default rest timer for an imported Hevy exercise template.
     * Never alters the template's `id` or `title`.
     */
    fun classifyLegacyTemplate(template: ExerciseTemplateEntity): ExerciseTemplateEntity {
        val lowerTitle = template.title.lowercase()
        val lowerType = template.type.lowercase()
        val isTonal = lowerTitle.contains("tonal") || template.equipment.equals("TONAL", ignoreCase = true)
        val isTrapBar = lowerTitle.contains("trap bar") || lowerTitle.contains("hex bar")
        val isEzBar = lowerTitle.contains("ez bar") || lowerTitle.contains("ez-bar") || lowerTitle.contains("ez curl")
        val isUnilateral = UNILATERAL_HINTS.any { lowerTitle.contains(it) }

        val equipment: ExerciseEquipment = when {
            isTonal -> ExerciseEquipment.TONAL
            isTrapBar -> ExerciseEquipment.TRAP_BAR
            isEzBar -> ExerciseEquipment.EZ_BAR
            lowerTitle.contains("(dumbbell)") || lowerTitle.contains("dumbbell") -> ExerciseEquipment.DUMBBELL
            lowerTitle.contains("(kettlebell)") || lowerTitle.contains("kettlebell") -> ExerciseEquipment.KETTLEBELL
            lowerTitle.contains("(barbell)") || lowerTitle.contains("barbell") -> ExerciseEquipment.BARBELL
            lowerTitle.contains("(cable)") || lowerTitle.contains("cable") -> ExerciseEquipment.CABLE
            lowerTitle.contains("(machine)") || lowerTitle.contains("machine") -> ExerciseEquipment.MACHINE
            lowerTitle.contains("(band)") || lowerTitle.contains("resistance band") -> ExerciseEquipment.BAND
            lowerType.startsWith("bodyweight") || lowerType == "reps_only" -> ExerciseEquipment.BODYWEIGHT
            else -> ExerciseEquipment.fromRaw(template.equipment)
        }

        val tonalAttachment: TonalAttachment? = if (equipment == ExerciseEquipment.TONAL) {
            when {
                lowerTitle.contains("rope") -> TonalAttachment.ROPE
                lowerTitle.contains("smart bar") || lowerTitle.contains("bar") -> TonalAttachment.SMART_BAR
                lowerTitle.contains("ankle") -> TonalAttachment.ANKLE_STRAP
                lowerTitle.contains("handle") -> TonalAttachment.HANDLES
                isUnilateral -> TonalAttachment.HANDLES
                lowerTitle.contains("pushdown") || lowerTitle.contains("face pull") ||
                    lowerTitle.contains("tricep extension") || lowerTitle.contains("crunch") -> TonalAttachment.ROPE
                lowerTitle.contains("lat pulldown") || lowerTitle.contains("deadlift") ||
                    lowerTitle.contains("squat") || lowerTitle.contains("hip thrust") -> TonalAttachment.SMART_BAR
                else -> TonalAttachment.HANDLES
            }
        } else {
            null
        }

        val inferredBwFactor = inferBodyweightFactor(lowerTitle)
        val loadBasis: LoadBasis = when {
            lowerType == "duration" -> LoadBasis.DURATION_ONLY
            lowerType == "weight_duration" -> LoadBasis.WEIGHT_DURATION
            lowerType == "bodyweight_weighted" -> {
                if (inferredBwFactor == 0.0) LoadBasis.REPS_ONLY else LoadBasis.BODYWEIGHT_WEIGHTED
            }
            lowerType == "bodyweight_assisted" || lowerType == "bodyweight_assisted_reps" -> LoadBasis.BODYWEIGHT_ASSISTED
            lowerType == "bodyweight_reps" || lowerType == "reps_only" || equipment == ExerciseEquipment.BODYWEIGHT -> {
                when {
                    lowerTitle.contains("plank") || lowerTitle.contains("hang") || lowerTitle.contains("hold") -> {
                        if (lowerTitle.contains("raise") || lowerTitle.contains("toes")) LoadBasis.REPS_ONLY
                        else LoadBasis.DURATION_ONLY
                    }
                    inferredBwFactor == 0.0 -> LoadBasis.REPS_ONLY
                    else -> LoadBasis.BODYWEIGHT_ONLY
                }
            }
            isUnilateral -> LoadBasis.UNILATERAL_SINGLE_SIDE
            equipment == ExerciseEquipment.DUMBBELL -> {
                if (lowerTitle.contains("goblet") || lowerTitle.contains("pullover")) {
                    LoadBasis.TOTAL_LOAD
                } else {
                    LoadBasis.PER_HAND_BILATERAL
                }
            }
            equipment == ExerciseEquipment.TONAL -> when (tonalAttachment) {
                TonalAttachment.HANDLES -> LoadBasis.PER_HAND_BILATERAL
                TonalAttachment.ANKLE_STRAP -> LoadBasis.UNILATERAL_SINGLE_SIDE
                else -> LoadBasis.TOTAL_LOAD
            }
            else -> LoadBasis.TOTAL_LOAD
        }

        val bodyweightFactor: Double = when (loadBasis) {
            LoadBasis.BODYWEIGHT_ONLY,
            LoadBasis.BODYWEIGHT_WEIGHTED,
            LoadBasis.BODYWEIGHT_ASSISTED -> inferredBwFactor
            LoadBasis.REPS_ONLY,
            LoadBasis.DURATION_ONLY -> 0.0
            else -> 1.0
        }

        val implementWeightLb: Double? = when (equipment) {
            ExerciseEquipment.TRAP_BAR -> 56.0 // Rogue TB-3 Trap Bar
            ExerciseEquipment.BARBELL -> 45.0
            ExerciseEquipment.EZ_BAR -> 25.0
            else -> template.implementWeightLb
        }

        val defaultRestSec: Int = when {
            lowerTitle.contains("deadlift") || lowerTitle.contains("squat") -> 180
            equipment == ExerciseEquipment.BARBELL &&
                (lowerTitle.contains("bench") || lowerTitle.contains("overhead") || lowerTitle.contains("row")) -> 150
            loadBasis == LoadBasis.BODYWEIGHT_WEIGHTED -> 150
            MuscleGroup.fromRaw(template.primaryMuscleGroup) == MuscleGroup.ABDOMINALS -> 60
            else -> 90
        }

        return template.copy(
            equipment = equipment.key,
            primaryMuscleGroup = MuscleGroup.fromRaw(template.primaryMuscleGroup).key,
            loadBasis = loadBasis.key,
            bodyweightFactor = bodyweightFactor,
            implementWeightLb = implementWeightLb,
            tonalAttachment = tonalAttachment?.key,
            defaultRestSeconds = defaultRestSec
        )
    }

    fun inferBodyweightFactor(lowerTitle: String): Double = when {
        FULL_BW_HINTS.any { lowerTitle.contains(it) } -> 1.0
        PUSHUP_BW_HINTS.any { lowerTitle.contains(it) } -> 0.65
        INVERTED_ROW_HINTS.any { lowerTitle.contains(it) } -> 0.60
        ZERO_BW_CORE_HINTS.any { lowerTitle.contains(it) } -> 0.0
        lowerTitle.contains("lunge") || lowerTitle.contains("squat") || lowerTitle.contains("calf") -> 0.70
        else -> 0.0
    }

    fun seedDtoToEntity(dto: SeedExerciseDto): ExerciseTemplateEntity {
        val basis = LoadBasis.fromRaw(dto.loadBasis)
        val equip = ExerciseEquipment.fromRaw(dto.equipment)
        return ExerciseTemplateEntity(
            id = dto.id,
            title = dto.title.trim(),
            type = basis.toLegacyExerciseType(),
            primaryMuscleGroup = MuscleGroup.fromRaw(dto.primaryMuscleGroup).key,
            equipment = equip.key,
            isCustom = false,
            loadBasis = basis.key,
            bodyweightFactor = dto.bodyweightFactor,
            implementWeightLb = dto.implementWeightLb,
            tonalAttachment = TonalAttachment.fromRaw(dto.tonalAttachment)?.key,
            variantTag = dto.variantTag?.trim()?.takeIf { it.isNotBlank() },
            secondaryMusclesJson = json.encodeToString(dto.secondaryMuscles.map { MuscleGroup.fromRaw(it).key }),
            defaultRestSeconds = dto.defaultRestSeconds.coerceIn(15, 600),
            notes = dto.notes?.trim()?.takeIf { it.isNotBlank() },
            isArchived = false,
            source = ExerciseSource.SEED
        )
    }

    /**
     * Filters out seed items that already exist by ID or normalized (baseTitle + equipment + tonalAttachment)
     * so users who already imported Hevy templates don't get noisy duplicates.
     */
    fun filterNonDuplicateSeeds(
        existing: List<ExerciseTemplateEntity>,
        seeds: List<ExerciseTemplateEntity>
    ): List<ExerciseTemplateEntity> {
        val existingIds = existing.map { it.id }.toSet()
        val existingSignatures = existing.map { identitySignature(it) }.toSet()
        return seeds.filter { seed ->
            seed.id !in existingIds && identitySignature(seed) !in existingSignatures
        }
    }

    fun identitySignature(template: ExerciseTemplateEntity): String {
        val baseTitle = stripEquipmentNoise(template.title)
        val equip = ExerciseEquipment.fromRaw(template.equipment).key
        val att = TonalAttachment.fromRaw(template.tonalAttachment)?.key.orEmpty()
        val bwKind = when (LoadBasis.fromRaw(template.loadBasis)) {
            LoadBasis.BODYWEIGHT_WEIGHTED -> "weighted"
            LoadBasis.BODYWEIGHT_ASSISTED -> "assisted"
            LoadBasis.BODYWEIGHT_ONLY -> "bw"
            else -> ""
        }
        return "$baseTitle|$equip|$att|$bwKind"
    }

    fun stripEquipmentNoise(title: String): String {
        return title.lowercase()
            .replace(Regex("\\s*-\\s*tonal.*$"), "")
            .replace(Regex("\\((barbell|dumbbell|kettlebell|cable|machine|trap bar|ez bar|ez-bar|bodyweight|band|tonal|weighted|assisted)\\)"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }

    /**
     * Creates a clean sibling template cloned for a different equipment / Tonal attachment
     * with its own unique ID so weights, history, and PRs stay completely isolated.
     */
    fun cloneForEquipment(
        source: ExerciseTemplateEntity,
        newEquipment: ExerciseEquipment,
        newTonalAttachment: TonalAttachment? = null,
        newVariantTag: String? = null,
        newLoadBasis: LoadBasis? = null,
        newTitle: String? = null
    ): ExerciseTemplateEntity {
        val cleanTitle = newTitle?.trim()?.takeIf { it.isNotBlank() }
            ?: cleanDisplayTitleForClone(source.title)
        val isUnilateral = LoadBasis.fromRaw(source.loadBasis) == LoadBasis.UNILATERAL_SINGLE_SIDE ||
            UNILATERAL_HINTS.any { cleanTitle.lowercase().contains(it) }
        val resolvedAttachment = if (newEquipment == ExerciseEquipment.TONAL) {
            newTonalAttachment ?: TonalAttachment.HANDLES
        } else {
            null
        }
        val resolvedBasis = newLoadBasis ?: LoadBasis.defaultFor(
            equipment = newEquipment,
            tonalAttachment = resolvedAttachment,
            isUnilateral = isUnilateral
        )
        val resolvedImplement = when (newEquipment) {
            ExerciseEquipment.TRAP_BAR -> 56.0
            ExerciseEquipment.BARBELL -> 45.0
            ExerciseEquipment.EZ_BAR -> 25.0
            else -> null
        }
        val resolvedBwFactor = when (resolvedBasis) {
            LoadBasis.BODYWEIGHT_ONLY,
            LoadBasis.BODYWEIGHT_WEIGHTED,
            LoadBasis.BODYWEIGHT_ASSISTED -> inferBodyweightFactor(cleanTitle.lowercase())
            else -> 1.0
        }

        return ExerciseTemplateEntity(
            id = "local_ex_${UUID.randomUUID()}",
            title = cleanTitle,
            type = resolvedBasis.toLegacyExerciseType(),
            primaryMuscleGroup = source.primaryMuscleGroup,
            equipment = newEquipment.key,
            isCustom = true,
            loadBasis = resolvedBasis.key,
            bodyweightFactor = resolvedBwFactor,
            implementWeightLb = resolvedImplement,
            tonalAttachment = resolvedAttachment?.key,
            variantTag = newVariantTag?.trim()?.takeIf { it.isNotBlank() },
            secondaryMusclesJson = source.secondaryMusclesJson,
            defaultRestSeconds = source.defaultRestSeconds,
            notes = null,
            isArchived = false,
            source = ExerciseSource.LOCAL
        )
    }

    fun cleanDisplayTitleForClone(rawTitle: String): String {
        return rawTitle
            .replace(Regex("\\s*-\\s*Tonal.*$", RegexOption.IGNORE_CASE), "")
            .replace(
                Regex("\\s*\\((Barbell|Dumbbell|Kettlebell|Cable|Machine|Trap bar|EZ Bar|EZ-Bar|Bodyweight|Band|Tonal)\\)", RegexOption.IGNORE_CASE),
                ""
            )
            .trim()
            .ifBlank { rawTitle.trim() }
    }

    /**
     * Strips redundant legacy "Tonal" markers from a Tonal exercise title (e.g.
     * "Bench Press - Tonal", "Bicep Curl (Tonal)", "Tonal Lat Pulldown") now that
     * Tonal is tracked as a structured equipment badge. Never returns blank.
     */
    fun cleanLegacyTonalTitle(rawTitle: String): String {
        val cleaned = rawTitle.trim()
            .replace(Regex("\\s*[-–—]\\s*tonal\\b.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*\\(\\s*tonal\\s*\\)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^tonal\\s*[-–—:]?\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+tonal$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return cleaned.ifBlank { rawTitle.trim() }
    }

    fun hasLegacyTonalSuffix(template: ExerciseTemplateEntity): Boolean {
        if (template.isArchived) return false
        if (ExerciseEquipment.fromRaw(template.equipment) != ExerciseEquipment.TONAL) return false
        val cleaned = cleanLegacyTonalTitle(template.title)
        return cleaned != template.title.trim()
    }

    /**
     * Rewrites all references to [matchTemplateId] inside a routine's stored exercises JSON
     * to [newTemplateId] and [newTitle], preserving sets, rep ranges, notes, rest timers, and supersets.
     */
    fun rewriteRoutineExercisesJson(
        exercisesJson: String,
        matchTemplateId: String,
        matchOldTitle: String?,
        newTemplateId: String,
        newTitle: String
    ): Pair<String, Boolean> {
        val list = runCatching {
            json.decodeFromString<List<com.traininghub.app.data.remote.hevy.HevyRoutineExerciseDto>>(exercisesJson)
        }.getOrNull() ?: return exercisesJson to false

        var changed = false
        val updated = list.map { ex ->
            val matchesById = ex.exerciseTemplateId == matchTemplateId
            val matchesByBlankIdTitle = ex.exerciseTemplateId.isBlank() &&
                !matchOldTitle.isNullOrBlank() &&
                ex.title.equals(matchOldTitle, ignoreCase = true)
            if (matchesById || matchesByBlankIdTitle) {
                if (ex.exerciseTemplateId != newTemplateId || ex.title != newTitle) {
                    changed = true
                    ex.copy(exerciseTemplateId = newTemplateId, title = newTitle)
                } else {
                    ex
                }
            } else {
                ex
            }
        }
        if (!changed) return exercisesJson to false
        return json.encodeToString(updated) to true
    }

    /**
     * Infers a reasonable primary muscle group from an exercise title when backfilling
     * missing templates from historical `workout_sets` (which do not store muscle group).
     */
    fun inferPrimaryMuscleGroup(lowerTitle: String): MuscleGroup = when {
        lowerTitle.contains("bulgarian") || lowerTitle.contains("split squat") ||
            lowerTitle.contains("squat") || lowerTitle.contains("lunge") ||
            lowerTitle.contains("leg press") || lowerTitle.contains("leg extension") ||
            lowerTitle.contains("step up") || lowerTitle.contains("step-up") -> MuscleGroup.QUADRICEPS
        lowerTitle.contains("rdl") || lowerTitle.contains("romanian") ||
            lowerTitle.contains("leg curl") || lowerTitle.contains("hamstring") ||
            lowerTitle.contains("nordic") || lowerTitle.contains("deadlift") -> MuscleGroup.HAMSTRINGS
        lowerTitle.contains("hip thrust") || lowerTitle.contains("glute") ||
            lowerTitle.contains("kickback") && lowerTitle.contains("leg") -> MuscleGroup.GLUTES
        lowerTitle.contains("calf") || lowerTitle.contains("calves") -> MuscleGroup.CALVES
        lowerTitle.contains("bench") || lowerTitle.contains("chest") ||
            lowerTitle.contains("fly") || lowerTitle.contains("push up") ||
            lowerTitle.contains("push-up") || lowerTitle.contains("pushup") ||
            lowerTitle.contains("pec") -> MuscleGroup.CHEST
        lowerTitle.contains("pull up") || lowerTitle.contains("pull-up") ||
            lowerTitle.contains("pullup") || lowerTitle.contains("chin up") ||
            lowerTitle.contains("chin-up") || lowerTitle.contains("pulldown") ||
            lowerTitle.contains("lat ") || lowerTitle.contains("pullover") -> MuscleGroup.LATS
        lowerTitle.contains("row") || lowerTitle.contains("face pull") ||
            lowerTitle.contains("reverse fly") || lowerTitle.contains("shrug") -> MuscleGroup.UPPER_BACK
        lowerTitle.contains("back extension") || lowerTitle.contains("hyperextension") ||
            lowerTitle.contains("good morning") -> MuscleGroup.LOWER_BACK
        lowerTitle.contains("bicep") || lowerTitle.contains("hammer curl") ||
            lowerTitle.contains("preacher") || lowerTitle.contains("concentration curl") ||
            lowerTitle.contains("curl") -> MuscleGroup.BICEPS
        lowerTitle.contains("tricep") || lowerTitle.contains("pushdown") ||
            lowerTitle.contains("skullcrusher") || lowerTitle.contains("skull crusher") ||
            lowerTitle.contains("dip") -> MuscleGroup.TRICEPS
        lowerTitle.contains("overhead") || lowerTitle.contains("shoulder") ||
            lowerTitle.contains("lateral raise") || lowerTitle.contains("front raise") ||
            lowerTitle.contains("arnold") || lowerTitle.contains("landmine press") ||
            lowerTitle.contains("military press") || lowerTitle.contains("press") -> MuscleGroup.SHOULDERS
        lowerTitle.contains("crunch") || lowerTitle.contains("plank") ||
            lowerTitle.contains("ab ") || lowerTitle.contains("abs") ||
            lowerTitle.contains("oblique") || lowerTitle.contains("leg raise") ||
            lowerTitle.contains("knee raise") || lowerTitle.contains("pallof") ||
            lowerTitle.contains("woodchop") || lowerTitle.contains("russian twist") ||
            lowerTitle.contains("dead bug") -> MuscleGroup.ABDOMINALS
        lowerTitle.contains("wrist") || lowerTitle.contains("forearm") ||
            lowerTitle.contains("farmer") -> MuscleGroup.FOREARMS
        else -> MuscleGroup.OTHER
    }

    /**
     * Synthesizes properly classified [ExerciseTemplateEntity] rows for any `exerciseTemplateId`
     * referenced in [allSets] that is missing from [existingTemplates] (for example, a custom
     * exercise created in Hevy after initial template sync). Preserves the exact template ID so
     * all past sets, PRs, and history link immediately.
     */
    fun backfillMissingTemplatesFromSets(
        existingTemplates: List<ExerciseTemplateEntity>,
        allSets: List<com.traininghub.app.data.local.WorkoutSetEntity>
    ): List<ExerciseTemplateEntity> {
        val existingIds = existingTemplates.map { it.id }.toSet()
        val missingById = linkedMapOf<String, com.traininghub.app.data.local.WorkoutSetEntity>()
        for (set in allSets) {
            val tid = set.exerciseTemplateId?.trim().orEmpty()
            if (tid.isBlank() || tid in existingIds || tid in missingById) continue
            if (set.exerciseTitle.isBlank()) continue
            missingById[tid] = set
        }
        return missingById.map { (tid, sampleSet) ->
            val rawTitle = sampleSet.exerciseTitle.trim()
            val inferredMuscle = inferPrimaryMuscleGroup(rawTitle.lowercase())
            val rawType = sampleSet.exerciseType?.takeIf { it.isNotBlank() } ?: "weight_reps"
            classifyLegacyTemplate(
                ExerciseTemplateEntity(
                    id = tid,
                    title = rawTitle,
                    type = rawType,
                    primaryMuscleGroup = inferredMuscle.key,
                    equipment = ExerciseEquipment.OTHER.key,
                    isCustom = true,
                    source = if (tid.startsWith("local_")) ExerciseSource.LOCAL else ExerciseSource.HEVY
                )
            )
        }
    }
}
