package com.traininghub.app.data.repository

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.data.local.TrainingDao
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.hevy.HevyRepRangeDto
import com.traininghub.app.data.remote.hevy.HevyRoutineExerciseDto
import com.traininghub.app.data.remote.hevy.HevyRoutineSetDto
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.RoutineDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.time.Instant
import java.util.UUID
import kotlin.math.round

/**
 * Local-first Routine & Folder repository.
 * Saves, edits, duplicates, and deletes routines directly in Room without requiring Hevy.
 */
class RoutineRepository(
    private val dao: TrainingDao
) {
    private val json = NetworkModule.json

    suspend fun createLocalFolder(title: String): Result<RoutineFolderEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = title.trim()
            require(clean.isNotBlank()) { "Folder name cannot be empty." }
            val existing = dao.getAllRoutineFolders()
            existing.find { it.title.equals(clean, ignoreCase = true) }?.let { return@runCatching it }
            // Use negative IDs for local folders so they never collide with positive Hevy folder IDs
            val minId = dao.getMinRoutineFolderId() ?: 0
            val nextId = minOf(0, minId) - 1
            val nextOrder = (existing.maxOfOrNull { it.indexOrder } ?: -1) + 1
            val entity = RoutineFolderEntity(
                id = nextId,
                indexOrder = nextOrder,
                title = clean,
                source = ExerciseSource.LOCAL
            )
            dao.upsertRoutineFolder(entity)
            entity
        }
    }

    suspend fun renameFolder(folderId: Int, newTitle: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = newTitle.trim()
            require(clean.isNotBlank()) { "Folder name cannot be empty." }
            dao.renameRoutineFolder(folderId, clean)
        }
    }

    suspend fun deleteFolder(folderId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { dao.deleteRoutineFolderSafely(folderId) }
    }

    suspend fun saveLocalRoutine(draft: RoutineDraft): Result<RoutineEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = draft.title.trim()
            require(cleanTitle.isNotBlank()) { "Routine title cannot be empty." }
            require(draft.exercises.isNotEmpty()) { "Add at least one exercise before saving." }
            val unresolved = draft.exercises.filter { it.exerciseTemplateId.isBlank() }
            require(unresolved.isEmpty()) {
                "Match or create exercises first for: ${unresolved.joinToString { it.title }}"
            }

            // If draft came with a folderNameHint and no folderId yet, match or create the folder locally
            val resolvedFolderId = draft.folderId ?: draft.folderNameHint
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let { hint ->
                    val existing = dao.getAllRoutineFolders()
                    existing.find { it.title.equals(hint, ignoreCase = true) }?.id
                }

            val routineId = draft.existingRoutineId?.takeIf { it.isNotBlank() }
                ?: "local_rt_${UUID.randomUUID()}"

            val exerciseDtos = draftToStoredExerciseDtos(draft)
            val entity = RoutineEntity(
                id = routineId,
                title = cleanTitle,
                folderId = resolvedFolderId,
                notes = draft.notes.trim().ifBlank { null },
                updatedAtIso = Instant.now().toString(),
                exercisesJson = json.encodeToString(exerciseDtos),
                source = ExerciseSource.LOCAL,
                isRecovery = draft.isRecovery
            )
            dao.upsertRoutine(entity)
            entity
        }
    }

    suspend fun duplicateRoutine(routineId: String): Result<RoutineEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val orig = dao.getRoutineById(routineId) ?: error("Routine not found.")
            val copy = orig.copy(
                id = "local_rt_${UUID.randomUUID()}",
                title = "${orig.title} (Copy)",
                updatedAtIso = Instant.now().toString(),
                source = ExerciseSource.LOCAL
            )
            dao.upsertRoutine(copy)
            copy
        }
    }

    suspend fun deleteRoutine(routineId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { dao.deleteRoutine(routineId) }
    }

    companion object {
        fun draftToStoredExerciseDtos(draft: RoutineDraft): List<HevyRoutineExerciseDto> {
            return draft.exercises.mapIndexed { exIdx, ex ->
                val anySetHasRange = ex.useRepRanges || ex.sets.any {
                    it.repRangeStart != null && it.repRangeEnd != null && it.repRangeStart != it.repRangeEnd
                }
                HevyRoutineExerciseDto(
                    index = exIdx,
                    title = ex.title.trim(),
                    notes = ex.notes.trim().ifBlank { null },
                    exerciseTemplateId = ex.exerciseTemplateId,
                    supersetId = ex.supersetId,
                    restSeconds = ex.restSeconds?.takeIf { it > 0 },
                    sets = ex.sets.mapIndexed { sIdx, s ->
                        val weightKg = s.weightLb?.takeIf { it > 0.0 }?.let { lb ->
                            round(lb * TrainingConfig.KG_PER_LB * 10000.0) / 10000.0
                        }
                        if (anySetHasRange) {
                            val start = s.repRangeStart ?: s.reps
                            val end = s.repRangeEnd ?: s.reps ?: start
                            val range = if (start != null && end != null) {
                                HevyRepRangeDto(start = minOf(start, end), end = maxOf(start, end))
                            } else null
                            HevyRoutineSetDto(
                                index = sIdx,
                                type = s.type.lowercase(),
                                weightKg = weightKg,
                                reps = null,
                                repRange = range,
                                durationSeconds = s.durationSeconds?.takeIf { it > 0 }
                            )
                        } else {
                            HevyRoutineSetDto(
                                index = sIdx,
                                type = s.type.lowercase(),
                                weightKg = weightKg,
                                reps = s.reps ?: s.repRangeStart,
                                repRange = null,
                                durationSeconds = s.durationSeconds?.takeIf { it > 0 }
                            )
                        }
                    }
                )
            }
        }
    }
}
