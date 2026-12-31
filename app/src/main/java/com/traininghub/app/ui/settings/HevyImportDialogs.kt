package com.traininghub.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.importdata.CsvImportKind
import com.traininghub.app.data.importdata.CsvWeightUnit
import com.traininghub.app.data.importdata.HevyCsvImportPreview

@Composable
fun HevyCsvImportPreviewDialog(
    preview: HevyCsvImportPreview,
    isBusy: Boolean,
    errorMessage: String?,
    onSelectWeightUnit: (CsvWeightUnit) -> Unit,
    onConfirmImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val canImport = when (preview.kind) {
        CsvImportKind.WORKOUTS -> preview.newWorkoutsCount > 0
        CsvImportKind.MEASUREMENTS -> preview.newMeasurementsCount > 0
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Column {
                Text(
                    text = if (preview.kind == CsvImportKind.WORKOUTS) {
                        "Import Hevy Workouts CSV"
                    } else {
                        "Import Hevy Measurements CSV"
                    }
                )
                Text(
                    text = preview.sourceFileName,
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
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (preview.kind == CsvImportKind.WORKOUTS) {
                    Text(
                        text = "Workouts in file: ${preview.totalWorkoutsInFile}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "• New workouts to import: ${preview.newWorkoutsCount} (${preview.newSetsCount} sets)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (preview.duplicateWorkoutsCount > 0) {
                        Text(
                            text = "• Already in Training Hub (will skip): ${preview.duplicateWorkoutsCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "• Matched to existing exercises: ${preview.matchedExercisesCount}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (preview.newCustomExercisesCount > 0) {
                        Text(
                            text = "• New custom exercises to create: ${preview.newCustomExercisesCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                        val sample = preview.newCustomExerciseTitles.take(5).joinToString(", ")
                        val extra = (preview.newCustomExercisesCount - 5).coerceAtLeast(0)
                        Text(
                            text = sample + if (extra > 0) " (+$extra more)" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = "Bodyweight entries in file: ${preview.totalMeasurementsInFile}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "• New weigh-ins to import: ${preview.newMeasurementsCount}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (preview.earliestDateIso != null && preview.latestDateIso != null) {
                    Text(
                        text = "Date range: ${preview.earliestDateIso} → ${preview.latestDateIso}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (preview.skippedRows > 0) {
                    Text(
                        text = "Note: ${preview.skippedRows} empty or malformed row(s) were skipped.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CSV Weight Unit",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Detected: ${preview.detectedWeightUnit.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CsvWeightUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = preview.selectedWeightUnit == unit,
                                onClick = { if (!isBusy) onSelectWeightUnit(unit) },
                                label = { Text(unit.label) }
                            )
                        }
                    }
                }

                if (preview.kind == CsvImportKind.WORKOUTS) {
                    Text(
                        text = "Tip: Hevy CSV exports don't contain heart rate. Connect Google Health / Health Connect in Settings to automatically match historical workout HR.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmImport,
                enabled = !isBusy && canImport
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Importing...")
                } else {
                    Text(if (canImport) "Import" else "Nothing New")
                }
            }
        }
    )
}
