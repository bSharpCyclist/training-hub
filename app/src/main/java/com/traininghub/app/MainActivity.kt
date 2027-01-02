package com.traininghub.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.traininghub.app.data.backup.BackupRepository
import com.traininghub.app.data.reporting.ReportHydrator
import com.traininghub.app.data.reporting.ReportSpec
import com.traininghub.app.ui.reports.ReportCardImageRenderer
import com.traininghub.app.ui.reports.SavedReportsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.ui.MainViewModel
import com.traininghub.app.ui.airbike.AirBikeRideScreen
import com.traininghub.app.ui.coach.CoachScreen
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.dashboard.DashboardScreen
import com.traininghub.app.ui.exercises.ExerciseDetailScreen
import com.traininghub.app.ui.exercises.ExerciseLibraryScreen
import com.traininghub.app.ui.history.AllRidesHistoryScreen
import com.traininghub.app.ui.history.AllWorkoutsHistoryScreen
import com.traininghub.app.ui.ridedetail.RideDetailScreen
import com.traininghub.app.ui.routines.RoutineReviewScreen
import com.traininghub.app.ui.routines.RoutinesScreen
import com.traininghub.app.ui.settings.SettingsScreen
import com.traininghub.app.ui.theme.ChartPalette
import com.traininghub.app.ui.theme.LocalAppChromeColors
import com.traininghub.app.ui.theme.TrainingHubTheme
import com.traininghub.app.ui.workout.ActiveWorkoutScreen
import com.traininghub.app.ui.workout.WorkoutSummaryScreen

private enum class MainTab(val route: String, val label: String, val icon: ImageVector) {
    Dashboard("dashboard", "Dashboard", Icons.Default.Dashboard),
    Coach("coach", "Coach", Icons.Default.AutoAwesome),
    Routines("routines", "Routines", Icons.Default.FitnessCenter),
    Settings("settings", "Settings", Icons.Default.Settings)
}

private const val ROUTE_RIDE_DETAIL = "ride_detail"
private const val ROUTE_ROUTINE_REVIEW = "routine_review"
private const val ROUTE_AIRBIKE_RIDE = "airbike_ride"
private const val ROUTE_EXERCISE_LIBRARY = "exercise_library"
private const val ROUTE_EXERCISE_DETAIL = "exercise_detail"
private const val ROUTE_ACTIVE_WORKOUT = "active_workout"
private const val ROUTE_WORKOUT_SUMMARY = "workout_summary"
private const val ROUTE_ALL_WORKOUTS = "all_workouts"
private const val ROUTE_ALL_RIDES = "all_rides"
private const val ROUTE_SAVED_REPORTS = "saved_reports"

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val app = application as TrainingHubApp
        MainViewModel.Factory(
            dao = app.database.trainingDao(),
            credentials = app.credentials,
            syncRepo = app.syncRepository,
            coachRepo = app.coachRepository,
            reportingEngine = app.reportingEngine,
            exerciseLibraryRepo = app.exerciseLibraryRepository,
            routineRepo = app.routineRepository,
            stravaAuth = app.stravaAuth,
            bleManager = app.bleConnectionManager,
            hrRecorder = app.hrRecordingController,
            bleBikeClient = app.bleBikeClient,
            airBikeRecorder = app.airBikeRecordingController,
            activeWorkoutController = app.activeWorkoutController,
            voiceController = app.voiceSessionController,
            healthConnectRepo = app.healthConnectRepository,
            backupRepo = app.backupRepository,
            hevyImportRepo = app.hevyImportRepository
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            TrainingHubTheme {
                TrainingHubRoot(
                    viewModel = viewModel,
                    onLaunchStravaOAuth = { uri ->
                        runCatching {
                            CustomTabsIntent.Builder().build().launchUrl(this, uri)
                        }.onFailure {
                            startActivity(Intent(Intent.ACTION_VIEW, uri))
                        }
                    },
                    onOpenHealthConnectSettings = {
                        val app = application as TrainingHubApp
                        runCatching {
                            startActivity(app.healthConnectRepository.buildHealthConnectSettingsIntent())
                        }.onFailure {
                            val playStore = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("market://details?id=com.google.android.apps.healthdata")
                            )
                            runCatching { startActivity(playStore) }
                        }
                    },
                    onShareBackupFile = { file ->
                        shareBackupArchive(file)
                    },
                    onSharePlainText = { subject, text ->
                        sharePlainText(subject, text)
                    },
                    onCopyPlainText = { text ->
                        copyPlainText(text)
                    },
                    onReadClipboardText = {
                        readClipboardText()
                    },
                    onShareReportGraphic = { report ->
                        shareReportGraphic(report)
                    }
                )
            }
        }
    }

    private fun shareReportGraphic(report: ReportSpec) {
        lifecycleScope.launch {
            runCatching {
                val pngFile = withContext(Dispatchers.IO) {
                    ReportCardImageRenderer.renderToShareFile(this@MainActivity, report)
                }
                val contentUri = FileProvider.getUriForFile(
                    this@MainActivity,
                    "${BuildConfig.APPLICATION_ID}.fileprovider",
                    pngFile
                )
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = ReportCardImageRenderer.MIME_PNG
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    putExtra(Intent.EXTRA_SUBJECT, report.title)
                    putExtra(Intent.EXTRA_TEXT, report.title)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(sendIntent, "Share Report Graphic"))
            }.onFailure { err ->
                viewModel.setReportBanner("Could not export report image: ${err.message}")
            }
        }
    }

    private fun shareBackupArchive(file: File) {
        runCatching {
            val contentUri = FileProvider.getUriForFile(
                this,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                file
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = BackupRepository.MIME_GZIP
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(sendIntent, "Share Training Hub Backup"))
        }
    }

    private fun sharePlainText(subject: String, text: String) {
        runCatching {
            // Also copy to clipboard so if a target app (e.g. Claude/ChatGPT) doesn't prefill long share text, user can paste right away
            copyPlainText(text)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            startActivity(Intent.createChooser(sendIntent, "Share to AI Coach (also copied to clipboard)"))
        }
    }

    private fun copyPlainText(text: String) {
        runCatching {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Training Hub AI Coach Prompt", text))
        }
    }

    private fun readClipboardText(): String? {
        return runCatching {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = clipboard?.primaryClip ?: return null
            if (clip.itemCount <= 0) return null
            clip.getItemAt(0).coerceToText(this)?.toString()
        }.getOrNull()
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
            if (!sharedText.isNullOrBlank()) {
                viewModel.onIncomingSharedText(sharedText)
                // Clear extra so config changes don't re-trigger the same import
                intent.removeExtra(Intent.EXTRA_TEXT)
            }
            return
        }
        val data: Uri = intent.data ?: return
        if (data.scheme == "traininghub" && data.host == TrainingConfig.STRAVA_CALLBACK_DOMAIN) {
            viewModel.handleStravaOAuthRedirect(data)
        }
    }
}

