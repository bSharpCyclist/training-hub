package com.traininghub.app.data.workout

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.PrCategory
import com.traininghub.app.domain.model.WorkoutExerciseTimelineBand
import com.traininghub.app.domain.model.WorkoutHrDetail
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.domain.model.equipmentBadgeLabel
import com.traininghub.app.domain.model.equipmentEnum
import com.traininghub.app.domain.model.loadBasisEnum
import java.util.UUID
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class RestTimerState(
    val isRunning: Boolean = false,
    val remainingSec: Int = 0,
    val totalSec: Int = 0,
    val exerciseTitle: String = ""
)

data class ActiveSetItem(
    val localKey: String = UUID.randomUUID().toString(),
    val setType: String = "normal", // warmup, normal, dropset, failure, recovery
    val previousLabel: String? = null,
    val previousWeightLb: Double? = null,
    val previousReps: Int? = null,
    val targetLabel: String? = null,
    val weightLb: Double? = null,
    val reps: Int? = null,
    val rpe: Double? = null,
    val durationSeconds: Int? = null,
    val side: String? = null, // "L", "R", or null
    val isCompleted: Boolean = false,
    val completedAtEpochMs: Long? = null,
    val prsHit: Set<PrCategory> = emptySet()
)

data class ActiveExerciseItem(
    val localKey: String = UUID.randomUUID().toString(),
    val exerciseTemplateId: String,
    val title: String,
    val equipmentBadge: String,
    val equipment: ExerciseEquipment,
    val loadBasis: LoadBasis,
    val bodyweightFactor: Double = 1.0,
    val supersetId: Int? = null,
    val restSeconds: Int = 90,
    val routineNotes: String = "",        // Layer 1: persistent setup/routine cue
    val previousSessionNote: String? = null, // Last completed workout's live note
    val sessionNote: String = "",         // Layer 2: editable live workout note
    val sets: List<ActiveSetItem> = listOf(ActiveSetItem()),
    val totalVolumeLb: Long = 0L
)

data class WorkoutPrAchievement(
    val exerciseTitle: String,
    val equipmentBadge: String,
    val setSummary: String,
    val categories: Set<PrCategory>
)

data class PreviousSessionSelection(
    val sets: List<WorkoutSetEntity> = emptyList(),
    val note: String? = null,
    val isFromRecoverySession: Boolean = false
)

data class ActiveWorkoutState(
    val isActive: Boolean = false,
    val isEditingCompleted: Boolean = false,
    val workoutId: String = "",
    val routineId: String? = null,
    val routineTitle: String? = null,
    val title: String = "Workout",
    val workoutNotes: String = "",
    val startedAtMs: Long = 0L,
    val originalEndAtMs: Long? = null,
    val elapsedSec: Int = 0,
    val exercises: List<ActiveExerciseItem> = emptyList(),
    val focusedExerciseIndex: Int = 0,
    val restTimer: RestTimerState = RestTimerState(),
    val totalVolumeLb: Long = 0L,
    val completedWorkingSets: Int = 0,
    val totalCompletedSets: Int = 0,
    val totalPrCount: Int = 0,
    val canUndo: Boolean = false,
    val lastUndoDescription: String? = null,
    val lastPrBanner: String? = null,
    val hrAutoLinked: Boolean = false,
    val isRecovery: Boolean = false
)

data class CompletedWorkoutSummary(
    val workoutId: String,
    val workoutRow: WorkoutLogRow,
    val prAchievements: List<WorkoutPrAchievement>,
    val hrDetail: WorkoutHrDetail?,
    val exerciseBands: List<WorkoutExerciseTimelineBand>,
    val routineUpdated: Boolean = false,
    val autoSharedToHealthConnect: Boolean = false
)

/**
 * Typed command bus for the Live Active Workout Runner.
 * Every UI tap AND future Phase 5 voice command dispatches a [WorkoutCommand],
 * ensuring uniform Undo history, PR detection, rest timer triggers, and Room checkpointing.
 */
