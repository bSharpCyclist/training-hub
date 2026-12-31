package com.traininghub.app.data.repository

import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.RoutineExerciseDraft
import com.traininghub.app.domain.model.RoutineSetDraft

data class StarterRoutineSpec(
    val id: String,
    val title: String,
    val packName: String,
    val subtitle: String,
    val notes: String,
    val exercises: List<StarterExerciseSpec>
)

data class StarterExerciseSpec(
    val preferredSeedId: String,
    val fallbackTitle: String,
    val preferredEquipment: ExerciseEquipment,
    val sets: Int,
    val reps: Int? = null,
    val durationSeconds: Int? = null,
    val includeWarmup: Boolean = false,
    val restSeconds: Int = 90
)

data class StarterRoutinePack(
    val id: String,
    val title: String,
    val description: String,
    val routines: List<StarterRoutineSpec>
)

/**
 * Curated standalone starter routines built from the general exercise catalog
 * so new users can start lifting immediately without importing from another app.
 */
object StarterRoutinesCatalog {

    val PACKS: List<StarterRoutinePack> = listOf(
        StarterRoutinePack(
            id = "full_body",
            title = "Full Body (2 Routines)",
            description = "Balanced compound strength sessions (Full Body A & B) for 2–3 days/week.",
            routines = listOf(
                StarterRoutineSpec(
                    id = "starter_fb_a",
                    title = "Full Body A",
                    packName = "Starter Routines",
                    subtitle = "Squat · Bench · Row · OHP · Core",
                    notes = "Focus on crisp form and steady progressive overload. Adjust starting weights to leave 2–3 reps in reserve.",
                    exercises = listOf(
                        StarterExerciseSpec("seed_bb_back_squat", "Back Squat", ExerciseEquipment.BARBELL, sets = 3, reps = 6, includeWarmup = true, restSeconds = 180),
                        StarterExerciseSpec("seed_bb_bench_press", "Bench Press", ExerciseEquipment.BARBELL, sets = 3, reps = 8, includeWarmup = true, restSeconds = 150),
                        StarterExerciseSpec("seed_bb_bent_row", "Bent-Over Row", ExerciseEquipment.BARBELL, sets = 3, reps = 8, restSeconds = 120),
                        StarterExerciseSpec("seed_db_lateral_raise", "Lateral Raise", ExerciseEquipment.DUMBBELL, sets = 3, reps = 12, restSeconds = 75),
                        StarterExerciseSpec("seed_bw_plank", "Plank", ExerciseEquipment.BODYWEIGHT, sets = 3, durationSeconds = 45, restSeconds = 60)
                    )
                ),
                StarterRoutineSpec(
                    id = "starter_fb_b",
                    title = "Full Body B",
                    packName = "Starter Routines",
                    subtitle = "RDL · OHP · Lat Pulldown · Split Squat · Arms",
                    notes = "Alternate with Full Body A across the week.",
                    exercises = listOf(
                        StarterExerciseSpec("seed_bb_rdl", "Romanian Deadlift", ExerciseEquipment.BARBELL, sets = 3, reps = 8, includeWarmup = true, restSeconds = 150),
                        StarterExerciseSpec("seed_bb_ohp", "Overhead Press", ExerciseEquipment.BARBELL, sets = 3, reps = 6, includeWarmup = true, restSeconds = 150),
                        StarterExerciseSpec("seed_cable_lat_pulldown", "Lat Pulldown", ExerciseEquipment.CABLE, sets = 3, reps = 10, restSeconds = 90),
                        StarterExerciseSpec("seed_db_bulgarian_split_squat", "Bulgarian Split Squat", ExerciseEquipment.DUMBBELL, sets = 3, reps = 10, restSeconds = 90),
                        StarterExerciseSpec("seed_db_bicep_curl", "Bicep Curl", ExerciseEquipment.DUMBBELL, sets = 2, reps = 12, restSeconds = 60),
                        StarterExerciseSpec("seed_cable_tricep_pushdown", "Tricep Pushdown", ExerciseEquipment.CABLE, sets = 2, reps = 12, restSeconds = 60)
                    )
                )
            )
        ),
        StarterRoutinePack(
            id = "upper_lower",
            title = "Upper / Lower (2 Routines)",
            description = "Classic 4-day split alternating Upper Body and Lower Body strength work.",
            routines = listOf(
                StarterRoutineSpec(
                    id = "starter_upper",
                    title = "Upper Body Strength",
                    packName = "Starter Routines",
                    subtitle = "Bench · Row · Incline DB · Pulldown · Shoulders & Arms",
                    notes = "Run 2×/week paired with Lower Body Strength.",
                    exercises = listOf(
                        StarterExerciseSpec("seed_bb_bench_press", "Bench Press", ExerciseEquipment.BARBELL, sets = 3, reps = 6, includeWarmup = true, restSeconds = 150),
                        StarterExerciseSpec("seed_cable_seated_row", "Seated Cable Row", ExerciseEquipment.CABLE, sets = 3, reps = 10, restSeconds = 90),
                        StarterExerciseSpec("seed_db_incline_press", "Incline Bench Press", ExerciseEquipment.DUMBBELL, sets = 3, reps = 10, restSeconds = 120),
                        StarterExerciseSpec("seed_cable_lat_pulldown", "Lat Pulldown", ExerciseEquipment.CABLE, sets = 3, reps = 10, restSeconds = 90),
                        StarterExerciseSpec("seed_cable_face_pull", "Face Pull", ExerciseEquipment.CABLE, sets = 3, reps = 15, restSeconds = 75),
                        StarterExerciseSpec("seed_db_bicep_curl", "Bicep Curl", ExerciseEquipment.DUMBBELL, sets = 3, reps = 10, restSeconds = 60),
                        StarterExerciseSpec("seed_cable_tricep_pushdown", "Tricep Pushdown", ExerciseEquipment.CABLE, sets = 3, reps = 12, restSeconds = 60)
                    )
                ),
                StarterRoutineSpec(
                    id = "starter_lower",
                    title = "Lower Body Strength",
                    packName = "Starter Routines",
                    subtitle = "Squat · RDL · Leg Press · Leg Curl · Calves",
                    notes = "Focus on controlled eccentrics and full depth.",
                    exercises = listOf(
                        StarterExerciseSpec("seed_bb_back_squat", "Back Squat", ExerciseEquipment.BARBELL, sets = 3, reps = 6, includeWarmup = true, restSeconds = 180),
                        StarterExerciseSpec("seed_bb_rdl", "Romanian Deadlift", ExerciseEquipment.BARBELL, sets = 3, reps = 8, includeWarmup = true, restSeconds = 150),
                        StarterExerciseSpec("seed_mach_leg_press", "Leg Press", ExerciseEquipment.MACHINE, sets = 3, reps = 10, restSeconds = 120),
                        StarterExerciseSpec("seed_mach_leg_curl", "Seated Leg Curl", ExerciseEquipment.MACHINE, sets = 3, reps = 12, restSeconds = 90),
                        StarterExerciseSpec("seed_mach_calf_raise", "Standing Calf Raise", ExerciseEquipment.MACHINE, sets = 3, reps = 15, restSeconds = 75)
                    )
                )
            )
        ),
        StarterRoutinePack(
            id = "ppl",
            title = "Push / Pull / Legs (3 Routines)",
            description = "Popular 3- or 6-day hypertrophy split organized by movement pattern.",
            routines = listOf(
                StarterRoutineSpec(
                    id = "starter_push",
                    title = "Push (Chest, Shoulders, Triceps)",
                    packName = "Starter Routines",
                    subtitle = "Bench · OHP · Incline DB · Lateral Raise · Triceps",
                    notes = "Pushing movements for chest, anterior/lateral delts, and triceps.",
                    exercises = listOf(
                        StarterExerciseSpec("seed_bb_bench_press", "Bench Press", ExerciseEquipment.BARBELL, sets = 3, reps = 6, includeWarmup = true, restSeconds = 150),
                        StarterExerciseSpec("seed_bb_ohp", "Overhead Press", ExerciseEquipment.BARBELL, sets = 3, reps = 8, restSeconds = 120),
                        StarterExerciseSpec("seed_db_incline_press", "Incline Bench Press", ExerciseEquipment.DUMBBELL, sets = 3, reps = 10, restSeconds = 120),
                        StarterExerciseSpec("seed_db_lateral_raise", "Lateral Raise", ExerciseEquipment.DUMBBELL, sets = 3, reps = 15, restSeconds = 60),
                        StarterExerciseSpec("seed_cable_tricep_pushdown", "Tricep Pushdown", ExerciseEquipment.CABLE, sets = 3, reps = 12, restSeconds = 75)
                    )
                ),
                StarterRoutineSpec(
                    id = "starter_pull",
                    title = "Pull (Back, Rear Delts, Biceps)",
                    packName = "Starter Routines",
                    subtitle = "Pull-Up · Row · Seated Cable Row · Face Pull · Curls",
                    notes = "Pulling movements for lats, upper back, rear delts, and biceps.",
                    exercises = listOf(
                        StarterExerciseSpec("seed_bw_pullup", "Pull-Up", ExerciseEquipment.BODYWEIGHT, sets = 3, reps = 8, restSeconds = 120),
                        StarterExerciseSpec("seed_bb_bent_row", "Bent-Over Row", ExerciseEquipment.BARBELL, sets = 3, reps = 8, includeWarmup = true, restSeconds = 120),
                        StarterExerciseSpec("seed_cable_seated_row", "Seated Cable Row", ExerciseEquipment.CABLE, sets = 3, reps = 10, restSeconds = 90),
                        StarterExerciseSpec("seed_cable_face_pull", "Face Pull", ExerciseEquipment.CABLE, sets = 3, reps = 15, restSeconds = 75),
                        StarterExerciseSpec("seed_db_bicep_curl", "Bicep Curl", ExerciseEquipment.DUMBBELL, sets = 3, reps = 10, restSeconds = 60)
                    )
                ),
                StarterRoutineSpec(
                    id = "starter_legs",
                    title = "Legs (Quads, Hamstrings, Glutes, Calves)",
                    packName = "Starter Routines",
                    subtitle = "Squat · RDL · Split Squat · Leg Curl · Calves",
                    notes = "Balanced lower-body strength and hypertrophy.",
                    exercises = listOf(
                        StarterExerciseSpec("seed_bb_back_squat", "Back Squat", ExerciseEquipment.BARBELL, sets = 3, reps = 6, includeWarmup = true, restSeconds = 180),
                        StarterExerciseSpec("seed_bb_rdl", "Romanian Deadlift", ExerciseEquipment.BARBELL, sets = 3, reps = 8, includeWarmup = true, restSeconds = 150),
                        StarterExerciseSpec("seed_db_bulgarian_split_squat", "Bulgarian Split Squat", ExerciseEquipment.DUMBBELL, sets = 3, reps = 10, restSeconds = 90),
                        StarterExerciseSpec("seed_mach_leg_curl", "Seated Leg Curl", ExerciseEquipment.MACHINE, sets = 3, reps = 12, restSeconds = 90),
                        StarterExerciseSpec("seed_mach_calf_raise", "Standing Calf Raise", ExerciseEquipment.MACHINE, sets = 3, reps = 15, restSeconds = 75)
                    )
                )
            )
        )
    )