@Composable
private fun TrainingHubRoot(
    viewModel: MainViewModel,
    onLaunchStravaOAuth: (Uri) -> Unit,
    onOpenHealthConnectSettings: () -> Unit,
    onShareBackupFile: (File) -> Unit,
    onSharePlainText: (subject: String, text: String) -> Unit,
    onCopyPlainText: (text: String) -> Unit,
    onReadClipboardText: () -> String?,
    onShareReportGraphic: (ReportSpec) -> Unit
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val chrome = LocalAppChromeColors.current

    val dashboardData by viewModel.dashboardData.collectAsState()
    val dashboardPreferences by viewModel.dashboardPreferences.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val syncBanner by viewModel.syncBanner.collectAsState()
    val settingsState by viewModel.settingsState.collectAsState()
    val bleHrStatus by viewModel.bleHrStatus.collectAsState()
    val hrRecordingState by viewModel.hrRecordingState.collectAsState()
    val bleBikeStatus by viewModel.bleBikeStatus.collectAsState()
    val airBikeRecordingState by viewModel.airBikeRecordingState.collectAsState()
    val activeWorkoutState by viewModel.activeWorkoutState.collectAsState()
    val voiceState by viewModel.voiceState.collectAsState()
    val lastCompletedWorkoutSummary by viewModel.lastCompletedWorkoutSummary.collectAsState()
    val workoutError by viewModel.workoutError.collectAsState()
    val healthConnectStatus by viewModel.healthConnectStatus.collectAsState()
    val isSyncingHealthConnect by viewModel.isSyncingHealthConnect.collectAsState()
    val sharingHealthConnectKey by viewModel.sharingHealthConnectKey.collectAsState()
    val backupUiState by viewModel.backupUiState.collectAsState()
    val hevyImportUiState by viewModel.hevyImportUiState.collectAsState()
    val showTonalPack by viewModel.showTonalEquipmentPack.collectAsState()
    val coachThreads by viewModel.coachThreads.collectAsState()
    val activeThreadId by viewModel.activeThreadId.collectAsState()
    val coachMessages by viewModel.coachMessages.collectAsState()
    val isCoachSending by viewModel.isCoachSending.collectAsState()
    val coachStatusText by viewModel.coachStatusText.collectAsState()
    val coachError by viewModel.coachError.collectAsState()
    val coachPrefill by viewModel.coachPrefill.collectAsState()
    val savedReports by viewModel.savedReports.collectAsState()
    val refreshingReportId by viewModel.refreshingReportId.collectAsState()
    val reportBanner by viewModel.reportBanner.collectAsState()
    val savedReportKeys = remember(savedReports) {
        savedReports.map { "${it.title.trim().lowercase()}|${it.sqlQuery.trim()}" }.toSet()
    }
    val folders by viewModel.routineFolders.collectAsState()
    val routines by viewModel.routines.collectAsState()
    val templates by viewModel.visibleExerciseTemplates.collectAsState()
    val bodyMeasurements by viewModel.bodyMeasurements.collectAsState()
    val exercisePrSummaries by viewModel.exercisePrSummaries.collectAsState()
    val activeExerciseDetail by viewModel.activeExerciseDetail.collectAsState()
    val exerciseStatusBanner by viewModel.exerciseStatusBanner.collectAsState()
    val activeRideDetail by viewModel.activeRideDetail.collectAsState()
    val activeRoutineDraft by viewModel.activeRoutineDraft.collectAsState()
    val isSavingRoutine by viewModel.isSavingRoutine.collectAsState()
    val routineSaveStatus by viewModel.routineSaveStatus.collectAsState()
    val routineBanner by viewModel.routineBanner.collectAsState()
    val routineImportError by viewModel.routineImportError.collectAsState()
    val pendingAutoOpenReview by viewModel.pendingAutoOpenReview.collectAsState()
    val pendingImportDialogText by viewModel.pendingImportDialogText.collectAsState()

    val showBottomBar = currentRoute in MainTab.entries.map { it.route }

    fun navigateToTab(tab: MainTab) {
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(pendingAutoOpenReview) {
        if (pendingAutoOpenReview) {
            viewModel.consumeAutoOpenReview()
            navigateToTab(MainTab.Routines)
            navController.navigate(ROUTE_ROUTINE_REVIEW)
        }
    }

    LaunchedEffect(pendingImportDialogText) {
        if (!pendingImportDialogText.isNullOrBlank()) {
            navigateToTab(MainTab.Routines)
        }
    }

    Scaffold(
        // Zero outer insets so each screen's TrainingHubTopBar paints seamlessly behind the status bar
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (activeWorkoutState.isActive) {
                        val bannerTint = if (activeWorkoutState.isRecovery) ChartPalette.SeriesTeal else ChartPalette.SeriesEmerald
                        Surface(
                            color = bannerTint.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.FitnessCenter,
                                    contentDescription = null,
                                    tint = bannerTint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                val summaryText = buildString {
                                    append(activeWorkoutState.title.ifBlank { "Workout" })
                                    if (activeWorkoutState.isRecovery) {
                                        append(" · Recovery")
                                    }
                                    if (!activeWorkoutState.isEditingCompleted) {
                                        append(" · ${Formatters.mmss(activeWorkoutState.elapsedSec)}")
                                    }
                                    if (activeWorkoutState.restTimer.isRunning) {
                                        append(" · Rest ${Formatters.mmss(activeWorkoutState.restTimer.remainingSec)}")
                                    }
                                    if (hrRecordingState.isRecording && hrRecordingState.liveBpm != null) {
                                        append(" · ${hrRecordingState.liveBpm} bpm")
                                    }
                                }
                                Text(
                                    text = summaryText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = bannerTint,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { navController.navigate(ROUTE_ACTIVE_WORKOUT) }) {
                                    Text("Open", color = bannerTint)
                                }
                            }
                        }
                    } else if (airBikeRecordingState.isRecording) {
                        Surface(
                            color = ChartPalette.SeriesOrange.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.DirectionsBike,
                                    contentDescription = null,
                                    tint = ChartPalette.SeriesOrange,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${airBikeRecordingState.liveWatts} W · ${airBikeRecordingState.liveCadenceRpm} rpm · ${airBikeRecordingState.intervalProgress.phaseTitle} · ${Formatters.mmss(airBikeRecordingState.elapsedSec)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ChartPalette.SeriesOrange,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { navController.navigate(ROUTE_AIRBIKE_RIDE) }) {
                                    Text("Open", color = ChartPalette.SeriesOrange)
                                }
                            }
                        }
                    } else if (hrRecordingState.isRecording && currentRoute != MainTab.Dashboard.route) {
                        Surface(
                            color = ChartPalette.SeriesRose.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Favorite,
                                    contentDescription = null,
                                    tint = ChartPalette.SeriesRose,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${hrRecordingState.liveBpm ?: "—"} bpm · ${Formatters.mmss(hrRecordingState.elapsedSec)} · ${hrRecordingState.deviceName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ChartPalette.SeriesRose,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.stopHrRecording() }) {
                                    Text("Stop", color = ChartPalette.SeriesRose)
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(chrome.navBorder)
                    )
                    NavigationBar(
                        containerColor = chrome.navBackground,
                        tonalElevation = 0.dp
                    ) {
                        MainTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = { navigateToTab(tab) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = chrome.navIndicator,
                                    selectedIconColor = chrome.navSelected,
                                    selectedTextColor = chrome.navSelected,
                                    unselectedIconColor = chrome.navUnselected,
                                    unselectedTextColor = chrome.navUnselected
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            NavHost(
                navController = navController,
                startDestination = MainTab.Dashboard.route
            ) {
                composable(MainTab.Dashboard.route) {
                    DashboardScreen(
                        data = dashboardData,
                        dashboardPreferences = dashboardPreferences,
                        exerciseTemplates = templates,
                        exercisePrSummaries = exercisePrSummaries,
                        bodyMeasurements = bodyMeasurements,
                        routines = routines,
                        isWorkoutActive = activeWorkoutState.isActive,
                        isSyncing = isSyncing,
                        lastSyncEpochMs = settingsState.lastSyncEpochMs,
                        syncMessage = syncBanner,
                        hasAnyApiConfigured = viewModel.hasAnyApiConfigured(),
                        savedHrDeviceName = settingsState.savedHrDeviceName,
                        hasSavedHrDevice = settingsState.savedHrDeviceAddress.isNotBlank(),
                        hasSavedBikeDevice = settingsState.savedBikeDeviceAddress.isNotBlank(),
                        isAirBikeRecording = airBikeRecordingState.isRecording,
                        userMaxHrBpm = settingsState.userMaxHrBpm,
                        bleHrStatus = bleHrStatus,
                        hrRecordingState = hrRecordingState,
                        sharingHealthConnectKey = sharingHealthConnectKey,
                        onStartHrRecording = { viewModel.startHrRecording() },
                        onStopHrRecording = { viewModel.stopHrRecording() },
                        onDeleteHrSession = { viewModel.deleteHrSession(it) },
                        onBlePermissionDenied = { viewModel.reportBlePermissionDenied(it) },
                        onSyncNow = { viewModel.syncNow(forceFull = false) },
                        onOpenSettings = { navigateToTab(MainTab.Settings) },
                        onOpenAirBikeRide = { navController.navigate(ROUTE_AIRBIKE_RIDE) },
                        onStartBlankWorkout = {
                            viewModel.startBlankWorkout { navController.navigate(ROUTE_ACTIVE_WORKOUT) }
                        },
                        onStartRoutineWorkout = { routine ->
                            viewModel.startWorkoutFromRoutine(routine) { navController.navigate(ROUTE_ACTIVE_WORKOUT) }
                        },
                        onOpenActiveWorkout = { navController.navigate(ROUTE_ACTIVE_WORKOUT) },
                        onEditWorkout = { workoutId ->
                            viewModel.editCompletedWorkout(workoutId) { navController.navigate(ROUTE_ACTIVE_WORKOUT) }
                        },
                        onDeleteWorkout = { workoutId, deleteLinkedHr, linkedHrId ->
                            viewModel.deleteCompletedWorkout(workoutId, deleteLinkedHr, linkedHrId)
                        },
                        onRideClick = { rideId ->
                            viewModel.openRideDetail(rideId)
                            navController.navigate(ROUTE_RIDE_DETAIL)
                        },
                        onAskCoachWorkout = { workout ->
                            viewModel.prepareWorkoutCoachPrompt(workout)
                            navigateToTab(MainTab.Coach)
                        },
                        onShareWorkoutToHealthConnect = { workout ->
                            viewModel.shareWorkoutToHealthConnect(workout)
                        },
                        onShareHrSessionToHealthConnect = { hrSession ->
                            viewModel.shareStandaloneHrToHealthConnect(hrSession)
                        },
                        onLogBodyweight = { lb, date ->
                            viewModel.logLocalBodyweight(lb, date)
                        },
                        onDeleteBodyweight = { date ->
                            viewModel.deleteLocalBodyweight(date)
                        },
                        onMoveDashboardSection = { section, dir ->
                            viewModel.moveDashboardSection(section, dir)
                        },
                        onToggleDashboardSectionHidden = { section ->
                            viewModel.toggleDashboardSectionHidden(section)
                        },
                        onToggleDashboardSectionCollapsed = { section ->
                            viewModel.toggleDashboardSectionCollapsed(section)
                        },
                        onSetDashboardRecentCounts = { rides, workouts, hc ->
                            viewModel.setDashboardRecentCounts(rides, workouts, hc)
                        },
                        onSaveTrackedMainLifts = { lifts ->
                            viewModel.saveTrackedMainLifts(lifts)
                        },
                        onResetDashboardDefaults = {
                            viewModel.resetDashboardPreferencesToDefaults()
                        },
                        onOpenAllWorkouts = { navController.navigate(ROUTE_ALL_WORKOUTS) },
                        onOpenAllRides = { navController.navigate(ROUTE_ALL_RIDES) },
                        onOpenSavedReports = { navController.navigate(ROUTE_SAVED_REPORTS) },
                        savedReports = savedReports,
                        refreshingReportId = refreshingReportId,
                        onTogglePinReport = { id -> viewModel.togglePinReportToDashboard(id) },
                        onMovePinnedReport = { id, dir -> viewModel.movePinnedReport(id, dir) },
                        onRefreshSavedReport = { id -> viewModel.refreshSavedReport(id) },
                        onShareReportGraphic = onShareReportGraphic,
                        onCopyReportSummary = { report ->
                            onCopyPlainText(ReportHydrator.formatReportAsPlainText(report))
                            viewModel.setReportBanner("Copied report summary to clipboard.")
                        }
                    )
                }

                composable(ROUTE_ALL_WORKOUTS) {
                    val allList = if (dashboardData.allWorkouts.isNotEmpty()) {
                        dashboardData.allWorkouts
                    } else {
                        dashboardData.recentWorkouts
                    }
                    AllWorkoutsHistoryScreen(
                        workouts = allList,
                        sharedToHealthConnectWorkoutIds = dashboardData.sharedToHealthConnectWorkoutIds,
                        sharingHealthConnectKey = sharingHealthConnectKey,
                        onBack = { navController.popBackStack() },
                        onShareWorkoutToHealthConnect = { workout ->
                            viewModel.shareWorkoutToHealthConnect(workout)
                        },
                        onEditWorkout = { workoutId ->
                            viewModel.editCompletedWorkout(workoutId) { navController.navigate(ROUTE_ACTIVE_WORKOUT) }
                        },
                        onDeleteWorkout = { workoutId, deleteLinkedHr, linkedHrId ->
                            viewModel.deleteCompletedWorkout(workoutId, deleteLinkedHr, linkedHrId)
                        },
                        onAskCoachWorkout = { workout ->
                            viewModel.prepareWorkoutCoachPrompt(workout)
                            navController.popBackStack()
                            navigateToTab(MainTab.Coach)
                        }
                    )
                }

                composable(ROUTE_ALL_RIDES) {
                    AllRidesHistoryScreen(
                        rides = dashboardData.rideRows,
                        onBack = { navController.popBackStack() },
                        onRideClick = { rideId ->
                            viewModel.openRideDetail(rideId)
                            navController.navigate(ROUTE_RIDE_DETAIL)
                        }
                    )
                }

                composable(ROUTE_AIRBIKE_RIDE) {
                    AirBikeRideScreen(
                        recordingState = airBikeRecordingState,
                        bikeStatus = bleBikeStatus,
                        hrStatus = bleHrStatus,
                        savedBikeName = settingsState.savedBikeDeviceName,
                        hasSavedBike = settingsState.savedBikeDeviceAddress.isNotBlank(),
                        savedHrName = settingsState.savedHrDeviceName,
                        hasSavedHr = settingsState.savedHrDeviceAddress.isNotBlank(),
                        userMaxHrBpm = settingsState.userMaxHrBpm,
                        onBack = { navController.popBackStack() },
                        onOpenSettings = {
                            navController.popBackStack()
                            navigateToTab(MainTab.Settings)
                        },
                        onConnectBike = { viewModel.connectSavedBikeDevice() },
                        onConnectHr = { viewModel.connectSavedHrDevice() },
                        onUpdateConfig = { viewModel.updateAirBikeConfig(it) },
                        onSetManualVpr = { viewModel.setAirBikeManualVpr(it) },
                        onStartRide = { viewModel.startAirBikeRide() },
                        onTogglePause = { viewModel.toggleAirBikePause() },
                        onSkipPhase = { viewModel.skipAirBikePhase() },
                        onAddInterval = { viewModel.addAirBikeInterval() },
                        onToggleAudioCues = { viewModel.toggleAirBikeAudioCues() },
                        onFinishRide = { title, discard ->
                            viewModel.finishAirBikeRide(title, discard) { savedId ->
                                navController.popBackStack()
                                if (savedId != null) {
                                    viewModel.openRideDetail(savedId)
                                    navController.navigate(ROUTE_RIDE_DETAIL)
                                }
                            }
                        },
                        onBlePermissionDenied = { viewModel.reportBlePermissionDenied(it) }
                    )
                }

                composable(ROUTE_RIDE_DETAIL) {
                    val rideId = activeRideDetail?.ride?.rideId
                    RideDetailScreen(
                        detail = activeRideDetail,
                        isSharedToHealthConnect = rideId != null && rideId in dashboardData.sharedToHealthConnectRideIds,
                        isSharingToHealthConnect = rideId != null && sharingHealthConnectKey == "ride_$rideId",
                        onBack = { navController.popBackStack() },
                        onAnalyzeInCoach = { detail ->
                            viewModel.prepareRideCoachPrompt(detail)
                            navController.popBackStack()
                            navigateToTab(MainTab.Coach)
                        },
                        onShareToHealthConnect = { detail ->
                            viewModel.shareRideToHealthConnect(detail)
                        },
                        onDeleteLocalRide = { id ->
                            viewModel.deleteLocalRide(id) {
                                navController.popBackStack()
                            }
                        }
                    )
                }

                composable(MainTab.Coach.route) {
                    CoachScreen(
                        threads = coachThreads,
                        activeThreadId = activeThreadId,
                        messages = coachMessages,
                        isSending = isCoachSending,
                        statusText = coachStatusText,
                        errorMessage = coachError,
                        hasGeminiKey = settingsState.geminiApiKey.isNotBlank(),
                        activeModel = settingsState.geminiModel,
                        prefillPrompt = coachPrefill,
                        savedReportKeys = savedReportKeys,
                        onPrefillConsumed = { viewModel.consumeCoachPrefill() },
                        onSendMessage = { viewModel.sendCoachMessage(it) },
                        onNewThread = { viewModel.startNewCoachThread() },
                        onSelectThread = { viewModel.selectCoachThread(it) },
                        onRenameThread = { id, title -> viewModel.renameCoachThread(id, title) },
                        onDeleteThread = { viewModel.deleteCoachThread(it) },
                        onReviewProposal = { draft ->
                            viewModel.setRoutineDraftForReview(draft)
                            navController.navigate(ROUTE_ROUTINE_REVIEW)
                        },
                        onSaveReport = { report -> viewModel.saveReportFromCoach(report) },
                        onShareReportGraphic = onShareReportGraphic,
                        onCopyReportSummary = { report ->
                            onCopyPlainText(ReportHydrator.formatReportAsPlainText(report))
                            viewModel.setReportBanner("Copied report summary to clipboard.")
                        },
                        onOpenSavedReports = { navController.navigate(ROUTE_SAVED_REPORTS) },
                        onOpenSettings = { navigateToTab(MainTab.Settings) }
                    )
                }

                composable(ROUTE_SAVED_REPORTS) {
                    SavedReportsScreen(
                        reports = savedReports,
                        pinnedReportIds = dashboardPreferences.pinnedReportIds,
                        refreshingReportId = refreshingReportId,
                        statusBanner = reportBanner,
                        onBack = { navController.popBackStack() },
                        onAskCoachPrompt = { prompt ->
                            viewModel.prepareNewReportCoachPrompt(prompt)
                            navController.popBackStack()
                            navigateToTab(MainTab.Coach)
                        },
                        onRefreshReport = { id -> viewModel.refreshSavedReport(id) },
                        onTogglePinReport = { id -> viewModel.togglePinReportToDashboard(id) },
                        onRenameReport = { id, title -> viewModel.renameSavedReport(id, title) },
                        onDeleteReport = { id -> viewModel.deleteSavedReport(id) },
                        onShareReportGraphic = onShareReportGraphic,
                        onCopyReportSummary = { report ->
                            onCopyPlainText(ReportHydrator.formatReportAsPlainText(report))
                            viewModel.setReportBanner("Copied report summary to clipboard.")
                        },
                        onRefineInCoach = { saved ->
                            viewModel.prepareRefineReportCoachPrompt(saved)
                            navController.popBackStack()
                            navigateToTab(MainTab.Coach)
                        }
                    )
                }

                composable(MainTab.Routines.route) {
                    RoutinesScreen(
                        folders = folders,
                        routines = routines,
                        exerciseCount = templates.count { !it.isArchived },
                        isWorkoutActive = activeWorkoutState.isActive,
                        hasGeminiKey = settingsState.geminiApiKey.isNotBlank(),
                        statusBanner = routineBanner,
                        importError = routineImportError,
                        pendingImportText = pendingImportDialogText,
                        onPendingImportConsumed = { viewModel.consumePendingImportDialogText() },
                        onDismissBanner = { viewModel.setRoutineBanner(null) },
                        onClearImportError = { viewModel.clearRoutineImportError() },
                        onOpenExerciseLibrary = { navController.navigate(ROUTE_EXERCISE_LIBRARY) },
                        onStartBlankWorkout = {
                            if (activeWorkoutState.isActive) {
                                navController.navigate(ROUTE_ACTIVE_WORKOUT)
                            } else {
                                viewModel.startBlankWorkout { navController.navigate(ROUTE_ACTIVE_WORKOUT) }
                            }
                        },
                        onStartRoutineWorkout = { routine ->
                            viewModel.startWorkoutFromRoutine(routine) { navController.navigate(ROUTE_ACTIVE_WORKOUT) }
                        },
                        onEditRoutine = { draft ->
                            viewModel.setRoutineDraftForReview(draft)
                            navController.navigate(ROUTE_ROUTINE_REVIEW)
                        },
                        onCreateBlankRoutine = {
                            viewModel.setRoutineDraftForReview(RoutineDraft(title = "New Routine"))
                            navController.navigate(ROUTE_ROUTINE_REVIEW)
                        },
                        onDuplicateRoutine = { id -> viewModel.duplicateRoutine(id) },
                        onDeleteRoutine = { id -> viewModel.deleteRoutine(id) },
                        onCreateFolder = { title -> viewModel.createLocalFolder(title) },
                        onRenameFolder = { id, newTitle -> viewModel.renameRoutineFolder(id, newTitle) },
                        onDeleteFolder = { id -> viewModel.deleteRoutineFolder(id) },
                        onBuildAiCoachPrompt = { mode, target, customAsk ->
                            viewModel.buildAiCoachExportPrompt(mode, target, customAsk)
                        },
                        onSharePromptText = { subject, text ->
                            onSharePlainText(subject, text)
                            viewModel.setRoutineBanner("Shared AI Coach context (also copied to clipboard)")
                        },
                        onCopyPromptText = { text ->
                            onCopyPlainText(text)
                            viewModel.setRoutineBanner("Copied AI Coach prompt to clipboard — paste into Claude, Gemini, or ChatGPT")
                        },
                        onImportAiRoutineText = { rawText, onSuccess ->
                            viewModel.importRoutineFromAiText(rawText) {
                                onSuccess()
                                navController.navigate(ROUTE_ROUTINE_REVIEW)
                            }
                        },
                        onReadClipboardText = onReadClipboardText,
                        onAskGeminiToAdjust = { routine, folderName ->
                            viewModel.prepareAdjustRoutineCoachPrompt(routine, folderName)
                            navigateToTab(MainTab.Coach)
                        },
                        onInstallStarterPack = { packId ->
                            viewModel.installStarterRoutinePack(packId)
                        },
                        onOpenImportSettings = {
                            navigateToTab(MainTab.Settings)
                        }
                    )
                }

                composable(ROUTE_ACTIVE_WORKOUT) {
                    ActiveWorkoutScreen(
                        state = activeWorkoutState,
                        hrRecordingState = hrRecordingState,
                        voiceState = voiceState,
                        hasGeminiKey = settingsState.geminiApiKey.isNotBlank(),
                        hasSavedHrDevice = settingsState.savedHrDeviceAddress.isNotBlank(),
                        userMaxHrBpm = settingsState.userMaxHrBpm,
                        templates = templates,
                        prSummaries = exercisePrSummaries,
                        hasHealthConnectConnected = healthConnectStatus.isConnected,
                        defaultAutoShareHealthConnect = viewModel.isHealthConnectAutoShareEnabled(),
                        errorMessage = workoutError,
                        onMinimize = { navController.popBackStack() },
                        onDispatch = { cmd -> viewModel.dispatchWorkoutCommand(cmd) },
                        onToggleHrRecording = { viewModel.toggleWorkoutHrRecording() },
                        onVoiceMicTap = { viewModel.onVoiceMicTapped() },
                        onVoicePermissionGranted = { trigger -> viewModel.onVoicePermissionGranted(trigger) },
                        onSelectVoiceTriggerMode = { mode -> viewModel.setVoiceTriggerMode(mode) },
                        onToggleVoiceReadback = { viewModel.setVoiceReadbackEnabled(it) },
                        onToggleVoiceGeminiFallback = { viewModel.setVoiceGeminiFallbackEnabled(it) },
                        onToggleVoiceWakeWord = { viewModel.setVoiceRequireWakeWordInContinuous(it) },
                        onUndoVoiceAction = { viewModel.undoLastVoiceAction() },
                        onDismissVoiceBanner = { viewModel.clearVoiceFeedback() },
                        onAddExercise = { tpl -> viewModel.addExerciseToActiveWorkout(tpl) },
                        onSwapExercise = { idx, tpl -> viewModel.swapExerciseInActiveWorkout(idx, tpl) },
                        onSaveExerciseSettings = { id, title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, applyToPast ->
                            viewModel.saveExercise(
                                existingId = id,
                                title = title,
                                equipment = eq,
                                tonalAttachment = att,
                                variantTag = variant,
                                primaryMuscle = muscle,
                                loadBasis = basis,
                                bodyweightFactor = bwFactor,
                                implementWeightLb = barLb,
                                defaultRestSeconds = restSec,
                                notes = notes,
                                applyToPastSets = applyToPast
                            )
                        },
                        onCreateLocalExercise = { title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, onCreated ->
                            viewModel.createLocalExerciseForRoutine(
                                title = title,
                                equipment = eq,
                                tonalAttachment = att,
                                variantTag = variant,
                                primaryMuscle = muscle,
                                loadBasis = basis,
                                bodyweightFactor = bwFactor,
                                implementWeightLb = barLb,
                                defaultRestSeconds = restSec,
                                notes = notes,
                                onCreated = onCreated
                            )
                        },
                        onFinishWorkout = { title, notes, updateRoutine, shareHc ->
                            viewModel.finishActiveWorkout(
                                title = title,
                                notes = notes,
                                updateSourceRoutine = updateRoutine,
                                shareToHealthConnect = shareHc
                            ) { wasEditing ->
                                navController.popBackStack()
                                if (!wasEditing) {
                                    navController.navigate(ROUTE_WORKOUT_SUMMARY)
                                }
                            }
                        },
                        onDiscardWorkout = {
                            viewModel.discardActiveWorkout {
                                navController.popBackStack()
                            }
                        }
                    )
                }

                composable(ROUTE_WORKOUT_SUMMARY) {
                    val wkId = lastCompletedWorkoutSummary?.workoutId
                    WorkoutSummaryScreen(
                        summary = lastCompletedWorkoutSummary,
                        isSharedToHealthConnect = wkId != null && wkId in dashboardData.sharedToHealthConnectWorkoutIds,
                        isSharingToHealthConnect = wkId != null && sharingHealthConnectKey == "workout_$wkId",
                        onShareToHealthConnect = { workout -> viewModel.shareWorkoutToHealthConnect(workout) },
                        onAskCoach = { workout ->
                            viewModel.prepareWorkoutCoachPrompt(workout)
                            viewModel.clearCompletedWorkoutSummary()
                            navController.popBackStack()
                            navigateToTab(MainTab.Coach)
                        },
                        onDone = {
                            viewModel.clearCompletedWorkoutSummary()
                            navController.popBackStack()
                        }
                    )
                }

                composable(ROUTE_EXERCISE_LIBRARY) {
                    ExerciseLibraryScreen(
                        templates = templates,
                        prSummaries = exercisePrSummaries,
                        statusMessage = exerciseStatusBanner,
                        showTonalPack = showTonalPack,
                        onToggleTonalPack = { enabled -> viewModel.setShowTonalEquipmentPack(enabled) },
                        onBack = { navController.popBackStack() },
                        onSelectExercise = { exId ->
                            viewModel.openExerciseDetail(exId)
                            navController.navigate(ROUTE_EXERCISE_DETAIL)
                        },
                        onCleanLegacyTonalTitles = { viewModel.cleanLegacyTonalTitles() },
                        onSaveExercise = { id, title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, applyToPast ->
                            viewModel.saveExercise(
                                existingId = id,
                                title = title,
                                equipment = eq,
                                tonalAttachment = att,
                                variantTag = variant,
                                primaryMuscle = muscle,
                                loadBasis = basis,
                                bodyweightFactor = bwFactor,
                                implementWeightLb = barLb,
                                defaultRestSeconds = restSec,
                                notes = notes,
                                applyToPastSets = applyToPast
                            )
                        }
                    )
                }

                composable(ROUTE_EXERCISE_DETAIL) {
                    val detailTemplate = activeExerciseDetail?.template
                    val isPinnedMainLift = detailTemplate != null &&
                        dashboardPreferences.trackedMainLifts.any { lift ->
                            (lift.templateId != null && lift.templateId == detailTemplate.id) ||
                                lift.exerciseTitle.equals(detailTemplate.title, ignoreCase = true)
                        }
                    ExerciseDetailScreen(
                        detail = activeExerciseDetail,
                        allTemplates = templates,
                        statusMessage = exerciseStatusBanner,
                        onBack = { navController.popBackStack() },
                        onSaveExercise = { id, title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, applyToPast ->
                            viewModel.saveExercise(
                                existingId = id,
                                title = title,
                                equipment = eq,
                                tonalAttachment = att,
                                variantTag = variant,
                                primaryMuscle = muscle,
                                loadBasis = basis,
                                bodyweightFactor = bwFactor,
                                implementWeightLb = barLb,
                                defaultRestSeconds = restSec,
                                notes = notes,
                                applyToPastSets = applyToPast
                            )
                        },
                        onRecalculateHistory = { templateId ->
                            viewModel.recalculateExerciseHistory(templateId)
                        },
                        onCloneToEquipment = { sourceId, newEq, att, variant, newTitle ->
                            viewModel.cloneExerciseToEquipment(
                                sourceId = sourceId,
                                newEquipment = newEq,
                                newTonalAttachment = att,
                                newVariantTag = variant,
                                newTitle = newTitle
                            ) { _ ->
                                // activeExerciseDetail automatically updates to the newly created clone
                            }
                        },
                        onMergeInto = { sourceId, targetId ->
                            viewModel.mergeExercises(sourceId, targetId)
                        },
                        onToggleArchive = { id, archived ->
                            viewModel.setExerciseArchived(id, archived)
                        },
                        isPinnedToMainLifts = isPinnedMainLift,
                        onTogglePinToMainLifts = { tpl ->
                            viewModel.togglePinExerciseToMainLifts(tpl)
                        }
                    )
                }

                composable(ROUTE_ROUTINE_REVIEW) {
                    val draft = activeRoutineDraft ?: RoutineDraft(title = "New Routine")
                    RoutineReviewScreen(
                        initialDraft = draft,
                        folders = folders,
                        templates = templates,
                        prSummaries = exercisePrSummaries,
                        hasHevyKey = settingsState.hevyApiKey.isNotBlank(),
                        isSaving = isSavingRoutine,
                        statusMessage = routineSaveStatus,
                        onBack = { navController.popBackStack() },
                        onCreateFolder = { title, onCreated ->
                            viewModel.createLocalFolder(title, onCreated)
                        },
                        onCreateLocalExercise = { title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, onCreated ->
                            viewModel.createLocalExerciseForRoutine(
                                title = title,
                                equipment = eq,
                                tonalAttachment = att,
                                variantTag = variant,
                                primaryMuscle = muscle,
                                loadBasis = basis,
                                bodyweightFactor = bwFactor,
                                implementWeightLb = barLb,
                                defaultRestSeconds = restSec,
                                notes = notes,
                                onCreated = onCreated
                            )
                        },
                        onSaveRoutine = { approved, alsoPushToHevy ->
                            viewModel.saveRoutineDraftLocally(
                                draft = approved,
                                alsoPushToHevy = alsoPushToHevy
                            ) {
                                navController.popBackStack()
                            }
                        }
                    )
                }

                composable(MainTab.Settings.route) {
                    SettingsScreen(
                        state = settingsState,
                        bleHrStatus = bleHrStatus,
                        isHrRecording = hrRecordingState.isRecording,
                        isSyncing = isSyncing,
                        bleBikeStatus = bleBikeStatus,
                        isAirBikeRecording = airBikeRecordingState.isRecording,
                        healthConnectStatus = healthConnectStatus,
                        isSyncingHealthConnect = isSyncingHealthConnect,
                        backupUiState = backupUiState,
                        hevyImportUiState = hevyImportUiState,
                        showTonalPack = showTonalPack,
                        voiceState = voiceState,
                        onToggleTonalPack = { enabled -> viewModel.setShowTonalEquipmentPack(enabled) },
                        onInspectHevyCsvUri = { uri -> viewModel.inspectHevyCsvUri(uri) },
                        onChangeHevyCsvWeightUnit = { unit -> viewModel.changeHevyCsvWeightUnit(unit) },
                        onConfirmHevyCsvImport = { viewModel.confirmHevyCsvImport() },
                        onDismissHevyCsvPreview = { viewModel.dismissHevyCsvPreview() },
                        onImportFromHevyApi = { key, options -> viewModel.importFromHevyApi(key, options) },
                        onSelectVoiceTriggerMode = { viewModel.setVoiceTriggerMode(it) },
                        onToggleVoiceReadback = { viewModel.setVoiceReadbackEnabled(it) },
                        onToggleVoiceGeminiFallback = { viewModel.setVoiceGeminiFallbackEnabled(it) },
                        onToggleVoiceWakeWord = { viewModel.setVoiceRequireWakeWordInContinuous(it) },
                        onSaveHevyKey = { viewModel.saveHevyKey(it) },
                        onTestHevy = { viewModel.testHevyKey(it) },
                        onDisconnectHevy = { viewModel.disconnectHevy() },
                        onSaveStravaCredentials = { id, sec -> viewModel.saveStravaCredentials(id, sec) },
                        onConnectStrava = { id, sec ->
                            viewModel.saveStravaCredentials(id, sec)
                            onLaunchStravaOAuth(viewModel.buildStravaAuthorizeUri(id))
                        },
                        onDisconnectStrava = { viewModel.disconnectStrava() },
                        onSelectBike = { id, name -> viewModel.selectStravaBike(id, name) },
                        onSaveGeminiSettings = { key, model, notes ->
                            viewModel.saveGeminiSettings(key, model, notes)
                        },
                        onRefreshGeminiModels = { viewModel.fetchGeminiModels(it) },
                        onStartBleScan = { hrOnly -> viewModel.startBleScan(hrOnly) },
                        onStopBleScan = { viewModel.stopBleScan() },
                        onSelectBleDevice = { addr, name -> viewModel.selectAndSaveHrDevice(addr, name) },
                        onConnectSavedHr = { viewModel.connectSavedHrDevice() },
                        onDisconnectHr = { viewModel.disconnectHrDevice() },
                        onToggleAutoConnectHr = { viewModel.setAutoConnectHrStrap(it) },
                        onForgetHrDevice = { viewModel.forgetSavedHrDevice() },
                        onSaveMaxHr = { viewModel.saveUserMaxHr(it) },
                        onStartBikeScan = { ftmsOnly -> viewModel.startBikeScan(ftmsOnly) },
                        onStopBikeScan = { viewModel.stopBikeScan() },
                        onSelectBikeDevice = { addr, name -> viewModel.selectAndSaveBikeDevice(addr, name) },
                        onConnectSavedBike = { viewModel.connectSavedBikeDevice() },
                        onDisconnectBike = { viewModel.disconnectBikeDevice() },
                        onToggleAutoConnectBike = { viewModel.setAutoConnectBike(it) },
                        onForgetBikeDevice = { viewModel.forgetSavedBikeDevice() },
                        onBlePermissionDenied = { viewModel.reportBlePermissionDenied(it) },
                        onHealthConnectPermissionsResult = { granted -> viewModel.onHealthConnectPermissionsResult(granted) },
                        onSyncHealthConnect = { viewModel.syncHealthConnect(forceFull = false) },
                        onToggleHealthConnectAutoShare = { enabled -> viewModel.setHealthConnectAutoShare(enabled) },
                        onOpenHealthConnectSettings = onOpenHealthConnectSettings,
                        onDefaultBackupFileName = { viewModel.defaultBackupFileName() },
                        onExportBackupToUri = { uri, includeCreds, passphrase ->
                            viewModel.exportBackupToUri(uri, includeCreds, passphrase)
                        },
                        onExportBackupToShare = { includeCreds, passphrase ->
                            viewModel.exportBackupToShare(includeCreds, passphrase, onShareBackupFile)
                        },
                        onInspectBackupUri = { uri -> viewModel.inspectBackupUri(uri) },
                        onConfirmRestoreBackup = { mode, restorePrefs, restoreCreds, passphrase ->
                            viewModel.confirmRestoreBackup(mode, restorePrefs, restoreCreds, passphrase)
                        },
                        onClearRestoreError = { viewModel.clearRestoreError() },
                        onDismissRestorePreview = { viewModel.dismissRestorePreview() },
                        onSyncNow = { force -> viewModel.syncNow(forceFull = force) },
                        onClearCache = { viewModel.clearLocalCache() }
                    )
                }
            }
        }
    }
}
