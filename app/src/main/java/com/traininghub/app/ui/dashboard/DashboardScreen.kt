package com.traininghub.app.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.traininghub.app.TrainingConfig
import com.traininghub.app.domain.model.DashboardData
import com.traininghub.app.domain.model.MainLiftSummary
import com.traininghub.app.domain.model.RideSummaryRow
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.ui.components.ChartLegend
import com.traininghub.app.ui.components.ChartReferenceLine
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.InteractiveLineChart
import com.traininghub.app.ui.components.InteractiveStackedBarChart
import com.traininghub.app.ui.components.LineChartPoint
import com.traininghub.app.ui.components.LineChartSeries
import com.traininghub.app.ui.components.StackedBarEntry
import com.traininghub.app.ui.theme.ChartPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    data: DashboardData,
    isSyncing: Boolean,
    lastSyncEpochMs: Long,
    syncMessage: String?,
    hasAnyApiConfigured: Boolean,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit,
    onRideClick: (String) -> Unit,
    onAskCoachWorkout: (WorkoutLogRow) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("Training Dashboard", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (isSyncing) "Syncing Hevy & Strava..." else Formatters.syncTimestamp(lastSyncEpochMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 14.dp)
                            .size(22.dp),
                        strokeWidth = 2.5.dp
                    )
                } else {
                    IconButton(onClick = onSyncNow) {
                        Icon(Icons.Default.Sync, contentDescription = "Sync now")
                    }
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!hasAnyApiConfigured) {
                item {
                    SetupOnboardingCard(onOpenSettings = onOpenSettings)
                }
            }

            if (!syncMessage.isNullOrBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = syncMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // 1. Summary Lede + 28-Day KPIs
            item {
                SummaryLedeAndKpis(data = data)
            }

            // 2. Main Lift Progress
            item {
                MainLiftProgressSection(data = data)
            }

            // 3. Weekly Volume & Frequency
            item {
                WeeklyVolumeSection(data = data)
            }

            // 4. Air-Bike Intervals (Charts + Tappable Rides Table)
            item {
                AirBikeSection(data = data, onRideClick = onRideClick)
            }

            // 5. Recent Workouts Header
            item {
                Column {
                    Text(
                        text = "Recent workouts",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Your 20 most recent Hevy sessions. Total volume includes warm-ups & Hevy bodyweight; HR comes from Strava.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (data.recentWorkouts.isEmpty()) {
                item {
                    SectionCard {
                        Text(
                            text = "No Hevy workouts synced yet. Add your Hevy Pro API key in Settings and tap Sync.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(data.recentWorkouts, key = { it.workoutId }) { workout ->
                    WorkoutLogCard(
                        workout = workout,
                        onAskCoach = { onAskCoachWorkout(workout) }
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SetupOnboardingCard(onOpenSettings: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Connect Your Accounts",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Add your Hevy Pro API key, personal Strava API credentials, and Gemini API key in Settings. All keys stay encrypted locally on your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onOpenSettings) {
                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Settings")
            }
        }
    }
}

@Composable
private fun SummaryLedeAndKpis(data: DashboardData) {
    val k = data.kpis
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val lede = buildAnnotatedString {
            append("In the last 28 days you logged ")
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)) {
                append("${k.workouts28d}")
            }
            append(" lifting sessions and ")
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)) {
                append("${k.rides28d}")
            }
            append(" air-bike rides.")
            if (k.latestRideSprints != null) {
                append(" On your latest ride, sprints averaged ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)) {
                    append("${k.latestRideSprintRpm ?: "—"} rpm")
                }
                append(" at ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)) {
                    append("${k.latestRideSprintWatts ?: "—"} W")
                }
                append(" across ${k.latestRideSprints} sprints.")
            }
        }
        Text(
            text = lede,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KpiCard(
                label = "Lifting · 28d",
                value = Formatters.commaInt(k.workouts28d),
                sub = "From Hevy",
                modifier = Modifier.weight(1f)
            )
            KpiCard(
                label = "Air-bike · 28d",
                value = Formatters.commaInt(k.rides28d),
                sub = "From Strava",
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KpiCard(
                label = "Avg lifting session",
                value = k.avgSessionMin?.let { "$it min" } ?: "—",
                sub = "Last 28 days",
                modifier = Modifier.weight(1f)
            )
            KpiCard(
                label = "Working sets / wk",
                value = "%.1f".format(k.workingSetsPerWeek),
                sub = "Warm-ups excluded",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun KpiCard(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MainLiftProgressSection(data: DashboardData) {
    val liftOrder = TrainingConfig.MAIN_LIFTS.values.toList()
    val series = remember(data.mainLiftPoints) {
        liftOrder.mapIndexed { idx, lift ->
            LineChartSeries(
                name = lift,
                color = ChartPalette.MainLiftColors.getOrElse(idx) { ChartPalette.SeriesBlue },
                points = data.mainLiftPoints
                    .filter { it.lift == lift }
                    .map { p ->
                        LineChartPoint(
                            x = p.startEpochMs,
                            y = p.e1rmLb.toDouble(),
                            tooltipLines = listOf(
                                "$lift · ${Formatters.dayWithDow(p.startEpochMs)}",
                                "Top ${p.topWeightLb}×${p.topReps}",
                                "e1RM ${p.e1rmLb} lb"
                            )
                        )
                    }
            )
        }
    }

    SectionCard {
        Text("Main lift progress", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Estimated 1RM (Epley; singles = actual weight; working sets ≤ 10 reps; barbell only). Tap or drag chart to inspect.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        ChartLegend(
            items = liftOrder.mapIndexed { i, name ->
                name to ChartPalette.MainLiftColors.getOrElse(i) { ChartPalette.SeriesBlue }
            }
        )
        Spacer(Modifier.height(8.dp))
        InteractiveLineChart(
            series = series,
            xLabelFormatter = { Formatters.shortDate(it) },
            yLabelFormatter = { "${it.toInt()}" },
            emptyMessage = "No barbell Bench, Squat, Deadlift, or Incline sessions synced yet."
        )

        if (data.mainLiftSummaries.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            MainLiftSummaryTable(rows = data.mainLiftSummaries)
        }
    }
}

@Composable
private fun MainLiftSummaryTable(rows: List<MainLiftSummary>) {
    val liftOrder = TrainingConfig.MAIN_LIFTS.values.toList()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { r ->
            val colorIdx = liftOrder.indexOf(r.lift).coerceAtLeast(0)
            val dotColor = ChartPalette.MainLiftColors.getOrElse(colorIdx) { ChartPalette.SeriesBlue }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .background(dotColor, CircleShape)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = r.lift,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${r.sessions} sessions",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Best e1RM",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${r.bestE1rmLb} lb",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${r.bestSet} · ${Formatters.shortDate(r.bestDateMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Latest",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${r.latestE1rmLb} lb",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${r.latestSet} · ${Formatters.shortDate(r.latestDateMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeeklyVolumeSection(data: DashboardData) {
    val recentWeeks = remember(data.weeklyStats) { data.weeklyStats.takeLast(14) }
    val sessionEntries = remember(recentWeeks) {
        recentWeeks.map { w ->
            StackedBarEntry(
                label = Formatters.weekLabel(w.weekStartIso),
                values = listOf(w.liftingSessions.toDouble(), w.rides.toDouble()),
                tooltipLines = listOf(
                    "Week of ${Formatters.weekLabel(w.weekStartIso)}",
                    "${w.liftingSessions} lifting · ${w.rides} air bike",
                    "${w.liftingMinutes} min"
                )
            )
        }
    }
    val volumeEntries = remember(recentWeeks) {
        recentWeeks.map { w ->
            StackedBarEntry(
                label = Formatters.weekLabel(w.weekStartIso),
                values = listOf(w.volumeLb.toDouble()),
                tooltipLines = listOf(
                    "Week of ${Formatters.weekLabel(w.weekStartIso)}",
                    "${Formatters.commaLong(w.volumeLb)} lb",
                    "${w.workingSets} working sets"
                )
            )
        }
    }

    SectionCard {
        Text("Weekly volume & frequency", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        val bwNote = data.latestBodyweightLb?.let {
            " Latest Hevy bodyweight: ${"%.1f".format(it)} lb (${data.latestBodyweightDate})."
        }.orEmpty()
        Text(
            text = "Monday-start weeks. Total volume matches Hevy (all sets incl. warm-ups + Hevy bodyweight on weighted dips/pull-ups).$bwNote",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Text("Sessions per week", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        ChartLegend(
            items = listOf(
                "Lifting (Hevy)" to ChartPalette.SeriesBlue,
                "Air bike (Strava)" to ChartPalette.SeriesOrange
            )
        )
        Spacer(Modifier.height(6.dp))
        InteractiveStackedBarChart(
            entries = sessionEntries,
            seriesColors = listOf(ChartPalette.SeriesBlue, ChartPalette.SeriesOrange),
            emptyMessage = "No weekly sessions yet."
        )

        Spacer(Modifier.height(14.dp))
        Text("Total volume per week (lb)", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        InteractiveStackedBarChart(
            entries = volumeEntries,
            seriesColors = listOf(ChartPalette.SeriesBlue),
            yLabelFormatter = { Formatters.compactVolume(it) },
            emptyMessage = "No lifting volume yet."
        )
    }
}

@Composable
private fun AirBikeSection(
    data: DashboardData,
    onRideClick: (String) -> Unit
) {
    val rpmSeries = remember(data.rideIntervals) {
        val pts = data.rideIntervals
            .filter { it.sprintRpm != null }
            .sortedBy { it.startEpochMs }
            .map { r ->
                LineChartPoint(
                    x = r.startEpochMs,
                    y = r.sprintRpm!!.toDouble(),
                    tooltipLines = listOf(
                        Formatters.localIsoDayWithDow(r.startLocalIso),
                        "${r.sprintsCount} sprints",
                        "${r.sprintRpm} rpm avg (min ${r.minSprintRpm ?: "—"})",
                        "${r.sprintWatts ?: "—"} W"
                    )
                )
            }
        listOf(LineChartSeries("Sprint rpm", ChartPalette.SeriesBlue, pts))
    }

    val powerSeries = remember(data.rideIntervals) {
        val pts = data.rideIntervals
            .filter { it.sprintWatts != null }
            .sortedBy { it.startEpochMs }
            .map { r ->
                LineChartPoint(
                    x = r.startEpochMs,
                    y = r.sprintWatts!!.toDouble(),
                    tooltipLines = listOf(
                        Formatters.localIsoDayWithDow(r.startLocalIso),
                        "${r.sprintsCount} sprints",
                        "${r.sprintWatts} W avg (best ${r.bestSprintWatts ?: "—"} W)",
                        "${r.sprintRpm ?: "—"} rpm"
                    )
                )
            }
        listOf(LineChartSeries("Sprint power", ChartPalette.SeriesOrange, pts))
    }

    SectionCard {
        Text("Air-bike intervals", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Auto-detected sprints (8–45s ≥ max(200 W, 1.6× median)). Target 80 rpm; level up at 85 rpm. Tap any ride below for the sprint-by-sprint breakdown.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Text("Average sprint cadence (rpm)", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        InteractiveLineChart(
            series = rpmSeries,
            xLabelFormatter = { Formatters.shortDate(it) },
            referenceLines = listOf(
                ChartReferenceLine(TrainingConfig.AIRBIKE_TARGET_RPM.toDouble(), "Target 80"),
                ChartReferenceLine(TrainingConfig.AIRBIKE_LEVEL_UP_RPM.toDouble(), "Level up 85", ChartPalette.SeriesEmerald)
            ),
            emptyMessage = "No air-bike sprint streams synced yet."
        )

        Spacer(Modifier.height(14.dp))
        Text("Average sprint power (W)", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        InteractiveLineChart(
            series = powerSeries,
            xLabelFormatter = { Formatters.shortDate(it) },
            emptyMessage = "No air-bike sprint streams synced yet."
        )

        if (data.rideRows.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Rides (tap for sprint-by-sprint)", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            data.rideRows.take(16).forEach { ride ->
                RideRowItem(ride = ride, onClick = { onRideClick(ride.rideId) })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun RideRowItem(ride: RideSummaryRow, onClick: () -> Unit) {
    val hitTarget = (ride.sprintRpm ?: 0) >= TrainingConfig.AIRBIKE_TARGET_RPM
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Formatters.localIsoDayWithDow(ride.startLocalIso),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${ride.movingMinutes} min",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                Text(
                    text = "${ride.sprints ?: "—"} sprints",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${ride.sprintRpm ?: "—"} rpm",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (hitTarget) ChartPalette.SeriesEmerald else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${ride.sprintWatts ?: "—"} W (best ${ride.bestSprintWatts ?: "—"})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (ride.avgHr != null) {
                    Text(
                        text = "HR ${ride.avgHr}/${ride.maxHr ?: "—"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Inspect sprints",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WorkoutLogCard(
    workout: WorkoutLogRow,
    onAskCoach: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = workout.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${Formatters.dayWithDow(workout.startEpochMs)} · ${workout.minutes} min · ${workout.workingSets} working sets",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${Formatters.commaLong(workout.volumeLb)} lb",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (workout.avgHr != null) {
                        Text(
                            text = "HR ${workout.avgHr}/${workout.maxHr ?: "—"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChartPalette.SeriesRose
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (workout.topSetsSummary.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = workout.topSetsSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(8.dp))
                    workout.exercises.forEach { ex ->
                        Text(ex.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        val setsLine = ex.sets.joinToString("  ·  ") { s ->
                            val prefix = if (s.setType == "warmup") "W " else ""
                            val w = Formatters.weightLb(s.weightLb)
                            val rep = when {
                                s.reps != null -> "×${s.reps}"
                                s.durationSeconds != null -> "${s.durationSeconds}s"
                                else -> ""
                            }
                            val rpe = s.rpe?.let { " @$it" } ?: ""
                            "$prefix$w$rep$rpe"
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
                        Spacer(Modifier.height(6.dp))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onAskCoach) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ask Gemini for feedback")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}