sealed interface WorkoutCommand {
    data class UpdateTitle(val title: String) : WorkoutCommand
    data class UpdateWorkoutNotes(val notes: String) : WorkoutCommand
    data class SetWorkoutRecovery(val isRecovery: Boolean) : WorkoutCommand
    data class FocusExercise(val exerciseIndex: Int) : WorkoutCommand
    data class UpdateSetValues(
        val exerciseIndex: Int,
        val setIndex: Int,
        val weightLb: Double?,
        val reps: Int?,
        val rpe: Double?,
        val durationSeconds: Int? = null,
        val side: String? = null
    ) : WorkoutCommand
    data class CopyPreviousToSet(val exerciseIndex: Int, val setIndex: Int) : WorkoutCommand
    data class UpdateSetType(val exerciseIndex: Int, val setIndex: Int, val setType: String) : WorkoutCommand
    data class ToggleSetCompleted(
        val exerciseIndex: Int,
        val setIndex: Int,
        val nowMs: Long = System.currentTimeMillis()
    ) : WorkoutCommand
    data class LogNextSet(
        val weightLb: Double? = null,
        val reps: Int? = null,
        val rpe: Double? = null,
        val side: String? = null,
        val durationSeconds: Int? = null,
        val setType: String? = null,
        val exerciseIndex: Int? = null,
        val setIndex: Int? = null,
        val useSameWeight: Boolean = false,
        val nowMs: Long = System.currentTimeMillis()
    ) : WorkoutCommand
    data class AddSet(val exerciseIndex: Int) : WorkoutCommand
    data class DeleteSet(val exerciseIndex: Int, val setIndex: Int) : WorkoutCommand
    data class UpdateExerciseSessionNote(val exerciseIndex: Int, val note: String) : WorkoutCommand
    data class UpdateExerciseRestSeconds(val exerciseIndex: Int, val restSeconds: Int) : WorkoutCommand
    data class SetExerciseSuperset(val exerciseIndex: Int, val supersetId: Int?) : WorkoutCommand
    data class AddExercise(
        val template: ExerciseTemplateEntity,
        val previousSets: List<WorkoutSetEntity> = emptyList(),
        val previousNote: String? = null,
        val previousIsRecovery: Boolean = false
    ) : WorkoutCommand
    data class SwapExercise(
        val exerciseIndex: Int,
        val newTemplate: ExerciseTemplateEntity,
        val previousSets: List<WorkoutSetEntity> = emptyList(),
        val previousNote: String? = null,
        val previousIsRecovery: Boolean = false
    ) : WorkoutCommand
    data class RemoveExercise(val exerciseIndex: Int) : WorkoutCommand
    data class MoveExercise(val fromIndex: Int, val toIndex: Int) : WorkoutCommand
    data class SyncExerciseTemplate(val template: ExerciseTemplateEntity) : WorkoutCommand
    data class StartRestTimer(val seconds: Int, val exerciseTitle: String) : WorkoutCommand
    data class AdjustRestTimer(val deltaSec: Int) : WorkoutCommand
    data object SkipRestTimer : WorkoutCommand
    data object ClearPrBanner : WorkoutCommand
    data object Undo : WorkoutCommand
}

data class ReducerOutcome(
    val nextState: ActiveWorkoutState,
    val recordUndoSnapshot: Boolean = false,
    val undoLabel: String? = null,
    val startRestSeconds: Int? = null,
    val restExerciseTitle: String? = null,
    val shouldCheckpoint: Boolean = false,
    val hitNewPr: Boolean = false
)

/**
 * Pure-Kotlin state reducer for [ActiveWorkoutController] — 100% JVM unit-testable.
 */
object ActiveWorkoutReducer {

