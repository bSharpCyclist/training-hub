package com.traininghub.app.ui.routines

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.RoutineExerciseDraft
import com.traininghub.app.domain.model.RoutineSetDraft

/**
 * Interactive Review & Approve screen for creating or updating Hevy routines.
 * Displays every set's weight in lb, warmup/working type, and fixed reps or rep ranges
 * before pushing anything to Hevy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutineReviewScreen(
    initialDraft: RoutineDraft,
    folders: List<RoutineFolderEntity>,
    templates: List<ExerciseTemplateEntity>,
    isSaving: Boolean,
    statusMessage: String?,
    onBack: () -> Unit,
    onCreateFolder: (String, (RoutineFolderEntity) -> Unit) -> Unit,
    onCreateCustomExercise: (title: String, type: String, equipment: String, muscle: String, onCreated: (ExerciseTemplateEntity) -> Unit) -> Unit,
    onSaveToHevy: (RoutineDraft) -> Unit
) {
    var draft by remember(initialDraft) { mutableStateOf(initialDraft) }
    var folderMenuExpanded by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var pickerForExerciseIndex by remember { mutableStateOf<Int?>(null) } // -1 = add new exercise
    var customExerciseDialogIndex by remember { mutableStateOf<Int?>(null) }

    val selectedFolderName = folders.find { it.id == draft.folderId }?.title ?: "My Routines (No folder)"
    val hasUnresolvedExercises = draft.exercises.any { it.exerciseTemplateId.isBlank() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (draft.existingRoutineId.isNullOrBlank()) "Review New Routine" else "Review Routine Update",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Edit weights (lb), sets & reps before saving to Hevy",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 4.dp) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (!statusMessage.isNullOrBlank()) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (statusMessage.startsWith("Error") || statusMessage.contains("failed", true)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    if (hasUnresolvedExercises) {
                        Text(
                            text = "Match or create custom exercises for any amber-flagged items above before saving.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                    Button(
                        onClick = { onSaveToHevy(draft) },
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
                            Text("Saving to Hevy...")
                        } else {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (draft.existingRoutineId.isNullOrBlank()) "Approve & Create in Hevy" else "Approve & Update in Hevy")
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
            // Routine metadata card
            item {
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
                                    Text("Folder: $selectedFolderName")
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
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "Create Hevy folder")
                            }
                        }

                        OutlinedTextField(
                            value = draft.notes,
                            onValueChange = { draft = draft.copy(notes = it) },
                            label = { Text("Routine notes (optional)") },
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
                    onCreateCustom = { customExerciseDialogIndex = exIdx }
                )
            }

            // Add Exercise button
            item {
                OutlinedButton(
                    onClick = { pickerForExerciseIndex = -1 },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add Exercise from Hevy Library")
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    // Create Folder Dialog
    if (showNewFolderDialog) {
        var newFolderTitle by remember { mutableStateOf(draft.folderNameHint.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Hevy Routine Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderTitle,
                    onValueChange = { newFolderTitle = it },
                    label = { Text("Folder name (e.g. Saturday)") },
                    singleLine = true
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

    // Search & Pick Hevy Exercise Template Dialog
    pickerForExerciseIndex?.let { targetIdx ->
        var query by remember { mutableStateOf(if (targetIdx >= 0) draft.exercises[targetIdx].title else "") }
        val filtered = remember(query, templates) {
            val q = query.trim()
            if (q.isBlank()) templates.take(50)
            else templates.filter { it.title.contains(q, ignoreCase = true) }.take(50)
        }
        AlertDialog(
            onDismissRequest = { pickerForExerciseIndex = null },
            title = { Text(if (targetIdx == -1) "Add Hevy Exercise" else "Match Hevy Exercise") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        placeholder = { Text("Search Hevy exercises...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(filtered, key = { it.id }) { tpl ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val next = draft.exercises.toMutableList()
                                        if (targetIdx == -1) {
                                            next += RoutineExerciseDraft(
                                                exerciseTemplateId = tpl.id,
                                                title = tpl.title,
                                                restSeconds = 90,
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
                                Text(tpl.title, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${tpl.type}${tpl.primaryMuscleGroup?.let { " · $it" }.orEmpty()}${if (tpl.isCustom) " · Custom" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pickerForExerciseIndex = null }) { Text("Close") }
            }
        )
    }

    // Create Custom Exercise Dialog (with explicit exercise_type selection!)
    customExerciseDialogIndex?.let { targetIdx ->
        val currentEx = draft.exercises.getOrNull(targetIdx)
        if (currentEx != null) {
            var title by remember { mutableStateOf(currentEx.title) }
            var exType by remember { mutableStateOf("weight_reps") }
            var equipment by remember { mutableStateOf("none") }
            var muscle by remember { mutableStateOf("other") }

            val types = listOf("weight_reps", "reps_only", "bodyweight_reps", "bodyweight_assisted_reps", "duration")
            val equipments = listOf("none", "barbell", "dumbbell", "machine", "kettlebell", "plate", "other")
            val muscles = listOf("chest", "quadriceps", "hamstrings", "glutes", "lats", "upper_back", "lower_back", "shoulders", "biceps", "triceps", "abdominals", "full_body", "other")

            AlertDialog(
                onDismissRequest = { customExerciseDialogIndex = null },
                title = { Text("Create Custom Hevy Exercise") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Exercise title") },
                            singleLine = true
                        )
                        Text("Exercise Type (affects Hevy volume math):", style = MaterialTheme.typography.labelSmall)
                        SimpleChipPicker(options = types, selected = exType, onSelect = { exType = it })
                        Text("Equipment:", style = MaterialTheme.typography.labelSmall)
                        SimpleChipPicker(options = equipments, selected = equipment, onSelect = { equipment = it })
                        Text("Primary Muscle:", style = MaterialTheme.typography.labelSmall)
                        SimpleChipPicker(options = muscles.take(8), selected = muscle, onSelect = { muscle = it })
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onCreateCustomExercise(title, exType, equipment, muscle) { created ->
                                val next = draft.exercises.toMutableList()
                                next[targetIdx] = next[targetIdx].copy(
                                    exerciseTemplateId = created.id,
                                    title = created.title
                                )
                                draft = draft.copy(exercises = next)
                            }
                            customExerciseDialogIndex = null
                        }
                    ) { Text("Create in Hevy") }
                },
                dismissButton = {
                    TextButton(onClick = { customExerciseDialogIndex = null }) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
private fun SimpleChipPicker(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { opt ->
                    FilterChip(
                        selected = opt == selected,
                        onClick = { onSelect(opt) },
                        label = { Text(opt, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExerciseDraftCard(
    index: Int,
    total: Int,
    exercise: RoutineExerciseDraft,
    onUpdate: (RoutineExerciseDraft) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onPickTemplate: () -> Unit,
    onCreateCustom: () -> Unit
) {
    val isMapped = exercise.exerciseTemplateId.isNotBlank()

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
                Text(
                    text = "${index + 1}. ${exercise.title}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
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
                    Text(if (isMapped) "Swap Exercise" else "Match in Hevy")
                }
                if (!isMapped) {
                    TextButton(onClick = onCreateCustom, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Create Custom in Hevy")
                    }
                }
            }

            // Rest seconds & Rep-Range toggle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                    modifier = Modifier.width(100.dp)
                )
                FilterChip(
                    selected = exercise.useRepRanges,
                    onClick = { onUpdate(exercise.copy(useRepRanges = !exercise.useRepRanges)) },
                    label = { Text(if (exercise.useRepRanges) "Rep Ranges (Hevy safe)" else "Fixed Reps") }
                )
            }

            OutlinedTextField(
                value = exercise.notes,
                onValueChange = { onUpdate(exercise.copy(notes = it)) },
                label = { Text("Exercise notes (optional)") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Column headers for sets
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Type", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(52.dp))
                Text("Weight (lb)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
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
