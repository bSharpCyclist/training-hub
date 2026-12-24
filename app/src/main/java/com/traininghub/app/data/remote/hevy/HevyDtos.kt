package com.traininghub.app.data.remote.hevy

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// --- Paginated Responses ---

@Serializable
data class HevyWorkoutsResponse(
    val page: Int = 1,
    @SerialName("page_count") val pageCount: Int = 1,
    val workouts: List<HevyWorkoutDto> = emptyList()
)

@Serializable
data class HevyWorkoutDto(
    val id: String,
    val title: String = "Workout",
    @SerialName("routine_id") val routineId: String? = null,
    val description: String? = null,
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val exercises: List<HevyWorkoutExerciseDto> = emptyList()
)

@Serializable
data class HevyWorkoutExerciseDto(
    val index: Int = 0,
    val title: String = "",
    val notes: String? = null,
    @SerialName("exercise_template_id") val exerciseTemplateId: String? = null,
    @SerialName("superset_id") val supersetId: Int? = null,
    val sets: List<HevyWorkoutSetDto> = emptyList()
)

@Serializable
data class HevyWorkoutSetDto(
    val index: Int = 0,
    val type: String = "normal",
    @SerialName("weight_kg") val weightKg: Double? = null,
    val reps: Int? = null,
    @SerialName("distance_meters") val distanceMeters: Double? = null,
    @SerialName("duration_seconds") val durationSeconds: Int? = null,
    val rpe: Double? = null,
    @SerialName("custom_metric") val customMetric: Double? = null
)

@Serializable
data class HevyExerciseTemplatesResponse(
    val page: Int = 1,
    @SerialName("page_count") val pageCount: Int = 1,
    @SerialName("exercise_templates") val exerciseTemplates: List<HevyExerciseTemplateDto> = emptyList()
)

@Serializable
data class HevyExerciseTemplateDto(
    val id: String,
    val title: String,
    val type: String = "weight_reps",
    @SerialName("primary_muscle_group") val primaryMuscleGroup: String? = null,
    @SerialName("secondary_muscle_groups") val secondaryMuscleGroups: List<String> = emptyList(),
    val equipment: String? = null,
    @SerialName("is_custom") val isCustom: Boolean = false
)

@Serializable
data class HevyBodyMeasurementsResponse(
    val page: Int = 1,
    @SerialName("page_count") val pageCount: Int = 1,
    @SerialName("body_measurements") val bodyMeasurements: List<HevyBodyMeasurementDto> = emptyList()
)

@Serializable
data class HevyBodyMeasurementDto(
    val date: String = "",
    @SerialName("weight_kg") val weightKg: Double? = null,
    @SerialName("fat_percent") val fatPercent: Double? = null
)

@Serializable
data class HevyRoutineFoldersResponse(
    val page: Int = 1,
    @SerialName("page_count") val pageCount: Int = 1,
    @SerialName("routine_folders") val routineFolders: List<HevyRoutineFolderDto> = emptyList()
)

@Serializable
data class HevyRoutineFolderDto(
    val id: Int,
    val index: Int = 0,
    val title: String = ""
)

@Serializable
data class HevyRoutinesResponse(
    val page: Int = 1,
    @SerialName("page_count") val pageCount: Int = 1,
    val routines: List<HevyRoutineDto> = emptyList()
)

@Serializable
data class HevyRoutineDto(
    val id: String,
    val title: String = "",
    @SerialName("folder_id") val folderId: Int? = null,
    val notes: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val exercises: List<HevyRoutineExerciseDto> = emptyList()
)

@Serializable
data class HevyRoutineExerciseDto(
    val index: Int = 0,
    val title: String = "",
    @SerialName("rest_seconds") val restSeconds: Int? = null,
    val notes: String? = null,
    @SerialName("exercise_template_id") val exerciseTemplateId: String = "",
    @SerialName("superset_id") val supersetId: Int? = null,
    val sets: List<HevyRoutineSetDto> = emptyList()
)

@Serializable
data class HevyRoutineSetDto(
    val index: Int = 0,
    val type: String = "normal",
    @SerialName("weight_kg") val weightKg: Double? = null,
    val reps: Int? = null,
    @SerialName("rep_range") val repRange: HevyRepRangeDto? = null,
    @SerialName("distance_meters") val distanceMeters: Int? = null,
    @SerialName("duration_seconds") val durationSeconds: Int? = null,
    @SerialName("custom_metric") val customMetric: Double? = null
)

@Serializable
data class HevyRepRangeDto(
    val start: Int? = null,
    val end: Int? = null
)

// --- Write Request Bodies (exact Hevy v1 OpenAPI wrapper format) ---

@Serializable
data class HevyPostRoutineRequest(
    val routine: HevyRoutinePayload
)

@Serializable
data class HevyPutRoutineRequest(
    val routine: HevyRoutinePayload
)

@Serializable
data class HevyRoutinePayload(
    val title: String,
    @SerialName("folder_id") val folderId: Int? = null,
    val notes: String? = null,
    val exercises: List<HevyRoutineExercisePayload>
)

@Serializable
data class HevyRoutineExercisePayload(
    @SerialName("exercise_template_id") val exerciseTemplateId: String,
    @SerialName("superset_id") val supersetId: Int? = null,
    @SerialName("rest_seconds") val restSeconds: Int? = null,
    val notes: String? = null,
    val sets: List<HevyRoutineSetPayload>
)

@Serializable
data class HevyRoutineSetPayload(
    val type: String = "normal",
    @SerialName("weight_kg") val weightKg: Double? = null,
    val reps: Int? = null,
    @SerialName("rep_range") val repRange: HevyRepRangeDto? = null,
    @SerialName("distance_meters") val distanceMeters: Int? = null,
    @SerialName("duration_seconds") val durationSeconds: Int? = null,
    @SerialName("custom_metric") val customMetric: Double? = null
)

@Serializable
data class HevyPostRoutineFolderRequest(
    @SerialName("routine_folder") val routineFolder: HevyRoutineFolderPayload
)

@Serializable
data class HevyRoutineFolderPayload(
    val title: String
)

@Serializable
data class HevyRoutineFolderResponse(
    @SerialName("routine_folder") val routineFolder: HevyRoutineFolderDto? = null
)

@Serializable
data class HevyCreateCustomExerciseRequest(
    val exercise: HevyCustomExercisePayload
)

@Serializable
data class HevyCustomExercisePayload(
    val title: String,
    @SerialName("exercise_type") val exerciseType: String,
    @SerialName("equipment_category") val equipmentCategory: String,
    @SerialName("muscle_group") val muscleGroup: String,
    @SerialName("other_muscles") val otherMuscles: List<String> = emptyList()
)

@Serializable
data class HevyCreateCustomExerciseResponse(
    val id: JsonElement? = null
)

@Serializable
data class HevyUserInfoResponse(
    val data: HevyUserInfoDto? = null
)

@Serializable
data class HevyUserInfoDto(
    val id: String? = null,
    val name: String? = null,
    val url: String? = null
)
