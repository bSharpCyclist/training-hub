package com.traininghub.app.data.workout

import android.content.Context
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.ble.AirBikeRecordingController
import com.traininghub.app.data.ble.BleRecordingService
import com.traininghub.app.data.ble.HrRecordingController
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.local.TrainingDao
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.hevy.HevyRoutineExerciseDto
import com.traininghub.app.data.repository.RoutineRepository
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.RoutineExerciseDraft
import com.traininghub.app.domain.model.RoutineSetDraft
import com.traininghub.app.domain.model.equipmentBadgeLabel
import com.traininghub.app.domain.model.equipmentEnum
import com.traininghub.app.domain.model.loadBasisEnum
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.ArrayDeque
import java.util.UUID

/**
 * App-scoped controller for the Live Active Workout Runner (and Completed Workout Editor).
 * Routes all mutations through [WorkoutCommand] with a 30-step Undo stack, crash-proof Room
 * checkpointing, auto-starting rest timer with audio/haptic cues, and auto-linked Garmin BLE HRM.
 */
class ActiveWorkoutController(
    context: Context,
    private val dao: TrainingDao,
    private val credentials: SecureCredentialStore,
    private val hrRecorder: HrRecordingController,
    private val airBikeRecorder: AirBikeRecordingController,
    private val routineRepository: RoutineRepository
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = NetworkModule.json
    private val audioCues = WorkoutAudioCues(appContext)

    private val _state = MutableStateFlow(ActiveWorkoutState())
    val state: StateFlow<ActiveWorkoutState> = _state.asStateFlow()

    private val _lastCompletedSummary = MutableStateFlow<CompletedWorkoutSummary?>(null)
    val lastCompletedSummary: StateFlow<CompletedWorkoutSummary?> = _lastCompletedSummary.asStateFlow()

    private val undoStack = ArrayDeque<Pair<ActiveWorkoutState, String>>()
    private var prBaselineByTemplateId: Map<String, ExercisePrSummary> = emptyMap()
    private var sortedBodyweights: List<BodyMeasurementEntity> = emptyList()
    private var cachedHistorySets: List<WorkoutSetEntity> = emptyList()
    private var cachedRecoveryWorkoutIds: Set<String> = emptySet()

    private var elapsedJob: Job? = null
    private var restTimerJob: Job? = null
    private var checkpointJob: Job? = null

    /**
     * Restores an interrupted `isInProgress = true` workout after an OS kill/reboot.
     */
    fun recoverInProgressWorkout() {
        scope.launch(Dispatchers.IO) {
            if (_state.value.isActive) return@launch
            val inProgress = dao.getInProgressWorkout() ?: return@launch
            val savedSets = dao.getSetsForWorkout(inProgress.id)
            val templates = dao.getAllExerciseTemplates().associateBy { it.id }
            refreshAnalyticsContext(excludeWorkoutId = inProgress.id)

            val grouped = savedSets.groupBy { it.exerciseIndex }.entries.sortedBy { it.key }
            val exercises = grouped.map { (_, exSets) ->
                val sorted = exSets.sortedBy { it.setIndex }
                val first = sorted.first()
                val tpl = first.exerciseTemplateId?.let { templates[it] }
                val prevSelection = findPreviousSessionForExercise(
                    templateId = first.exerciseTemplateId,
                    title = first.exerciseTitle,
                    forRecoveryWorkout = inProgress.isRecovery
                )
                val prevByIdx = prevSelection.sets.sortedBy { it.setIndex }
                ActiveExerciseItem(
                    exerciseTemplateId = first.exerciseTemplateId.orEmpty(),
                    title = first.exerciseTitle,
                    equipmentBadge = tpl?.equipmentBadgeLabel() ?: ExerciseEquipment.OTHER.displayLabel,
                    equipment = tpl?.equipmentEnum() ?: ExerciseEquipment.OTHER,
                    loadBasis = LoadBasis.fromRaw(first.loadBasis),
                    bodyweightFactor = first.bodyweightFactor,
                    restSeconds = tpl?.defaultRestSeconds ?: 90,
                    routineNotes = tpl?.notes.orEmpty(),
                    previousSessionNote = prevSelection.note,
                    sessionNote = first.exerciseNotes.orEmpty(),
                    sets = sorted.mapIndexed { idx, s ->
                        val prev = prevByIdx.getOrNull(idx)
                        val prevW = prev?.weightKg?.takeIf { it > 0.0 }?.let { ActiveWorkoutReducer.roundHalfLb(it * TrainingConfig.LB_PER_KG) }
                        val prevIsRecovery = prevSelection.isFromRecoverySession ||
                            prev?.setType.equals("recovery", ignoreCase = true)
                        ActiveSetItem(
                            setType = s.setType,
                            previousLabel = ActiveWorkoutReducer.formatPreviousSetLabel(
                                prevW,
                                prev?.reps,
                                prev?.durationSeconds,
                                prev?.side,
                                isRecovery = prevIsRecovery
                            ),
                            previousWeightLb = prevW,
                            previousReps = prev?.reps,
                            weightLb = s.weightKg?.takeIf { it > 0.0 }?.let { ActiveWorkoutReducer.roundHalfLb(it * TrainingConfig.LB_PER_KG) },
                            reps = s.reps,
                            rpe = s.rpe,
                            durationSeconds = s.durationSeconds,
                            side = s.side,
                            isCompleted = s.isCompleted,
                            completedAtEpochMs = s.completedAtEpochMs
                        )
                    }
                )
            }

            val now = System.currentTimeMillis()
            val initial = ActiveWorkoutState(
                isActive = true,
                isEditingCompleted = false,
                workoutId = inProgress.id,
                routineId = inProgress.routineId,
                title = inProgress.title,
                workoutNotes = inProgress.description.orEmpty(),
                startedAtMs = inProgress.startEpochMs,
                elapsedSec = ((now - inProgress.startEpochMs) / 1_000L).toInt().coerceAtLeast(0),
                exercises = exercises,
                hrAutoLinked = hrRecorder.recordingState.value.isRecording,
                isRecovery = inProgress.isRecovery
            )
            _state.value = ActiveWorkoutReducer.recomputeMetricsAndPrs(
                initial,
                prBaselineByTemplateId,
                sortedBodyweights
            )
            startElapsedTicker()
        }
    }

    suspend fun startFromRoutine(routine: RoutineEntity): Boolean {
        if (_state.value.isActive) return false
        return withContext(Dispatchers.IO) {
            val workoutId = "local_wk_${UUID.randomUUID()}"
            val startMs = System.currentTimeMillis()
            val isRecoveryRoutine = routine.isRecovery
            val templates = dao.getAllExerciseTemplates().associateBy { it.id }
            refreshAnalyticsContext(excludeWorkoutId = workoutId)

            val routineExercises = runCatching {
                json.decodeFromString<List<HevyRoutineExerciseDto>>(routine.exercisesJson)
            }.getOrDefault(emptyList())

            val activeExercises = routineExercises.map { exDto ->
                val tpl = templates[exDto.exerciseTemplateId]
                val basis = tpl?.loadBasisEnum() ?: LoadBasis.TOTAL_LOAD
                val isUni = basis == LoadBasis.UNILATERAL_SINGLE_SIDE
                val prevSelection = findPreviousSessionForExercise(
                    templateId = exDto.exerciseTemplateId,
                    title = exDto.title,
                    forRecoveryWorkout = isRecoveryRoutine
                )
                val prevByIdx = prevSelection.sets.sortedBy { it.setIndex }

                val rawSets = exDto.sets.mapIndexed { idx, rSet ->
                    val prev = prevByIdx.getOrNull(idx)
                    val prevW = prev?.weightKg?.takeIf { it > 0.0 }?.let { ActiveWorkoutReducer.roundHalfLb(it * TrainingConfig.LB_PER_KG) }
                    val targetW = rSet.weightKg?.takeIf { it > 0.0 }?.let { ActiveWorkoutReducer.roundHalfLb(it * TrainingConfig.LB_PER_KG) }
                    val targetRange = rSet.repRange?.let { rr ->
                        if (rr.start != rr.end) "${rr.start}–${rr.end}" else "${rr.start}"
                    }
                    val prevIsRecovery = prevSelection.isFromRecoverySession ||
                        prev?.setType.equals("recovery", ignoreCase = true)
                    ActiveSetItem(
                        setType = if (isRecoveryRoutine) "recovery" else rSet.type.lowercase(),
                        previousLabel = ActiveWorkoutReducer.formatPreviousSetLabel(
                            prevW,
                            prev?.reps,
                            prev?.durationSeconds,
                            prev?.side,
                            isRecovery = prevIsRecovery
                        ),
                        previousWeightLb = prevW,
                        previousReps = prev?.reps,
                        targetLabel = targetRange,
                        weightLb = targetW ?: prevW,
                        reps = rSet.reps ?: rSet.repRange?.start ?: prev?.reps,
                        durationSeconds = rSet.durationSeconds ?: prev?.durationSeconds,
                        side = prev?.side,
                        isCompleted = false
                    )
                }.ifEmpty {
                    listOf(ActiveSetItem(setType = if (isRecoveryRoutine) "recovery" else "normal"))
                }
                val sets = ActiveWorkoutReducer.assignUnilateralSides(rawSets, isUni)

                // Combine routine exercise note and template setup note cleanly in Layer 1
                val layer1Notes = listOfNotNull(
                    exDto.notes?.trim()?.takeIf { it.isNotBlank() },
                    tpl?.notes?.trim()?.takeIf { it.isNotBlank() && it != exDto.notes?.trim() }
                ).joinToString(" · ")

                ActiveExerciseItem(
                    exerciseTemplateId = exDto.exerciseTemplateId,
                    title = tpl?.title ?: exDto.title,
                    equipmentBadge = tpl?.equipmentBadgeLabel() ?: ExerciseEquipment.OTHER.displayLabel,
                    equipment = tpl?.equipmentEnum() ?: ExerciseEquipment.OTHER,
                    loadBasis = basis,
                    bodyweightFactor = tpl?.bodyweightFactor ?: 1.0,
                    supersetId = exDto.supersetId,
                    restSeconds = exDto.restSeconds ?: tpl?.defaultRestSeconds ?: 90,
                    routineNotes = layer1Notes,
                    previousSessionNote = prevSelection.note,
                    sessionNote = "",
                    sets = sets
                )
            }

            val autoHr = maybeAutoStartHr(workoutId)
            undoStack.clear()
            _lastCompletedSummary.value = null
            val initial = ActiveWorkoutState(
                isActive = true,
                isEditingCompleted = false,
                workoutId = workoutId,
                routineId = routine.id,
                routineTitle = routine.title,
                title = routine.title,
                workoutNotes = routine.notes.orEmpty(),
                startedAtMs = startMs,
                elapsedSec = 0,
                exercises = activeExercises,
                focusedExerciseIndex = 0,
                hrAutoLinked = autoHr,
                isRecovery = isRecoveryRoutine
            )
            _state.value = initial
            checkpointToRoomNow(initial)
            startElapsedTicker()
            BleRecordingService.start(appContext)
            true
        }
    }

    suspend fun startBlankWorkout(title: String = "Quick Workout", isRecovery: Boolean = false): Boolean {
        if (_state.value.isActive) return false
        return withContext(Dispatchers.IO) {
            val workoutId = "local_wk_${UUID.randomUUID()}"
            val startMs = System.currentTimeMillis()
            refreshAnalyticsContext(excludeWorkoutId = workoutId)
            val autoHr = maybeAutoStartHr(workoutId)

            undoStack.clear()
            _lastCompletedSummary.value = null
            val initial = ActiveWorkoutState(
                isActive = true,
                isEditingCompleted = false,
                workoutId = workoutId,
                routineId = null,
                title = title,
                startedAtMs = startMs,
                elapsedSec = 0,
                exercises = emptyList(),
                hrAutoLinked = autoHr,
                isRecovery = isRecovery
            )
            _state.value = initial
            checkpointToRoomNow(initial)
            startElapsedTicker()
            BleRecordingService.start(appContext)
            true
        }
    }

    /**
     * Opens an already-completed workout in edit mode so the user can fix weights, reps, notes,
     * or add/remove exercises & sets without altering HR recordings.
     */
    suspend fun startEditingCompletedWorkout(workoutId: String): Boolean {
        if (_state.value.isActive) return false
        return withContext(Dispatchers.IO) {
            val existing = dao.getWorkoutById(workoutId)
            val sets = dao.getSetsForWorkout(workoutId)
            if (existing == null && sets.isEmpty()) return@withContext false

            val templates = dao.getAllExerciseTemplates().associateBy { it.id }
            refreshAnalyticsContext(excludeWorkoutId = workoutId)

            val startMs = existing?.startEpochMs ?: sets.first().startEpochMs
            val endMs = existing?.endEpochMs ?: sets.first().endEpochMs
            val workoutTitle = existing?.title ?: sets.first().workoutTitle

            val grouped = sets.groupBy { it.exerciseIndex }.entries.sortedBy { it.key }
            val exercises = grouped.map { (_, exSets) ->
                val sorted = exSets.sortedBy { it.setIndex }
                val first = sorted.first()
                val tpl = first.exerciseTemplateId?.let { templates[it] }
                ActiveExerciseItem(
                    exerciseTemplateId = first.exerciseTemplateId.orEmpty(),
                    title = first.exerciseTitle,
                    equipmentBadge = tpl?.equipmentBadgeLabel() ?: ExerciseEquipment.OTHER.displayLabel,
                    equipment = tpl?.equipmentEnum() ?: ExerciseEquipment.OTHER,
                    loadBasis = LoadBasis.fromRaw(first.loadBasis),
                    bodyweightFactor = first.bodyweightFactor,
                    restSeconds = tpl?.defaultRestSeconds ?: 90,
                    routineNotes = tpl?.notes.orEmpty(),
                    previousSessionNote = null,
                    sessionNote = first.exerciseNotes.orEmpty(),
                    sets = sorted.map { s ->
                        ActiveSetItem(
                            setType = s.setType,
                            weightLb = s.weightKg?.takeIf { it > 0.0 }?.let { ActiveWorkoutReducer.roundHalfLb(it * TrainingConfig.LB_PER_KG) },
                            reps = s.reps,
                            rpe = s.rpe,
                            durationSeconds = s.durationSeconds,
                            side = s.side,
                            isCompleted = s.isCompleted,
                            completedAtEpochMs = s.completedAtEpochMs
                        )
                    }
                )
            }

            undoStack.clear()
            val editState = ActiveWorkoutState(
                isActive = true,
                isEditingCompleted = true,
                workoutId = workoutId,
                routineId = existing?.routineId,
                title = workoutTitle,
                workoutNotes = existing?.description.orEmpty(),
                startedAtMs = startMs,
                originalEndAtMs = endMs,
                elapsedSec = ((endMs - startMs) / 1_000L).toInt().coerceAtLeast(0),
                exercises = exercises,
                isRecovery = existing?.isRecovery == true
            )
            _state.value = ActiveWorkoutReducer.recomputeMetricsAndPrs(
                editState,
                prBaselineByTemplateId,
                sortedBodyweights
            )
            true
        }
    }

    fun dispatch(command: WorkoutCommand) {
        val current = _state.value
        if (!current.isActive) return

        if (command is WorkoutCommand.Undo) {
            val popped = undoStack.pollLast() ?: return
            val restored = popped.first.copy(
                elapsedSec = current.elapsedSec,
                restTimer = current.restTimer,
                canUndo = undoStack.isNotEmpty(),
                lastUndoDescription = undoStack.peekLast()?.second
            )
            _state.value = restored
            if (!restored.isEditingCompleted) scheduleCheckpoint(restored)
            return
        }

        val outcome = ActiveWorkoutReducer.reduce(
            state = current,
            command = command,
            prBaselineByTemplateId = prBaselineByTemplateId,
            sortedBodyweights = sortedBodyweights
        )

        if (outcome.recordUndoSnapshot && outcome.nextState != current) {
            if (undoStack.size >= MAX_UNDO_STEPS) undoStack.pollFirst()
            undoStack.addLast(current to (outcome.undoLabel ?: "Change"))
        }

        val nextWithUndo = outcome.nextState.copy(
            canUndo = undoStack.isNotEmpty(),
            lastUndoDescription = undoStack.peekLast()?.second
        )
        _state.value = nextWithUndo

        if ((outcome.hitNewPr || nextWithUndo.totalPrCount > current.totalPrCount) && !current.isEditingCompleted) {
            audioCues.playPrCue()
        }

        if (command is WorkoutCommand.SkipRestTimer) {
            restTimerJob?.cancel()
            restTimerJob = null
        } else if (outcome.startRestSeconds != null && outcome.startRestSeconds > 0) {
            startRestCountdown(outcome.startRestSeconds, outcome.restExerciseTitle.orEmpty())
        } else if (command is WorkoutCommand.AdjustRestTimer && !nextWithUndo.restTimer.isRunning) {
            restTimerJob?.cancel()
            restTimerJob = null
        }

        if (outcome.shouldCheckpoint && !nextWithUndo.isEditingCompleted) {
            scheduleCheckpoint(nextWithUndo)
        }
    }

    fun addExerciseByTemplate(template: ExerciseTemplateEntity) {
        scope.launch(Dispatchers.IO) {
            val prevSelection = findPreviousSessionForExercise(
                templateId = template.id,
                title = template.title,
                forRecoveryWorkout = _state.value.isRecovery
            )
            dispatch(
                WorkoutCommand.AddExercise(
                    template = template,
                    previousSets = prevSelection.sets,
                    previousNote = prevSelection.note,
                    previousIsRecovery = prevSelection.isFromRecoverySession
                )
            )
        }
    }

    fun swapExerciseByTemplate(exerciseIndex: Int, template: ExerciseTemplateEntity) {
        scope.launch(Dispatchers.IO) {
            val prevSelection = findPreviousSessionForExercise(
                templateId = template.id,
                title = template.title,
                forRecoveryWorkout = _state.value.isRecovery
            )
            dispatch(
                WorkoutCommand.SwapExercise(
                    exerciseIndex = exerciseIndex,
                    newTemplate = template,
                    previousSets = prevSelection.sets,
                    previousNote = prevSelection.note,
                    previousIsRecovery = prevSelection.isFromRecoverySession
                )
            )
        }
    }

    fun toggleWorkoutHrRecording(): Boolean {
        val current = _state.value
        if (!current.isActive || current.isEditingCompleted) return false
        return if (hrRecorder.recordingState.value.isRecording) {
            hrRecorder.stopRecordingAndSave(linkedWorkoutId = current.workoutId)
            _state.update { it.copy(hrAutoLinked = false) }
            false
        } else {
            val started = maybeAutoStartHr(current.workoutId)
            _state.update { it.copy(hrAutoLinked = started) }
            started
        }
    }

    suspend fun finishWorkout(
        finalTitle: String,
        finalNotes: String,
        updateSourceRoutine: Boolean = false
    ): Result<CompletedWorkoutSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val cur = _state.value
            require(cur.isActive) { "No active workout to finish." }

            val cleanTitle = finalTitle.trim().ifBlank { cur.title.ifBlank { "Workout" } }
            val cleanNotes = finalNotes.trim().ifBlank { null }
            val endMs = if (cur.isEditingCompleted) {
                cur.originalEndAtMs ?: System.currentTimeMillis()
            } else {
                System.currentTimeMillis()
            }

            // Filter to completed sets (or all sets with data if user edited an old workout)
            val exercisesWithCompletedSets = cur.exercises.mapIndexedNotNull { _, ex ->
                val kept = ex.sets.filter { it.isCompleted }
                if (kept.isEmpty()) null else ex.copy(sets = kept)
            }
            require(exercisesWithCompletedSets.isNotEmpty()) {
                "Complete at least one set before finishing the workout."
            }

            // Stop timers
            elapsedJob?.cancel()
            elapsedJob = null
            restTimerJob?.cancel()
            restTimerJob = null
            checkpointJob?.cancel()
            checkpointJob = null

            // Stop and hard-link Garmin BLE HR session if recording during live workout
            var linkedHrEntity = if (!cur.isEditingCompleted && hrRecorder.recordingState.value.isRecording) {
                val (savedHr, _) = hrRecorder.stopRecordingAndSaveSuspend(linkedWorkoutId = cur.workoutId)
                savedHr
            } else {
                null
            }
            // Also check if an HR session was already linked earlier during this workout
            if (linkedHrEntity == null) {
                linkedHrEntity = dao.getAllHrSessions().firstOrNull {
                    !it.isInProgress && it.sampleCount > 0 && it.linkedWorkoutId == cur.workoutId
                }
            }

            val startIso = Instant.ofEpochMilli(cur.startedAtMs).toString()
            val endIso = Instant.ofEpochMilli(maxOf(endMs, cur.startedAtMs)).toString()
            val existingWorkout = if (cur.isEditingCompleted) dao.getWorkoutById(cur.workoutId) else null

            val workoutEntity = WorkoutEntity(
                id = cur.workoutId,
                title = cleanTitle,
                description = cleanNotes,
                startTimeIso = existingWorkout?.startTimeIso ?: startIso,
                endTimeIso = existingWorkout?.endTimeIso ?: endIso,
                startEpochMs = cur.startedAtMs,
                endEpochMs = maxOf(endMs, cur.startedAtMs),
                updatedAtIso = Instant.now().toString(),
                source = existingWorkout?.source ?: ExerciseSource.LOCAL,
                routineId = cur.routineId,
                isInProgress = false,
                isRecovery = cur.isRecovery
            )

            val finalStateForExport = cur.copy(title = cleanTitle, workoutNotes = cleanNotes.orEmpty())
            val setEntities = mutableListOf<WorkoutSetEntity>()
            val prAchievements = mutableListOf<WorkoutPrAchievement>()

            exercisesWithCompletedSets.forEachIndexed { exIdx, ex ->
                ex.sets.forEachIndexed { sIdx, s ->
                    setEntities += ActiveWorkoutReducer.toWorkoutSetEntity(
                        state = finalStateForExport,
                        exIdx = exIdx,
                        ex = ex,
                        sIdx = sIdx,
                        s = s,
                        endEpochMs = endMs
                    )
                    if (s.prsHit.isNotEmpty()) {
                        val setSummary = ActiveWorkoutReducer.formatPreviousSetLabel(
                            s.weightLb, s.reps, s.durationSeconds, s.side
                        ).orEmpty()
                        prAchievements += WorkoutPrAchievement(
                            exerciseTitle = ex.title,
                            equipmentBadge = ex.equipmentBadge,
                            setSummary = setSummary,
                            categories = s.prsHit
                        )
                    }
                }
            }

            dao.replaceWorkoutsAndSets(listOf(workoutEntity), setEntities)

            // Optionally push today's weights/reps/exercises back into the source Routine
            var routineWasUpdated = false
            if (updateSourceRoutine && !cur.routineId.isNullOrBlank()) {
                val origRoutine = dao.getRoutineById(cur.routineId)
                if (origRoutine != null) {
                    val updatedDraft = RoutineDraft(
                        existingRoutineId = origRoutine.id,
                        title = origRoutine.title,
                        folderId = origRoutine.folderId,
                        notes = origRoutine.notes.orEmpty(),
                        isRecovery = cur.isRecovery,
                        exercises = exercisesWithCompletedSets.map { ex ->
                            RoutineExerciseDraft(
                                exerciseTemplateId = ex.exerciseTemplateId,
                                title = ex.title,
                                restSeconds = ex.restSeconds,
                                notes = ex.routineNotes,
                                supersetId = ex.supersetId,
                                useRepRanges = false,
                                sets = ex.sets.map { s ->
                                    RoutineSetDraft(
                                        type = s.setType,
                                        weightLb = s.weightLb,
                                        reps = s.reps,
                                        durationSeconds = s.durationSeconds
                                    )
                                }
                            )
                        }
                    )
                    routineWasUpdated = routineRepository.saveLocalRoutine(updatedDraft).isSuccess
                }
            }

            // Build summary with full HR + Exercise Timeline Overlay
            val hrSessions = listOfNotNull(linkedHrEntity)
            val logRows = TrainingAnalyticsEngine.computeWorkoutLog(
                sets = setEntities,
                sortedBodyweights = sortedBodyweights,
                liftHr = emptyList(),
                hrSessions = hrSessions,
                maxHrBpm = credentials.userMaxHrBpm,
                workouts = listOf(workoutEntity)
            )
            val workoutRow = logRows.first()
            val summary = CompletedWorkoutSummary(
                workoutId = cur.workoutId,
                workoutRow = workoutRow,
                prAchievements = prAchievements,
                hrDetail = workoutRow.hrDetail,
                exerciseBands = workoutRow.exerciseOverlayBands,
                routineUpdated = routineWasUpdated
            )

            undoStack.clear()
            _state.value = ActiveWorkoutState()
            _lastCompletedSummary.value = summary
            BleRecordingService.stopIfIdle(appContext)
            summary
        }
    }

    suspend fun discardWorkout() = withContext(Dispatchers.IO) {
        val cur = _state.value
        if (!cur.isActive) return@withContext

        elapsedJob?.cancel()
        elapsedJob = null
        restTimerJob?.cancel()
        restTimerJob = null
        checkpointJob?.cancel()
        checkpointJob = null

        if (!cur.isEditingCompleted) {
            if (cur.hrAutoLinked && hrRecorder.recordingState.value.isRecording) {
                hrRecorder.discardRecording()
            }
            dao.deleteWorkoutAndSets(cur.workoutId, deleteLinkedHr = true)
        }

        undoStack.clear()
        _state.value = ActiveWorkoutState()
        BleRecordingService.stopIfIdle(appContext)
    }

    fun clearCompletedSummary() {
        _lastCompletedSummary.value = null
    }

    private fun maybeAutoStartHr(workoutId: String): Boolean {
        if (!credentials.hasSavedHrDevice) return false
        if (airBikeRecorder.state.value.isRecording) return false
        return hrRecorder.startRecording(
            deviceAddress = credentials.savedHrDeviceAddress,
            deviceName = credentials.savedHrDeviceName,
            linkedWorkoutId = workoutId
        )
    }

    private suspend fun refreshAnalyticsContext(excludeWorkoutId: String) {
        val workouts = dao.getAllWorkouts()
        val recoveryIds = workouts.asSequence()
            .filter { it.isRecovery && it.id != excludeWorkoutId }
            .map { it.id }
            .toSet()
        val allSets = dao.getAllSets().filter { it.isCompleted && it.workoutId != excludeWorkoutId }
        val templates = dao.getAllExerciseTemplates()
        val bw = dao.getAllBodyMeasurements()
        val hcDaily = dao.getAllHealthConnectDaily()
        sortedBodyweights = TrainingAnalyticsEngine.mergeBodyweights(bw, hcDaily)
        cachedHistorySets = allSets
        cachedRecoveryWorkoutIds = recoveryIds
        prBaselineByTemplateId = TrainingAnalyticsEngine.computeAllExercisePrSummaries(
            templates = templates,
            allSets = allSets,
            sortedBodyweights = sortedBodyweights,
            recoveryWorkoutIds = recoveryIds
        )
    }

    private fun findPreviousSessionForExercise(
        templateId: String?,
        title: String,
        forRecoveryWorkout: Boolean = false
    ): PreviousSessionSelection = ActiveWorkoutReducer.selectPreviousSessionForExercise(
        historySets = cachedHistorySets,
        recoveryWorkoutIds = cachedRecoveryWorkoutIds,
        templateId = templateId,
        title = title,
        forRecoveryWorkout = forRecoveryWorkout
    )

    private fun startElapsedTicker() {
        elapsedJob?.cancel()
        elapsedJob = scope.launch {
            while (isActive && _state.value.isActive && !_state.value.isEditingCompleted) {
                delay(1_000L)
                val startMs = _state.value.startedAtMs
                val sec = ((System.currentTimeMillis() - startMs) / 1_000L).toInt().coerceAtLeast(0)
                _state.update { it.copy(elapsedSec = sec) }
            }
        }
    }

    private fun startRestCountdown(seconds: Int, exerciseTitle: String) {
        restTimerJob?.cancel()
        _state.update {
            it.copy(
                restTimer = RestTimerState(
                    isRunning = true,
                    remainingSec = seconds,
                    totalSec = seconds,
                    exerciseTitle = exerciseTitle
                )
            )
        }
        restTimerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val curRest = _state.value.restTimer
                if (!curRest.isRunning) break
                val next = curRest.remainingSec - 1
                if (next <= 0) {
                    _state.update { it.copy(restTimer = RestTimerState()) }
                    audioCues.playRestCompleteCue()
                    break
                } else {
                    _state.update { it.copy(restTimer = curRest.copy(remainingSec = next)) }
                }
            }
        }
    }

    private fun scheduleCheckpoint(snapshot: ActiveWorkoutState) {
        checkpointJob?.cancel()
        checkpointJob = scope.launch(Dispatchers.IO) {
            delay(300L)
            checkpointToRoomNow(snapshot)
        }
    }

    private suspend fun checkpointToRoomNow(snapshot: ActiveWorkoutState) {
        if (!snapshot.isActive || snapshot.isEditingCompleted) return
        val now = System.currentTimeMillis()
        val startIso = Instant.ofEpochMilli(snapshot.startedAtMs).toString()
        val endIso = Instant.ofEpochMilli(maxOf(now, snapshot.startedAtMs)).toString()
        val workoutEntity = WorkoutEntity(
            id = snapshot.workoutId,
            title = snapshot.title.trim().ifBlank { "Workout" },
            description = snapshot.workoutNotes.trim().ifBlank { null },
            startTimeIso = startIso,
            endTimeIso = endIso,
            startEpochMs = snapshot.startedAtMs,
            endEpochMs = maxOf(now, snapshot.startedAtMs),
            updatedAtIso = endIso,
            source = ExerciseSource.LOCAL,
            routineId = snapshot.routineId,
            isInProgress = true,
            isRecovery = snapshot.isRecovery
        )
        val setEntities = snapshot.exercises.flatMapIndexed { exIdx, ex ->
            ex.sets.mapIndexed { sIdx, s ->
                ActiveWorkoutReducer.toWorkoutSetEntity(snapshot, exIdx, ex, sIdx, s, now)
            }
        }
        dao.replaceWorkoutsAndSets(listOf(workoutEntity), setEntities)
    }

    companion object {
        private const val MAX_UNDO_STEPS = 30
    }
}