    fun reduce(
        state: ActiveWorkoutState,
        command: WorkoutCommand,
        prBaselineByTemplateId: Map<String, ExercisePrSummary>,
        sortedBodyweights: List<BodyMeasurementEntity>
    ): ReducerOutcome {
        if (!state.isActive) return ReducerOutcome(state)

        return when (command) {
            is WorkoutCommand.UpdateTitle -> ReducerOutcome(
                nextState = state.copy(title = command.title),
                shouldCheckpoint = true
            )

            is WorkoutCommand.UpdateWorkoutNotes -> ReducerOutcome(
                nextState = state.copy(workoutNotes = command.notes),
                shouldCheckpoint = true
            )

            is WorkoutCommand.SetWorkoutRecovery -> {
                if (command.isRecovery == state.isRecovery) return ReducerOutcome(state)
                val nextExercises = state.exercises.map { ex ->
                    ex.copy(
                        sets = ex.sets.map { s ->
                            if (command.isRecovery) {
                                s.copy(setType = "recovery")
                            } else if (s.setType.equals("recovery", ignoreCase = true)) {
                                s.copy(setType = "normal")
                            } else {
                                s
                            }
                        }
                    )
                }
                val recomputed = recomputeMetricsAndPrs(
                    state.copy(
                        isRecovery = command.isRecovery,
                        exercises = nextExercises,
                        lastPrBanner = if (command.isRecovery) null else state.lastPrBanner
                    ),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                ReducerOutcome(
                    nextState = recomputed,
                    recordUndoSnapshot = true,
                    undoLabel = if (command.isRecovery) "Flagged workout as Recovery" else "Cleared Recovery flag",
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.FocusExercise -> ReducerOutcome(
                nextState = state.copy(
                    focusedExerciseIndex = command.exerciseIndex.coerceIn(0, (state.exercises.lastIndex).coerceAtLeast(0))
                )
            )

            is WorkoutCommand.UpdateSetValues -> {
                val ex = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val set = ex.sets.getOrNull(command.setIndex) ?: return ReducerOutcome(state)
                val updatedSet = set.copy(
                    weightLb = command.weightLb,
                    reps = command.reps,
                    rpe = command.rpe,
                    durationSeconds = command.durationSeconds,
                    side = command.side
                )
                val nextExercises = replaceSet(state.exercises, command.exerciseIndex, command.setIndex, updatedSet)
                val recomputed = recomputeMetricsAndPrs(
                    state.copy(exercises = nextExercises, focusedExerciseIndex = command.exerciseIndex),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                ReducerOutcome(nextState = recomputed, shouldCheckpoint = set.isCompleted)
            }

            is WorkoutCommand.CopyPreviousToSet -> {
                val ex = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val set = ex.sets.getOrNull(command.setIndex) ?: return ReducerOutcome(state)
                if (set.previousWeightLb == null && set.previousReps == null) return ReducerOutcome(state)
                val updatedSet = set.copy(
                    weightLb = set.previousWeightLb ?: set.weightLb,
                    reps = set.previousReps ?: set.reps
                )
                val nextExercises = replaceSet(state.exercises, command.exerciseIndex, command.setIndex, updatedSet)
                val recomputed = recomputeMetricsAndPrs(
                    state.copy(exercises = nextExercises, focusedExerciseIndex = command.exerciseIndex),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                ReducerOutcome(
                    nextState = recomputed,
                    recordUndoSnapshot = true,
                    undoLabel = "Copied previous set",
                    shouldCheckpoint = set.isCompleted
                )
            }

            is WorkoutCommand.UpdateSetType -> {
                val ex = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val set = ex.sets.getOrNull(command.setIndex) ?: return ReducerOutcome(state)
                val updatedSet = set.copy(setType = command.setType)
                val nextExercises = replaceSet(state.exercises, command.exerciseIndex, command.setIndex, updatedSet)
                val recomputed = recomputeMetricsAndPrs(
                    state.copy(exercises = nextExercises, focusedExerciseIndex = command.exerciseIndex),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                ReducerOutcome(
                    nextState = recomputed,
                    recordUndoSnapshot = true,
                    undoLabel = "Changed set type",
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.ToggleSetCompleted -> {
                val ex = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val set = ex.sets.getOrNull(command.setIndex) ?: return ReducerOutcome(state)
                val nowCompleting = !set.isCompleted
                val filledWeight = if (nowCompleting && set.weightLb == null) set.previousWeightLb else set.weightLb
                val filledReps = if (nowCompleting && set.reps == null) set.previousReps else set.reps
                val updatedSet = set.copy(
                    weightLb = filledWeight,
                    reps = filledReps,
                    isCompleted = nowCompleting,
                    completedAtEpochMs = if (nowCompleting) (set.completedAtEpochMs ?: command.nowMs) else null,
                    prsHit = if (nowCompleting) set.prsHit else emptySet()
                )
                val nextExercises = replaceSet(state.exercises, command.exerciseIndex, command.setIndex, updatedSet)
                val recomputed = recomputeMetricsAndPrs(
                    state.copy(exercises = nextExercises, focusedExerciseIndex = command.exerciseIndex),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                val updatedEx = recomputed.exercises[command.exerciseIndex]
                val updatedCompletedSet = updatedEx.sets[command.setIndex]
                val newSetPrs = updatedCompletedSet.prsHit
                val prBanner = if (nowCompleting && newSetPrs.isNotEmpty()) {
                    "New PR on ${ex.title}: ${newSetPrs.joinToString(" + ") { it.label }}!"
                } else {
                    recomputed.lastPrBanner
                }

                // Auto-start rest timer on completed working sets (for unilateral exercises, wait until L+R pair finishes)
                val shouldStartRest = nowCompleting &&
                    shouldAutoStartRestTimer(updatedEx, updatedCompletedSet, state.isEditingCompleted)

                ReducerOutcome(
                    nextState = recomputed.copy(lastPrBanner = prBanner),
                    recordUndoSnapshot = true,
                    undoLabel = if (nowCompleting) "Completed ${ex.title} set" else "Unchecked ${ex.title} set",
                    startRestSeconds = if (shouldStartRest) ex.restSeconds else null,
                    restExerciseTitle = if (shouldStartRest) ex.title else null,
                    shouldCheckpoint = true,
                    hitNewPr = nowCompleting && newSetPrs.isNotEmpty()
                )
            }

            is WorkoutCommand.LogNextSet -> {
                if (state.exercises.isEmpty()) return ReducerOutcome(state)
                val exIdx = (command.exerciseIndex ?: state.focusedExerciseIndex)
                    .coerceIn(0, state.exercises.lastIndex)
                val ex = state.exercises[exIdx]
                val workingState: ActiveWorkoutState
                val targetSetIdx: Int
                val explicitSet = command.setIndex
                if (explicitSet != null && explicitSet >= 0) {
                    if (explicitSet in ex.sets.indices) {
                        workingState = state
                        targetSetIdx = explicitSet
                    } else {
                        // Append sets up to the requested 0-based index (capped at +3 to avoid runaway spoken numbers)
                        val setsToAdd = (explicitSet - ex.sets.lastIndex).coerceAtMost(3)
                        var s = state
                        repeat(setsToAdd) {
                            s = reduce(s, WorkoutCommand.AddSet(exIdx), prBaselineByTemplateId, sortedBodyweights).nextState
                        }
                        workingState = s
                        targetSetIdx = workingState.exercises[exIdx].sets.lastIndex
                    }
                } else {
                    val nextIncompleteIdx = ex.sets.indexOfFirst { !it.isCompleted }
                    if (nextIncompleteIdx >= 0) {
                        workingState = state
                        targetSetIdx = nextIncompleteIdx
                    } else {
                        val addedOutcome = reduce(state, WorkoutCommand.AddSet(exIdx), prBaselineByTemplateId, sortedBodyweights)
                        workingState = addedOutcome.nextState
                        targetSetIdx = workingState.exercises[exIdx].sets.lastIndex
                    }
                }

                val curEx = workingState.exercises[exIdx]
                val curSet = curEx.sets[targetSetIdx]
                val lastCompletedWeight = curEx.sets.lastOrNull { it.isCompleted && it.weightLb != null }?.weightLb
                val resolvedWeight = when {
                    command.weightLb != null -> command.weightLb
                    command.useSameWeight -> lastCompletedWeight ?: curSet.weightLb ?: curSet.previousWeightLb
                    else -> curSet.weightLb ?: curSet.previousWeightLb ?: lastCompletedWeight
                }
                val resolvedReps = command.reps ?: curSet.reps ?: curSet.previousReps
                val resolvedDuration = command.durationSeconds ?: curSet.durationSeconds
                val resolvedSide = command.side ?: curSet.side
                val resolvedType = command.setType ?: if (state.isRecovery) "recovery" else curSet.setType
                val wasAlreadyCompleted = curSet.isCompleted

                val updated = curSet.copy(
                    setType = resolvedType,
                    weightLb = resolvedWeight,
                    reps = resolvedReps,
                    rpe = command.rpe ?: curSet.rpe,
                    durationSeconds = resolvedDuration,
                    side = resolvedSide,
                    isCompleted = true,
                    completedAtEpochMs = curSet.completedAtEpochMs ?: command.nowMs
                )
                val nextExercises = replaceSet(workingState.exercises, exIdx, targetSetIdx, updated)
                val recomputed = recomputeMetricsAndPrs(
                    workingState.copy(exercises = nextExercises, focusedExerciseIndex = exIdx),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                val updatedEx = recomputed.exercises[exIdx]
                val updatedCompletedSet = updatedEx.sets[targetSetIdx]
                val newSetPrs = updatedCompletedSet.prsHit
                val prBanner = if (newSetPrs.isNotEmpty()) {
                    "New PR on ${curEx.title}: ${newSetPrs.joinToString(" + ") { it.label }}!"
                } else {
                    recomputed.lastPrBanner
                }
                val shouldStartRest = !wasAlreadyCompleted &&
                    shouldAutoStartRestTimer(updatedEx, updatedCompletedSet, state.isEditingCompleted)

                ReducerOutcome(
                    nextState = recomputed.copy(lastPrBanner = prBanner),
                    recordUndoSnapshot = true,
                    undoLabel = "Voice logged ${curEx.title} set ${targetSetIdx + 1}",
                    startRestSeconds = if (shouldStartRest) curEx.restSeconds else null,
                    restExerciseTitle = if (shouldStartRest) curEx.title else null,
                    shouldCheckpoint = true,
                    hitNewPr = newSetPrs.isNotEmpty()
                )
            }

            is WorkoutCommand.AddSet -> {
                val ex = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val last = ex.sets.lastOrNull()
                val lastWorking = ex.sets.lastOrNull { !it.setType.equals("warmup", ignoreCase = true) }
                val nextSide = if (ex.loadBasis == LoadBasis.UNILATERAL_SINGLE_SIDE) {
                    when (lastWorking?.side) {
                        "L" -> "R"
                        "R" -> "L"
                        else -> "L"
                    }
                } else null
                val nextSetType = when {
                    state.isRecovery -> "recovery"
                    last?.setType == "warmup" -> "normal"
                    else -> last?.setType ?: "normal"
                }
                val newSet = ActiveSetItem(
                    setType = nextSetType,
                    weightLb = last?.weightLb,
                    reps = last?.reps,
                    durationSeconds = last?.durationSeconds,
                    side = nextSide,
                    isCompleted = false
                )
                val nextExercises = state.exercises.toMutableList()
                nextExercises[command.exerciseIndex] = ex.copy(sets = ex.sets + newSet)
                ReducerOutcome(
                    nextState = state.copy(exercises = nextExercises, focusedExerciseIndex = command.exerciseIndex),
                    recordUndoSnapshot = true,
                    undoLabel = "Added set to ${ex.title}",
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.DeleteSet -> {
                val ex = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                if (ex.sets.size <= 1 || command.setIndex !in ex.sets.indices) return ReducerOutcome(state)
                val nextSets = ex.sets.toMutableList().apply { removeAt(command.setIndex) }
                val nextExercises = state.exercises.toMutableList()
                nextExercises[command.exerciseIndex] = ex.copy(sets = nextSets)
                val recomputed = recomputeMetricsAndPrs(
                    state.copy(exercises = nextExercises, focusedExerciseIndex = command.exerciseIndex),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                ReducerOutcome(
                    nextState = recomputed,
                    recordUndoSnapshot = true,
                    undoLabel = "Deleted set from ${ex.title}",
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.UpdateExerciseSessionNote -> {
                val ex = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val nextExercises = state.exercises.toMutableList()
                nextExercises[command.exerciseIndex] = ex.copy(sessionNote = command.note)
                ReducerOutcome(
                    nextState = state.copy(exercises = nextExercises),
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.UpdateExerciseRestSeconds -> {
                val ex = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val nextExercises = state.exercises.toMutableList()
                nextExercises[command.exerciseIndex] = ex.copy(restSeconds = command.restSeconds.coerceIn(0, 600))
                ReducerOutcome(nextState = state.copy(exercises = nextExercises))
            }

            is WorkoutCommand.SetExerciseSuperset -> {
                val ex = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val nextExercises = state.exercises.toMutableList()
                nextExercises[command.exerciseIndex] = ex.copy(supersetId = command.supersetId)
                ReducerOutcome(
                    nextState = state.copy(exercises = nextExercises),
                    recordUndoSnapshot = true,
                    undoLabel = "Updated superset on ${ex.title}"
                )
            }

            is WorkoutCommand.AddExercise -> {
                val item = buildExerciseItemFromTemplate(
                    template = command.template,
                    previousSets = command.previousSets,
                    previousNote = command.previousNote,
                    forceRecoverySets = state.isRecovery,
                    previousIsRecovery = command.previousIsRecovery
                )
                val nextExercises = state.exercises + item
                ReducerOutcome(
                    nextState = state.copy(
                        exercises = nextExercises,
                        focusedExerciseIndex = nextExercises.lastIndex
                    ),
                    recordUndoSnapshot = true,
                    undoLabel = "Added ${item.title}",
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.SwapExercise -> {
                val cur = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val replacement = buildExerciseItemFromTemplate(
                    template = command.newTemplate,
                    previousSets = command.previousSets,
                    previousNote = command.previousNote,
                    forceRecoverySets = state.isRecovery,
                    previousIsRecovery = command.previousIsRecovery
                ).copy(supersetId = cur.supersetId)
                val nextExercises = state.exercises.toMutableList()
                nextExercises[command.exerciseIndex] = replacement
                val recomputed = recomputeMetricsAndPrs(
                    state.copy(exercises = nextExercises, focusedExerciseIndex = command.exerciseIndex),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                ReducerOutcome(
                    nextState = recomputed,
                    recordUndoSnapshot = true,
                    undoLabel = "Swapped ${cur.title} → ${replacement.title}",
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.RemoveExercise -> {
                val cur = state.exercises.getOrNull(command.exerciseIndex) ?: return ReducerOutcome(state)
                val nextExercises = state.exercises.toMutableList().apply { removeAt(command.exerciseIndex) }
                val nextFocus = state.focusedExerciseIndex.coerceIn(0, (nextExercises.lastIndex).coerceAtLeast(0))
                val recomputed = recomputeMetricsAndPrs(
                    state.copy(exercises = nextExercises, focusedExerciseIndex = nextFocus),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                ReducerOutcome(
                    nextState = recomputed,
                    recordUndoSnapshot = true,
                    undoLabel = "Removed ${cur.title}",
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.MoveExercise -> {
                if (command.fromIndex !in state.exercises.indices || command.toIndex !in state.exercises.indices) {
                    return ReducerOutcome(state)
                }
                val nextExercises = state.exercises.toMutableList()
                val moved = nextExercises.removeAt(command.fromIndex)
                nextExercises.add(command.toIndex, moved)
                ReducerOutcome(
                    nextState = state.copy(exercises = nextExercises, focusedExerciseIndex = command.toIndex),
                    recordUndoSnapshot = true,
                    undoLabel = "Reordered ${moved.title}",
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.SyncExerciseTemplate -> {
                val tpl = command.template
                var changed = false
                val nextExercises = state.exercises.map { ex ->
                    if (ex.exerciseTemplateId == tpl.id) {
                        changed = true
                        val newBasis = tpl.loadBasisEnum()
                        val isUni = newBasis == LoadBasis.UNILATERAL_SINGLE_SIDE
                        val updatedSets = assignUnilateralSides(ex.sets, isUni)
                        ex.copy(
                            title = tpl.title,
                            equipmentBadge = tpl.equipmentBadgeLabel(),
                            equipment = tpl.equipmentEnum(),
                            loadBasis = newBasis,
                            bodyweightFactor = tpl.bodyweightFactor,
                            restSeconds = tpl.defaultRestSeconds,
                            routineNotes = tpl.notes?.trim().orEmpty().ifBlank { ex.routineNotes },
                            sets = updatedSets
                        )
                    } else {
                        ex
                    }
                }
                if (!changed) return ReducerOutcome(state)
                val recomputed = recomputeMetricsAndPrs(
                    state.copy(exercises = nextExercises),
                    prBaselineByTemplateId,
                    sortedBodyweights
                )
                ReducerOutcome(
                    nextState = recomputed,
                    shouldCheckpoint = true
                )
            }

            is WorkoutCommand.StartRestTimer -> ReducerOutcome(
                nextState = state.copy(
                    restTimer = RestTimerState(
                        isRunning = command.seconds > 0,
                        remainingSec = command.seconds.coerceAtLeast(0),
                        totalSec = command.seconds.coerceAtLeast(0),
                        exerciseTitle = command.exerciseTitle
                    )
                ),
                startRestSeconds = command.seconds.takeIf { it > 0 },
                restExerciseTitle = command.exerciseTitle
            )

            is WorkoutCommand.AdjustRestTimer -> {
                val cur = state.restTimer
                if (!cur.isRunning) return ReducerOutcome(state)
                val nextRem = (cur.remainingSec + command.deltaSec).coerceAtLeast(0)
                val nextTotal = maxOf(cur.totalSec, nextRem)
                ReducerOutcome(
                    nextState = state.copy(
                        restTimer = if (nextRem == 0) RestTimerState() else cur.copy(
                            remainingSec = nextRem,
                            totalSec = nextTotal
                        )
                    )
                )
            }

            is WorkoutCommand.SkipRestTimer -> ReducerOutcome(
                nextState = state.copy(restTimer = RestTimerState())
            )

            is WorkoutCommand.ClearPrBanner -> ReducerOutcome(
                nextState = state.copy(lastPrBanner = null)
            )

            is WorkoutCommand.Undo -> ReducerOutcome(state) // handled by controller undo stack
        }
    }

    /**
     * Determines whether completing [completedSet] on [exercise] should auto-start the rest timer.
     *
     * For bilateral exercises, rest starts after every completed working set.
     * For unilateral exercises (or sets explicitly tagged with L/R), rest only starts once
     * both Left and Right sides of the pair are complete (`completedL == completedR`),
     * so there is no unwanted rest timer between alternating arms/legs.
     */
    fun shouldAutoStartRestTimer(
        exercise: ActiveExerciseItem,
        completedSet: ActiveSetItem,
        isEditingCompleted: Boolean
    ): Boolean {
        if (isEditingCompleted || exercise.restSeconds <= 0) return false
        if (completedSet.setType.equals("warmup", ignoreCase = true)) return false

        val isUnilateral = exercise.loadBasis == LoadBasis.UNILATERAL_SINGLE_SIDE ||
            !completedSet.side.isNullOrBlank()
        if (!isUnilateral) return true

        val completedWorking = exercise.sets.filter {
            it.isCompleted && !it.setType.equals("warmup", ignoreCase = true)
        }
        val completedL = completedWorking.count { it.side.equals("L", ignoreCase = true) }
        val completedR = completedWorking.count { it.side.equals("R", ignoreCase = true) }
        return if (completedL + completedR > 0) {
            completedL == completedR
        } else {
            completedWorking.size % 2 == 0
        }
    }

    /**
     * Assigns alternating `"L"` / `"R"` side tags for unilateral exercises independently
     * across warm-up sets and working sets so working sets always start on `"L"` and pair cleanly,
     * and clears side tags when switched back to a bilateral load basis.
     */
    fun assignUnilateralSides(
        sets: List<ActiveSetItem>,
        isUnilateral: Boolean
    ): List<ActiveSetItem> {
        if (!isUnilateral) {
            return sets.map { if (!it.side.isNullOrBlank()) it.copy(side = null) else it }
        }
        var warmupCounter = 0
        var workingCounter = 0
        return sets.map { s ->
            val isWarmup = s.setType.equals("warmup", ignoreCase = true)
            val fallbackSide = if (isWarmup) {
                if (warmupCounter++ % 2 == 0) "L" else "R"
            } else {
                if (workingCounter++ % 2 == 0) "L" else "R"
            }
            if (s.side.isNullOrBlank()) s.copy(side = fallbackSide) else s
        }
    }

    /**
     * Computes 1-based display numbers for working sets (warm-ups return `null`).
     * Unilateral sets tagged `"L"` or `"R"` are numbered independently per side so
     * paired sets render as `1L, 1R, 2L, 2R, 3L, 3R` (or `1R, 1L, 2R, 2L...`),
     * while untagged bilateral sets remain `1, 2, 3...`.
     */
    fun computeWorkingSetDisplayNumbers(sets: List<ActiveSetItem>): List<Int?> {
        var leftNum = 0
        var rightNum = 0
        var bilateralNum = 0
        return sets.map { s ->
            if (s.setType.equals("warmup", ignoreCase = true)) {
                null
            } else {
                when {
                    s.side.equals("L", ignoreCase = true) -> ++leftNum
                    s.side.equals("R", ignoreCase = true) -> ++rightNum
                    else -> ++bilateralNum
                }
            }
        }
    }

    /**
     * Selects the best historical session baseline for [templateId]/[title].
     * For normal workouts, skips Recovery/deload sessions so lighter weights don't overwrite
     * working baselines (falling back to Recovery only if no normal history exists yet).
     */
    fun selectPreviousSessionForExercise(
        historySets: List<WorkoutSetEntity>,
        recoveryWorkoutIds: Set<String>,
        templateId: String?,
        title: String,
        forRecoveryWorkout: Boolean = false
    ): PreviousSessionSelection {
        val matching = historySets.filter { s ->
            (!templateId.isNullOrBlank() && s.exerciseTemplateId == templateId) ||
                (s.exerciseTemplateId.isNullOrBlank() && s.exerciseTitle.equals(title, ignoreCase = true))
        }
        if (matching.isEmpty()) return PreviousSessionSelection()

        val sessionsByWorkout = matching.groupBy { it.workoutId }
        fun isRecoverySession(workoutId: String, wSets: List<WorkoutSetEntity>): Boolean {
            if (workoutId in recoveryWorkoutIds) return true
            val nonWarmup = wSets.filter { !it.setType.equals("warmup", ignoreCase = true) }
            return (nonWarmup.isNotEmpty() && nonWarmup.all { it.setType.equals("recovery", ignoreCase = true) }) ||
                (wSets.isNotEmpty() && wSets.all { it.setType.equals("recovery", ignoreCase = true) })
        }

        val sortedSessions = sessionsByWorkout.entries
            .map { (wid, wSets) -> Triple(wid, wSets, wSets.maxOfOrNull { it.startEpochMs } ?: 0L) }
            .sortedByDescending { it.third }

        val chosen = if (forRecoveryWorkout) {
            sortedSessions.first()
        } else {
            sortedSessions.firstOrNull { (wid, wSets, _) -> !isRecoverySession(wid, wSets) }
                ?: sortedSessions.first()
        }

        val chosenSets = chosen.second.sortedBy { it.setIndex }
        val chosenNote = chosenSets.firstNotNullOfOrNull { it.exerciseNotes?.takeIf { n -> n.isNotBlank() } }
        val fromRecovery = isRecoverySession(chosen.first, chosen.second)
        return PreviousSessionSelection(
            sets = chosenSets,
            note = chosenNote,
            isFromRecoverySession = fromRecovery
        )
    }

    fun buildExerciseItemFromTemplate(
        template: ExerciseTemplateEntity,
        previousSets: List<WorkoutSetEntity>,
        previousNote: String?,
        forceRecoverySets: Boolean = false,
        previousIsRecovery: Boolean = false
    ): ActiveExerciseItem {
        val basis = template.loadBasisEnum()
        val isUni = basis == LoadBasis.UNILATERAL_SINGLE_SIDE
        val prevSorted = previousSets.sortedBy { it.setIndex }
        val rawSets = if (prevSorted.isNotEmpty()) {
            prevSorted.map { ps ->
                val wLb = ps.weightKg?.takeIf { it > 0.0 }?.let { roundHalfLb(it * TrainingConfig.LB_PER_KG) }
                val prevWasRecovery = previousIsRecovery || ps.setType.equals("recovery", ignoreCase = true)
                ActiveSetItem(
                    setType = if (forceRecoverySets) "recovery" else ps.setType.lowercase(),
                    previousLabel = formatPreviousSetLabel(wLb, ps.reps, ps.durationSeconds, ps.side, isRecovery = prevWasRecovery),
                    previousWeightLb = wLb,
                    previousReps = ps.reps,
                    weightLb = wLb,
                    reps = ps.reps,
                    durationSeconds = ps.durationSeconds,
                    side = ps.side
                )
            }
        } else {
            val defaultCount = if (isUni) 2 else 3
            List(defaultCount) {
                ActiveSetItem(
                    setType = if (forceRecoverySets) "recovery" else "normal",
                    reps = 10
                )
            }
        }
        val initialSets = assignUnilateralSides(rawSets, isUni)

        return ActiveExerciseItem(
            exerciseTemplateId = template.id,
            title = template.title,
            equipmentBadge = template.equipmentBadgeLabel(),
            equipment = template.equipmentEnum(),
            loadBasis = basis,
            bodyweightFactor = template.bodyweightFactor,
            restSeconds = template.defaultRestSeconds,
            routineNotes = template.notes.orEmpty(),
            previousSessionNote = previousNote?.takeIf { it.isNotBlank() },
            sessionNote = "",
            sets = initialSets
        )
    }

    fun recomputeMetricsAndPrs(
        state: ActiveWorkoutState,
        prBaselineByTemplateId: Map<String, ExercisePrSummary>,
        sortedBodyweights: List<BodyMeasurementEntity>
    ): ActiveWorkoutState {
        var totalVol = 0.0
        var workingCompleted = 0
        var allCompleted = 0

        // Maintain a running high-water mark per exercise across the current session so each
        // (exercise, PrCategory) is awarded AT MOST ONCE per workout — on the first set achieving
        // the session's highest mark for that category (matching sets won't duplicate badges, and
        // a later strictly higher set supersedes the earlier set's badge cleanly).
        val runningBestByKey = mutableMapOf<String, ExercisePrSummary?>()
        val sessionVolByKey = mutableMapOf<String, Double>()
        val winnerLocByKeyCategory = mutableMapOf<Pair<String, PrCategory>, Pair<Int, Int>>()

        val mutableExerciseSets = state.exercises.map { it.sets.toMutableList() }
        val perExerciseVol = DoubleArray(state.exercises.size)

        state.exercises.forEachIndexed { exIdx, ex ->
            val exKey = ex.exerciseTemplateId.ifBlank { ex.title.lowercase() }
            if (exKey !in runningBestByKey) {
                runningBestByKey[exKey] = prBaselineByTemplateId[ex.exerciseTemplateId]
            }
            val setsList = mutableExerciseSets[exIdx]
            ex.sets.forEachIndexed { sIdx, s ->
                if (!s.isCompleted) {
                    setsList[sIdx] = s.copy(prsHit = emptySet())
                } else {
                    allCompleted++
                    if (s.setType != "warmup") workingCompleted++
                    val entity = toWorkoutSetEntity(state, exIdx, ex, sIdx, s)
                    val setVol = TrainingAnalyticsEngine.computeSetVolumeLb(entity, sortedBodyweights)
                    totalVol += setVol
                    perExerciseVol[exIdx] += setVol

                    val isRecoverySet = state.isRecovery || s.setType.equals("recovery", ignoreCase = true)
                    val sessionVolLong = if (!isRecoverySet) {
                        val updatedSessionVol = (sessionVolByKey[exKey] ?: 0.0) + setVol
                        sessionVolByKey[exKey] = updatedSessionVol
                        updatedSessionVol.roundToLong()
                    } else {
                        (sessionVolByKey[exKey] ?: 0.0).roundToLong()
                    }

                    val currentBaseline = runningBestByKey[exKey]
                    val prs = TrainingAnalyticsEngine.detectNewPrsForSet(
                        candidateSet = entity,
                        previousPrs = currentBaseline,
                        currentSessionVolumeLb = sessionVolLong,
                        sortedBodyweights = sortedBodyweights,
                        requirePriorBaseline = true,
                        isRecoveryWorkout = state.isRecovery
                    )

                    if (prs.isNotEmpty() && currentBaseline != null) {
                        val setWeightLb = (entity.weightKg ?: 0.0) * TrainingConfig.LB_PER_KG
                        val setVolLong = setVol.roundToLong()
                        val setE1rmLb = TrainingAnalyticsEngine.computeSetE1rmLb(
                            set = entity,
                            sortedBodyweights = sortedBodyweights,
                            isRecoveryWorkout = state.isRecovery
                        )?.roundToInt()
                        val setReps = entity.reps ?: 0

                        var nextBaseline: ExercisePrSummary = currentBaseline
                        for (cat in prs) {
                            // Strip superseded badge from any earlier set in this workout for the same category
                            winnerLocByKeyCategory[exKey to cat]?.let { (prevExIdx, prevSIdx) ->
                                val prevSet = mutableExerciseSets[prevExIdx][prevSIdx]
                                if (cat in prevSet.prsHit) {
                                    mutableExerciseSets[prevExIdx][prevSIdx] =
                                        prevSet.copy(prsHit = prevSet.prsHit - cat)
                                }
                            }
                            winnerLocByKeyCategory[exKey to cat] = exIdx to sIdx

                            nextBaseline = when (cat) {
                                PrCategory.HEAVIEST_WEIGHT -> nextBaseline.copy(
                                    heaviestWeightLb = maxOf(nextBaseline.heaviestWeightLb ?: 0.0, setWeightLb)
                                )
                                PrCategory.BEST_E1RM -> nextBaseline.copy(
                                    bestE1rmLb = maxOf(nextBaseline.bestE1rmLb ?: 0, setE1rmLb ?: 0)
                                )
                                PrCategory.BEST_SET_VOLUME -> nextBaseline.copy(
                                    bestSetVolumeLb = maxOf(nextBaseline.bestSetVolumeLb ?: 0L, setVolLong)
                                )
                                PrCategory.BEST_SESSION_VOLUME -> nextBaseline.copy(
                                    bestSessionVolumeLb = maxOf(nextBaseline.bestSessionVolumeLb ?: 0L, sessionVolLong)
                                )
                                PrCategory.BEST_REPS -> nextBaseline.copy(
                                    bestReps = maxOf(nextBaseline.bestReps ?: 0, setReps)
                                )
                            }
                        }
                        runningBestByKey[exKey] = nextBaseline
                    }
                    setsList[sIdx] = s.copy(prsHit = prs)
                }
            }
        }

        val updatedExercises = state.exercises.mapIndexed { exIdx, ex ->
            ex.copy(
                sets = mutableExerciseSets[exIdx],
                totalVolumeLb = perExerciseVol[exIdx].roundToLong()
            )
        }
        val totalPrs = updatedExercises.sumOf { ex -> ex.sets.sumOf { it.prsHit.size } }

        return state.copy(
            exercises = updatedExercises,
            totalVolumeLb = totalVol.roundToLong(),
            completedWorkingSets = workingCompleted,
            totalCompletedSets = allCompleted,
            totalPrCount = totalPrs
        )
    }

    fun toWorkoutSetEntity(
        state: ActiveWorkoutState,
        exIdx: Int,
        ex: ActiveExerciseItem,
        sIdx: Int,
        s: ActiveSetItem,
        endEpochMs: Long = System.currentTimeMillis()
    ): WorkoutSetEntity {
        val startIso = java.time.Instant.ofEpochMilli(state.startedAtMs).toString()
        val endIso = java.time.Instant.ofEpochMilli(maxOf(endEpochMs, state.startedAtMs)).toString()
        val weightKg = s.weightLb?.takeIf { it > 0.0 }?.let { lb ->
            round(lb * TrainingConfig.KG_PER_LB * 10000.0) / 10000.0
        }
        return WorkoutSetEntity(
            id = "${state.workoutId}_${exIdx}_${sIdx}",
            workoutId = state.workoutId,
            workoutTitle = state.title.trim().ifBlank { "Workout" },
            startTimeIso = startIso,
            endTimeIso = endIso,
            startEpochMs = state.startedAtMs,
            endEpochMs = maxOf(endEpochMs, state.startedAtMs),
            exerciseIndex = exIdx,
            exerciseTitle = ex.title,
            exerciseTemplateId = ex.exerciseTemplateId.takeIf { it.isNotBlank() },
            exerciseType = ex.loadBasis.toLegacyExerciseType(),
            exerciseNotes = ex.sessionNote.trim().ifBlank { null },
            setIndex = sIdx,
            setType = s.setType.lowercase(),
            weightKg = weightKg,
            reps = s.reps,
            rpe = s.rpe,
            durationSeconds = s.durationSeconds,
            distanceMeters = null,
            loadBasis = ex.loadBasis.key,
            bodyweightFactor = ex.bodyweightFactor,
            side = s.side,
            completedAtEpochMs = s.completedAtEpochMs,
            isCompleted = s.isCompleted
        )
    }

    fun formatPreviousSetLabel(
        weightLb: Double?,
        reps: Int?,
        durationSeconds: Int? = null,
        side: String? = null,
        isRecovery: Boolean = false
    ): String? {
        val parts = buildString {
            if (isRecovery) append("R ")
            if (!side.isNullOrBlank()) append("$side ")
            if (weightLb != null && weightLb > 0.0) {
                val r = roundHalfLb(weightLb)
                append(if (r % 1.0 == 0.0) r.toInt().toString() else "%.1f".format(r))
            } else if (reps != null && reps > 0) {
                append("BW")
            }
            if (reps != null && reps > 0) {
                append("×$reps")
            } else if (durationSeconds != null && durationSeconds > 0) {
                if (isNotEmpty()) append(" ")
                append("${durationSeconds}s")
            }
        }
        return parts.takeIf { it.isNotBlank() }
    }

    fun roundHalfLb(lb: Double): Double = round(lb * 2.0) / 2.0

    private fun replaceSet(
        exercises: List<ActiveExerciseItem>,
        exIdx: Int,
        sIdx: Int,
        updatedSet: ActiveSetItem
    ): List<ActiveExerciseItem> {
        val nextExercises = exercises.toMutableList()
        val ex = nextExercises[exIdx]
        val nextSets = ex.sets.toMutableList()
        nextSets[sIdx] = updatedSet
        nextExercises[exIdx] = ex.copy(sets = nextSets)
        return nextExercises
    }
}
