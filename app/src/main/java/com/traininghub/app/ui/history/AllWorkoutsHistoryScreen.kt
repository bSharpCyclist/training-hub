package com.traininghub.app.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.traininghub.app.domain.model.HrDataSource
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.dashboard.SectionCard
import com.traininghub.app.ui.dashboard.WorkoutLogCard

private enum class WorkoutHistoryFilter(val label: String) {
    ALL("All"),
    WITH_HR("With HR"),
    RECOVERY("Recovery"),
    LOCAL("Local"),
    IMPORTED("Imported")
}

@Composable
fun AllWorkoutsHistoryScreen(
    workouts: List<WorkoutLogRow>,
    sharedToHealthConnectWorkoutIds: Set<String>,
    sharingHealthConnectKey: String? = null,
    onBack: () -> Unit,
    onShareWorkoutToHealthConnect: (WorkoutLogRow) -> Unit,
    onEditWorkout: (String) -> Unit,
    onDeleteWorkout: (workoutId: String, deleteLinkedHr: Boolean, linkedHrSessionId: String?) -> Unit,
    onAskCoachWorkout: (WorkoutLogRow) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(WorkoutHistoryFilter.ALL) }
    var deletingWorkout by remember { mutableStateOf<WorkoutLogRow?>(null) }

    val filtered = remember(workouts, searchQuery, filter) {
        val q = searchQuery.trim().lowercase()
        workouts.filter { w ->
            val hasRecovery = w.isRecovery || w.exercises.any { ex ->
                ex.sets.any { it.setType.equals("recovery", ignoreCase = true) }
            }
            val matchesFilter = when (filter) {
                WorkoutHistoryFilter.ALL -> true
                WorkoutHistoryFilter.WITH_HR -> w.hrSource != HrDataSource.NONE || w.avgHr != null
                WorkoutHistoryFilter.RECOVERY -> hasRecovery
                WorkoutHistoryFilter.LOCAL -> w.source.equals("LOCAL", ignoreCase = true)
                WorkoutHistoryFilter.IMPORTED -> !w.source.equals("LOCAL", ignoreCase = true)
            }
            if (!matchesFilter) return@filter false
            if (q.isBlank()) return@filter true
            val dateText = Formatters.dayWithDow(w.startEpochMs).lowercase()
            w.title.lowercase().contains(q) ||
                dateText.contains(q) ||
                w.startIso.lowercase().contains(q) ||
                w.exercises.any { it.title.lowercase().contains(q) } ||
                (hasRecovery && ("recovery".contains(q) || "deload".contains(q)))
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TrainingHubTopBar(
                title = "Workout History",
                subtitle = "${filtered.size} of ${workouts.size} workouts",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search workout, exercise, or date...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WorkoutHistoryFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(option.label) }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        SectionCard {
                            Text(
                                text = if (workouts.isEmpty()) {
                                    "No workouts logged yet."
                                } else {
                                    "No workouts match your search or filter."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.workoutId }) { workout ->
                        WorkoutLogCard(
                            workout = workout,
                            isSharedToHealthConnect = workout.workoutId in sharedToHealthConnectWorkoutIds,
                            isSharingToHealthConnect = sharingHealthConnectKey == "workout_${workout.workoutId}",
                            onShareToHealthConnect = { onShareWorkoutToHealthConnect(workout) },
                            onEditWorkout = { onEditWorkout(workout.workoutId) },
                            onDeleteWorkout = { deletingWorkout = workout },
                            onAskCoach = { onAskCoachWorkout(workout) }
                        )
                    }
                }
                item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    deletingWorkout?.let { target ->
        val linkedHr = target.hrDetail
        var alsoDeleteHr by remember(target.workoutId) { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { deletingWorkout = null },
            title = { Text("Delete Workout?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Delete \"${target.title}\" (${Formatters.dayWithDow(target.startEpochMs)}) from Training Hub?"
                    )
                    if (linkedHr != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { alsoDeleteHr = !alsoDeleteHr }
                        ) {
                            Checkbox(
                                checked = alsoDeleteHr,
                                onCheckedChange = { alsoDeleteHr = it }
                            )
                            Text(
                                text = "Also delete linked BLE HR recording (${linkedHr.avgHr} avg bpm)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        onDeleteWorkout(target.workoutId, alsoDeleteHr, linkedHr?.sessionId)
                        deletingWorkout = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingWorkout = null }) { Text("Cancel") }
            }
        )
    }
}
