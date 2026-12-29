package com.traininghub.app.ui.routines

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.MuscleGroup
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.RoutineExerciseDraft
import com.traininghub.app.domain.model.RoutineSetDraft
import com.traininghub.app.domain.model.TonalAttachment
import com.traininghub.app.domain.model.equipmentBadgeLabel
import com.traininghub.app.domain.model.equipmentEnum
import com.traininghub.app.domain.model.loadBasisEnum
import com.traininghub.app.domain.model.muscleEnum
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.exercises.EquipmentPill
import com.traininghub.app.ui.exercises.ExerciseEditorDialog
import com.traininghub.app.ui.exercises.equipmentBadgeColor

/**
 * Local-first Review & Edit screen for creating or updating routines.
 * Supports AI-imported/proposed drafts, equipment-aware exercise matching,
 * superset grouping, dynamic per-hand/total weight hints, and optional transition push to Hevy.
 */
@Composable
fun RoutineReviewScreen(
    initialDraft: RoutineDraft,
    folders: List<RoutineFolderEntity>,
    templates: List<ExerciseTemplateEntity>,
    hasHevyKey: Boolean,
    isSaving: Boolean,
    statusMessage: String?,
    onBack: () -> Unit,
    onCreateFolder: (String, (RoutineFolderEntity) -> Unit) -> Unit,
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
    onSaveRoutine: (RoutineDraft, alsoPushToHevy: Boolean) -> Unit
) {
    var draft by remember(initialDraft) { mutableStateOf(initialDraft) }
    var alsoPushToHevy by remember(initialDraft) { mutableStateOf(false) }
    var folderMenuExpanded by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var pickerForExerciseIndex by remember { mutableStateOf<Int?>(null) } // -1 = add new exercise
    var createExerciseForIndex by remember { mutableStateOf<Int?>(null) } // -1 = add new exercise

    val templateMap = remember(templates) { templates.associateBy { it.id } }
    val activeTemplates = remember(templates) { templates.filter { !it.isArchived } }
    val selectedFolderName = folders.find { it.id == draft.folderId }?.title ?: "My Routines (No folder)"
    val hasUnresolvedExercises = draft.exercises.any { it.exerciseTemplateId.isBlank() }
    val isUpdate = !draft.existingRoutineId.isNullOrBlank()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TrainingHubTopBar(
                title = if (isUpdate) "Edit Routine" else "Review New Routine",
                subtitle = "Edit weights (lb), sets, reps & supersets before saving",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 4.dp) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    if (!statusMessage.isNullOrBlank()) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (statusMessage.startsWith("Error") || statusMessage.contains("failed", true)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                    if (hasUnresolvedExercises) {
                        Text(
                            text = "Match or create exercises for amber-flagged items above before saving.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                    if (hasHevyKey) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Also push to Hevy",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Optional transition sync (local-only by default)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = alsoPushToHevy,
                                onCheckedChange = { alsoPushToHevy = it }
                            )
                        }
                    }
                    Button(
                        onClick = { onSaveRoutine(draft, alsoPushToHevy && hasHevyKey) },
                        enabled = !isSaving && draft.title.isNotBlank() && draft.exercises.isNotEmpty() && !hasUnresolvedExercises,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (alsoPushToHevy && hasHevyKey) "Saving & pushing..." else "Saving locally...")
                        } else {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            val label = when {
                                alsoPushToHevy && hasHevyKey && isUpdate -> "Update Locally & Push to Hevy"
                                alsoPushToHevy && hasHevyKey -> "Save & Push to Hevy"
                                isUpdate -> "Update Routine Locally"
                                else -> "Save Routine Locally"
                            }
                            Text(label)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (draft.rationale.isNotBlank()) {
                item(key = "coach_rationale") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "AI Coach Rationale",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = draft.rationale,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Routine metadata card
            item(key = "routine_metadata") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = draft.title,
                            onValueChange = { draft = draft.copy(title = it) },
                            label = { Text("Routine title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                OutlinedButton(
                                    onClick = { folderMenuExpanded = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Folder: $selectedFolderName", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                DropdownMenu(
                                    expanded = folderMenuExpanded,
                                    onDismissRequest = { folderMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("My Routines (No folder)") },
                                        onClick = {
                                            draft = draft.copy(folderId = null)
                                            folderMenuExpanded = false
                                        }
                                    )
                                    folders.forEach { f ->
                                        DropdownMenuItem(
                                            text = { Text(f.title) },
                                            onClick = {
                                                draft = draft.copy(folderId = f.id)
                                                folderMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = { showNewFolderDialog = true }) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "Create folder")
                            }
                        }

                        OutlinedTextField(
                            value = draft.notes,
                            onValueChange = { draft = draft.copy(notes = it) },
                            label = { Text("Routine setup notes (optional)") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Exercises list
            itemsIndexed(draft.exercises) { exIdx, ex ->
                ExerciseDraftCard(
                    index = exIdx,
                    total = draft.exercises.size,
                    exercise = ex,
                    template = templateMap[ex.exerciseTemplateId],
                    onUpdate = { updated ->
                        val next = draft.exercises.toMutableList()
                        next[exIdx] = updated
                        draft = draft.copy(exercises = next)
                    },
                    onMoveUp = {
                        if (exIdx > 0) {
                            val next = draft.exercises.toMutableList()
                            val tmp = next[exIdx - 1]
                            next[exIdx - 1] = next[exIdx]
                            next[exIdx] = tmp
                            draft = draft.copy(exercises = next)
                        }
                    },
                    onMoveDown = {
                        if (exIdx < draft.exercises.lastIndex) {
                            val next = draft.exercises.toMutableList()
                            val tmp = next[exIdx + 1]
                            next[exIdx + 1] = next[exIdx]
                            next[exIdx] = tmp
                            draft = draft.copy(exercises = next)
                        }
                    },
                    onRemove = {
                        val next = draft.exercises.toMutableList()
                        next.removeAt(exIdx)
                        draft = draft.copy(exercises = next)
                    },
                    onPickTemplate = { pickerForExerciseIndex = exIdx },
                    onCreateCustom = { createExerciseForIndex = exIdx }
                )
            }

            // Add Exercise button
            item(key = "add_exercise_btn") {
                OutlinedButton(
                    onClick = { pickerForExerciseIndex = -1 },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add Exercise from Library")
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    // Create Local Folder Dialog
    if (showNewFolderDialog) {
        var newFolderTitle by remember { mutableStateOf(draft.folderNameHint.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Routine Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderTitle,
                    onValueChange = { newFolderTitle = it },
                    label = { Text("Folder name (e.g. Saturday)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFolderTitle.isNotBlank()) {
                            onCreateFolder(newFolderTitle.trim()) { created ->
                                draft = draft.copy(folderId = created.id)
                            }
                            showNewFolderDialog = false
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Search & Pick Exercise Library Dialog
    pickerForExerciseIndex?.let { targetIdx ->
        var query by remember { mutableStateOf(if (targetIdx >= 0) draft.exercises[targetIdx].title else "") }
        val filtered = remember(query, activeTemplates) {
            val q = query.trim()
            if (q.isBlank()) activeTemplates.take(60)
            else activeTemplates.filter { tpl ->
                tpl.title.contains(q, ignoreCase = true) ||
                    tpl.equipmentBadgeLabel().contains(q, ignoreCase = true) ||
                    tpl.muscleEnum().displayLabel.contains(q, ignoreCase = true) ||
                    (tpl.variantTag?.contains(q, ignoreCase = true) == true)
            }.take(60)
        }
        AlertDialog(
            onDismissRequest = { pickerForExerciseIndex = null },
            title = { Text(if (targetIdx == -1) "Add Exercise" else "Match Exercise") },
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
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        items(filtered, key = { it.id }) { tpl ->
                            val eq = tpl.equipmentEnum()
                            val basis = tpl.loadBasisEnum()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val next = draft.exercises.toMutableList()
                                        if (targetIdx == -1) {
                                            next += RoutineExerciseDraft(
                                                exerciseTemplateId = tpl.id,
                                                title = tpl.title,
                                                restSeconds = tpl.defaultRestSeconds,
                                                sets = listOf(
                                                    RoutineSetDraft(type = "normal", weightLb = null, reps = 10)
                                                )
                                            )
                                        } else {
                                            next[targetIdx] = next[targetIdx].copy(
                                                exerciseTemplateId = tpl.id,
                                                title = tpl.title
                                            )
                                        }
                                        draft = draft.copy(exercises = next)
                                        pickerForExerciseIndex = null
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
                                        color = equipmentBadgeColor(eq)
                                    )
                                }
                                Text(
                                    text = "${tpl.muscleEnum().displayLabel} · ${basis.inputHint}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        pickerForExerciseIndex = null
                        createExerciseForIndex = targetIdx
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Exercise")
                }
            },
            dismissButton = {
                TextButton(onClick = { pickerForExerciseIndex = null }) { Text("Close") }
            }
        )
    }

    // Create New Local Exercise Dialog (full Tonal / Free Weight / Bodyweight / LoadBasis editor)
    createExerciseForIndex?.let { targetIdx ->
        val prefill = if (targetIdx >= 0) draft.exercises.getOrNull(targetIdx)?.title else null
        ExerciseEditorDialog(
            initial = null,
            prefillTitle = prefill,
            onDismiss = { createExerciseForIndex = null },
            onSave = { title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, _ ->
                onCreateLocalExercise(
                    title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes
                ) { created ->
                    val next = draft.exercises.toMutableList()
                    if (targetIdx == -1) {
                        next += RoutineExerciseDraft(
                            exerciseTemplateId = created.id,
                            title = created.title,
                            restSeconds = created.defaultRestSeconds,
                            sets = listOf(RoutineSetDraft(type = "normal", weightLb = null, reps = 10))
                        )
                    } else if (targetIdx in next.indices) {
                        next[targetIdx] = next[targetIdx].copy(
                            exerciseTemplateId = created.id,
                            title = created.title
                        )
                    }
                    draft = draft.copy(exercises = next)
                }
                createExerciseForIndex = null
            }
        )
    }
}

@Composable
private fun ExerciseDraftCard(
    index: Int,
    total: Int,
    exercise: RoutineExerciseDraft,
    template: ExerciseTemplateEntity?,
    onUpdate: (RoutineExerciseDraft) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onPickTemplate: () -> Unit,
    onCreateCustom: () -> Unit
) {
    val isMapped = exercise.exerciseTemplateId.isNotBlank()
    val loadBasis = template?.loadBasisEnum()
    val weightColumnLabel = when (loadBasis) {
        LoadBasis.PER_HAND_BILATERAL -> "Weight (lb/hand)"
        LoadBasis.UNILATERAL_SINGLE_SIDE -> "Weight (L/R lb)"
        LoadBasis.BODYWEIGHT_WEIGHTED -> "Added (lb)"
        LoadBasis.BODYWEIGHT_ASSISTED -> "Assist (lb)"
        LoadBasis.BODYWEIGHT_ONLY -> "Weight (BW)"
        LoadBasis.REPS_ONLY -> "Weight (opt)"
        else -> "Weight (lb)"
    }
    val supersetLabel = when (exercise.supersetId) {
        null -> "No SS"
        1 -> "SS A"
        2 -> "SS B"
        3 -> "SS C"
        else -> "SS ${exercise.supersetId}"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    imageVector = if (isMapped) Icons.Default.CheckCircle else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (isMapped) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${index + 1}. ${exercise.title}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (template != null) {
                        Spacer(Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            EquipmentPill(
                                label = template.equipmentBadgeLabel(),
                                color = equipmentBadgeColor(template.equipmentEnum())
                            )
                            Text(
                                text = template.loadBasisEnum().inputHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (index > 0) {
                    IconButton(onClick = onMoveUp, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                    }
                }
                if (index < total - 1) {
                    IconButton(onClick = onMoveDown, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                    }
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                }
            }

            // Exercise mapping controls
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onPickTemplate, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(if (isMapped) "Swap Exercise" else "Match in Library")
                }
                if (!isMapped) {
                    TextButton(onClick = onCreateCustom, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Create in Library")
                    }
                }
            }

            // Rest seconds, Rep-Range toggle & Superset group
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = exercise.restSeconds?.toString().orEmpty(),
                    onValueChange = { txt ->
                        onUpdate(exercise.copy(restSeconds = txt.filter { it.isDigit() }.toIntOrNull()))
                    },
                    label = { Text("Rest (s)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.width(88.dp)
                )
                FilterChip(
                    selected = exercise.useRepRanges,
                    onClick = { onUpdate(exercise.copy(useRepRanges = !exercise.useRepRanges)) },
                    label = { Text(if (exercise.useRepRanges) "Rep Ranges" else "Fixed Reps") }
                )
                FilterChip(
                    selected = exercise.supersetId != null,
                    onClick = {
                        val nextSs = when (exercise.supersetId) {
                            null -> 1
                            1 -> 2
                            2 -> 3
                            else -> null
                        }
                        onUpdate(exercise.copy(supersetId = nextSs))
                    },
                    leadingIcon = if (exercise.supersetId != null) {
                        { Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(14.dp)) }
                    } else null,
                    label = { Text(supersetLabel) }
                )
            }

            OutlinedTextField(
                value = exercise.notes,
                onValueChange = { onUpdate(exercise.copy(notes = it)) },
                label = { Text("Exercise setup notes (optional)") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Column headers for sets
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Type", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(52.dp))
                Text(weightColumnLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (exercise.useRepRanges) "Min – Max Reps" else "Reps",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1.1f)
                )
                Spacer(Modifier.width(34.dp))
            }

            // Sets editor
            exercise.sets.forEachIndexed { sIdx, set ->
                SetDraftRow(
                    set = set,
                    useRepRanges = exercise.useRepRanges,
                    onUpdate = { updatedSet ->
                        val nextSets = exercise.sets.toMutableList()
                        nextSets[sIdx] = updatedSet
                        onUpdate(exercise.copy(sets = nextSets))
                    },
                    onDelete = {
                        if (exercise.sets.size > 1) {
                            val nextSets = exercise.sets.toMutableList()
                            nextSets.removeAt(sIdx)
                            onUpdate(exercise.copy(sets = nextSets))
                        }
                    }
                )
            }

            TextButton(
                onClick = {
                    val last = exercise.sets.lastOrNull()
                    val newSet = last?.copy(type = "normal") ?: RoutineSetDraft(type = "normal", reps = 8)
                    onUpdate(exercise.copy(sets = exercise.sets + newSet))
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Set")
            }
        }
    }
}

@Composable
private fun SetDraftRow(
    set: RoutineSetDraft,
    useRepRanges: Boolean,
    onUpdate: (RoutineSetDraft) -> Unit,
    onDelete: () -> Unit
) {
    val types = listOf("warmup", "normal", "failure", "dropset")
    val typeShort = when (set.type) {
        "warmup" -> "W"
        "failure" -> "F"
        "dropset" -> "D"
        else -> "N"
    }

    var weightText by remember(set.weightLb) {
        val v = set.weightLb
        mutableStateOf(
            when {
                v == null || v <= 0.0 -> ""
                v % 1.0 == 0.0 -> v.toInt().toString()
                else -> "%.1f".format(v)
            }
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterChip(
            selected = set.type == "warmup",
            onClick = {
                val nextType = types[(types.indexOf(set.type) + 1) % types.size]
                onUpdate(set.copy(type = nextType))
            },
            label = { Text(typeShort, fontWeight = FontWeight.Bold) },
            modifier = Modifier.width(48.dp)
        )

        OutlinedTextField(
            value = weightText,
            onValueChange = { txt ->
                weightText = txt
                onUpdate(set.copy(weightLb = txt.toDoubleOrNull()))
            },
            placeholder = { Text("BW") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f)
        )

        if (useRepRanges) {
            OutlinedTextField(
                value = (set.repRangeStart ?: set.reps)?.toString().orEmpty(),
                onValueChange = { txt ->
                    val v = txt.filter { it.isDigit() }.toIntOrNull()
                    onUpdate(set.copy(repRangeStart = v, reps = v, repRangeEnd = set.repRangeEnd ?: v))
                },
                placeholder = { Text("Min") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(0.55f)
            )
            OutlinedTextField(
                value = (set.repRangeEnd ?: set.reps)?.toString().orEmpty(),
                onValueChange = { txt ->
                    val v = txt.filter { it.isDigit() }.toIntOrNull()
                    onUpdate(set.copy(repRangeEnd = v))
                },
                placeholder = { Text("Max") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(0.55f)
            )
        } else {
            OutlinedTextField(
                value = (set.reps ?: set.repRangeStart)?.toString().orEmpty(),
                onValueChange = { txt ->
                    val v = txt.filter { it.isDigit() }.toIntOrNull()
                    onUpdate(set.copy(reps = v, repRangeStart = null, repRangeEnd = null))
                },
                placeholder = { Text("Reps") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1.1f)
            )
        }

        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Delete, contentDescription = "Delete set", modifier = Modifier.size(16.dp))
        }
    }
}
