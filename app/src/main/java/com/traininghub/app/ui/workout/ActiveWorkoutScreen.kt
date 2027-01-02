package com.traininghub.app.ui.workout

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.traininghub.app.data.ble.HrRecordingState
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.voice.VoiceSessionState
import com.traininghub.app.data.voice.VoiceTriggerMode
import com.traininghub.app.data.workout.ActiveExerciseItem
import com.traininghub.app.data.workout.ActiveSetItem
import com.traininghub.app.data.workout.ActiveWorkoutReducer
import com.traininghub.app.data.workout.ActiveWorkoutState
import com.traininghub.app.data.workout.RestTimerState
import com.traininghub.app.data.workout.WorkoutCommand
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.MuscleGroup
import com.traininghub.app.domain.model.TonalAttachment
import com.traininghub.app.domain.model.equipmentBadgeLabel
import com.traininghub.app.domain.model.equipmentEnum
import com.traininghub.app.domain.model.loadBasisEnum
import com.traininghub.app.domain.model.muscleEnum
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.exercises.EquipmentPill
import com.traininghub.app.ui.exercises.ExerciseEditorDialog
import com.traininghub.app.ui.exercises.equipmentBadgeColor
import com.traininghub.app.ui.theme.ChartPalette

@Composable
fun ActiveWorkoutScreen(
    state: ActiveWorkoutState,
    hrRecordingState: HrRecordingState,
    voiceState: VoiceSessionState = VoiceSessionState(),
    hasGeminiKey: Boolean = false,
    hasSavedHrDevice: Boolean,
    userMaxHrBpm: Int,
    templates: List<ExerciseTemplateEntity>,
    prSummaries: Map<String, ExercisePrSummary>,
    hasHealthConnectConnected: Boolean,
    defaultAutoShareHealthConnect: Boolean,
    errorMessage: String?,
    onMinimize: () -> Unit,
    onDispatch: (WorkoutCommand) -> Unit,
    onToggleHrRecording: () -> Unit,
    onVoiceMicTap: () -> Unit = {},
    onVoicePermissionGranted: (triggerMicAfter: Boolean) -> Unit = {},
    onSelectVoiceTriggerMode: (VoiceTriggerMode) -> Unit = {},
    onToggleVoiceReadback: (Boolean) -> Unit = {},
    onToggleVoiceGeminiFallback: (Boolean) -> Unit = {},
    onToggleVoiceWakeWord: (Boolean) -> Unit = {},
    onUndoVoiceAction: () -> Unit = {},
    onDismissVoiceBanner: () -> Unit = {},
    onAddExercise: (ExerciseTemplateEntity) -> Unit,
    onSwapExercise: (Int, ExerciseTemplateEntity) -> Unit,
    onSaveExerciseSettings: (
        existingId: String,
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
        applyToPastSets: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onCreateLocalExercise: (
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
        onCreated: (ExerciseTemplateEntity) -> Unit
    ) -> Unit,
    onFinishWorkout: (title: String, notes: String, updateRoutine: Boolean, shareHealthConnect: Boolean) -> Unit,
    onDiscardWorkout: () -> Unit
) {
    val context = LocalContext.current
    var showFinishDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showVoiceSettingsDialog by remember { mutableStateOf(false) }
    var pendingMicTriggerAfterGrant by remember { mutableStateOf(false) }
    var pickerTargetIndex by remember { mutableStateOf<Int?>(null) } // -1 = add, >=0 = swap
    var createExerciseTargetIndex by remember { mutableStateOf<Int?>(null) }
    var rpePickerTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var restEditorExerciseIndex by remember { mutableStateOf<Int?>(null) }
    var editingExerciseTemplate by remember { mutableStateOf<ExerciseTemplateEntity?>(null) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldTrigger = pendingMicTriggerAfterGrant
        pendingMicTriggerAfterGrant = false
        if (granted) {
            onVoicePermissionGranted(shouldTrigger)
        }
    }

    fun requestAudioAndRun(triggerMicAfter: Boolean, action: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingMicTriggerAfterGrant = triggerMicAfter
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val templateById = remember(templates) { templates.associateBy { it.id } }

    val sortedActiveTemplates = remember(templates, prSummaries) {
        templates
            .filter { !it.isArchived }
            .sortedWith(
                compareByDescending<ExerciseTemplateEntity> { prSummaries[it.id]?.lastPerformedMs != null }
                    .thenByDescending { prSummaries[it.id]?.lastPerformedMs ?: 0L }
                    .thenByDescending { prSummaries[it.id]?.totalSessions ?: 0 }
                    .thenBy { it.title.lowercase() }
            )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TrainingHubTopBar(
                title = state.title.ifBlank { "Active Workout" },
                subtitle = if (state.isEditingCompleted) {
                    "Editing logged workout · ${Formatters.dayWithDow(state.startedAtMs)}"
                } else {
                    "${Formatters.mmss(state.elapsedSec)} elapsed · ${state.completedWorkingSets} working sets"
                },
                navigationIcon = {
                    IconButton(onClick = onMinimize) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Minimize workout")
                    }
                },
                actions = {
                    if (state.canUndo) {
                        IconButton(onClick = { onDispatch(WorkoutCommand.Undo) }) {
                            Icon(
                                Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Undo ${state.lastUndoDescription.orEmpty()}"
                            )
                        }
                    }
                    IconButton(onClick = { showRenameDialog = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename workout")
                    }
                    Button(
                        onClick = { showFinishDialog = true },
                        enabled = state.totalCompletedSets > 0,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(if (state.isEditingCompleted) "Save" else "Finish")
                    }
                }
            )
        },
        bottomBar = {
            if (!state.isEditingCompleted) {
                VoiceLoggingBottomDock(
                    voiceState = voiceState,
                    focusedExerciseTitle = state.exercises.getOrNull(state.focusedExerciseIndex)?.title,
                    onMicTap = { requestAudioAndRun(triggerMicAfter = true) { onVoiceMicTap() } },
                    onOpenVoiceSettings = { showVoiceSettingsDialog = true },
                    onUndoVoiceAction = onUndoVoiceAction,
                    onDismissBanner = onDismissVoiceBanner
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Live KPI + Garmin HR status strip
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiveMetricChip(
                        label = "Volume",
                        value = "${Formatters.commaLong(state.totalVolumeLb)} lb",
                        modifier = Modifier.weight(1f)
                    )
                    LiveMetricChip(
                        label = "Sets",
                        value = "${state.completedWorkingSets}",
                        modifier = Modifier.weight(0.65f)
                    )
                    LiveMetricChip(
                        label = "PRs",
                        value = "${state.totalPrCount}",
                        valueColor = if (state.totalPrCount > 0) ChartPalette.SeriesGold else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(0.6f)
                    )
                    if (!state.isEditingCompleted && hasSavedHrDevice) {
                        val isHrOn = hrRecordingState.isRecording
                        val liveBpm = hrRecordingState.liveBpm
                        val zone = liveBpm?.let { TrainingAnalyticsEngine.hrZoneForBpm(it, userMaxHrBpm) }
                        Surface(
                            color = if (isHrOn) {
                                ChartPalette.SeriesRose.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable(onClick = onToggleHrRecording)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isHrOn) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Toggle Heart Rate Recording",
                                    tint = if (isHrOn) ChartPalette.SeriesRose else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = when {
                                        !isHrOn -> "HR Off"
                                        liveBpm != null && zone != null -> "$liveBpm · Z$zone"
                                        else -> "HR..."
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isHrOn) ChartPalette.SeriesRose else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Recovery / Deload mode bar (live or editing completed workout)
            Surface(
                color = if (state.isRecovery) {
                    ChartPalette.SeriesTeal.copy(alpha = 0.12f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.isRecovery,
                        onClick = { onDispatch(WorkoutCommand.SetWorkoutRecovery(!state.isRecovery)) },
                        label = {
                            Text(
                                text = "Recovery Workout",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ChartPalette.SeriesTeal.copy(alpha = 0.22f),
                            selectedLabelColor = ChartPalette.SeriesTeal
                        )
                    )
                    Text(
                        text = if (state.isRecovery) {
                            "Excluded from e1RM & PRs · counts in volume"
                        } else {
                            "Marks all sets Recovery (R)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isRecovery) ChartPalette.SeriesTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Sticky Rest Timer bar
            AnimatedVisibility(visible = state.restTimer.isRunning) {
                RestTimerBanner(
                    restTimer = state.restTimer,
                    onAdjust = { onDispatch(WorkoutCommand.AdjustRestTimer(it)) },
                    onSkip = { onDispatch(WorkoutCommand.SkipRestTimer) }
                )
            }

            // Live PR celebration banner
            AnimatedVisibility(visible = !state.lastPrBanner.isNullOrBlank()) {
                Surface(
                    color = ChartPalette.SeriesGold.copy(alpha = 0.18f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.EmojiEvents,
                            contentDescription = null,
                            tint = ChartPalette.SeriesGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = state.lastPrBanner.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onDispatch(WorkoutCommand.ClearPrBanner) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(14.dp)
            ) {
                if (state.exercises.isEmpty()) {
                    item(key = "empty_workout_hint") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Ready to lift",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Tap Add Exercise below to start logging sets. Your previous weights, reps & notes appear automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(state.exercises, key = { _, ex -> ex.localKey }) { exIdx, ex ->
                        val prevSs = state.exercises.getOrNull(exIdx - 1)?.supersetId
                        val nextSs = state.exercises.getOrNull(exIdx + 1)?.supersetId
                        val isContinuedFromPrev = ex.supersetId != null && ex.supersetId == prevSs
                        val isLinkedToNext = ex.supersetId != null && ex.supersetId == nextSs
                        val pairedTitles = if (ex.supersetId != null) {
                            state.exercises.mapIndexedNotNull { idx, other ->
                                if (idx != exIdx && other.supersetId == ex.supersetId) other.title else null
                            }
                        } else emptyList()

                        val curSs = ex.supersetId
                        if (isContinuedFromPrev && curSs != null) {
                            ActiveSupersetConnector(supersetId = curSs)
                        }

                        val matchedTemplate = templateById[ex.exerciseTemplateId]
                        ActiveExerciseCard(
                            index = exIdx,
                            total = state.exercises.size,
                            exercise = ex,
                            isFocused = exIdx == state.focusedExerciseIndex,
                            pairedTitles = pairedTitles,
                            isContinuedFromPrev = isContinuedFromPrev,
                            isLinkedToNext = isLinkedToNext,
                            hasExerciseTemplate = matchedTemplate != null,
                            onFocus = { onDispatch(WorkoutCommand.FocusExercise(exIdx)) },
                            onOpenExerciseSettings = {
                                matchedTemplate?.let { editingExerciseTemplate = it }
                            },
                            onUpdateSetValues = { sIdx, w, reps, rpe, dur, side ->
                                onDispatch(
                                    WorkoutCommand.UpdateSetValues(
                                        exerciseIndex = exIdx,
                                        setIndex = sIdx,
                                        weightLb = w,
                                        reps = reps,
                                        rpe = rpe,
                                        durationSeconds = dur,
                                        side = side
                                    )
                                )
                            },
                            onCopyPrevious = { sIdx ->
                                onDispatch(WorkoutCommand.CopyPreviousToSet(exIdx, sIdx))
                            },
                            onUpdateSetType = { sIdx, newType ->
                                onDispatch(WorkoutCommand.UpdateSetType(exIdx, sIdx, newType))
                            },
                            onToggleCompleted = { sIdx ->
                                onDispatch(WorkoutCommand.ToggleSetCompleted(exIdx, sIdx))
                            },
                            onPickRpe = { sIdx -> rpePickerTarget = exIdx to sIdx },
                            onAddSet = { onDispatch(WorkoutCommand.AddSet(exIdx)) },
                            onDeleteSet = { sIdx -> onDispatch(WorkoutCommand.DeleteSet(exIdx, sIdx)) },
                            onUpdateSessionNote = { note ->
                                onDispatch(WorkoutCommand.UpdateExerciseSessionNote(exIdx, note))
                            },
                            onSwapExercise = { pickerTargetIndex = exIdx },
                            onEditRestTimer = { restEditorExerciseIndex = exIdx },
                            onSetSuperset = { ssId ->
                                onDispatch(WorkoutCommand.SetExerciseSuperset(exIdx, ssId))
                            },
                            onMoveUp = {
                                if (exIdx > 0) onDispatch(WorkoutCommand.MoveExercise(exIdx, exIdx - 1))
                            },
                            onMoveDown = {
                                if (exIdx < state.exercises.lastIndex) {
                                    onDispatch(WorkoutCommand.MoveExercise(exIdx, exIdx + 1))
                                }
                            },
                            onRemove = { onDispatch(WorkoutCommand.RemoveExercise(exIdx)) }
                        )

                        if (!isLinkedToNext) {
                            Spacer(Modifier.height(14.dp))
                        }
                    }
                }

                item(key = "add_exercise_action") {
                    Button(
                        onClick = { pickerTargetIndex = -1 },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Exercise")
                    }
                }

                item(key = "discard_action") {
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = { showDiscardDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        Text(
                            text = if (state.isEditingCompleted) "Cancel Editing" else "Discard Workout",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    // Rename Workout Dialog
    if (showRenameDialog) {
        var newTitle by remember(state.title) { mutableStateOf(state.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Workout Title") },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newTitle.isNotBlank()) {
                            onDispatch(WorkoutCommand.UpdateTitle(newTitle.trim()))
                        }
                        showRenameDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Finish Workout Dialog
    if (showFinishDialog) {
        var titleText by remember(state.title) { mutableStateOf(state.title) }
        var notesText by remember(state.workoutNotes) { mutableStateOf(state.workoutNotes) }
        var updateRoutine by remember(state.routineId) { mutableStateOf(false) }
        var shareHc by remember(defaultAutoShareHealthConnect) {
            mutableStateOf(!state.isEditingCompleted && hasHealthConnectConnected && defaultAutoShareHealthConnect)
        }

        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            title = { Text(if (state.isEditingCompleted) "Save Workout Changes" else "Finish Workout") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${Formatters.mmss(state.elapsedSec)} · ${state.completedWorkingSets} ${if (state.isRecovery) "recovery sets" else "working sets"} · ${Formatters.commaLong(state.totalVolumeLb)} lb${if (state.totalPrCount > 0) " · ${state.totalPrCount} PRs 🏆" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        label = { Text("Workout title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notesText,
                        onValueChange = { notesText = it },
                        label = { Text("Overall session notes (optional)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDispatch(WorkoutCommand.SetWorkoutRecovery(!state.isRecovery)) }
                    ) {
                        Checkbox(
                            checked = state.isRecovery,
                            onCheckedChange = { onDispatch(WorkoutCommand.SetWorkoutRecovery(it)) }
                        )
                        Column {
                            Text(
                                text = "Recovery / Deload workout",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Counts in volume; excluded from e1RM & PRs",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!state.isEditingCompleted && !state.routineId.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { updateRoutine = !updateRoutine }
                        ) {
                            Checkbox(checked = updateRoutine, onCheckedChange = { updateRoutine = it })
                            Column {
                                Text(
                                    text = "Update routine with today's changes",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Saves today's weights, reps & exercises back to \"${state.routineTitle ?: "Routine"}\"",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (!state.isEditingCompleted && hasHealthConnectConnected) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { shareHc = !shareHc }
                        ) {
                            Checkbox(checked = shareHc, onCheckedChange = { shareHc = it })
                            Text(
                                text = "Share workout & HR to Google Health",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFinishDialog = false
                        onFinishWorkout(titleText, notesText, updateRoutine, shareHc)
                    }
                ) { Text(if (state.isEditingCompleted) "Save Changes" else "Finish & Save") }
            },
            dismissButton = {
                TextButton(onClick = { showFinishDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Discard Confirmation Dialog
    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(if (state.isEditingCompleted) "Cancel Editing?" else "Discard Workout?") },
            text = {
                Text(
                    if (state.isEditingCompleted) {
                        "Your unsaved edits to this past workout will be discarded."
                    } else {
                        "Discard this in-progress workout and all logged sets? This cannot be undone."
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDiscardDialog = false
                        onDiscardWorkout()
                    }
                ) { Text(if (state.isEditingCompleted) "Discard Edits" else "Discard") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text("Keep Going") }
            }
        )
    }

    // RPE Picker Dialog
    rpePickerTarget?.let { (exIdx, sIdx) ->
        val ex = state.exercises.getOrNull(exIdx)
        val set = ex?.sets?.getOrNull(sIdx)
        if (ex != null && set != null) {
            val rpeOptions = listOf(6.0, 6.5, 7.0, 7.5, 8.0, 8.5, 9.0, 9.5, 10.0)
            AlertDialog(
                onDismissRequest = { rpePickerTarget = null },
                title = { Text("Set RPE — ${ex.title}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Rate of Perceived Exertion (10 = max effort, 8 = ~2 reps in reserve)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = set.rpe == null,
                                onClick = {
                                    onDispatch(
                                        WorkoutCommand.UpdateSetValues(
                                            exIdx, sIdx, set.weightLb, set.reps, null, set.durationSeconds, set.side
                                        )
                                    )
                                    rpePickerTarget = null
                                },
                                label = { Text("None") }
                            )
                            rpeOptions.forEach { v ->
                                FilterChip(
                                    selected = set.rpe == v,
                                    onClick = {
                                        onDispatch(
                                            WorkoutCommand.UpdateSetValues(
                                                exIdx, sIdx, set.weightLb, set.reps, v, set.durationSeconds, set.side
                                            )
                                        )
                                        rpePickerTarget = null
                                    },
                                    label = { Text(if (v % 1.0 == 0.0) v.toInt().toString() else "$v") }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { rpePickerTarget = null }) { Text("Close") }
                }
            )
        }
    }

    // Rest Timer Editor Dialog for an Exercise
    restEditorExerciseIndex?.let { exIdx ->
        val ex = state.exercises.getOrNull(exIdx)
        if (ex != null) {
            val presets = listOf(0, 45, 60, 90, 120, 150, 180, 240)
            AlertDialog(
                onDismissRequest = { restEditorExerciseIndex = null },
                title = { Text("Rest Timer — ${ex.title}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (ex.loadBasis == LoadBasis.UNILATERAL_SINGLE_SIDE) {
                                "Auto-starts after both Left and Right working sets are checked off."
                            } else {
                                "Auto-starts when you check off a working set."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            presets.forEach { sec ->
                                FilterChip(
                                    selected = ex.restSeconds == sec,
                                    onClick = {
                                        onDispatch(WorkoutCommand.UpdateExerciseRestSeconds(exIdx, sec))
                                        restEditorExerciseIndex = null
                                    },
                                    label = { Text(if (sec == 0) "Off" else Formatters.mmss(sec)) }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { restEditorExerciseIndex = null }) { Text("Close") }
                }
            )
        }
    }

    // Recent-First Exercise Library Picker (Add or Swap)
    pickerTargetIndex?.let { targetIdx ->
        var query by remember { mutableStateOf("") }
        val filtered = remember(query, sortedActiveTemplates) {
            val q = query.trim()
            if (q.isBlank()) sortedActiveTemplates.take(60)
            else sortedActiveTemplates.filter { tpl ->
                tpl.title.contains(q, ignoreCase = true) ||
                    tpl.equipmentBadgeLabel().contains(q, ignoreCase = true) ||
                    tpl.muscleEnum().displayLabel.contains(q, ignoreCase = true) ||
                    (tpl.variantTag?.contains(q, ignoreCase = true) == true)
            }.take(60)
        }
        val hasRecent = remember(query, filtered, prSummaries) {
            query.isBlank() && filtered.any { prSummaries[it.id]?.lastPerformedMs != null }
        }

        AlertDialog(
            onDismissRequest = { pickerTargetIndex = null },
            title = { Text(if (targetIdx == -1) "Add Exercise" else "Swap Exercise") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        placeholder = { Text("Search name, Tonal, dumbbell, muscle...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (hasRecent) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                            Text(
                                text = "Most recently used shown first",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 310.dp)) {
                        items(filtered, key = { it.id }) { tpl ->
                            val pr = prSummaries[tpl.id]
                            val recentPart = pr?.lastPerformedMs?.let { " · Last ${Formatters.shortDate(it)}" }.orEmpty()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (targetIdx == -1) onAddExercise(tpl)
                                        else onSwapExercise(targetIdx, tpl)
                                        pickerTargetIndex = null
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = tpl.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    EquipmentPill(
                                        label = tpl.equipmentBadgeLabel(),
                                        color = equipmentBadgeColor(tpl.equipmentEnum())
                                    )
                                }
                                Text(
                                    text = "${tpl.muscleEnum().displayLabel} · ${tpl.loadBasisEnum().inputHint}$recentPart",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (recentPart.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerTargetIndex = null
                        createExerciseTargetIndex = targetIdx
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Exercise")
                }
            },
            dismissButton = {
                TextButton(onClick = { pickerTargetIndex = null }) { Text("Close") }
            }
        )
    }

    // Inline Create New Local Exercise
    createExerciseTargetIndex?.let { targetIdx ->
        ExerciseEditorDialog(
            initial = null,
            onDismiss = { createExerciseTargetIndex = null },
            onSave = { title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, _ ->
                onCreateLocalExercise(
                    title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes
                ) { created ->
                    if (targetIdx == -1) onAddExercise(created)
                    else onSwapExercise(targetIdx, created)
                }
                createExerciseTargetIndex = null
            }
        )
    }

    // Long-press / Menu Exercise Settings Dialog (updates template + active workout live)
    editingExerciseTemplate?.let { tpl ->
        ExerciseEditorDialog(
            initial = tpl,
            onDismiss = { editingExerciseTemplate = null },
            onSave = { title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, applyToPast ->
                onSaveExerciseSettings(
                    tpl.id, title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, applyToPast
                )
                editingExerciseTemplate = null
            }
        )
    }

    if (showVoiceSettingsDialog) {
        VoiceSettingsAndGuideDialog(
            voiceState = voiceState,
            hasGeminiKey = hasGeminiKey,
            onSelectTriggerMode = { mode ->
                if (mode == VoiceTriggerMode.BLUETOOTH_BUTTON || mode == VoiceTriggerMode.CONTINUOUS_HANDS_FREE) {
                    requestAudioAndRun(triggerMicAfter = false) {
                        onSelectVoiceTriggerMode(mode)
                    }
                } else {
                    onSelectVoiceTriggerMode(mode)
                }
            },
            onToggleReadback = onToggleVoiceReadback,
            onToggleGeminiFallback = onToggleVoiceGeminiFallback,
            onToggleWakeWord = onToggleVoiceWakeWord,
            onDismiss = { showVoiceSettingsDialog = false }
        )
    }
}

@Composable
private fun LiveMetricChip(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1
        )
    }
}

@Composable
private fun RestTimerBanner(
    restTimer: RestTimerState,
    onAdjust: (Int) -> Unit,
    onSkip: () -> Unit
) {
    val progress = if (restTimer.totalSec > 0) {
        (restTimer.remainingSec.toFloat() / restTimer.totalSec.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Rest ${Formatters.mmss(restTimer.remainingSec)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (restTimer.exerciseTitle.isNotBlank()) {
                        Text(
                            text = restTimer.exerciseTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TextButton(onClick = { onAdjust(-15) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("-15s")
                }
                TextButton(onClick = { onAdjust(+15) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("+15s")
                }
                OutlinedButton(
                    onClick = onSkip,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Skip")
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
    }
}

private fun activeSupersetName(supersetId: Int): String = when (supersetId) {
    1 -> "Superset A"
    2 -> "Superset B"
    3 -> "Superset C"
    else -> "Superset $supersetId"
}

private fun activeSupersetColor(supersetId: Int): Color = when (supersetId) {
    1 -> ChartPalette.SeriesViolet
    2 -> ChartPalette.SeriesTeal
    3 -> ChartPalette.SeriesOrange
    else -> ChartPalette.SeriesBlue
}

@Composable
private fun ActiveSupersetConnector(supersetId: Int) {
    val accent = activeSupersetColor(supersetId)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(20.dp)
                .background(accent)
        )
        Spacer(Modifier.width(8.dp))
        Surface(
            color = accent.copy(alpha = 0.14f),
            shape = RoundedCornerShape(999.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.Link, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
                Text(
                    text = "Paired in ${activeSupersetName(supersetId)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActiveExerciseCard(
    index: Int,
    total: Int,
    exercise: ActiveExerciseItem,
    isFocused: Boolean,
    pairedTitles: List<String>,
    isContinuedFromPrev: Boolean,
    isLinkedToNext: Boolean,
    hasExerciseTemplate: Boolean,
    onFocus: () -> Unit,
    onOpenExerciseSettings: () -> Unit,
    onUpdateSetValues: (Int, Double?, Int?, Double?, Int?, String?) -> Unit,
    onCopyPrevious: (Int) -> Unit,
    onUpdateSetType: (Int, String) -> Unit,
    onToggleCompleted: (Int) -> Unit,
    onPickRpe: (Int) -> Unit,
    onAddSet: () -> Unit,
    onDeleteSet: (Int) -> Unit,
    onUpdateSessionNote: (String) -> Unit,
    onSwapExercise: () -> Unit,
    onEditRestTimer: () -> Unit,
    onSetSuperset: (Int?) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var supersetSubmenu by remember { mutableStateOf(false) }
    var showSessionNoteField by remember(exercise.localKey) {
        mutableStateOf(exercise.sessionNote.isNotBlank())
    }

    val ssId = exercise.supersetId
    val ssColor = ssId?.let { activeSupersetColor(it) }
    val cardShape = RoundedCornerShape(
        topStart = if (isContinuedFromPrev) 6.dp else 14.dp,
        topEnd = if (isContinuedFromPrev) 6.dp else 14.dp,
        bottomStart = if (isLinkedToNext) 6.dp else 14.dp,
        bottomEnd = if (isLinkedToNext) 6.dp else 14.dp
    )
    val weightHeader = when (exercise.loadBasis) {
        LoadBasis.PER_HAND_BILATERAL -> "lb/hand"
        LoadBasis.UNILATERAL_SINGLE_SIDE -> "lb (L/R)"
        LoadBasis.BODYWEIGHT_WEIGHTED -> "+lb"
        LoadBasis.BODYWEIGHT_ASSISTED -> "-lb"
        LoadBasis.BODYWEIGHT_ONLY -> "BW"
        LoadBasis.REPS_ONLY -> "lb (opt)"
        else -> "lb"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isFocused) 2.dp else 1.dp),
        border = when {
            ssColor != null -> BorderStroke(1.25.dp, ssColor.copy(alpha = 0.55f))
            isFocused -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            else -> null
        },
        shape = cardShape,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onFocus,
                onLongClick = if (hasExerciseTemplate) onOpenExerciseSettings else null
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            if (ssColor != null) {
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .fillMaxHeight()
                        .background(ssColor)
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Superset banner
                if (ssId != null && ssColor != null) {
                    Surface(
                        color = ssColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.Link, contentDescription = null, tint = ssColor, modifier = Modifier.size(13.dp))
                            Text(
                                text = if (pairedTitles.isEmpty()) activeSupersetName(ssId)
                                else "${activeSupersetName(ssId)} · Paired with ${pairedTitles.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ssColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Title + equipment + overflow menu (long-press anywhere on header opens Exercise Settings)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .combinedClickable(
                                onClick = onFocus,
                                onLongClick = if (hasExerciseTemplate) onOpenExerciseSettings else null
                            )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${index + 1}. ${exercise.title}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (exercise.totalVolumeLb > 0L) {
                                Text(
                                    text = "${Formatters.commaLong(exercise.totalVolumeLb)} lb",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            EquipmentPill(
                                label = exercise.equipmentBadge,
                                color = equipmentBadgeColor(exercise.equipment)
                            )
                            val restLabel = if (exercise.restSeconds > 0) {
                                val suffix = if (exercise.loadBasis == LoadBasis.UNILATERAL_SINGLE_SIDE) " (after L+R)" else ""
                                "Rest ${Formatters.mmss(exercise.restSeconds)}$suffix"
                            } else {
                                "Rest Off"
                            }
                            Text(
                                text = "${exercise.loadBasis.inputHint} · $restLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Exercise options")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = {
                                menuExpanded = false
                                supersetSubmenu = false
                            }
                        ) {
                            if (supersetSubmenu) {
                                listOf(
                                    null to "No Superset (Standalone)",
                                    1 to "Superset A",
                                    2 to "Superset B",
                                    3 to "Superset C"
                                ).forEach { (idVal, label) ->
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            if (idVal != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(10.dp)
                                                        .clip(CircleShape)
                                                        .background(activeSupersetColor(idVal))
                                                )
                                            }
                                        },
                                        text = { Text(label) },
                                        onClick = {
                                            onSetSuperset(idVal)
                                            menuExpanded = false
                                            supersetSubmenu = false
                                        }
                                    )
                                }
                            } else {
                                if (hasExerciseTemplate) {
                                    DropdownMenuItem(
                                        text = { Text("Exercise Settings") },
                                        leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onOpenExerciseSettings()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Swap Exercise") },
                                    leadingIcon = { Icon(Icons.Default.SwapHoriz, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onSwapExercise()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Rest Timer (${if (exercise.restSeconds > 0) Formatters.mmss(exercise.restSeconds) else "Off"})") },
                                    leadingIcon = { Icon(Icons.Default.Timer, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onEditRestTimer()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Superset Group") },
                                    leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                                    onClick = { supersetSubmenu = true }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (showSessionNoteField) "Hide Session Note" else "Add Workout Note") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null) },
                                    onClick = {
                                        showSessionNoteField = !showSessionNoteField
                                        menuExpanded = false
                                    }
                                )
                                if (index > 0) {
                                    DropdownMenuItem(
                                        text = { Text("Move Up") },
                                        leadingIcon = { Icon(Icons.Default.ArrowUpward, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onMoveUp()
                                        }
                                    )
                                }
                                if (index < total - 1) {
                                    DropdownMenuItem(
                                        text = { Text("Move Down") },
                                        leadingIcon = { Icon(Icons.Default.ArrowDownward, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onMoveDown()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Remove Exercise") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onRemove()
                                    }
                                )
                            }
                        }
                    }
                }

                // Layer 1: Persistent Setup / Routine Notes
                if (exercise.routineNotes.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Setup: ${exercise.routineNotes}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }

                // Previous Session's Live Note
                if (!exercise.previousSessionNote.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Last time: ${exercise.previousSessionNote}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }

                // Layer 2: Today's Editable Live Session Note
                if (showSessionNoteField) {
                    OutlinedTextField(
                        value = exercise.sessionNote,
                        onValueChange = onUpdateSessionNote,
                        label = { Text("Today's workout note") },
                        placeholder = { Text("How it felt, form cue, tweak for next time...") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))

                // Set table header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Set", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(44.dp))
                    Text("Prev", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(64.dp))
                    Text(weightHeader, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(4.dp))
                    Text("Reps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.8f))
                    Spacer(Modifier.width(44.dp))
                }

                // Sets list with working-set numbering (W / 1 / 2 / 3 / D / F; per-side 1L, 1R, 2L, 2R for unilateral)
                val workingNumbers = remember(exercise.sets) {
                    ActiveWorkoutReducer.computeWorkingSetDisplayNumbers(exercise.sets)
                }
                exercise.sets.forEachIndexed { sIdx, set ->
                    val wNum = workingNumbers.getOrNull(sIdx)
                    ActiveSetRow(
                        set = set,
                        workingSetNumber = wNum,
                        isUnilateral = exercise.loadBasis == LoadBasis.UNILATERAL_SINGLE_SIDE,
                        canDelete = exercise.sets.size > 1,
                        onUpdateValues = { w, r, dur, side ->
                            onUpdateSetValues(sIdx, w, r, set.rpe, dur, side)
                        },
                        onCopyPrevious = { onCopyPrevious(sIdx) },
                        onUpdateType = { onUpdateSetType(sIdx, it) },
                        onPickRpe = { onPickRpe(sIdx) },
                        onToggleCompleted = { onToggleCompleted(sIdx) },
                        onDelete = { onDeleteSet(sIdx) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onAddSet, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Set")
                    }
                    if (!showSessionNoteField) {
                        TextButton(
                            onClick = { showSessionNoteField = true },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Note")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveSetRow(
    set: ActiveSetItem,
    workingSetNumber: Int?,
    isUnilateral: Boolean,
    canDelete: Boolean,
    onUpdateValues: (Double?, Int?, Int?, String?) -> Unit,
    onCopyPrevious: () -> Unit,
    onUpdateType: (String) -> Unit,
    onPickRpe: () -> Unit,
    onToggleCompleted: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val badgeLabel = when (set.setType) {
        "warmup" -> "W"
        "dropset" -> "D"
        "failure" -> "F"
        "recovery" -> "R"
        else -> (workingSetNumber ?: 1).toString()
    }
    val badgeColor = when (set.setType) {
        "warmup" -> ChartPalette.SeriesOrange
        "dropset" -> ChartPalette.SeriesBlue
        "failure" -> ChartPalette.SeriesRose
        "recovery" -> ChartPalette.SeriesTeal
        else -> MaterialTheme.colorScheme.primary
    }

    var weightText by remember(set.localKey, set.weightLb) {
        val v = set.weightLb
        mutableStateOf(
            when {
                v == null || v <= 0.0 -> ""
                v % 1.0 == 0.0 -> v.toInt().toString()
                else -> "%.1f".format(v)
            }
        )
    }
    var repsText by remember(set.localKey, set.reps) {
        mutableStateOf(set.reps?.toString().orEmpty())
    }

    val rowBg = if (set.isCompleted) {
        ChartPalette.SeriesEmerald.copy(alpha = 0.10f)
    } else {
        Color.Transparent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(rowBg)
            .padding(vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Set badge + optional L/R side chip
            Box(modifier = Modifier.width(42.dp)) {
                Surface(
                    color = badgeColor.copy(alpha = if (set.setType == "normal") 0.10f else 0.18f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clickable { menuExpanded = true }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val sideTag = set.side?.takeIf { it.isNotBlank() }.orEmpty()
                        Text(
                            text = when {
                                badgeLabel == "R" && sideTag.isNotEmpty() -> "R·$sideTag"
                                sideTag.isNotEmpty() -> "$badgeLabel$sideTag"
                                else -> badgeLabel
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor
                        )
                    }
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    listOf(
                        Triple("warmup", "W", "Warm-up Set"),
                        Triple("normal", (workingSetNumber ?: 1).toString(), "Working Set"),
                        Triple("recovery", "R", "Recovery Set"),
                        Triple("dropset", "D", "Drop Set"),
                        Triple("failure", "F", "Failure Set")
                    ).forEach { (key, code, label) ->
                        DropdownMenuItem(
                            text = { Text("$code  ·  $label") },
                            onClick = {
                                onUpdateType(key)
                                menuExpanded = false
                            }
                        )
                    }
                    HorizontalDivider()
                    if (isUnilateral) {
                        DropdownMenuItem(
                            text = { Text("Switch Side (${if (set.side == "L") "L → R" else "R → L"})") },
                            onClick = {
                                onUpdateValues(set.weightLb, set.reps, set.durationSeconds, if (set.side == "L") "R" else "L")
                                menuExpanded = false
                            }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("Side: Left (L)") },
                            onClick = {
                                onUpdateValues(set.weightLb, set.reps, set.durationSeconds, "L")
                                menuExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Side: Right (R)") },
                            onClick = {
                                onUpdateValues(set.weightLb, set.reps, set.durationSeconds, "R")
                                menuExpanded = false
                            }
                        )
                        if (!set.side.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text("Clear Side Tag") },
                                onClick = {
                                    onUpdateValues(set.weightLb, set.reps, set.durationSeconds, null)
                                    menuExpanded = false
                                }
                            )
                        }
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(set.rpe?.let { "RPE $it (Change)" } ?: "Set RPE") },
                        onClick = {
                            menuExpanded = false
                            onPickRpe()
                        }
                    )
                    if (canDelete) {
                        DropdownMenuItem(
                            text = { Text("Delete Set", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            // Tappable Previous column
            Box(
                modifier = Modifier
                    .width(62.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = set.previousLabel != null, onClick = onCopyPrevious)
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = set.previousLabel ?: "—",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (set.previousLabel != null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Weight input
            OutlinedTextField(
                value = weightText,
                onValueChange = { txt ->
                    weightText = txt
                    onUpdateValues(txt.toDoubleOrNull(), set.reps, set.durationSeconds, set.side)
                },
                placeholder = { Text("BW", style = MaterialTheme.typography.bodySmall) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )

            // Reps input
            OutlinedTextField(
                value = repsText,
                onValueChange = { txt ->
                    val digits = txt.filter { it.isDigit() }
                    repsText = digits
                    onUpdateValues(set.weightLb, digits.toIntOrNull(), set.durationSeconds, set.side)
                },
                placeholder = { Text(set.targetLabel ?: "Reps", style = MaterialTheme.typography.bodySmall) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(0.8f)
            )

            // Big check-off button
            Surface(
                color = if (set.isCompleted) ChartPalette.SeriesEmerald else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onToggleCompleted)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = if (set.isCompleted) "Completed" else "Mark set complete",
                        tint = if (set.isCompleted) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Compact metadata sub-row when RPE or live PR trophies are present
        if (set.rpe != null || set.prsHit.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 46.dp, top = 3.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                set.rpe?.let { r ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.clickable(onClick = onPickRpe)
                    ) {
                        Text(
                            text = "RPE ${if (r % 1.0 == 0.0) r.toInt() else r}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (set.prsHit.isNotEmpty()) {
                    Surface(
                        color = ChartPalette.SeriesGold.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Default.EmojiEvents,
                                contentDescription = null,
                                tint = ChartPalette.SeriesGold,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = set.prsHit.joinToString(" · ") { it.label },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
