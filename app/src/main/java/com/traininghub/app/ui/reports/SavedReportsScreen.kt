package com.traininghub.app.ui.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.local.SavedReportEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.reporting.ReportSpec
import com.traininghub.app.ui.components.TrainingHubTopBar

private val StarterReportPrompts = listOf(
    "Monthly volume by exercise" to "Generate a report showing my monthly lifting volume (lb) broken down by my top 4 most-logged exercises over the last 6 months.",
    "Muscle group balance (90d)" to "Generate a report of my working sets by primary muscle group over the last 90 days.",
    "Air-bike sprint RPM & power" to "Generate a report tracking my air-bike average sprint RPM and average sprint watts over time.",
    "Sleep vs. lifting volume" to "Generate a report comparing my lifting workout volume and e1RM on days after < 6.5h sleep vs >= 7h sleep."
)

@Composable
fun SavedReportsScreen(
    reports: List<SavedReportEntity>,
    pinnedReportIds: List<String> = emptyList(),
    refreshingReportId: String?,
    statusBanner: String?,
    onBack: () -> Unit,
    onAskCoachPrompt: (String) -> Unit,
    onRefreshReport: (String) -> Unit,
    onTogglePinReport: (String) -> Unit = {},
    onRenameReport: (String, String) -> Unit,
    onDeleteReport: (String) -> Unit,
    onShareReportGraphic: (ReportSpec) -> Unit,
    onCopyReportSummary: (ReportSpec) -> Unit,
    onRefineInCoach: (SavedReportEntity) -> Unit
) {
    var renamingTarget by remember { mutableStateOf<SavedReportEntity?>(null) }
    var deletingTarget by remember { mutableStateOf<SavedReportEntity?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        TrainingHubTopBar(
            title = "Saved Reports",
            subtitle = "Offline-refreshable charts & SQL queries",
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = { onAskCoachPrompt("Generate a report on ") }) {
                    Icon(Icons.Default.Add, contentDescription = "New report in Coach")
                }
            }
        )

        if (!statusBanner.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = statusBanner,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (reports.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.BarChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "No saved reports yet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Ask Gemini Coach for any breakdown, trend, or chart — then tap Save on the report card to re-run it offline anytime with fresh workout data.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                StarterReportPrompts.forEach { (label, prompt) ->
                    OutlinedButton(
                        onClick = { onAskCoachPrompt(prompt) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(reports, key = { it.id }) { saved ->
                    val decoded = remember(saved.reportSpecJson, saved.title) {
                        runCatching {
                            NetworkModule.json.decodeFromString<ReportSpec>(saved.reportSpecJson)
                                .copy(title = saved.title)
                        }.getOrNull()
                    }
                    if (decoded != null) {
                        ReportCard(
                            report = decoded,
                            lastRunAtMs = saved.lastRunAtMs,
                            isSaved = true,
                            isSavedLibraryMode = true,
                            isPinnedToDashboard = saved.id in pinnedReportIds,
                            isRefreshing = refreshingReportId == saved.id,
                            onRefresh = { onRefreshReport(saved.id) },
                            onTogglePin = { onTogglePinReport(saved.id) },
                            onShareGraphic = { onShareReportGraphic(decoded) },
                            onCopySummary = { onCopyReportSummary(decoded) },
                            onRefineInCoach = { onRefineInCoach(saved) },
                            onRename = { renamingTarget = saved },
                            onDelete = { deletingTarget = saved }
                        )
                    }
                }
            }
        }
    }

    renamingTarget?.let { target ->
        var newTitle by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renamingTarget = null },
            title = { Text("Rename Report") },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Report title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newTitle.trim()
                        if (trimmed.isNotBlank()) {
                            onRenameReport(target.id, trimmed)
                        }
                        renamingTarget = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingTarget = null }) { Text("Cancel") }
            }
        )
    }

    deletingTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingTarget = null },
            title = { Text("Delete Saved Report?") },
            text = { Text("Remove \"${target.title}\" from Saved Reports? Your workout data won't be affected.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteReport(target.id)
                        deletingTarget = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingTarget = null }) { Text("Cancel") }
            }
        )
    }
}
