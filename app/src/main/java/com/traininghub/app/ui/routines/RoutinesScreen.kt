package com.traininghub.app.ui.routines

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.hevy.HevyRoutineExerciseDto
import com.traininghub.app.data.repository.AiCoachPromptMode
import com.traininghub.app.data.repository.StarterRoutinesCatalog
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.toExerciseDrafts
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.theme.ChartPalette

@Composable
fun RoutinesScreen(
    folders: List<RoutineFolderEntity>,
    routines: List<RoutineEntity>,
    exerciseCount: Int = 0,
    isWorkoutActive: Boolean = false,
    hasGeminiKey: Boolean = false,
    statusBanner: String? = null,
    importError: String? = null,
    pendingImportText: String? = null,
    onPendingImportConsumed: () -> Unit = {},
    onDismissBanner: () -> Unit = {},
    onClearImportError: () -> Unit = {},
    onOpenExerciseLibrary: () -> Unit = {},
    onStartBlankWorkout: () -> Unit = {},
    onStartRoutineWorkout: (RoutineEntity) -> Unit = {},
    onEditRoutine: (RoutineDraft) -> Unit,
    onCreateBlankRoutine: () -> Unit,
    onDuplicateRoutine: (String) -> Unit,
    onDeleteRoutine: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFolder: (Int, String) -> Unit,
    onDeleteFolder: (Int) -> Unit,
    onBuildAiCoachPrompt: (AiCoachPromptMode, RoutineEntity?, String) -> String,
    onSharePromptText: (subject: String, text: String) -> Unit,
    onCopyPromptText: (text: String) -> Unit,
    onImportAiRoutineText: (rawText: String, onSuccess: () -> Unit) -> Unit,
    onReadClipboardText: () -> String?,
    onAskGeminiToAdjust: (RoutineEntity, String) -> Unit,
    onInstallStarterPack: (packId: String) -> Unit = {},
    onOpenImportSettings: () -> Unit = {}
) {
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showStarterPacksDialog by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<RoutineFolderEntity?>(null) }
    var deletingFolder by remember { mutableStateOf<RoutineFolderEntity?>(null) }
    var deletingRoutine by remember { mutableStateOf<RoutineEntity?>(null) }

    // Option A dialogs
    var shareDialogVisible by remember { mutableStateOf(false) }
    var shareInitialMode by remember { mutableStateOf(AiCoachPromptMode.NEW_ROUTINE) }
    var shareInitialRoutine by remember { mutableStateOf<RoutineEntity?>(null) }

    var importDialogVisible by remember { mutableStateOf(false) }
    var importTextState by remember { mutableStateOf("") }

    LaunchedEffect(pendingImportText) {
        if (!pendingImportText.isNullOrBlank()) {
            importTextState = pendingImportText
            importDialogVisible = true
            onPendingImportConsumed()
        }
    }

    val folderMap = remember(folders) { folders.associateBy { it.id } }
    val routinesByFolder = remember(routines) { routines.groupBy { it.folderId } }

    // Show every saved folder (even if empty) in indexOrder, followed by unfoldered routines if any
    val orderedSections = remember(folders, routinesByFolder) {
        val list = mutableListOf<Pair<RoutineFolderEntity?, List<RoutineEntity>>>()
        folders.sortedBy { it.indexOrder }.forEach { f ->
            list += f to routinesByFolder[f.id].orEmpty()
        }
        val unfoldered = routinesByFolder[null].orEmpty()
        val orphanFolderIds = routinesByFolder.keys.filterNotNull().filter { it !in folderMap }
        val orphans = orphanFolderIds.flatMap { routinesByFolder[it].orEmpty() }
        val combinedUnfoldered = unfoldered + orphans
        if (combinedUnfoldered.isNotEmpty()) {
            list += null to combinedUnfoldered
        }
        list
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TrainingHubTopBar(
                title = "Routines & Library",
                subtitle = "${routines.size} routines · $exerciseCount exercises",
                actions = {
                    IconButton(onClick = { showCreateFolderDialog = true }) {
                        Icon(
                            Icons.Default.CreateNewFolder,
                            contentDescription = "New Folder"
                        )
                    }
                    IconButton(onClick = onOpenExerciseLibrary) {
                        Icon(
                            Icons.AutoMirrored.Filled.LibraryBooks,
                            contentDescription = "Exercise Library"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreateBlankRoutine) {
                Icon(Icons.Default.Add, contentDescription = "New Routine")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!statusBanner.isNullOrBlank()) {
                item(key = "routine_status_banner") {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = statusBanner,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissBanner,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }

            item(key = "exercise_library_entry") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenExerciseLibrary)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.LibraryBooks,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Exercise Library",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "$exerciseCount exercises · Free Weights, Bodyweight & Tonal · PRs & volume rules",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Option A: Multi-LLM Subscription Bridge (Claude, Gemini, ChatGPT — zero API key needed)
            item(key = "ai_routine_bridge_bar") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                text = "AI Routine Coach (Claude · Gemini · ChatGPT)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "1. Share your history, PRs & recovery to your AI app. 2. Copy or Share the AI's reply back here to review & save locally.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    shareInitialMode = AiCoachPromptMode.NEW_ROUTINE
                                    shareInitialRoutine = null
                                    shareDialogVisible = true
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("1. Share to AI", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    onClearImportError()
                                    val clip = onReadClipboardText()
                                    importTextState = if (!clip.isNullOrBlank() && clip.contains("\"exercises\"") && clip.contains("{")) {
                                        clip
                                    } else {
                                        ""
                                    }
                                    importDialogVisible = true
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("2. Import Reply", maxLines = 1)
                            }
                        }
                    }
                }
            }

            item(key = "quick_start_workout_btn") {
                Button(
                    onClick = onStartBlankWorkout,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isWorkoutActive) "Resume Active Workout" else "Start Empty Workout")
                }
            }

            if (orderedSections.isEmpty()) {
                item(key = "empty_routines_card") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Get started with routines", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Load a ready-to-run starter pack, import your existing Hevy routines & history, generate one with AI Coach above, or tap + to build your own.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { showStarterPacksDialog = true },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text("Starter Routines", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onOpenImportSettings,
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text("Import Hevy", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            } else {
                orderedSections.forEach { (folder, folderRoutines) ->
                    val folderTitle = folder?.title ?: "My Routines"
                    item(key = "folder_${folder?.id ?: "unfoldered"}") {
                        FolderHeaderRow(
                            folder = folder,
                            folderTitle = folderTitle,
                            routineCount = folderRoutines.size,
                            onRename = { if (folder != null) renamingFolder = folder },
                            onDelete = { if (folder != null) deletingFolder = folder }
                        )
                    }

                    if (folderRoutines.isEmpty()) {
                        item(key = "folder_empty_${folder?.id}") {
                            Text(
                                text = "Empty folder — tap + or assign a routine here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 24.dp, bottom = 4.dp)
                            )
                        }
                    } else {
                        items(folderRoutines, key = { it.id }) { routine ->
                            RoutineCard(
                                routine = routine,
                                folderTitle = folderTitle,
                                hasGeminiKey = hasGeminiKey,
                                onStartWorkout = { onStartRoutineWorkout(routine) },
                                onEdit = { exercises ->
                                    onEditRoutine(
                                        RoutineDraft(
                                            existingRoutineId = routine.id,
                                            title = routine.title,
                                            folderId = routine.folderId,
                                            folderNameHint = folderTitle,
                                            notes = routine.notes.orEmpty(),
                                            exercises = exercises.toExerciseDrafts()
                                        )
                                    )
                                },
                                onDuplicate = { onDuplicateRoutine(routine.id) },
                                onDelete = { deletingRoutine = routine },
                                onShareToAiAdjust = {
                                    shareInitialMode = AiCoachPromptMode.ADJUST_ROUTINE
                                    shareInitialRoutine = routine
                                    shareDialogVisible = true
                                },
                                onAskInAppGemini = { onAskGeminiToAdjust(routine, folderTitle) }
                            )
                        }
                    }
                }
                item(key = "starter_packs_footer_btn") {
                    TextButton(
                        onClick = { showStarterPacksDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("+ Add Starter Routine Pack")
                    }
                }
            }

            item { Spacer(Modifier.height(64.dp)) }
        }
    }

    if (showStarterPacksDialog) {
        AlertDialog(
            onDismissRequest = { showStarterPacksDialog = false },
            title = {
                Column {
                    Text("Load Starter Routines")
                    Text(
                        text = "Pick a template split to add to your local routines. Every set, weight, and exercise is fully editable.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StarterRoutinesCatalog.PACKS.forEach { pack ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = pack.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = pack.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                pack.routines.forEach { spec ->
                                    Text(
                                        text = "• ${spec.title}: ${spec.subtitle}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Button(
                                    onClick = {
                                        onInstallStarterPack(pack.id)
                                        showStarterPacksDialog = false
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Add ${pack.title}")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showStarterPacksDialog = false }) { Text("Close") }
            }
        )
    }

    // Create Folder Dialog
    if (showCreateFolderDialog) {
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("New Routine Folder") },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Folder name (e.g. Upper Body, Saturday)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onCreateFolder(title.trim())
                            showCreateFolderDialog = false
                        }
                    },
                    enabled = title.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Rename Folder Dialog
    renamingFolder?.let { target ->
        var title by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renamingFolder = null },
            title = { Text("Rename Folder") },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onRenameFolder(target.id, title.trim())
                            renamingFolder = null
                        }
                    },
                    enabled = title.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingFolder = null }) { Text("Cancel") }
            }
        )
    }

    // Delete Folder Confirmation
    deletingFolder?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingFolder = null },
            title = { Text("Delete Folder?") },
            text = {
                Text("Delete \"${target.title}\"? Any routines inside will be kept and moved to My Routines.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        onDeleteFolder(target.id)
                        deletingFolder = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingFolder = null }) { Text("Cancel") }
            }
        )
    }

    // Delete Routine Confirmation
    deletingRoutine?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingRoutine = null },
            title = { Text("Delete Routine?") },
            text = {
                Text("Remove \"${target.title}\" from Training Hub? Past logged workouts will not be affected.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        onDeleteRoutine(target.id)
                        deletingRoutine = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingRoutine = null }) { Text("Cancel") }
            }
        )
    }

    // Option A: Share to AI Coach Dialog
    if (shareDialogVisible) {
        ShareToAiCoachDialog(
            initialMode = shareInitialMode,
            initialTargetRoutine = shareInitialRoutine,
            routines = routines,
            hasGeminiKey = hasGeminiKey,
            onDismiss = { shareDialogVisible = false },
            onShare = { mode, target, customAsk ->
                val prompt = onBuildAiCoachPrompt(mode, target, customAsk)
                val subject = when (mode) {
                    AiCoachPromptMode.NEW_ROUTINE -> "Training Hub — Build New Routine"
                    AiCoachPromptMode.ADJUST_ROUTINE -> "Training Hub — Adjust ${target?.title ?: "Routine"}"
                    AiCoachPromptMode.WEEKLY_REVIEW -> "Training Hub — Weekly Review & Recovery"
                }
                onSharePromptText(subject, prompt)
                shareDialogVisible = false
            },
            onCopy = { mode, target, customAsk ->
                val prompt = onBuildAiCoachPrompt(mode, target, customAsk)
                onCopyPromptText(prompt)
                shareDialogVisible = false
            },
            onUseInAppGemini = { target ->
                shareDialogVisible = false
                if (target != null) {
                    val fTitle = target.folderId?.let { folderMap[it]?.title } ?: "My Routines"
                    onAskGeminiToAdjust(target, fTitle)
                }
            }
        )
    }

    // Option A: Import AI Routine Dialog
    if (importDialogVisible) {
        ImportAiRoutineDialog(
            rawText = importTextState,
            errorMessage = importError,
            onTextChange = {
                importTextState = it
                onClearImportError()
            },
            onPasteFromClipboard = {
                val clip = onReadClipboardText()
                if (!clip.isNullOrBlank()) {
                    importTextState = clip
                    onClearImportError()
                }
            },
            onDismiss = {
                importDialogVisible = false
                onClearImportError()
            },
            onImport = {
                onImportAiRoutineText(importTextState) {
                    importDialogVisible = false
                }
            }
        )
    }
}

