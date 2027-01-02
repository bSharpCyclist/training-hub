package com.traininghub.app.domain.model

import com.traininghub.app.data.local.ExerciseTemplateEntity
import kotlinx.serialization.Serializable

object ExerciseSource {
    const val HEVY = "HEVY"
    const val SEED = "SEED"
    const val LOCAL = "LOCAL"
}

enum class ExerciseEquipment(val key: String, val displayLabel: String, val filterGroup: String) {
    TONAL("TONAL", "Tonal", "Tonal"),
    BARBELL("BARBELL", "Barbell", "Free Weight"),
    TRAP_BAR("TRAP_BAR", "Trap Bar", "Free Weight"),
    EZ_BAR("EZ_BAR", "EZ-Bar", "Free Weight"),
    DUMBBELL("DUMBBELL", "Dumbbell", "Free Weight"),
    KETTLEBELL("KETTLEBELL", "Kettlebell", "Free Weight"),
    BODYWEIGHT("BODYWEIGHT", "Bodyweight", "Bodyweight"),
    CABLE("CABLE", "Cable", "Cable / Machine"),
    MACHINE("MACHINE", "Machine", "Cable / Machine"),
    BAND("BAND", "Band", "Other"),
    OTHER("OTHER", "Other", "Other");

    companion object {
        fun fromRaw(raw: String?): ExerciseEquipment {
            val clean = raw?.trim()?.uppercase()?.replace('-', '_')?.replace(' ', '_') ?: return OTHER
            return when (clean) {
                "TONAL" -> TONAL
                "BARBELL" -> BARBELL
                "TRAP_BAR", "TRAPBAR", "HEX_BAR" -> TRAP_BAR
                "EZ_BAR", "EZBAR", "EZ_CURL_BAR" -> EZ_BAR
                "DUMBBELL", "DUMBBELLS" -> DUMBBELL
                "KETTLEBELL", "KETTLEBELLS" -> KETTLEBELL
                "BODYWEIGHT", "NONE", "BODY_WEIGHT" -> BODYWEIGHT
                "CABLE", "CABLES" -> CABLE
                "MACHINE", "SMITH_MACHINE" -> MACHINE
                "BAND", "RESISTANCE_BAND", "BANDS" -> BAND
                else -> entries.find { it.key == clean } ?: OTHER
            }
        }
    }
}

enum class TonalAttachment(val key: String, val displayLabel: String) {
    HANDLES("HANDLES", "Handles"),
    SMART_BAR("SMART_BAR", "Smart Bar"),
    ROPE("ROPE", "Rope"),
    ANKLE_STRAP("ANKLE_STRAP", "Ankle Strap"),
    NONE("NONE", "None");

    companion object {
        fun fromRaw(raw: String?): TonalAttachment? {
            if (raw.isNullOrBlank()) return null
            val clean = raw.trim().uppercase().replace('-', '_').replace(' ', '_')
            return entries.find { it.key == clean }
        }
    }
}

