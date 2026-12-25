package com.traininghub.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.ui.MainViewModel
import com.traininghub.app.ui.coach.CoachScreen
import com.traininghub.app.ui.dashboard.DashboardScreen
import com.traininghub.app.ui.ridedetail.RideDetailScreen
import com.traininghub.app.ui.routines.RoutineReviewScreen
import com.traininghub.app.ui.routines.RoutinesScreen
import com.traininghub.app.ui.settings.SettingsScreen
import com.traininghub.app.ui.theme.LocalAppChromeColors
import com.traininghub.app.ui.theme.TrainingHubTheme

private enum class MainTab(val route: String, val label: String, val icon: ImageVector) {
    Dashboard("dashboard", "Dashboard", Icons.Default.Dashboard),
    Coach("coach", "Coach", Icons.Default.AutoAwesome),
    Routines("routines", "Routines", Icons.Default.FitnessCenter),
    Settings("settings", "Settings", Icons.Default.Settings)
}

private const val ROUTE_RIDE_DETAIL = "ride_detail"
private const val ROUTE_ROUTINE_REVIEW = "routine_review"

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val app = application as TrainingHubApp
        MainViewModel.Factory(
            dao = app.database.trainingDao(),
            credentials = app.credentials,
            syncRepo = app.syncRepository,
            coachRepo = app.coachRepository,
            stravaAuth = app.stravaAuth
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOAuthIntent(intent)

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
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntent(intent)
    }

    private fun handleOAuthIntent(intent: Intent?) {
        val data: Uri = intent?.data ?: return
        if (data.scheme == "traininghub" && data.host == TrainingConfig.STRAVA_CALLBACK_DOMAIN) {
            viewModel.handleStravaOAuthRedirect(data)
        }
    }
}

@Composable
private fun TrainingHubRoot(
    viewModel: MainViewModel,
    onLaunchStravaOAuth: (Uri) -> Unit
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val chrome = LocalAppChromeColors.current

    val dashboardData by viewModel.dashboardData.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val syncBanner by viewModel.syncBanner.collectAsState()
    val settingsState by viewModel.settingsState.collectAsState()
    val coachThreads by viewModel.coachThreads.collectAsState()
    val activeThreadId by viewModel.activeThreadId.collectAsState()
    val coachMessages by viewModel.coachMessages.collectAsState()
    val isCoachSending by viewModel.isCoachSending.collectAsState()
    val coachError by viewModel.coachError.collectAsState()
    val coachPrefill by viewModel.coachPrefill.collectAsState()
    val folders by viewModel.routineFolders.collectAsState()
    val routines by viewModel.routines.collectAsState()
    val templates by viewModel.exerciseTemplates.collectAsState()
    val activeRideDetail by viewModel.activeRideDetail.collectAsState()
    val activeRoutineDraft by viewModel.activeRoutineDraft.collectAsState()
    val isSavingRoutine by viewModel.isSavingRoutine.collectAsState()
    val routineSaveStatus by viewModel.routineSaveStatus.collectAsState()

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

    Scaffold(
        // Zero outer insets so each screen's TrainingHubTopBar paints seamlessly behind the status bar
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                Column(modifier = Modifier.fillMaxWidth()) {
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
                        isSyncing = isSyncing,
                        lastSyncEpochMs = settingsState.lastSyncEpochMs,
                        syncMessage = syncBanner,
                        hasAnyApiConfigured = viewModel.hasAnyApiConfigured(),
                        onSyncNow = { viewModel.syncNow(forceFull = false) },
                        onOpenSettings = { navigateToTab(MainTab.Settings) },
                        onRideClick = { rideId ->
                            viewModel.openRideDetail(rideId)
                            navController.navigate(ROUTE_RIDE_DETAIL)
                        },
                        onAskCoachWorkout = { workout ->
                            viewModel.prepareWorkoutCoachPrompt(workout)
                            navigateToTab(MainTab.Coach)
                        }
                    )
                }

                composable(ROUTE_RIDE_DETAIL) {
                    RideDetailScreen(
                        detail = activeRideDetail,
                        onBack = { navController.popBackStack() },
                        onAnalyzeInCoach = { detail ->
                            viewModel.prepareRideCoachPrompt(detail)
                            navController.popBackStack()
                            navigateToTab(MainTab.Coach)
                        }
                    )
                }

                composable(MainTab.Coach.route) {
                    CoachScreen(
                        threads = coachThreads,
                        activeThreadId = activeThreadId,
                        messages = coachMessages,
                        isSending = isCoachSending,
                        errorMessage = coachError,
                        hasGeminiKey = settingsState.geminiApiKey.isNotBlank(),
                        activeModel = settingsState.geminiModel,
                        prefillPrompt = coachPrefill,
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
                        onOpenSettings = { navigateToTab(MainTab.Settings) }
                    )
                }

                composable(MainTab.Routines.route) {
                    RoutinesScreen(
                        folders = folders,
                        routines = routines,
                        onEditRoutine = { draft ->
                            viewModel.setRoutineDraftForReview(draft)
                            navController.navigate(ROUTE_ROUTINE_REVIEW)
                        },
                        onCreateBlankRoutine = {
                            viewModel.setRoutineDraftForReview(RoutineDraft(title = "New Routine"))
                            navController.navigate(ROUTE_ROUTINE_REVIEW)
                        },
                        onAskCoachToAdjust = { routine, folderName ->
                            viewModel.prepareAdjustRoutineCoachPrompt(routine, folderName)
                            navigateToTab(MainTab.Coach)
                        }
                    )
                }

                composable(ROUTE_ROUTINE_REVIEW) {
                    val draft = activeRoutineDraft ?: RoutineDraft(title = "New Routine")
                    RoutineReviewScreen(
                        initialDraft = draft,
                        folders = folders,
                        templates = templates,
                        isSaving = isSavingRoutine,
                        statusMessage = routineSaveStatus,
                        onBack = { navController.popBackStack() },
                        onCreateFolder = { title, onCreated ->
                            viewModel.createHevyFolder(title, onCreated)
                        },
                        onCreateCustomExercise = { title, type, equip, muscle, onCreated ->
                            viewModel.createHevyCustomExercise(title, type, equip, muscle, onCreated)
                        },
                        onSaveToHevy = { approved ->
                            viewModel.saveRoutineDraftToHevy(approved) {
                                navController.popBackStack()
                            }
                        }
                    )
                }

                composable(MainTab.Settings.route) {
                    SettingsScreen(
                        state = settingsState,
                        isSyncing = isSyncing,
                        onSaveHevyKey = { viewModel.saveHevyKey(it) },
                        onTestHevy = { viewModel.testHevyKey(it) },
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
                        onSyncNow = { force -> viewModel.syncNow(forceFull = force) },
                        onClearCache = { viewModel.clearLocalCache() }
                    )
                }
            }
        }
    }
}