@Composable
private fun FolderHeaderRow(
    folder: RoutineFolderEntity?,
    folderTitle: String,
    routineCount: Int,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Icon(
            Icons.Default.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "$folderTitle ($routineCount)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        if (folder != null) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Folder options",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename Folder") },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete Folder") },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RoutineCard(
    routine: RoutineEntity,
    folderTitle: String,
    hasGeminiKey: Boolean,
    onStartWorkout: () -> Unit,
    onEdit: (List<HevyRoutineExerciseDto>) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onShareToAiAdjust: () -> Unit,
    onAskInAppGemini: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val exercises = remember(routine.exercisesJson) {
        runCatching {
            NetworkModule.json.decodeFromString<List<HevyRoutineExerciseDto>>(routine.exercisesJson)
        }.getOrDefault(emptyList())
    }
    val isLocal = routine.source == ExerciseSource.LOCAL

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit(exercises) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = routine.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isLocal) {
                        Surface(
                            color = ChartPalette.SeriesEmerald.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "Local",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ChartPalette.SeriesEmerald,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (exercises.isEmpty()) "No exercises" else exercises.joinToString(" · ") { "${it.title} (${it.sets.size})" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = onStartWorkout,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.padding(start = 6.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Start workout", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
                Text("Start", style = MaterialTheme.typography.labelMedium)
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Routine options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Start Workout") },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onStartWorkout()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Edit Routine") },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onEdit(exercises)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDuplicate()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share to AI (Claude / Gemini / ChatGPT)") },
                        leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onShareToAiAdjust()
                        }
                    )
                    if (hasGeminiKey) {
                        DropdownMenuItem(
                            text = { Text("Adjust in In-App Gemini Coach") },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onAskInAppGemini()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Delete Routine") },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareToAiCoachDialog(
    initialMode: AiCoachPromptMode,
    initialTargetRoutine: RoutineEntity?,
    routines: List<RoutineEntity>,
    hasGeminiKey: Boolean,
    onDismiss: () -> Unit,
    onShare: (AiCoachPromptMode, RoutineEntity?, String) -> Unit,
    onCopy: (AiCoachPromptMode, RoutineEntity?, String) -> Unit,
    onUseInAppGemini: (RoutineEntity?) -> Unit
) {
    var mode by remember { mutableStateOf(initialMode) }
    var targetRoutine by remember { mutableStateOf(initialTargetRoutine ?: routines.firstOrNull()) }
    var routineMenuExpanded by remember { mutableStateOf(false) }
    var customRequest by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share Context to AI Coach") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Exports your recent workouts, PRs, air-bike rides, recovery metrics, exercise library IDs, and import JSON format to Claude, Gemini, or ChatGPT.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiCoachPromptMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.label) }
                        )
                    }
                }

                if (mode == AiCoachPromptMode.ADJUST_ROUTINE && routines.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { routineMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Routine: ${targetRoutine?.title ?: "Select routine"}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(
                            expanded = routineMenuExpanded,
                            onDismissRequest = { routineMenuExpanded = false }
                        ) {
                            routines.forEach { r ->
                                DropdownMenuItem(
                                    text = { Text(r.title) },
                                    onClick = {
                                        targetRoutine = r
                                        routineMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = customRequest,
                    onValueChange = { customRequest = it },
                    label = { Text("Optional goal or constraints") },
                    placeholder = { Text("e.g. 45 min upper body using Tonal + dumbbells, 8-12 reps") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                if (hasGeminiKey && mode == AiCoachPromptMode.ADJUST_ROUTINE && targetRoutine != null) {
                    TextButton(
                        onClick = { onUseInAppGemini(targetRoutine) },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Or open in In-App Gemini Coach")
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        val target = if (mode == AiCoachPromptMode.ADJUST_ROUTINE) targetRoutine else null
                        onCopy(mode, target, customRequest)
                    }
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy")
                }
                Button(
                    onClick = {
                        val target = if (mode == AiCoachPromptMode.ADJUST_ROUTINE) targetRoutine else null
                        onShare(mode, target, customRequest)
                    }
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ImportAiRoutineDialog(
    rawText: String,
    errorMessage: String?,
    onTextChange: (String) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onDismiss: () -> Unit,
    onImport: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Routine from AI") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Paste the full reply (or ```json block) from Claude, Gemini, or ChatGPT — or use Android Share directly into Training Hub.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = onPasteFromClipboard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paste from Clipboard")
                }
                OutlinedTextField(
                    value = rawText,
                    onValueChange = onTextChange,
                    label = { Text("AI response or routine JSON") },
                    placeholder = { Text("Paste ```json { \"title\": ..., \"exercises\": [...] } ```") },
                    minLines = 5,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onImport,
                enabled = rawText.isNotBlank()
            ) { Text("Parse & Review") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