enum class LoadBasis(
    val key: String,
    val displayLabel: String,
    val inputHint: String,
    val volumeFormulaDescription: String
) {
    TOTAL_LOAD(
        key = "TOTAL_LOAD",
        displayLabel = "Total Load",
        inputHint = "total lb",
        volumeFormulaDescription = "weight × reps"
    ),
    PER_HAND_BILATERAL(
        key = "PER_HAND_BILATERAL",
        displayLabel = "Per Hand / Arm (×2)",
        inputHint = "lb / hand (×2)",
        volumeFormulaDescription = "(weight × 2) × reps"
    ),
    UNILATERAL_SINGLE_SIDE(
        key = "UNILATERAL_SINGLE_SIDE",
        displayLabel = "Single Side (L/R sets)",
        inputHint = "lb (L/R set)",
        volumeFormulaDescription = "weight × reps per side set"
    ),
    BODYWEIGHT_ONLY(
        key = "BODYWEIGHT_ONLY",
        displayLabel = "Bodyweight",
        inputHint = "BW",
        volumeFormulaDescription = "(BW × factor) × reps"
    ),
    BODYWEIGHT_WEIGHTED(
        key = "BODYWEIGHT_WEIGHTED",
        displayLabel = "Weighted Bodyweight",
        inputHint = "BW + lb",
        volumeFormulaDescription = "(BW × factor + added) × reps"
    ),
    BODYWEIGHT_ASSISTED(
        key = "BODYWEIGHT_ASSISTED",
        displayLabel = "Assisted Bodyweight",
        inputHint = "BW - lb",
        volumeFormulaDescription = "max(0, BW × factor - assist) × reps"
    ),
    DURATION_ONLY(
        key = "DURATION_ONLY",
        displayLabel = "Timed / Duration",
        inputHint = "seconds",
        volumeFormulaDescription = "0 lb — tracked by duration"
    ),
    WEIGHT_DURATION(
        key = "WEIGHT_DURATION",
        displayLabel = "Weighted Duration / Carry",
        inputHint = "lb × sec",
        volumeFormulaDescription = "0 lb — tracked by load × duration"
    ),
    REPS_ONLY(
        key = "REPS_ONLY",
        displayLabel = "Reps Only (No Volume)",
        inputHint = "reps",
        volumeFormulaDescription = "0 lb — excluded from volume"
    ),
    LEGACY_HEVY(
        key = "LEGACY_HEVY",
        displayLabel = "Legacy Hevy",
        inputHint = "total lb",
        volumeFormulaDescription = "original Hevy formula"
    );

    fun toLegacyExerciseType(): String = when (this) {
        TOTAL_LOAD, PER_HAND_BILATERAL, UNILATERAL_SINGLE_SIDE, LEGACY_HEVY -> "weight_reps"
        BODYWEIGHT_ONLY -> "bodyweight_reps"
        BODYWEIGHT_WEIGHTED -> "bodyweight_weighted"
        BODYWEIGHT_ASSISTED -> "bodyweight_assisted"
        DURATION_ONLY -> "duration"
        WEIGHT_DURATION -> "weight_duration"
        REPS_ONLY -> "reps_only"
    }

    fun countsTowardVolume(): Boolean = when (this) {
        REPS_ONLY, DURATION_ONLY, WEIGHT_DURATION -> false
        else -> true
    }

    companion object {
        val selectableValues: List<LoadBasis> = listOf(
            TOTAL_LOAD,
            PER_HAND_BILATERAL,
            UNILATERAL_SINGLE_SIDE,
            BODYWEIGHT_ONLY,
            BODYWEIGHT_WEIGHTED,
            BODYWEIGHT_ASSISTED,
            REPS_ONLY,
            DURATION_ONLY,
            WEIGHT_DURATION
        )

        fun fromRaw(raw: String?): LoadBasis {
            val clean = raw?.trim()?.uppercase() ?: return TOTAL_LOAD
            return entries.find { it.key == clean } ?: TOTAL_LOAD
        }

        fun defaultFor(
            equipment: ExerciseEquipment,
            tonalAttachment: TonalAttachment? = null,
            isUnilateral: Boolean = false
        ): LoadBasis {
            if (isUnilateral) return UNILATERAL_SINGLE_SIDE
            return when (equipment) {
                ExerciseEquipment.DUMBBELL -> PER_HAND_BILATERAL
                ExerciseEquipment.TONAL -> when (tonalAttachment) {
                    TonalAttachment.HANDLES -> PER_HAND_BILATERAL
                    TonalAttachment.ANKLE_STRAP -> UNILATERAL_SINGLE_SIDE
                    else -> TOTAL_LOAD
                }
                ExerciseEquipment.BODYWEIGHT -> BODYWEIGHT_ONLY
                else -> TOTAL_LOAD
            }
        }
    }
}

enum class MuscleGroup(val key: String, val displayLabel: String) {
    CHEST("chest", "Chest"),
    UPPER_BACK("upper_back", "Upper Back"),
    LATS("lats", "Lats"),
    LOWER_BACK("lower_back", "Lower Back"),
    SHOULDERS("shoulders", "Shoulders"),
    BICEPS("biceps", "Biceps"),
    TRICEPS("triceps", "Triceps"),
    FOREARMS("forearms", "Forearms"),
    QUADRICEPS("quadriceps", "Quads"),
    HAMSTRINGS("hamstrings", "Hamstrings"),
    GLUTES("glutes", "Glutes"),
    CALVES("calves", "Calves"),
    ABDOMINALS("abdominals", "Abs / Core"),
    OBLIQUES("obliques", "Obliques"),
    FULL_BODY("full_body", "Full Body"),
    CARDIO("cardio", "Cardio"),
    OTHER("other", "Other");

    companion object {
        fun fromRaw(raw: String?): MuscleGroup {
            val clean = raw?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_') ?: return OTHER
            return when (clean) {
                "chest", "pectorals" -> CHEST
                "upper_back", "traps", "rhomboids", "back" -> UPPER_BACK
                "lats", "latissimus_dorsi" -> LATS
                "lower_back" -> LOWER_BACK
                "shoulders", "delts", "deltoids" -> SHOULDERS
                "biceps" -> BICEPS
                "triceps" -> TRICEPS
                "forearms" -> FOREARMS
                "quadriceps", "quads" -> QUADRICEPS
                "hamstrings" -> HAMSTRINGS
                "glutes", "abductors", "adductors" -> GLUTES
                "calves" -> CALVES
                "abdominals", "abs", "core" -> ABDOMINALS
                "obliques" -> OBLIQUES
                "full_body" -> FULL_BODY
                "cardio" -> CARDIO
                else -> entries.find { it.key == clean } ?: OTHER
            }
        }
    }
}