    fun toRoutineDraft(
        spec: StarterRoutineSpec,
        availableTemplates: List<ExerciseTemplateEntity>,
        folderId: Int?
    ): RoutineDraft {
        val byId = availableTemplates.associateBy { it.id }
        val exercises = spec.exercises.map { ex ->
            val resolved = byId[ex.preferredSeedId]
                ?: availableTemplates.firstOrNull {
                    it.title.equals(ex.fallbackTitle, ignoreCase = true) &&
                        it.equipment.equals(ex.preferredEquipment.key, ignoreCase = true)
                }
                ?: availableTemplates.firstOrNull {
                    it.title.equals(ex.fallbackTitle, ignoreCase = true)
                }
            val sets = buildList {
                if (ex.includeWarmup) {
                    add(
                        RoutineSetDraft(
                            type = "warmup",
                            weightLb = null,
                            reps = ex.reps,
                            durationSeconds = ex.durationSeconds
                        )
                    )
                }
                repeat(ex.sets) {
                    add(
                        RoutineSetDraft(
                            type = "normal",
                            weightLb = null,
                            reps = ex.reps,
                            durationSeconds = ex.durationSeconds
                        )
                    )
                }
            }
            RoutineExerciseDraft(
                exerciseTemplateId = resolved?.id ?: ex.preferredSeedId,
                title = resolved?.title ?: ex.fallbackTitle,
                restSeconds = ex.restSeconds,
                sets = sets
            )
        }
        return RoutineDraft(
            existingRoutineId = null,
            title = spec.title,
            folderId = folderId,
            folderNameHint = spec.packName,
            notes = spec.notes,
            exercises = exercises
        )
    }
}
