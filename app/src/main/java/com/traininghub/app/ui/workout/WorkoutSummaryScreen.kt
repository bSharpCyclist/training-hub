package com.traininghub.app.ui.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.workout.CompletedWorkoutSummary
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.RecoveryBadge
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.components.WorkoutHrZonesSection
import com.traininghub.app.ui.theme.ChartPalette

/**
 * Post-Workout Summary screen displaying total smart volume, PR trophy highlights,
 * synchronized 1 Hz BLE Heart Rate + Exercise Timeline Overlay chart, and Health Connect / Coach actions.
 */
@Composable
fun WorkoutSummaryScreen(
    summary: CompletedWorkoutSummary?,
    isSharedToHealthConnect: Boolean,
    isSharingToHealthConnect: Boolean,
    onShareToHealthConnect: (WorkoutLogRow) -> Unit,
    onAskCoach: (WorkoutLogRow) -> Unit,
    onDone: () -> Unit
) {
    if (summary == null) {
        onDone()
        return
    }
    val w = summary.workoutRow

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TrainingHubTopBar(
                title = "Workout Complete",
                subtitle = "${w.title} · ${Formatters.dayWithDow(w.startEpochMs)}"
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 4.dp) {
                Button(
                    onClick = onDone,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text("Done")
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
            // Hero summary KPIs
            item(key = "summary_kpis") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (w.isRecovery) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RecoveryBadge()
                                Text(
                                    text = "Included in volume totals, excluded from e1RM & PRs.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SummaryStatTile("Duration", "${w.minutes} min", Modifier.weight(1f))
                            SummaryStatTile("Volume", "${Formatters.commaLong(w.volumeLb)} lb", Modifier.weight(1.2f))
                            SummaryStatTile(
                                if (w.isRecovery) "Recovery Sets" else "Working Sets",
                                "${w.workingSets}",
                                Modifier.weight(1f)
                            )
                        }
                        if (summary.routineUpdated) {
                            Text(
                                text = "✓ Source routine updated with today's weights & reps.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChartPalette.SeriesEmerald
                            )
                        }
                    }
                }
            }

            // PR Trophies earned
            if (summary.prAchievements.isNotEmpty()) {
                item(key = "summary_prs") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ChartPalette.SeriesGold.copy(alpha = 0.14f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.EmojiEvents,
                                    contentDescription = null,
                                    tint = ChartPalette.SeriesGold,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Personal Records Hit (${summary.prAchievements.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            summary.prAchievements.forEach { pr ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${pr.exerciseTitle} (${pr.equipmentBadge})",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = pr.categories.joinToString(" · ") { it.label },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = pr.setSummary,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Synchronized 1 Hz Heart Rate + Exercise Timeline Overlay
            if (summary.hrDetail != null) {
                item(key = "summary_hr_overlay") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            WorkoutHrZonesSection(
                                detail = summary.hrDetail,
                                exerciseBands = summary.exerciseBands
                            )
                        }
                    }
                }
            }

            // Exercise breakdown
            item(key = "summary_exercises") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Exercise Breakdown", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        w.exercises.forEach { ex ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = ex.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (ex.totalVolumeLb > 0L) {
                                        Text(
                                            text = "${Formatters.commaLong(ex.totalVolumeLb)} lb",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                val setsLine = ex.sets.joinToString("  ·  ") { s ->
                                    val pfx = buildString {
                                        if (s.setType.equals("warmup", ignoreCase = true)) append("W ")
                                        else if (s.setType.equals("recovery", ignoreCase = true)) append("R ")
                                        if (!s.side.isNullOrBlank()) append("${s.side} ")
                                    }
                                    val wt = Formatters.weightLb(s.weightLb)
                                    val rep = when {
                                        s.reps != null -> "×${s.reps}"
                                        s.durationSeconds != null -> "${s.durationSeconds}s"
                                        else -> ""
                                    }
                                    val rpe = s.rpe?.let { " @$it" }.orEmpty()
                                    "$pfx$wt$rep$rpe"
                                }
                                Text(
                                    text = setsLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!ex.notes.isNullOrBlank()) {
                                    Text(
                                        text = "Note: ${ex.notes}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Share to Health Connect & Ask Coach actions
            item(key = "summary_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onShareToHealthConnect(w) },
                        enabled = !isSharingToHealthConnect,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSharingToHealthConnect) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Sharing to Google Health...")
                        } else {
                            Icon(
                                imageVector = if (isSharedToHealthConnect) Icons.Default.CheckCircle else Icons.Default.Share,
                                contentDescription = null,
                                tint = if (isSharedToHealthConnect) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isSharedToHealthConnect) "Shared to Google Health ✓" else "Share to Google Health")
                        }
                    }
                    OutlinedButton(
                        onClick = { onAskCoach(w) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Ask Gemini Coach for Feedback")
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}
