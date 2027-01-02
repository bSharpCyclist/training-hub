package com.traininghub.app.ui.dashboard

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.ble.BleHrStatusSnapshot
import com.traininghub.app.data.ble.BlePermissionsHelper
import com.traininghub.app.data.ble.HrRecordingState
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.SavedReportEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.reporting.ReportSpec
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.DashboardData
import com.traininghub.app.domain.model.DashboardLayoutPreferences
import com.traininghub.app.domain.model.DashboardSectionId
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.HealthConnectRecoverySummary
import com.traininghub.app.domain.model.HrDataSource
import com.traininghub.app.domain.model.MainLiftSummary
import com.traininghub.app.domain.model.RideSummaryRow
import com.traininghub.app.domain.model.TrackedMainLift
import com.traininghub.app.domain.model.WorkoutHrDetail
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.ui.components.BodyweightLogDialog
import com.traininghub.app.ui.components.ChartLegend
import com.traininghub.app.ui.components.ChartReferenceLine
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.InteractiveLineChart
import com.traininghub.app.ui.components.InteractiveStackedBarChart
import com.traininghub.app.ui.components.LineChartPoint
import com.traininghub.app.ui.components.LineChartSeries
import com.traininghub.app.ui.components.RecoveryBadge
import com.traininghub.app.ui.components.SourceBadge
import com.traininghub.app.ui.components.StackedBarEntry
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.components.WorkoutHrZonesSection
import com.traininghub.app.ui.components.sourceBadgeLabel
import com.traininghub.app.ui.reports.ReportCard
import com.traininghub.app.ui.theme.ChartPalette
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    data: DashboardData,
    dashboardPreferences: DashboardLayoutPreferences = DashboardLayoutPreferences(),
    exerciseTemplates: List<ExerciseTemplateEntity> = emptyList(),
    exercisePrSummaries: Map<String, ExercisePrSummary> = emptyMap(),
    bodyMeasurements: List<BodyMeasurementEntity> = emptyList(),
    routines: List<RoutineEntity> = emptyList(),
    savedReports: List<SavedReportEntity> = emptyList(),
    refreshingReportId: String? = null,
    isWorkoutActive: Boolean = false,
    isSyncing: Boolean,
    lastSyncEpochMs: Long,
    syncMessage: String?,
    hasAnyApiConfigured: Boolean,
    savedHrDeviceName: String,
    hasSavedHrDevice: Boolean,
    hasSavedBikeDevice: Boolean = false,
    isAirBikeRecording: Boolean = false,
    userMaxHrBpm: Int,
    bleHrStatus: BleHrStatusSnapshot,
    hrRecordingState: HrRecordingState,
    sharingHealthConnectKey: String? = null,
    onStartHrRecording: () -> Unit,
    onStopHrRecording: () -> Unit,
    onDeleteHrSession: (String) -> Unit,
    onBlePermissionDenied: (String) -> Unit,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAirBikeRide: () -> Unit = {},
    onStartBlankWorkout: () -> Unit = {},
    onStartRoutineWorkout: (RoutineEntity) -> Unit = {},
    onOpenActiveWorkout: () -> Unit = {},
    onEditWorkout: (String) -> Unit = {},
    onDeleteWorkout: (workoutId: String, deleteLinkedHr: Boolean, linkedHrSessionId: String?) -> Unit = { _, _, _ -> },
    onRideClick: (String) -> Unit,
    onAskCoachWorkout: (WorkoutLogRow) -> Unit,
    onShareWorkoutToHealthConnect: (WorkoutLogRow) -> Unit = {},
    onShareHrSessionToHealthConnect: (WorkoutHrDetail) -> Unit = {},
    onLogBodyweight: (weightLb: Double, dateIso: String) -> Unit = { _, _ -> },
    onDeleteBodyweight: (dateIso: String) -> Unit = {},
    onMoveDashboardSection: (DashboardSectionId, Int) -> Unit = { _, _ -> },
    onToggleDashboardSectionHidden: (DashboardSectionId) -> Unit = {},
    onToggleDashboardSectionCollapsed: (DashboardSectionId) -> Unit = {},
    onSetDashboardRecentCounts: (ridesCount: Int?, workoutsCount: Int?, hcActivitiesCount: Int?) -> Unit = { _, _, _ -> },
    onSaveTrackedMainLifts: (List<TrackedMainLift>) -> Unit = {},
    onResetDashboardDefaults: () -> Unit = {},
    onOpenAllWorkouts: () -> Unit = {},
    onOpenAllRides: () -> Unit = {},
    onOpenSavedReports: () -> Unit = {},
    onTogglePinReport: (String) -> Unit = {},
    onMovePinnedReport: (String, Int) -> Unit = { _, _ -> },
    onRefreshSavedReport: (String) -> Unit = {},
    onShareReportGraphic: (ReportSpec) -> Unit = {},
    onCopyReportSummary: (ReportSpec) -> Unit = {}
) {
    val context = LocalContext.current
    var showBodyweightDialog by remember { mutableStateOf(false) }
    var showStartWorkoutDialog by remember { mutableStateOf(false) }
    var showCustomizeDialog by remember { mutableStateOf(false) }
    var showEditMainLiftsDialog by remember { mutableStateOf(false) }
    var deletingWorkout by remember { mutableStateOf<WorkoutLogRow?>(null) }
    val recordingPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        // BLE permissions are required; notification permission is strongly recommended but shouldn't hard-block
        if (BlePermissionsHelper.hasAllBlePermissions(context)) {
            onStartHrRecording()
        } else {
            onBlePermissionDenied("Bluetooth permission is required to record heart rate from your Garmin strap.")
        }
    }

    fun requestAndStartRecording() {
        val needed = BlePermissionsHelper.requiredRecordingPermissions()
        val hasBle = BlePermissionsHelper.hasAllBlePermissions(context)
        if (hasBle) {
            onStartHrRecording()
        } else {
            recordingPermissionLauncher.launch(needed)
        }
    }

    val orderedVisibleSections = remember(dashboardPreferences) {
        dashboardPreferences.orderedSections().filterNot { dashboardPreferences.isHidden(it) }
    }
    val allWorkouts = remember(data.allWorkouts, data.recentWorkouts) {
        if (data.allWorkouts.isNotEmpty()) data.allWorkouts else data.recentWorkouts
    }
    val visibleWorkouts = remember(allWorkouts, dashboardPreferences.recentWorkoutsCount) {
        allWorkouts.take(dashboardPreferences.recentWorkoutsCount)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TrainingHubTopBar(
            title = "Training Dashboard",
            subtitle = if (isSyncing) "Syncing data & Google Health..." else Formatters.syncTimestamp(lastSyncEpochMs),
            actions = {
                IconButton(onClick = onOpenSavedReports) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Default.BarChart,
                        contentDescription = "Saved reports"
                    )
                }
                IconButton(onClick = { showCustomizeDialog = true }) {
                    Icon(Icons.Default.Tune, contentDescription = "Customize dashboard")
                }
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
                item(key = "onboarding") {
                    SetupOnboardingCard(
                        onStartWorkout = {
                            if (isWorkoutActive) onOpenActiveWorkout()
                            else showStartWorkoutDialog = true
                        },
                        onOpenSettings = onOpenSettings
                    )
                }
            }

            if (!syncMessage.isNullOrBlank()) {
                item(key = "sync_banner") {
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

            // Always surface live standalone HR recording at the top when active
            if (hrRecordingState.isRecording && !isWorkoutActive && !isAirBikeRecording) {
                item(key = "live_hr_recorder") {
                    LiveHrRecorderCard(
                        hasSavedHrDevice = hasSavedHrDevice,
                        savedHrDeviceName = savedHrDeviceName,
                        userMaxHrBpm = userMaxHrBpm,
                        bleHrStatus = bleHrStatus,
                        recordingState = hrRecordingState,
                        onStartRecording = { requestAndStartRecording() },
                        onStopRecording = onStopHrRecording,
                        onOpenSettings = onOpenSettings
                    )
                }
            }

            // If user hid or collapsed Quick Launchers while a session is live, keep active session banner visible
            val launchersHiddenOrCollapsed = dashboardPreferences.isHidden(DashboardSectionId.QUICK_LAUNCHERS) ||
                dashboardPreferences.isCollapsed(DashboardSectionId.QUICK_LAUNCHERS)
            if (launchersHiddenOrCollapsed && isWorkoutActive) {
                item(key = "active_workout_pinned") {
                    QuickWorkoutLauncherCard(
                        isWorkoutActive = true,
                        hasSavedHrDevice = hasSavedHrDevice,
                        savedHrDeviceName = savedHrDeviceName,
                        userMaxHrBpm = userMaxHrBpm,
                        bleHrStatus = bleHrStatus,
                        hrRecordingState = hrRecordingState,
                        onClick = onOpenActiveWorkout
                    )
                }
            }
            if (launchersHiddenOrCollapsed && isAirBikeRecording) {
                item(key = "active_airbike_pinned") {
                    QuickAirBikeLauncherCard(
                        isAirBikeRecording = true,
                        hasSavedBikeDevice = hasSavedBikeDevice,
                        onOpenAirBikeRide = onOpenAirBikeRide
                    )
                }
            }

            if (orderedVisibleSections.isEmpty()) {
                item(key = "all_sections_hidden") {
                    SectionCard {
                        Text(
                            text = "All Dashboard sections are hidden",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap Customize Dashboard to choose which sections to display.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { showCustomizeDialog = true }) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Customize Dashboard")
                        }
                    }
                }
            }

            var renderedUnmatchedHr = false

            orderedVisibleSections.forEach { section ->
                val isCollapsed = dashboardPreferences.isCollapsed(section)
                when (section) {
                    DashboardSectionId.QUICK_LAUNCHERS -> {
                        item(key = "section_${section.key}") {
                            if (isCollapsed) {
                                CollapsedDashboardSectionCard(
                                    title = "Quick Launchers",
                                    summary = "Strength Workout · REP Strive Air Bike",
                                    onExpand = { onToggleDashboardSectionCollapsed(section) }
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    QuickWorkoutLauncherCard(
                                        isWorkoutActive = isWorkoutActive,
                                        hasSavedHrDevice = hasSavedHrDevice,
                                        savedHrDeviceName = savedHrDeviceName,
                                        userMaxHrBpm = userMaxHrBpm,
                                        bleHrStatus = bleHrStatus,
                                        hrRecordingState = hrRecordingState,
                                        onClick = {
                                            if (isWorkoutActive) onOpenActiveWorkout()
                                            else showStartWorkoutDialog = true
                                        }
                                    )
                                    QuickAirBikeLauncherCard(
                                        isAirBikeRecording = isAirBikeRecording,
                                        hasSavedBikeDevice = hasSavedBikeDevice,
                                        onOpenAirBikeRide = onOpenAirBikeRide
                                    )
                                }
                            }
                        }
                    }

                    DashboardSectionId.SUMMARY_KPIS -> {
                        item(key = "section_${section.key}") {
                            SummaryLedeAndKpis(
                                data = data,
                                isCollapsed = isCollapsed,
                                onToggleCollapse = { onToggleDashboardSectionCollapsed(section) }
                            )
                        }
                    }

                    DashboardSectionId.PINNED_REPORTS -> {
                        val reportsById = savedReports.associateBy { it.id }
                        val pinnedEntities = dashboardPreferences.pinnedReportIds.mapNotNull { reportsById[it] }
                        if (pinnedEntities.isNotEmpty()) {
                            if (isCollapsed) {
                                item(key = "section_${section.key}") {
                                    CollapsedDashboardSectionCard(
                                        title = "Pinned Reports",
                                        summary = "${pinnedEntities.size} pinned · offline auto-refresh",
                                        onExpand = { onToggleDashboardSectionCollapsed(section) }
                                    )
                                }
                            } else {
                                item(key = "section_${section.key}_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Pinned Reports",
                                            style = MaterialTheme.typography.titleMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = onOpenSavedReports,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        ) {
                                            Text("Saved Reports", style = MaterialTheme.typography.labelMedium)
                                        }
                                        IconButton(
                                            onClick = { onToggleDashboardSectionCollapsed(section) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.ExpandLess,
                                                contentDescription = "Collapse Pinned Reports"
                                            )
                                        }
                                    }
                                }
                                pinnedEntities.forEachIndexed { idx, saved ->
                                    item(key = "pinned_report_${saved.id}") {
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
                                                isDashboardMode = true,
                                                isPinnedToDashboard = true,
                                                tableInitiallyCollapsed = true,
                                                isRefreshing = refreshingReportId == saved.id,
                                                onRefresh = { onRefreshSavedReport(saved.id) },
                                                onTogglePin = { onTogglePinReport(saved.id) },
                                                onMovePinnedUp = if (pinnedEntities.size > 1 && idx > 0) {
                                                    { onMovePinnedReport(saved.id, -1) }
                                                } else null,
                                                onMovePinnedDown = if (pinnedEntities.size > 1 && idx < pinnedEntities.lastIndex) {
                                                    { onMovePinnedReport(saved.id, +1) }
                                                } else null,
                                                onShareGraphic = { onShareReportGraphic(decoded) },
                                                onCopySummary = { onCopyReportSummary(decoded) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    DashboardSectionId.MAIN_LIFTS -> {
                        item(key = "section_${section.key}") {
                            MainLiftProgressSection(
                                data = data,
                                isCollapsed = isCollapsed,
                                onToggleCollapse = { onToggleDashboardSectionCollapsed(section) },
                                onEditLifts = { showEditMainLiftsDialog = true }
                            )
                        }
                    }

                    DashboardSectionId.WEEKLY_VOLUME -> {
                        item(key = "section_${section.key}") {
                            WeeklyVolumeSection(
                                data = data,
                                isCollapsed = isCollapsed,
                                onToggleCollapse = { onToggleDashboardSectionCollapsed(section) },
                                onLogBodyweightClick = { showBodyweightDialog = true }
                            )
                        }
                    }

                    DashboardSectionId.AIR_BIKE -> {
                        item(key = "section_${section.key}") {
                            AirBikeSection(
                                data = data,
                                isAirBikeRecording = isAirBikeRecording,
                                isCollapsed = isCollapsed,
                                recentRidesLimit = dashboardPreferences.recentRidesCount,
                                onToggleCollapse = { onToggleDashboardSectionCollapsed(section) },
                                onOpenAirBikeRide = onOpenAirBikeRide,
                                onRideClick = onRideClick,
                                onOpenAllRides = onOpenAllRides
                            )
                        }
                    }

                    DashboardSectionId.RECENT_WORKOUTS -> {
                        if (data.unmatchedHrSessions.isNotEmpty() && !renderedUnmatchedHr) {
                            renderedUnmatchedHr = true
                            item(key = "unmatched_hr_header") {
                                Column {
                                    Text(
                                        text = "Standalone BLE HR recordings",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "1 Hz heart rate sessions not linked to a logged workout. Expand to view zones or share to Google Health.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            items(data.unmatchedHrSessions, key = { "hr_${it.sessionId}" }) { session ->
                                UnmatchedHrSessionCard(
                                    detail = session,
                                    isSharedToHealthConnect = session.sessionId in data.sharedToHealthConnectHrSessionIds,
                                    isSharingToHealthConnect = sharingHealthConnectKey == "hr_${session.sessionId}",
                                    onShareToHealthConnect = { onShareHrSessionToHealthConnect(session) },
                                    onDelete = { onDeleteHrSession(session.sessionId) }
                                )
                            }
                        }

                        if (isCollapsed) {
                            item(key = "section_${section.key}_collapsed") {
                                val latestLabel = allWorkouts.firstOrNull()?.let { w ->
                                    "Latest: ${w.title} (${Formatters.shortDate(w.startEpochMs)})"
                                } ?: "No workouts logged yet"
                                CollapsedDashboardSectionCard(
                                    title = "Recent workouts (${allWorkouts.size})",
                                    summary = latestLabel,
                                    onExpand = { onToggleDashboardSectionCollapsed(section) }
                                )
                            }
                        } else {
                            item(key = "section_${section.key}_header") {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onToggleDashboardSectionCollapsed(section) },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Recent workouts",
                                            style = MaterialTheme.typography.titleMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Button(
                                            onClick = {
                                                if (isWorkoutActive) onOpenActiveWorkout()
                                                else showStartWorkoutDialog = true
                                            },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isWorkoutActive) Icons.Default.FitnessCenter else Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (isWorkoutActive) "Resume" else "Start Workout")
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Default.ExpandLess,
                                            contentDescription = "Collapse recent workouts",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    val subtitleText = if (allWorkouts.isEmpty()) {
                                        "Direct BLE HR strap streams include Exercise Overlays; tap any workout for sets, HR curve, editing, or sharing to Google Health."
                                    } else {
                                        "Showing latest ${visibleWorkouts.size} of ${allWorkouts.size} workouts. Tap any workout for sets, HR curve, editing, or sharing to Google Health."
                                    }
                                    Text(
                                        text = subtitleText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (visibleWorkouts.isEmpty()) {
                                item(key = "recent_workouts_empty") {
                                    SectionCard {
                                        Text(
                                            text = "No workouts logged yet. Tap Start Workout above or sync your history in Settings.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                items(visibleWorkouts, key = { it.workoutId }) { workout ->
                                    WorkoutLogCard(
                                        workout = workout,
                                        isSharedToHealthConnect = workout.workoutId in data.sharedToHealthConnectWorkoutIds,
                                        isSharingToHealthConnect = sharingHealthConnectKey == "workout_${workout.workoutId}",
                                        onShareToHealthConnect = { onShareWorkoutToHealthConnect(workout) },
                                        onEditWorkout = { onEditWorkout(workout.workoutId) },
                                        onDeleteWorkout = { deletingWorkout = workout },
                                        onAskCoach = { onAskCoachWorkout(workout) }
                                    )
                                }
                                if (allWorkouts.size > visibleWorkouts.size) {
                                    item(key = "view_all_workouts_btn") {
                                        OutlinedButton(
                                            onClick = onOpenAllWorkouts,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("View all ${allWorkouts.size} workouts")
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    DashboardSectionId.RECOVERY_HEALTH -> {
                        if (data.healthConnect.hasAnyData) {
                            item(key = "section_${section.key}") {
                                HealthConnectRecoverySection(
                                    summary = data.healthConnect,
                                    isCollapsed = isCollapsed,
                                    recentActivitiesLimit = dashboardPreferences.recentHcActivitiesCount,
                                    onToggleCollapse = { onToggleDashboardSectionCollapsed(section) }
                                )
                            }
                        }
                    }
                }
            }

            if (data.unmatchedHrSessions.isNotEmpty() && !renderedUnmatchedHr) {
                item(key = "unmatched_hr_header_fallback") {
                    Column {
                        Text(
                            text = "Standalone BLE HR recordings",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "1 Hz heart rate sessions not linked to a logged workout. Expand to view zones or share to Google Health.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(data.unmatchedHrSessions, key = { "hr_fb_${it.sessionId}" }) { session ->
                    UnmatchedHrSessionCard(
                        detail = session,
                        isSharedToHealthConnect = session.sessionId in data.sharedToHealthConnectHrSessionIds,
                        isSharingToHealthConnect = sharingHealthConnectKey == "hr_${session.sessionId}",
                        onShareToHealthConnect = { onShareHrSessionToHealthConnect(session) },
                        onDelete = { onDeleteHrSession(session.sessionId) }
                    )
                }
            }

            item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showCustomizeDialog) {
        CustomizeDashboardDialog(
            preferences = dashboardPreferences,
            onMoveSection = onMoveDashboardSection,
            onToggleSectionHidden = onToggleDashboardSectionHidden,
            onToggleSectionCollapsed = onToggleDashboardSectionCollapsed,
            onSetRecentCounts = onSetDashboardRecentCounts,
            onOpenEditMainLifts = { showEditMainLiftsDialog = true },
            onResetDefaults = onResetDashboardDefaults,
            onDismiss = { showCustomizeDialog = false }
        )
    }

    if (showEditMainLiftsDialog) {
        EditMainLiftsDialog(
            currentLifts = dashboardPreferences.trackedMainLifts,
            templates = exerciseTemplates,
            prSummaries = exercisePrSummaries,
            onSave = onSaveTrackedMainLifts,
            onDismiss = { showEditMainLiftsDialog = false }
        )
    }

    if (showBodyweightDialog) {
        BodyweightLogDialog(
            latestWeightLb = data.latestBodyweightLb,
            history = bodyMeasurements,
            onDismiss = { showBodyweightDialog = false },
            onSaveWeighIn = onLogBodyweight,
            onDeleteWeighIn = onDeleteBodyweight
        )
    }

    if (showStartWorkoutDialog) {
        AlertDialog(
            onDismissRequest = { showStartWorkoutDialog = false },
            title = { Text("Start Workout") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            showStartWorkoutDialog = false
                            onStartBlankWorkout()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Start Empty Workout")
                    }
                    if (routines.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "Or start from a routine:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        routines.take(8).forEach { r ->
                            OutlinedButton(
                                onClick = {
                                    showStartWorkoutDialog = false
                                    onStartRoutineWorkout(r)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showStartWorkoutDialog = false }) { Text("Cancel") }
            }
        )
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

@Composable
private fun CollapsedDashboardSectionCard(
    title: String,
    summary: String,
    onExpand: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onExpand)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QuickAirBikeLauncherCard(
    isAirBikeRecording: Boolean,
    hasSavedBikeDevice: Boolean,
    onOpenAirBikeRide: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isAirBikeRecording) {
                ChartPalette.SeriesOrange.copy(alpha = 0.14f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenAirBikeRide)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.AutoMirrored.Filled.DirectionsBike,
                contentDescription = null,
                tint = ChartPalette.SeriesOrange,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isAirBikeRecording) "Air-Bike Ride in Progress" else "REP Strive Air Bike",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = when {
                        isAirBikeRecording -> "Tap to return to live intervals & Watts/RPM display"
                        hasSavedBikeDevice -> "Live Watts, RPM, VPR resistance, HR & interval timer"
                        else -> "Pair your Air Bike in Settings or ride with manual VPR"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onOpenAirBikeRide) {
                Text(if (isAirBikeRecording) "Open" else "Start Ride")
            }
        }
    }
}

@Composable
private fun SetupOnboardingCard(
    onStartWorkout: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Welcome to Training Hub",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "100% standalone and local-first — start logging strength workouts right away, load starter routines in the Routines tab, or import your Hevy history (free CSV or Pro API) and pair BLE sensors / Health Connect in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onStartWorkout) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start Workout")
                }
                OutlinedButton(onClick = onOpenSettings) {
                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import / Settings")
                }
            }
        }
    }
}

@Composable
private fun SummaryLedeAndKpis(
    data: DashboardData,
    isCollapsed: Boolean = false,
    onToggleCollapse: () -> Unit = {}
) {
    val k = data.kpis
    if (isCollapsed) {
        val summary = "${k.workouts28d} lifts · ${k.rides28d} rides · ${"%.1f".format(k.workingSetsPerWeek)} sets/wk"
        CollapsedDashboardSectionCard(
            title = "28-Day summary & KPIs",
            summary = summary,
            onExpand = onToggleCollapse
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleCollapse),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Default.ExpandLess,
                contentDescription = "Collapse 28-day summary",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KpiCard(
                label = "Lifting · 28d",
                value = Formatters.commaInt(k.workouts28d),
                sub = "Strength sessions",
                modifier = Modifier.weight(1f)
            )
            KpiCard(
                label = "Air-bike · 28d",
                value = Formatters.commaInt(k.rides28d),
                sub = "Air-bike rides",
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
private fun MainLiftProgressSection(
    data: DashboardData,
    isCollapsed: Boolean = false,
    onToggleCollapse: () -> Unit = {},
    onEditLifts: () -> Unit = {}
) {
    val liftOrder = data.trackedMainLiftLabels
    if (isCollapsed) {
        val summaryText = when {
            data.mainLiftSummaries.isNotEmpty() -> data.mainLiftSummaries.take(3).joinToString(" · ") {
                "${it.lift} ${it.bestE1rmLb} lb"
            }
            liftOrder.isNotEmpty() -> "${liftOrder.size} tracked lifts · tap to expand"
            else -> "No lifts selected · tap to expand"
        }
        CollapsedDashboardSectionCard(
            title = "Main lift progress",
            summary = summaryText,
            onExpand = onToggleCollapse
        )
        return
    }

    val series = remember(data.mainLiftPoints, liftOrder) {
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleCollapse),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Main lift progress",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onEditLifts,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Edit")
            }
            Icon(
                imageVector = Icons.Default.ExpandLess,
                contentDescription = "Collapse main lift progress",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Estimated 1RM (Epley; singles = actual weight; working sets ≤ 10 reps; excludes warm-ups & recovery). Tap Edit to choose up to 6 lifts, or drag chart to inspect.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (liftOrder.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "No lifts selected for Main Lift Progress.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onEditLifts) {
                Text("Choose lifts")
            }
        } else {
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
                emptyMessage = "No logged sessions for your selected main lifts yet."
            )

            if (data.mainLiftSummaries.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                MainLiftSummaryTable(rows = data.mainLiftSummaries, liftOrder = liftOrder)
            }
        }
    }
}

@Composable
private fun MainLiftSummaryTable(
    rows: List<MainLiftSummary>,
    liftOrder: List<String>
) {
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
private fun WeeklyVolumeSection(
    data: DashboardData,
    isCollapsed: Boolean = false,
    onToggleCollapse: () -> Unit = {},
    onLogBodyweightClick: () -> Unit = {}
) {
    val recentWeeks = remember(data.weeklyStats) { data.weeklyStats.takeLast(14) }
    if (isCollapsed) {
        val latest = recentWeeks.lastOrNull()
        val summary = if (latest != null) {
            "This week: ${latest.liftingSessions} lifts · ${Formatters.commaLong(latest.volumeLb)} lb"
        } else {
            "No weekly volume yet"
        }
        CollapsedDashboardSectionCard(
            title = "Weekly volume & frequency",
            summary = summary,
            onExpand = onToggleCollapse
        )
        return
    }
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleCollapse),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Weekly volume & frequency",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onLogBodyweightClick) {
                Text(
                    text = data.latestBodyweightLb?.let { "${"%.1f".format(it)} lb · Log BW" } ?: "Log BW",
                    style = MaterialTheme.typography.labelMedium
                )
            }
            Icon(
                imageVector = Icons.Default.ExpandLess,
                contentDescription = "Collapse weekly volume",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val bwNote = data.latestBodyweightLb?.let {
            " Latest bodyweight: ${"%.1f".format(it)} lb (${data.latestBodyweightDate})."
        }.orEmpty()
        Text(
            text = "Monday-start weeks. Preserves original Hevy history volume while applying smart per-hand, Tonal & bodyweight math on new workouts.$bwNote",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Text("Sessions per week", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        ChartLegend(
            items = listOf(
                "Lifting" to ChartPalette.SeriesBlue,
                "Air bike" to ChartPalette.SeriesOrange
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
    isAirBikeRecording: Boolean = false,
    isCollapsed: Boolean = false,
    recentRidesLimit: Int = DashboardLayoutPreferences.DEFAULT_RECENT_RIDES_COUNT,
    onToggleCollapse: () -> Unit = {},
    onOpenAirBikeRide: () -> Unit = {},
    onRideClick: (String) -> Unit,
    onOpenAllRides: () -> Unit = {}
) {
    if (isCollapsed) {
        val latest = data.rideRows.firstOrNull()
        val summary = if (latest != null) {
            val rpm = latest.sprintRpm?.let { "$it rpm" } ?: "—"
            val watts = latest.sprintWatts?.let { "$it W" } ?: "—"
            "${data.rideRows.size} rides · latest $rpm / $watts"
        } else {
            "No air-bike rides logged yet"
        }
        CollapsedDashboardSectionCard(
            title = "Air-bike intervals",
            summary = summary,
            onExpand = onToggleCollapse
        )
        return
    }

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

    val visibleRides = remember(data.rideRows, recentRidesLimit) {
        data.rideRows.take(recentRidesLimit)
    }

    SectionCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleCollapse),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Air-bike intervals",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onOpenAirBikeRide,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.DirectionsBike,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isAirBikeRecording) "Live Ride" else "Start Ride")
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Default.ExpandLess,
                contentDescription = "Collapse air-bike intervals",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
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

        if (visibleRides.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent rides (${visibleRides.size} of ${data.rideRows.size})",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (data.rideRows.size > visibleRides.size) {
                    TextButton(
                        onClick = onOpenAllRides,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("View all")
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            visibleRides.forEach { ride ->
                RideRowItem(ride = ride, onClick = { onRideClick(ride.rideId) })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
            if (data.rideRows.size > visibleRides.size) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenAllRides,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("View all ${data.rideRows.size} rides")
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun RideRowItem(ride: RideSummaryRow, onClick: () -> Unit) {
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
                if (ride.vprLevelSummary != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "VPR ${ride.vprLevelSummary}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (ride.isLocalBleRide) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "BLE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = ChartPalette.SeriesOrange
                    )
                }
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
private fun QuickWorkoutLauncherCard(
    isWorkoutActive: Boolean,
    hasSavedHrDevice: Boolean,
    savedHrDeviceName: String,
    userMaxHrBpm: Int,
    bleHrStatus: BleHrStatusSnapshot,
    hrRecordingState: HrRecordingState,
    onClick: () -> Unit
) {
    val liveBpm = hrRecordingState.liveBpm ?: bleHrStatus.liveBpm
    val liveZone = liveBpm?.let { TrainingAnalyticsEngine.hrZoneForBpm(it, userMaxHrBpm) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isWorkoutActive) {
                ChartPalette.SeriesEmerald.copy(alpha = 0.14f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.FitnessCenter,
                contentDescription = null,
                tint = ChartPalette.SeriesEmerald,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isWorkoutActive) "Workout in Progress" else "Strength Workout",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = when {
                    isWorkoutActive && hrRecordingState.isRecording && liveBpm != null -> {
                        val z = liveZone?.let { " · Z$it" }.orEmpty()
                        "$liveBpm bpm$z · Tap to return to active workout"
                    }
                    isWorkoutActive -> "Tap to return to your active workout"
                    hasSavedHrDevice -> buildString {
                        val strap = savedHrDeviceName.ifBlank { "Garmin HRM" }
                        if (bleHrStatus.liveBpm != null) {
                            append("$strap · ${bleHrStatus.liveBpm} bpm")
                        } else {
                            append("$strap ready")
                        }
                        bleHrStatus.batteryPercent?.let { append(" · $it%") }
                        append(" · Auto-records HR")
                    }
                    else -> "Log sets, weights, reps, PRs & rest timer"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onClick) {
                Text(if (isWorkoutActive) "Open" else "Start Workout")
            }
        }
    }
}

@Composable
private fun LiveHrRecorderCard(
    hasSavedHrDevice: Boolean,
    savedHrDeviceName: String,
    userMaxHrBpm: Int,
    bleHrStatus: BleHrStatusSnapshot,
    recordingState: HrRecordingState,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onOpenSettings: () -> Unit
) {
    if (recordingState.isRecording) {
        val liveBpm = recordingState.liveBpm
        val liveZone = liveBpm?.let { TrainingAnalyticsEngine.hrZoneForBpm(it, userMaxHrBpm) }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(ChartPalette.SeriesRose, CircleShape)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Recording HR · ${recordingState.deviceName.ifBlank { "Garmin HRM" }}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${recordingState.connectionState.label} · ${Formatters.mmss(recordingState.elapsedSec)} elapsed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    recordingState.batteryPercent?.let { pct ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.BatteryFull,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = null,
                        tint = ChartPalette.SeriesRose,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = liveBpm?.let { "$it" } ?: "—",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = ChartPalette.SeriesRose
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "bpm",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (liveZone != null) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = ChartPalette.hrZoneColor(liveZone).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "Z$liveZone ${TrainingAnalyticsEngine.hrZoneLabel(liveZone)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ChartPalette.hrZoneColor(liveZone),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = onStopRecording,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChartPalette.SeriesRose,
                            contentColor = androidx.compose.ui.graphics.Color.White
                        )
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stop & Save")
                    }
                }

                Spacer(Modifier.height(8.dp))
                val statsLine = if (recordingState.avgBpm != null) {
                    "Avg ${recordingState.avgBpm} · Max ${recordingState.maxBpm ?: "—"} bpm · ${recordingState.sampleCount} samples · Safe to switch apps or lock screen"
                } else {
                    "Waiting for 1 Hz HR signal · Safe to switch apps or lock screen"
                }
                Text(
                    text = statsLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    if (hasSavedHrDevice) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Favorite,
                    contentDescription = null,
                    tint = ChartPalette.SeriesRose,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = savedHrDeviceName.ifBlank { "Garmin HRM" },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = buildString {
                        if (bleHrStatus.liveBpm != null) {
                            append("${bleHrStatus.liveBpm} bpm live")
                        } else if (bleHrStatus.connectionState is com.traininghub.app.data.ble.BleConnectionState.Connecting) {
                            append("Waiting for strap · Ready to record")
                        } else {
                            append("Ready to record 1 Hz lifting HR")
                        }
                        bleHrStatus.batteryPercent?.let { append(" · $it%") }
                    }
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = onStartRecording) {
                    Icon(
                        Icons.Default.FiberManualRecord,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Record HR")
                }
            }
        }
    } else {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Bluetooth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Pair a Garmin BLE HR strap to record live lifting HR",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenSettings) {
                    Text("Set up")
                }
            }
        }
    }
}

@Composable
private fun UnmatchedHrSessionCard(
    detail: WorkoutHrDetail,
    isSharedToHealthConnect: Boolean = false,
    isSharingToHealthConnect: Boolean = false,
    onShareToHealthConnect: () -> Unit = {},
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val durMin = (detail.durationSec / 60.0).roundToInt().coerceAtLeast(1)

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
                        text = "${detail.deviceName} · ${Formatters.syncTimestamp(detail.startEpochMs)}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$durMin min · ${detail.sampleCount} samples · Standalone HR recording",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "HR ${detail.avgHr}/${detail.maxHr}",
                    style = MaterialTheme.typography.titleSmall,
                    color = ChartPalette.SeriesRose
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle HR curve",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(10.dp))
                    WorkoutHrZonesSection(detail = detail)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onShareToHealthConnect,
                            enabled = !isSharingToHealthConnect
                        ) {
                            if (isSharingToHealthConnect) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Sharing...")
                            } else {
                                Icon(
                                    imageVector = if (isSharedToHealthConnect) Icons.Default.CheckCircle else Icons.Default.Share,
                                    contentDescription = null,
                                    tint = if (isSharedToHealthConnect) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isSharedToHealthConnect) "Shared ✓" else "Share to Health")
                            }
                        }
                        TextButton(onClick = onDelete) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WorkoutLogCard(
    workout: WorkoutLogRow,
    isSharedToHealthConnect: Boolean = false,
    isSharingToHealthConnect: Boolean = false,
    onShareToHealthConnect: () -> Unit = {},
    onEditWorkout: () -> Unit = {},
    onDeleteWorkout: () -> Unit = {},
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = workout.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (workout.isRecovery) {
                            Spacer(Modifier.width(6.dp))
                            RecoveryBadge()
                        }
                        if (sourceBadgeLabel(workout.source) != null) {
                            Spacer(Modifier.width(6.dp))
                            SourceBadge(source = workout.source)
                        }
                        if (isSharedToHealthConnect) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Shared to Google Health",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Text(
                        text = "${Formatters.dayWithDow(workout.startEpochMs)} · ${workout.minutes} min · ${workout.workingSets} ${if (workout.isRecovery) "recovery sets" else "working sets"}",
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
                        val hrPrefix = when (workout.hrSource) {
                            HrDataSource.BLE_STRAP -> "BLE HR "
                            HrDataSource.HEALTH_CONNECT -> "HC HR "
                            else -> "HR "
                        }
                        Text(
                            text = "$hrPrefix${workout.avgHr}/${workout.maxHr ?: "—"}",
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
                    if (workout.hrDetail != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(10.dp))
                        WorkoutHrZonesSection(
                            detail = workout.hrDetail,
                            exerciseBands = workout.exerciseOverlayBands
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(8.dp))
                    workout.exercises.forEach { ex ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = ex.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            if (ex.totalVolumeLb > 0L) {
                                Text(
                                    text = "${Formatters.commaLong(ex.totalVolumeLb)} lb",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        val setsLine = ex.sets.joinToString("  ·  ") { s ->
                            val prefix = buildString {
                                if (s.setType.equals("warmup", ignoreCase = true)) append("W ")
                                else if (s.setType.equals("recovery", ignoreCase = true)) append("R ")
                                if (!s.side.isNullOrBlank()) append("${s.side} ")
                            }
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
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onShareToHealthConnect,
                        enabled = !isSharingToHealthConnect,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSharingToHealthConnect) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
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
                            Text(
                                if (isSharedToHealthConnect) {
                                    "Shared to Google Health ✓ (Tap to update)"
                                } else {
                                    "Share to Google Health"
                                }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row {
                            TextButton(onClick = onEditWorkout) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit")
                            }
                            TextButton(onClick = onDeleteWorkout) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        TextButton(onClick = onAskCoach) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ask Coach")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthConnectRecoverySection(
    summary: HealthConnectRecoverySummary,
    isCollapsed: Boolean = false,
    recentActivitiesLimit: Int = DashboardLayoutPreferences.DEFAULT_RECENT_HC_ACTIVITIES_COUNT,
    onToggleCollapse: () -> Unit = {}
) {
    if (isCollapsed) {
        val compactParts = buildList {
            summary.latestSleepMin?.let { add("Sleep ${Formatters.hoursMinutes(it)}") }
            summary.latestRestingHrBpm?.let { add("RHR $it") }
            summary.latestHrvMs?.let { add("HRV ${it.roundToInt()} ms") }
            summary.latestSteps?.let { add("${Formatters.commaLong(it)} steps") }
        }
        val compactLine = if (compactParts.isNotEmpty()) {
            compactParts.joinToString(" · ")
        } else {
            "Synced via Android Health Connect (tap to expand)"
        }
        CollapsedDashboardSectionCard(
            title = "Recovery & daily activity",
            summary = compactLine,
            onExpand = onToggleCollapse
        )
        return
    }

    var showAllActivities by remember { mutableStateOf(false) }

    SectionCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleCollapse),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.HealthAndSafety,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Recovery & daily activity", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Synced via Android Health Connect (Google Health)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Default.ExpandLess,
                contentDescription = "Collapse recovery section",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val sleepSub = buildString {
                val stages = listOfNotNull(
                    summary.latestSleepDeepMin?.let { "Deep ${Formatters.hoursMinutes(it)}" },
                    summary.latestSleepRemMin?.let { "REM ${Formatters.hoursMinutes(it)}" }
                )
                if (stages.isNotEmpty()) append(stages.joinToString(" · "))
                summary.avg7dSleepMin?.let {
                    if (isNotEmpty()) append("\n")
                    append("7d avg ${Formatters.hoursMinutes(it)}")
                }
                if (isEmpty() && summary.latestSleepDate != null) append(summary.latestSleepDate)
            }.ifBlank { "No sleep data" }

            RecoveryMetricTile(
                label = "Sleep${summary.latestSleepDate?.let { " · ${it.takeLast(5)}" }.orEmpty()}",
                value = Formatters.hoursMinutes(summary.latestSleepMin),
                sub = sleepSub,
                modifier = Modifier.weight(1f)
            )

            val rhrSub = buildString {
                summary.avg7dRestingHrBpm?.let { append("7d avg $it bpm") }
                if (isEmpty() && summary.latestRestingHrDate != null) append(summary.latestRestingHrDate)
            }.ifBlank { "No resting HR" }

            RecoveryMetricTile(
                label = "Resting HR${summary.latestRestingHrDate?.let { " · ${it.takeLast(5)}" }.orEmpty()}",
                value = summary.latestRestingHrBpm?.let { "$it bpm" } ?: "—",
                sub = rhrSub,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val hrvSub = when {
                summary.avg7dHrvMs != null -> "RMSSD · 7d avg ${summary.avg7dHrvMs.roundToInt()} ms"
                summary.latestHrvMs != null -> "Overnight RMSSD"
                else -> "No HRV data"
            }

            RecoveryMetricTile(
                label = "Overnight HRV${summary.latestHrvDate?.let { " · ${it.takeLast(5)}" }.orEmpty()}",
                value = summary.latestHrvMs?.let { "${it.roundToInt()} ms" } ?: "—",
                sub = hrvSub,
                modifier = Modifier.weight(1f)
            )

            val stepsSub = buildString {
                summary.latestActiveCaloriesKcal?.let { append("$it active kcal") }
                summary.avg7dSteps?.let {
                    if (isNotEmpty()) append("\n")
                    append("7d avg ${Formatters.commaLong(it)}")
                }
            }.ifBlank { "No step data" }

            RecoveryMetricTile(
                label = "Steps${summary.latestStepsDate?.let { " · ${it.takeLast(5)}" }.orEmpty()}",
                value = summary.latestSteps?.let { Formatters.commaLong(it) } ?: "—",
                sub = stepsSub,
                modifier = Modifier.weight(1f)
            )
        }

        val bodyCompParts = listOfNotNull(
            summary.latestWeightLb?.let { "${"%.1f".format(it)} lb" },
            summary.latestBodyFatPercent?.let { "${"%.1f".format(it)}% body fat" }
        )
        if (bodyCompParts.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Body comp (Health Connect): ${bodyCompParts.joinToString(" · ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (summary.recentExternalExercises.isNotEmpty()) {
            val totalEx = summary.recentExternalExercises.size
            val shown = if (showAllActivities) {
                summary.recentExternalExercises
            } else {
                summary.recentExternalExercises.take(recentActivitiesLimit)
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Health Connect activities (${shown.size} of $totalEx)",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (totalEx > recentActivitiesLimit) {
                    TextButton(
                        onClick = { showAllActivities = !showAllActivities },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(if (showAllActivities) "Show less" else "Show all ($totalEx)")
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            shown.forEachIndexed { idx, ex ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ex.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = buildList {
                            add(Formatters.dayWithDow(ex.startEpochMs))
                            add("${ex.durationMin} min")
                            ex.activeCaloriesKcal?.let { add("$it kcal") }
                            add(ex.sourceLabel)
                        }.joinToString(" · ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (ex.avgHr != null) {
                        Text(
                            text = "HR ${ex.avgHr}/${ex.maxHr ?: "—"}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ChartPalette.SeriesRose
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecoveryMetricTile(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
