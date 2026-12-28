package com.traininghub.app.ui.ridedetail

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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import com.traininghub.app.TrainingConfig
import com.traininghub.app.domain.model.RideDetailData
import com.traininghub.app.domain.model.SprintDetail
import com.traininghub.app.ui.components.ChartLegend
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.RideStreamProfileChart
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.dashboard.SectionCard
import com.traininghub.app.ui.theme.ChartPalette

@Composable
fun RideDetailScreen(
    detail: RideDetailData?,
    isSharedToHealthConnect: Boolean = false,
    isSharingToHealthConnect: Boolean = false,
    onBack: () -> Unit,
    onAnalyzeInCoach: (RideDetailData) -> Unit,
    onShareToHealthConnect: (RideDetailData) -> Unit = {},
    onDeleteLocalRide: ((String) -> Unit)? = null
) {
    var showCadence by remember { mutableStateOf(true) }
    var showHeartRate by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxSize()) {
        TrainingHubTopBar(
            title = detail?.ride?.name ?: "Ride Breakdown",
            subtitle = detail?.let { d ->
                val vpr = d.ride.vprLevelSummary?.let { " · VPR $it" }.orEmpty()
                "${Formatters.localIsoDayWithDow(d.ride.startLocalIso)} · ${d.ride.movingMinutes} min$vpr"
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )

        if (detail == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Ride not found.", style = MaterialTheme.typography.bodyMedium)
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Ride summary metrics
            item {
                val r = detail.ride
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniStatCard("Sprints", "${r.sprints ?: 0}", Modifier.weight(1f))
                        MiniStatCard(
                            "Avg RPM",
                            r.sprintRpm?.toString() ?: "—",
                            Modifier.weight(1f),
                            highlightGreen = (r.sprintRpm ?: 0) >= TrainingConfig.AIRBIKE_TARGET_RPM
                        )
                        MiniStatCard("Avg W", r.sprintWatts?.toString() ?: "—", Modifier.weight(1f))
                        MiniStatCard(
                            "HR",
                            if (r.avgHr != null) "${r.avgHr}/${r.maxHr ?: "—"}" else "—",
                            Modifier.weight(1.2f)
                        )
                    }
                    if (r.vprLevelSummary != null || r.totalCaloriesKcal != null || r.distanceMeters != null || r.isLocalBleRide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (r.vprLevelSummary != null) {
                                MiniStatCard("VPR Level", r.vprLevelSummary, Modifier.weight(1f))
                            }
                            if (r.distanceMeters != null && r.distanceMeters > 0.0) {
                                MiniStatCard("Distance", "${"%.2f".format(r.distanceMeters / 1609.344)} mi", Modifier.weight(1f))
                            }
                            if (r.totalCaloriesKcal != null) {
                                MiniStatCard("Calories", "${r.totalCaloriesKcal} kcal", Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Second-by-second chart with shaded sprints
            item {
                SectionCard {
                    Text("Second-by-second ride profile", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Shaded bands mark auto-detected sprints (≥ ${detail.thresholdWatts} W). Tap or drag across the chart to inspect any second.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = showCadence,
                            onClick = { showCadence = !showCadence },
                            label = { Text("Cadence (rpm)") }
                        )
                        FilterChip(
                            selected = showHeartRate,
                            onClick = { showHeartRate = !showHeartRate },
                            label = { Text("Heart Rate (bpm)") }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    ChartLegend(
                        items = buildList {
                            add("Power (W)" to ChartPalette.SeriesOrange)
                            if (showCadence) add("Cadence" to ChartPalette.SeriesBlue)
                            if (showHeartRate) add("Heart Rate" to ChartPalette.SeriesRose)
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    RideStreamProfileChart(
                        points = detail.streamPoints,
                        sprints = detail.sprints,
                        thresholdWatts = detail.thresholdWatts,
                        showCadence = showCadence,
                        showHeartRate = showHeartRate
                    )
                }
            }

            // Sprint-by-sprint table
            item {
                SectionCard {
                    Text("Sprint-by-sprint breakdown", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Target is ${TrainingConfig.AIRBIKE_TARGET_RPM} rpm (highlighted green); ${TrainingConfig.AIRBIKE_LEVEL_UP_RPM} rpm across all sprints signals time to level up.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))

                    if (detail.sprints.isEmpty()) {
                        Text(
                            text = "No sprints matching the interval threshold were detected in this ride.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        SprintTableHeader()
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        detail.sprints.forEach { sp ->
                            SprintTableRow(sp)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }

            // Coach & Health Connect actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onAnalyzeInCoach(detail) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Analyze this ride in Gemini Coach")
                    }
                    OutlinedButton(
                        onClick = { onShareToHealthConnect(detail) },
                        enabled = !isSharingToHealthConnect,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSharingToHealthConnect) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                if (isSharedToHealthConnect) Icons.Default.CheckCircle else Icons.Default.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (isSharedToHealthConnect) "Shared to Google Health (Update)"
                            else "Share Ride to Google Health"
                        )
                    }
                    if (detail.ride.isLocalBleRide && onDeleteLocalRide != null) {
                        androidx.compose.material3.TextButton(
                            onClick = { onDeleteLocalRide(detail.ride.rideId) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Delete Local BLE Ride", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun MiniStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlightGreen: Boolean = false
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(10.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = if (highlightGreen) ChartPalette.SeriesEmerald else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SprintTableHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Text("#", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.5f))
        Text("Time", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.0f))
        Text("Dur", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.7f))
        Text("RPM", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.95f))
        Text("Watts", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
        Text("HR", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(1.0f))
    }
}

@Composable
private fun SprintTableRow(sp: SprintDetail) {
    val hitTarget = sp.avgRpm >= TrainingConfig.AIRBIKE_TARGET_RPM
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("${sp.index}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.5f))
        Text(Formatters.mmss(sp.startSec), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.0f))
        Text("${sp.durationSec}s", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, modifier = Modifier.weight(0.7f))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(0.95f)) {
            Text(
                text = "${sp.avgRpm}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (hitTarget) ChartPalette.SeriesEmerald else MaterialTheme.colorScheme.onSurface
            )
            Text("min ${sp.minRpm}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1.1f)) {
            Text("${sp.avgWatts} W", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            Text("pk ${sp.peakWatts}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = if (sp.avgHr != null) "${sp.avgHr}/${sp.maxHr ?: "—"}" else "—",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.0f)
        )
    }
}