fun ExerciseTemplateEntity.equipmentEnum(): ExerciseEquipment =
    ExerciseEquipment.fromRaw(equipment)

fun ExerciseTemplateEntity.tonalAttachmentEnum(): TonalAttachment? =
    TonalAttachment.fromRaw(tonalAttachment)

fun ExerciseTemplateEntity.loadBasisEnum(): LoadBasis =
    LoadBasis.fromRaw(loadBasis)

fun ExerciseTemplateEntity.muscleEnum(): MuscleGroup =
    MuscleGroup.fromRaw(primaryMuscleGroup)

fun ExerciseTemplateEntity.equipmentBadgeLabel(): String {
    val eq = equipmentEnum()
    if (eq == ExerciseEquipment.TONAL) {
        val att = tonalAttachmentEnum()?.takeIf { it != TonalAttachment.NONE }
        return if (att != null) "Tonal · ${att.displayLabel}" else "Tonal"
    }
    return eq.displayLabel
}

/**
 * Clean, unambiguous display name for exports, Coach prompts, and summaries.
 * Avoids duplicating equipment tags when legacy Hevy titles already include them.
 */
fun ExerciseTemplateEntity.qualifiedDisplayName(): String {
    val badge = equipmentBadgeLabel()
    val variant = variantTag?.trim()?.takeIf { it.isNotBlank() }
    val alreadyHasEquip = title.contains(badge, ignoreCase = true) ||
        (equipmentEnum() == ExerciseEquipment.TONAL && title.contains("tonal", ignoreCase = true)) ||
        (equipmentEnum() == ExerciseEquipment.BARBELL && title.contains("barbell", ignoreCase = true)) ||
        (equipmentEnum() == ExerciseEquipment.DUMBBELL && title.contains("dumbbell", ignoreCase = true)) ||
        (equipmentEnum() == ExerciseEquipment.TRAP_BAR && title.contains("trap bar", ignoreCase = true))
    val base = if (alreadyHasEquip) title else "$title ($badge)"
    return if (variant != null && !base.contains(variant, ignoreCase = true)) {
        "$base · $variant"
    } else {
        base
    }
}

// --- Exercise Analytics, PRs & History Domain Models ---

enum class PrCategory(val label: String) {
    HEAVIEST_WEIGHT("Max Weight"),
    BEST_E1RM("Best e1RM"),
    BEST_SET_VOLUME("Best Set Vol"),
    BEST_SESSION_VOLUME("Best Session Vol"),
    BEST_REPS("Max Reps")
}

data class ExercisePrSummary(
    val exerciseKey: String,
    val exerciseTemplateId: String?,
    val exerciseTitle: String,
    val heaviestWeightLb: Double? = null,
    val heaviestWeightReps: Int? = null,
    val heaviestWeightDateMs: Long? = null,
    val bestE1rmLb: Int? = null,
    val bestE1rmSetLabel: String? = null,
    val bestE1rmDateMs: Long? = null,
    val bestSetVolumeLb: Long? = null,
    val bestSetVolumeLabel: String? = null,
    val bestSetVolumeDateMs: Long? = null,
    val bestSessionVolumeLb: Long? = null,
    val bestSessionVolumeDateMs: Long? = null,
    val bestReps: Int? = null,
    val bestRepsDateMs: Long? = null,
    val totalSessions: Int = 0,
    val totalWorkingSets: Int = 0,
    val lastPerformedMs: Long? = null
)

data class ExerciseHistorySetItem(
    val setIndex: Int,
    val setType: String,
    val weightLb: Double?,
    val reps: Int?,
    val rpe: Double?,
    val durationSeconds: Int?,
    val side: String?,
    val loadBasis: String,
    val volumeLb: Long
)

data class ExerciseHistorySession(
    val workoutId: String,
    val workoutTitle: String,
    val startEpochMs: Long,
    val notes: String?,
    val totalVolumeLb: Long,
    val bestE1rmLb: Int?,
    val sets: List<ExerciseHistorySetItem>,
    val isRecovery: Boolean = false
)

data class ExerciseE1rmPoint(
    val workoutId: String,
    val startEpochMs: Long,
    val e1rmLb: Int,
    val topWeightLb: Double,
    val topReps: Int
)

data class ExerciseDetailData(
    val template: ExerciseTemplateEntity,
    val prSummary: ExercisePrSummary,
    val e1rmHistory: List<ExerciseE1rmPoint>,
    val sessions: List<ExerciseHistorySession>
)

@Serializable
data class SeedExerciseDto(
    val id: String,
    val title: String,
    val primaryMuscleGroup: String,
    val secondaryMuscles: List<String> = emptyList(),
    val equipment: String,
    val tonalAttachment: String? = null,
    val variantTag: String? = null,
    val loadBasis: String,
    val bodyweightFactor: Double = 1.0,
    val implementWeightLb: Double? = null,
    val defaultRestSeconds: Int = 90,
    val notes: String? = null
)
