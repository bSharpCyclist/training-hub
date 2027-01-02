package com.traininghub.app.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.backup.BackupEnvelope
import com.traininghub.app.data.backup.BackupPreview
import com.traininghub.app.data.backup.BackupRepository
import com.traininghub.app.data.backup.RestoreMode
import com.traininghub.app.data.ble.AirBikeIntervalConfig
import com.traininghub.app.data.ble.AirBikeRecordingController
import com.traininghub.app.data.ble.AirBikeRecordingState
import com.traininghub.app.data.ble.BleBikeClient
import com.traininghub.app.data.ble.BleBikeStatusSnapshot
import com.traininghub.app.data.ble.BleConnectionManager
import com.traininghub.app.data.ble.BleHrStatusSnapshot
import com.traininghub.app.data.ble.BleUuids
import com.traininghub.app.data.ble.HrRecordingController
import com.traininghub.app.data.ble.HrRecordingState
import com.traininghub.app.data.healthconnect.HealthConnectRepository
import com.traininghub.app.data.healthconnect.HealthConnectStatus
import com.traininghub.app.data.importdata.CsvWeightUnit
import com.traininghub.app.data.importdata.HevyCsvImportPlan
import com.traininghub.app.data.importdata.HevyCsvImportPreview
import com.traininghub.app.data.importdata.HevyImportRepository
import com.traininghub.app.data.importdata.ParsedHevyCsvDocument
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.CoachMessageEntity
import com.traininghub.app.data.local.CoachThreadEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.HealthConnectExportEntity
import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.data.local.SavedReportEntity
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.local.TrainingDao
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.strava.StravaAuthManager
import com.traininghub.app.data.reporting.ReportSpec
import com.traininghub.app.data.reporting.ReportingEngine
import com.traininghub.app.data.repository.AiCoachBridge
import kotlinx.serialization.encodeToString
import com.traininghub.app.data.repository.AiCoachPromptMode
import com.traininghub.app.data.repository.ExerciseLibraryRepository
import com.traininghub.app.data.repository.GeminiCoachRepository
import com.traininghub.app.data.repository.HevyApiImportOptions
import com.traininghub.app.data.repository.RoutineRepository
import com.traininghub.app.data.repository.StarterRoutinesCatalog
import com.traininghub.app.data.repository.TrainingSyncRepository
import com.traininghub.app.data.voice.VoiceSessionController
import com.traininghub.app.data.voice.VoiceSessionState
import com.traininghub.app.data.voice.VoiceTriggerMode
import com.traininghub.app.data.workout.ActiveWorkoutController
import com.traininghub.app.data.workout.ActiveWorkoutState
import com.traininghub.app.data.workout.CompletedWorkoutSummary
import com.traininghub.app.data.workout.WorkoutCommand
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.DashboardData
import com.traininghub.app.domain.model.DashboardLayoutPreferences
import com.traininghub.app.domain.model.DashboardSectionId
import com.traininghub.app.domain.model.ExerciseDetailData
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.MuscleGroup
import com.traininghub.app.domain.model.RideDetailData
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.TonalAttachment
import com.traininghub.app.domain.model.TrackedMainLift
import com.traininghub.app.domain.model.WorkoutHrDetail
import com.traininghub.app.domain.model.WorkoutLogRow
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.settings.SettingsUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class BackupUiState(
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val pendingPreview: BackupPreview? = null,
    val restoreError: String? = null
)

data class HevyImportUiState(
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val preview: HevyCsvImportPreview? = null,
    val error: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val dao: TrainingDao,
    private val credentials: SecureCredentialStore,
    private val syncRepo: TrainingSyncRepository,
    private val coachRepo: GeminiCoachRepository,
    private val reportingEngine: ReportingEngine,
    private val exerciseLibraryRepo: ExerciseLibraryRepository,
    private val routineRepo: RoutineRepository,
    private val stravaAuth: StravaAuthManager,
    private val bleManager: BleConnectionManager,
    private val hrRecorder: HrRecordingController,
    private val bleBikeClient: BleBikeClient,
    private val airBikeRecorder: AirBikeRecordingController,
    private val activeWorkoutController: ActiveWorkoutController,
    private val voiceController: VoiceSessionController,
    private val healthConnectRepo: HealthConnectRepository,
    private val backupRepo: BackupRepository,
    private val hevyImportRepo: HevyImportRepository
) : ViewModel() {

    private val _activeThreadId = MutableStateFlow("main_coach_thread")
    val activeThreadId: StateFlow<String> = _activeThreadId.asStateFlow()

    private val _userMaxHrBpm = MutableStateFlow(credentials.userMaxHrBpm)
    private val _dashboardPreferences = MutableStateFlow(credentials.dashboardLayoutPreferences)
    val dashboardPreferences: StateFlow<DashboardLayoutPreferences> = _dashboardPreferences.asStateFlow()
    private val _showTonalEquipmentPack = MutableStateFlow(credentials.showTonalEquipmentPack)
    val showTonalEquipmentPack: StateFlow<Boolean> = _showTonalEquipmentPack.asStateFlow()
    private var userManuallyDisconnectedHr: Boolean = false
    private var userManuallyDisconnectedBike: Boolean = false

    val bleHrStatus: StateFlow<BleHrStatusSnapshot> = bleManager.status
    val hrRecordingState: StateFlow<HrRecordingState> = hrRecorder.recordingState
    val bleBikeStatus: StateFlow<BleBikeStatusSnapshot> = bleBikeClient.status
    val airBikeRecordingState: StateFlow<AirBikeRecordingState> = airBikeRecorder.state
    val activeWorkoutState: StateFlow<ActiveWorkoutState> = activeWorkoutController.state
    val voiceState: StateFlow<VoiceSessionState> = voiceController.state
    val lastCompletedWorkoutSummary: StateFlow<CompletedWorkoutSummary?> = activeWorkoutController.lastCompletedSummary
    val healthConnectStatus: StateFlow<HealthConnectStatus> = healthConnectRepo.status

    private val _workoutError = MutableStateFlow<String?>(null)
    val workoutError: StateFlow<String?> = _workoutError.asStateFlow()

    private val _isSyncingHealthConnect = MutableStateFlow(false)
    val isSyncingHealthConnect: StateFlow<Boolean> = _isSyncingHealthConnect.asStateFlow()

    private val _sharingHealthConnectKey = MutableStateFlow<String?>(null)
    val sharingHealthConnectKey: StateFlow<String?> = _sharingHealthConnectKey.asStateFlow()

    private val _backupUiState = MutableStateFlow(BackupUiState())
    val backupUiState: StateFlow<BackupUiState> = _backupUiState.asStateFlow()
    private var pendingRestoreEnvelope: BackupEnvelope? = null

    private val _hevyImportUiState = MutableStateFlow(HevyImportUiState())
    val hevyImportUiState: StateFlow<HevyImportUiState> = _hevyImportUiState.asStateFlow()
    private var pendingCsvDocument: Pair<String, ParsedHevyCsvDocument>? = null
    private var pendingCsvPlan: HevyCsvImportPlan? = null

    val coachThreads: StateFlow<List<CoachThreadEntity>> = dao.observeCoachThreads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Reactive Dashboard computed directly from Room cache (Hevy, Strava, BLE HR, BLE Air-Bike, Health Connect)
    private val hrInputsFlow = combine(
        dao.observeHrSessions(),
        dao.observeLocalRides(),
        _userMaxHrBpm
    ) { sessions, localRides, maxHr -> Triple(sessions, localRides, maxHr) }

    private val hcInputsFlow = combine(
        dao.observeHealthConnectDaily(),
        dao.observeHealthConnectExercises(),
        dao.observeHealthConnectExports()
    ) { daily, exercises, exports ->
        HealthConnectInputs(daily, exercises, exports)
    }

    private val workoutSetsFlow = combine(
        dao.observeWorkouts(),
        dao.observeAllSets()
    ) { workouts, sets -> workouts to sets }

    private val baseTrainingFlow = combine(
        workoutSetsFlow,
        dao.observeBodyMeasurements(),
        dao.observeStravaRides(),
        dao.observeStravaRideStreams(),
        dao.observeStravaLiftHr()
    ) { (workouts, sets), bw, rides, streams, liftHr ->
        BaseTrainingInputs(workouts, sets, bw, rides, streams, liftHr)
    }

    private val mainLiftConfigFlow = combine(
        dao.observeExerciseTemplates(),
        _dashboardPreferences
    ) { templates, prefs ->
        templates to prefs.trackedMainLifts
    }

    val dashboardData: StateFlow<DashboardData> = combine(
        baseTrainingFlow,
        hrInputsFlow,
        hcInputsFlow,
        mainLiftConfigFlow
    ) { base, (hrSessions, localRides, maxHr), hc, (templates, trackedLifts) ->
        TrainingAnalyticsEngine.buildDashboard(
            sets = base.sets,
            bodyweights = base.bodyweights,
            rides = base.rides,
            streams = base.streams,
            liftHr = base.liftHr,
            hrSessions = hrSessions,
            maxHrBpm = maxHr,
            hcDaily = hc.daily,
            hcExercises = hc.exercises,
            hcExports = hc.exports,
            localRides = localRides,
            exerciseTemplates = templates,
            trackedMainLifts = trackedLifts,
            workouts = base.workouts
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardData())

    val routineFolders: StateFlow<List<RoutineFolderEntity>> = dao.observeRoutineFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val routines: StateFlow<List<RoutineEntity>> = dao.observeRoutines()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val exerciseTemplates: StateFlow<List<ExerciseTemplateEntity>> = dao.observeExerciseTemplates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val bodyMeasurements: StateFlow<List<BodyMeasurementEntity>> = combine(
        dao.observeBodyMeasurements(),
        dao.observeHealthConnectDaily()
    ) { localBw, hcDaily ->
        TrainingAnalyticsEngine.mergeBodyweights(localBw, hcDaily)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val exercisePrSummaries: StateFlow<Map<String, ExercisePrSummary>> = combine(
        dao.observeExerciseTemplates(),
        workoutSetsFlow,
        bodyMeasurements
    ) { templates, (workouts, sets), bw ->
        val recoveryIds = workouts.asSequence().filter { it.isRecovery }.map { it.id }.toSet()
        TrainingAnalyticsEngine.computeAllExercisePrSummaries(
            templates = templates,
            allSets = sets,
            sortedBodyweights = bw,
            recoveryWorkoutIds = recoveryIds
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val visibleExerciseTemplates: StateFlow<List<ExerciseTemplateEntity>> = combine(
        exerciseTemplates,
        _showTonalEquipmentPack,
        exercisePrSummaries
    ) { templates, showTonal, prs ->
        val usedIds = prs.entries.filter { it.value.totalSessions > 0 }.map { it.key }.toSet()
        ExerciseLibraryRepository.filterVisibleTemplates(
            templates = templates,
            showTonalPack = showTonal,
            usedTemplateIds = usedIds
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedExerciseId = MutableStateFlow<String?>(null)
    val activeExerciseDetail: StateFlow<ExerciseDetailData?> = combine(
        _selectedExerciseId,
        dao.observeExerciseTemplates(),
        workoutSetsFlow,
        bodyMeasurements
    ) { selectedId, templates, (workouts, sets), bw ->
        val tpl = selectedId?.let { id -> templates.find { it.id == id } } ?: return@combine null
        val recoveryIds = workouts.asSequence().filter { it.isRecovery }.map { it.id }.toSet()
        TrainingAnalyticsEngine.computeExerciseDetail(
            template = tpl,
            allSets = sets,
            sortedBodyweights = bw,
            recoveryWorkoutIds = recoveryIds
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _exerciseStatusBanner = MutableStateFlow<String?>(null)
    val exerciseStatusBanner: StateFlow<String?> = _exerciseStatusBanner.asStateFlow()

    val coachMessages: StateFlow<List<CoachMessageEntity>> = _activeThreadId
        .flatMapLatest { tid -> dao.observeCoachMessages(tid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncBanner = MutableStateFlow<String?>(null)
    val syncBanner: StateFlow<String?> = _syncBanner.asStateFlow()

    private val _isCoachSending = MutableStateFlow(false)
    val isCoachSending: StateFlow<Boolean> = _isCoachSending.asStateFlow()

    private val _coachStatusText = MutableStateFlow<String?>(null)
    val coachStatusText: StateFlow<String?> = _coachStatusText.asStateFlow()

    private val _coachError = MutableStateFlow<String?>(null)
    val coachError: StateFlow<String?> = _coachError.asStateFlow()

    private val _coachPrefill = MutableStateFlow<String?>(null)
    val coachPrefill: StateFlow<String?> = _coachPrefill.asStateFlow()

    val savedReports: StateFlow<List<SavedReportEntity>> = dao.observeSavedReports()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _refreshingReportId = MutableStateFlow<String?>(null)
    val refreshingReportId: StateFlow<String?> = _refreshingReportId.asStateFlow()

    private val _reportBanner = MutableStateFlow<String?>(null)
    val reportBanner: StateFlow<String?> = _reportBanner.asStateFlow()

    private val _activeRideDetail = MutableStateFlow<RideDetailData?>(null)
    val activeRideDetail: StateFlow<RideDetailData?> = _activeRideDetail.asStateFlow()

    private val _activeRoutineDraft = MutableStateFlow<RoutineDraft?>(null)
    val activeRoutineDraft: StateFlow<RoutineDraft?> = _activeRoutineDraft.asStateFlow()

    private val _isSavingRoutine = MutableStateFlow(false)
    val isSavingRoutine: StateFlow<Boolean> = _isSavingRoutine.asStateFlow()

    private val _routineSaveStatus = MutableStateFlow<String?>(null)
    val routineSaveStatus: StateFlow<String?> = _routineSaveStatus.asStateFlow()

    private val _routineBanner = MutableStateFlow<String?>(null)
    val routineBanner: StateFlow<String?> = _routineBanner.asStateFlow()

    private val _routineImportError = MutableStateFlow<String?>(null)
    val routineImportError: StateFlow<String?> = _routineImportError.asStateFlow()

    private val _pendingAutoOpenReview = MutableStateFlow(false)
    val pendingAutoOpenReview: StateFlow<Boolean> = _pendingAutoOpenReview.asStateFlow()

    private val _pendingImportDialogText = MutableStateFlow<String?>(null)
    val pendingImportDialogText: StateFlow<String?> = _pendingImportDialogText.asStateFlow()

    private val _settingsState = MutableStateFlow(loadSettingsSnapshot())
    val settingsState: StateFlow<SettingsUiState> = _settingsState.asStateFlow()

    init {
        // Seed curated Free Weight / Bodyweight / Tonal catalog & classify legacy Hevy templates once
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { exerciseLibraryRepo.ensureSeededAndClassified() }
            _showTonalEquipmentPack.value = credentials.showTonalEquipmentPack
        }

        // Open the most recently updated saved Coach thread if any exist
        viewModelScope.launch(Dispatchers.IO) {
            val latest = dao.getAllCoachThreads().firstOrNull()
            if (latest != null) {
                _activeThreadId.value = latest.id
            }
        }

        // Refresh Health Connect availability & permissions on startup
        viewModelScope.launch {
            healthConnectRepo.refreshStatus()
        }

        // Automatically refresh pinned Dashboard reports offline (zero Gemini calls) when data changes
        viewModelScope.launch(Dispatchers.IO) {
            dashboardData
                .map { d ->
                    if (d.allWorkouts.isEmpty() && d.rideRows.isEmpty() && !d.healthConnect.hasAnyData) {
                        null
                    } else {
                        "${d.allWorkouts.size}|${d.allWorkouts.sumOf { it.volumeLb }}|" +
                            "${d.allWorkouts.count { it.isRecovery }}|" +
                            "${d.rideRows.size}|${d.healthConnect.latestSleepDate}|" +
                            "${d.healthConnect.latestSleepMin}|${d.latestBodyweightDate}|${d.latestBodyweightLb}"
                    }
                }
                .filterNotNull()
                .distinctUntilChanged()
                .collect {
                    val pinnedIds = _dashboardPreferences.value.pinnedReportIds
                    if (pinnedIds.isEmpty()) return@collect
                    val reportsById = dao.getAllSavedReports().associateBy { it.id }
                    val pinned = pinnedIds.mapNotNull { reportsById[it] }
                    if (pinned.isEmpty()) return@collect
                    val outcomes = runCatching { reportingEngine.refreshSavedReportsBatch(pinned) }
                        .getOrNull() ?: return@collect
                    val now = System.currentTimeMillis()
                    val updated = pinned.mapNotNull { saved ->
                        val spec = outcomes[saved.id]?.getOrNull() ?: return@mapNotNull null
                        saved.copy(
                            subtitle = spec.subtitle ?: saved.subtitle,
                            reportSpecJson = NetworkModule.json.encodeToString(spec),
                            updatedAtMs = now,
                            lastRunAtMs = now
                        )
                    }
                    if (updated.isNotEmpty()) {
                        dao.upsertSavedReports(updated)
                    }
                }
        }

        // Keep Settings cache counts and bike list fresh
        viewModelScope.launch {
            val cloudCounts = combine(
                dao.observeWorkouts(),
                dao.observeStravaRides(),
                dao.observeStravaRideStreams(),
                dao.observeExerciseTemplates(),
                dao.observeStravaBikes()
            ) { workouts, rides, streams, templates, bikes ->
                Triple(workouts.size, rides.size, Triple(streams.size, templates.size, bikes))
            }
            val localCounts = combine(
                dao.observeHrSessions(),
                dao.observeLocalRides(),
                dao.observeHealthConnectDaily(),
                dao.observeHealthConnectExercises(),
                dao.observeCoachThreads()
            ) { hrSessions, localRides, hcDaily, hcExercises, threads ->
                LocalCounts(
                    hrSessions = hrSessions.count { !it.isInProgress },
                    localRides = localRides.count { !it.isInProgress },
                    hcDays = hcDaily.size,
                    hcExercises = hcExercises.size,
                    coachThreads = threads.size
                )
            }
            combine(cloudCounts, localCounts) { (wCount, rCount, rest), local ->
                val (sCount, tCount, bikes) = rest
                SettingsCountsSnapshot(
                    workouts = wCount,
                    rides = rCount,
                    streams = sCount,
                    templates = tCount,
                    hrSessions = local.hrSessions,
                    localRides = local.localRides,
                    hcDays = local.hcDays,
                    hcExercises = local.hcExercises,
                    coachThreads = local.coachThreads,
                    bikes = bikes
                )
            }.collect { counts ->
                _settingsState.update {
                    it.copy(
                        cachedWorkoutCount = counts.workouts,
                        cachedRideCount = counts.rides,
                        cachedStreamCount = counts.streams,
                        cachedTemplateCount = counts.templates,
                        cachedHrSessionCount = counts.hrSessions,
                        cachedLocalRideCount = counts.localRides,
                        cachedHealthConnectDays = counts.hcDays,
                        cachedHealthConnectExercises = counts.hcExercises,
                        cachedCoachThreadCount = counts.coachThreads,
                        bikes = counts.bikes,
                        selectedBikeGearId = credentials.stravaBikeGearId,
                        selectedBikeGearName = credentials.stravaBikeGearName,
                        savedHrDeviceAddress = credentials.savedHrDeviceAddress,
                        savedHrDeviceName = credentials.savedHrDeviceName,
                        savedHrBatteryPercent = credentials.savedHrBatteryPercent,
                        autoConnectHrStrap = credentials.autoConnectHrStrap,
                        userMaxHrBpm = credentials.userMaxHrBpm,
                        savedBikeDeviceAddress = credentials.savedBikeDeviceAddress,
                        savedBikeDeviceName = credentials.savedBikeDeviceName,
                        autoConnectBike = credentials.autoConnectBike,
                        lastSyncEpochMs = credentials.lastSyncEpochMs,
                        lastSyncSummary = credentials.lastSyncSummary,
                        lastBackupEpochMs = credentials.lastBackupEpochMs,
                        lastBackupSummary = credentials.lastBackupSummary
                    )
                }
            }
        }
    }

    private fun loadSettingsSnapshot(banner: String? = null): SettingsUiState = SettingsUiState(
        hevyApiKey = credentials.hevyApiKey,
        stravaClientId = credentials.stravaClientId,
        stravaClientSecret = credentials.stravaClientSecret,
        isStravaConnected = credentials.isStravaConnected,
        stravaAthleteName = credentials.stravaAthleteName,
        selectedBikeGearId = credentials.stravaBikeGearId,
        selectedBikeGearName = credentials.stravaBikeGearName,
        bikes = _settingsStateOrEmptyBikes(),
        geminiApiKey = credentials.geminiApiKey,
        geminiModel = credentials.geminiModel,
        availableModels = TrainingConfig.FALLBACK_GEMINI_MODELS,
        athleteNotes = credentials.athleteNotes,
        savedHrDeviceAddress = credentials.savedHrDeviceAddress,
        savedHrDeviceName = credentials.savedHrDeviceName,
        savedHrBatteryPercent = credentials.savedHrBatteryPercent,
        autoConnectHrStrap = credentials.autoConnectHrStrap,
        userMaxHrBpm = credentials.userMaxHrBpm,
        savedBikeDeviceAddress = credentials.savedBikeDeviceAddress,
        savedBikeDeviceName = credentials.savedBikeDeviceName,
        autoConnectBike = credentials.autoConnectBike,
        lastSyncEpochMs = credentials.lastSyncEpochMs,
        lastSyncSummary = credentials.lastSyncSummary,
        lastBackupEpochMs = credentials.lastBackupEpochMs,
        lastBackupSummary = credentials.lastBackupSummary,
        statusBanner = banner
    )

    private fun _settingsStateOrEmptyBikes() = emptyList<com.traininghub.app.data.local.StravaBikeEntity>()

    fun hasAnyApiConfigured(): Boolean =
        credentials.hevyApiKey.isNotBlank() ||
            credentials.geminiApiKey.isNotBlank() ||
            credentials.isStravaConnected ||
            credentials.hasSavedBikeDevice ||
            credentials.hasSavedHrDevice ||
            healthConnectRepo.status.value.isConnected ||
            dashboardData.value.recentWorkouts.isNotEmpty() ||
            routines.value.isNotEmpty()

    fun syncNow(forceFull: Boolean = false) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            _syncBanner.value = null
            try {
                val res = syncRepo.syncAll(forceFull = forceFull)
                val hcStatus = healthConnectRepo.refreshStatus()
                val hcNote = if (hcStatus.canReadAny) {
                    healthConnectRepo.syncFromHealthConnect(forceFull = forceFull)
                        .fold(
                            onSuccess = { it.toSummaryString() },
                            onFailure = { "Health Connect: ${it.message}" }
                        )
                } else null

                val baseSummary = res.toSummaryString()
                val combinedSummary = listOfNotNull(
                    baseSummary.takeIf { it != "Up to date" || hcNote == null },
                    hcNote
                ).joinToString(" · ").ifBlank { "Up to date" }

                _syncBanner.value = combinedSummary
                _settingsState.update {
                    it.copy(
                        lastSyncEpochMs = credentials.lastSyncEpochMs,
                        lastSyncSummary = combinedSummary,
                        statusBanner = combinedSummary,
                        isStravaConnected = credentials.isStravaConnected,
                        stravaAthleteName = credentials.stravaAthleteName,
                        selectedBikeGearId = credentials.stravaBikeGearId,
                        selectedBikeGearName = credentials.stravaBikeGearName
                    )
                }
            } catch (e: Exception) {
                val msg = "Sync error: ${e.message ?: e.javaClass.simpleName}"
                _syncBanner.value = msg
                _settingsState.update { it.copy(statusBanner = msg) }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    // --- Ride Sprint-by-Sprint Detail ---

    fun openRideDetail(rideId: String) {
        viewModelScope.launch {
            val detail = withContext(Dispatchers.IO) {
                val localRide = dao.getLocalRide(rideId)
                if (localRide != null) {
                    TrainingAnalyticsEngine.buildLocalRideDetail(localRide)
                } else {
                    val ride = dao.getStravaRide(rideId) ?: return@withContext null
                    val stream = dao.getStravaRideStream(rideId)
                    TrainingAnalyticsEngine.buildRideDetail(ride, stream)
                }
            }
            _activeRideDetail.value = detail
        }
    }

    fun deleteLocalRide(rideId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.deleteLocalRide(rideId)
            }
            if (_activeRideDetail.value?.ride?.rideId == rideId) {
                _activeRideDetail.value = null
            }
            _syncBanner.value = "Deleted local Air-Bike ride."
            onDeleted()
        }
    }

    fun prepareRideCoachPrompt(detail: RideDetailData) {
        startNewCoachThread()
        val r = detail.ride
        val sprintLines = detail.sprints.joinToString("\n") { sp ->
            val hr = if (sp.avgHr != null) ", HR ${sp.avgHr}/${sp.maxHr ?: "-"} bpm" else ""
            val vpr = sp.vprLabel?.let { ", VPR $it" }.orEmpty()
            "Sprint ${sp.index} (${Formatters.mmss(sp.startSec)}, ${sp.durationSec}s): ${sp.avgRpm} rpm avg (min ${sp.minRpm}), ${sp.avgWatts} W avg (peak ${sp.peakWatts} W)$vpr$hr"
        }
        val vprNote = r.vprLevelSummary?.let { ", VPR level $it" }.orEmpty()
        _coachPrefill.value = buildString {
            appendLine("Analyze my air-bike ride on ${Formatters.localIsoDayWithDow(r.startLocalIso)} (${r.movingMinutes} min$vprNote, ${r.sprints ?: 0} sprints, avg ${r.sprintRpm ?: "-"} rpm, avg ${r.sprintWatts ?: "-"} W, HR ${r.avgHr ?: "-"}/${r.maxHr ?: "-"}):")
            if (sprintLines.isNotBlank()) {
                appendLine(sprintLines)
            }
            append("How did my pacing, drop-off, and effort look, and am I close to moving up a resistance level?")
        }
    }

    fun prepareWorkoutCoachPrompt(workout: WorkoutLogRow) {
        startNewCoachThread()
        val hrContext = workout.hrDetail?.let { d ->
            val floor = d.recoveryFloorBpm?.let { ", recovery floor $it bpm" }.orEmpty()
            val drop = d.postPeakDrop1MinBpm?.let { ", 1m post-peak drop -$it bpm" }.orEmpty()
            val zoneStr = d.zones.filter { it.percent > 0 }.joinToString(" ") { "Z${it.zone}:${it.percent}%" }
            " Heart rate (Garmin BLE 1 Hz): Avg ${d.avgHr} / Peak ${d.maxHr} bpm @ ${Formatters.mmss(d.peakAtSec)}$floor$drop; zones $zoneStr."
        } ?: workout.avgHr?.let { avg ->
            " Heart rate: Avg $avg / Max ${workout.maxHr ?: "—"} bpm."
        }.orEmpty()

        val recoveryLabel = if (workout.isRecovery) " (Recovery workout)" else ""
        _coachPrefill.value =
            "Provide feedback on my ${Formatters.dayWithDow(workout.startEpochMs)} \"${workout.title}\" workout$recoveryLabel " +
                "(${workout.minutes} min, ${workout.workingSets} working sets, ${workout.volumeLb} lb volume).$hrContext " +
                "What went well, how did my recovery/intensity look, and what weights/reps would you change next time?"
    }

    fun prepareAdjustRoutineCoachPrompt(routine: RoutineEntity, folderTitle: String) {
        startNewCoachThread()
        _coachPrefill.value =
            "Review my routine \"${routine.title}\" (id: ${routine.id}, folder: $folderTitle) against my recent workouts, PRs, and recovery, then propose an updated version with next session's target weights in lb."
    }

    fun consumeCoachPrefill() {
        _coachPrefill.value = null
    }

    // --- Coach (Multi-Thread) ---

    fun startNewCoachThread() {
        _coachError.value = null
        _activeThreadId.value = "thread_${UUID.randomUUID()}"
    }

    fun selectCoachThread(threadId: String) {
        _coachError.value = null
        _activeThreadId.value = threadId
    }

    fun renameCoachThread(threadId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.renameCoachThread(threadId, clean)
        }
    }

    fun deleteCoachThread(threadId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteCoachThreadAndMessages(threadId)
            if (_activeThreadId.value == threadId) {
                val next = dao.getAllCoachThreads().firstOrNull()
                _activeThreadId.value = next?.id ?: "thread_${UUID.randomUUID()}"
            }
        }
    }

    fun sendCoachMessage(prompt: String) {
        if (_isCoachSending.value || prompt.isBlank()) return
        val threadId = _activeThreadId.value
        viewModelScope.launch {
            _isCoachSending.value = true
            _coachStatusText.value = "Starting analysis…"
            _coachError.value = null
            val result = coachRepo.sendMessage(threadId, prompt) { status ->
                _coachStatusText.value = status
            }
            result.onFailure { err ->
                _coachError.value = err.message ?: "Failed to contact Gemini."
            }
            _coachStatusText.value = null
            _isCoachSending.value = false
        }
    }

    // --- Saved Natural-Language Reports (Offline Refreshable) ---

    fun setReportBanner(message: String?) {
        _reportBanner.value = message
    }

    fun saveReportFromCoach(report: ReportSpec) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val encoded = NetworkModule.json.encodeToString(report)
            val entity = SavedReportEntity(
                id = "report_${UUID.randomUUID()}",
                title = report.title.trim().ifBlank { "Saved Report" },
                subtitle = report.subtitle,
                prompt = report.prompt,
                sqlQuery = report.sql.orEmpty(),
                reportSpecJson = encoded,
                createdAtMs = now,
                updatedAtMs = now,
                lastRunAtMs = now
            )
            dao.upsertSavedReport(entity)
            _reportBanner.value = "Saved \"${entity.title}\" — refresh it offline anytime."
        }
    }

    fun refreshSavedReport(reportId: String) {
        if (_refreshingReportId.value != null) return
        viewModelScope.launch {
            _refreshingReportId.value = reportId
            _reportBanner.value = null
            val saved = withContext(Dispatchers.IO) { dao.getSavedReport(reportId) }
            if (saved != null) {
                val refreshed = reportingEngine.refreshSavedReport(saved)
                refreshed.fold(
                    onSuccess = { spec ->
                        val now = System.currentTimeMillis()
                        val updated = saved.copy(
                            subtitle = spec.subtitle ?: saved.subtitle,
                            reportSpecJson = NetworkModule.json.encodeToString(spec),
                            updatedAtMs = now,
                            lastRunAtMs = now
                        )
                        withContext(Dispatchers.IO) { dao.upsertSavedReport(updated) }
                        _reportBanner.value = "Refreshed \"${saved.title}\" (${spec.rowCount} rows) offline."
                    },
                    onFailure = { err ->
                        _reportBanner.value = "Refresh failed: ${err.message ?: "Could not run SQL."}"
                    }
                )
            }
            _refreshingReportId.value = null
        }
    }

    fun renameSavedReport(reportId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.renameSavedReport(reportId, clean, System.currentTimeMillis())
        }
    }

    fun togglePinReportToDashboard(reportId: String) {
        val wasPinned = _dashboardPreferences.value.isReportPinned(reportId)
        persistDashboardPreferences { it.togglePinnedReport(reportId) }
        val nowPinned = _dashboardPreferences.value.isReportPinned(reportId)
        viewModelScope.launch(Dispatchers.IO) {
            val saved = dao.getSavedReport(reportId)
            val label = saved?.title ?: "report"
            if (!wasPinned && nowPinned) {
                _reportBanner.value = "Pinned \"$label\" to Dashboard."
                if (saved != null) {
                    reportingEngine.refreshSavedReport(saved).onSuccess { spec ->
                        val now = System.currentTimeMillis()
                        dao.upsertSavedReport(
                            saved.copy(
                                subtitle = spec.subtitle ?: saved.subtitle,
                                reportSpecJson = NetworkModule.json.encodeToString(spec),
                                updatedAtMs = now,
                                lastRunAtMs = now
                            )
                        )
                    }
                }
            } else if (wasPinned && !nowPinned) {
                _reportBanner.value = "Unpinned \"$label\" from Dashboard."
            }
        }
    }

    fun movePinnedReport(reportId: String, direction: Int) {
        persistDashboardPreferences { it.movePinnedReport(reportId, direction) }
    }

    fun deleteSavedReport(reportId: String) {
        persistDashboardPreferences { it.unpinReport(reportId) }
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteSavedReport(reportId)
            _reportBanner.value = "Removed saved report."
        }
    }

    fun prepareRefineReportCoachPrompt(saved: SavedReportEntity) {
        startNewCoachThread()
        _coachPrefill.value = buildString {
            append("Refine my saved report \"${saved.title}\"")
            if (saved.prompt.isNotBlank()) {
                append(" (original request: \"${saved.prompt}\")")
            }
            append(". Current SQL:\n")
            append(saved.sqlQuery)
            append("\nPlease update it to: ")
        }
    }

    fun prepareNewReportCoachPrompt(prompt: String) {
        startNewCoachThread()
        _coachPrefill.value = prompt
    }

    // --- Local-First Routines, Folders & Multi-LLM AI Coach Bridge (Options A & D) ---

    fun setRoutineDraftForReview(draft: RoutineDraft) {
        _routineSaveStatus.value = null
        _activeRoutineDraft.value = draft
    }

    fun setRoutineBanner(message: String?) {
        _routineBanner.value = message
    }

    fun clearRoutineImportError() {
        _routineImportError.value = null
    }

    fun consumeAutoOpenReview() {
        _pendingAutoOpenReview.value = false
    }

    fun consumePendingImportDialogText() {
        _pendingImportDialogText.value = null
    }

    fun createLocalFolder(title: String, onCreated: (RoutineFolderEntity) -> Unit = {}) {
        viewModelScope.launch {
            val res = routineRepo.createLocalFolder(title)
            res.onSuccess { folder ->
                val msg = "Created folder \"${folder.title}\""
                _routineSaveStatus.value = msg
                _routineBanner.value = msg
                onCreated(folder)
            }.onFailure { err ->
                val msg = "Error creating folder: ${err.message}"
                _routineSaveStatus.value = msg
                _routineBanner.value = msg
            }
        }
    }

    fun renameRoutineFolder(folderId: Int, newTitle: String) {
        viewModelScope.launch {
            routineRepo.renameFolder(folderId, newTitle).onSuccess {
                _routineBanner.value = "Renamed folder to \"${newTitle.trim()}\""
            }.onFailure { err ->
                _routineBanner.value = "Error renaming folder: ${err.message}"
            }
        }
    }

    fun deleteRoutineFolder(folderId: Int) {
        viewModelScope.launch {
            routineRepo.deleteFolder(folderId).onSuccess {
                _routineBanner.value = "Deleted folder (routines moved to My Routines)"
            }.onFailure { err ->
                _routineBanner.value = "Error deleting folder: ${err.message}"
            }
        }
    }

    fun duplicateRoutine(routineId: String) {
        viewModelScope.launch {
            routineRepo.duplicateRoutine(routineId).onSuccess { copy ->
                _routineBanner.value = "Duplicated as \"${copy.title}\""
            }.onFailure { err ->
                _routineBanner.value = "Error duplicating routine: ${err.message}"
            }
        }
    }

    fun deleteRoutine(routineId: String) {
        viewModelScope.launch {
            routineRepo.deleteRoutine(routineId).onSuccess {
                _routineBanner.value = "Deleted routine"
            }.onFailure { err ->
                _routineBanner.value = "Error deleting routine: ${err.message}"
            }
        }
    }

    fun createLocalExerciseForRoutine(
        title: String,
        equipment: ExerciseEquipment,
        tonalAttachment: TonalAttachment?,
        variantTag: String?,
        primaryMuscle: MuscleGroup,
        loadBasis: LoadBasis,
        bodyweightFactor: Double,
        implementWeightLb: Double?,
        defaultRestSeconds: Int,
        notes: String?,
        onCreated: (ExerciseTemplateEntity) -> Unit
    ) {
        viewModelScope.launch {
            val res = exerciseLibraryRepo.saveExercise(
                existingId = null,
                title = title,
                equipment = equipment,
                tonalAttachment = tonalAttachment,
                variantTag = variantTag,
                primaryMuscle = primaryMuscle,
                loadBasis = loadBasis,
                bodyweightFactor = bodyweightFactor,
                implementWeightLb = implementWeightLb,
                defaultRestSeconds = defaultRestSeconds,
                notes = notes,
                applyToPastSets = false
            )
            res.onSuccess { saveRes ->
                val tpl = saveRes.template
                _routineSaveStatus.value = "Created \"${tpl.title}\" (${equipment.displayLabel})"
                onCreated(tpl)
            }.onFailure { err ->
                _routineSaveStatus.value = "Error creating exercise: ${err.message}"
            }
        }
    }

    fun saveRoutineDraftLocally(
        draft: RoutineDraft,
        alsoPushToHevy: Boolean = false,
        onSaved: () -> Unit
    ) {
        if (_isSavingRoutine.value) return
        viewModelScope.launch {
            _isSavingRoutine.value = true
            _routineSaveStatus.value = null

            val wantsHevyPush = alsoPushToHevy && credentials.hevyApiKey.isNotBlank()
            val hasLocalOnlyExercises = draft.exercises.any {
                it.exerciseTemplateId.startsWith("local_") || it.exerciseTemplateId.startsWith("seed_")
            }

            if (wantsHevyPush && !hasLocalOnlyExercises) {
                val origId = draft.existingRoutineId
                val isLocalRoutineId = origId.isNullOrBlank() || origId.startsWith("local_rt_")
                val hevyDraft = draft.copy(
                    existingRoutineId = if (isLocalRoutineId) null else origId,
                    folderId = draft.folderId?.takeIf { it > 0 }
                )
                // If updating an existing Hevy routine that was previously edited locally, allow Hevy refresh
                if (!isLocalRoutineId) {
                    withContext(Dispatchers.IO) { dao.deleteRoutine(origId!!) }
                }
                val hevyRes = syncRepo.saveRoutineToHevy(hevyDraft)
                hevyRes.onSuccess { msg ->
                    if (isLocalRoutineId && !origId.isNullOrBlank()) {
                        withContext(Dispatchers.IO) { dao.deleteRoutine(origId) }
                    }
                    _routineSaveStatus.value = msg
                    _routineBanner.value = msg
                    _syncBanner.value = msg
                    onSaved()
                }.onFailure { hevyErr ->
                    // Always preserve user's work locally even if Hevy push failed
                    routineRepo.saveLocalRoutine(draft).onSuccess { saved ->
                        val msg = "Saved \"${saved.title}\" locally (Hevy push failed: ${hevyErr.message})"
                        _routineSaveStatus.value = msg
                        _routineBanner.value = msg
                        onSaved()
                    }.onFailure { localErr ->
                        _routineSaveStatus.value = "Error: ${localErr.message ?: "Could not save routine"}"
                    }
                }
            } else {
                val res = routineRepo.saveLocalRoutine(draft)
                res.onSuccess { saved ->
                    val isUpdate = !draft.existingRoutineId.isNullOrBlank()
                    val msg = when {
                        wantsHevyPush && hasLocalOnlyExercises ->
                            "Saved \"${saved.title}\" locally (Hevy push skipped: contains local/Tonal exercises)"
                        isUpdate -> "Updated \"${saved.title}\" locally"
                        else -> "Saved \"${saved.title}\" locally"
                    }
                    _routineSaveStatus.value = msg
                    _routineBanner.value = msg
                    onSaved()
                }.onFailure { err ->
                    _routineSaveStatus.value = "Error: ${err.message ?: "Could not save routine"}"
                }
            }

            _isSavingRoutine.value = false
        }
    }

    fun buildAiCoachExportPrompt(
        mode: AiCoachPromptMode,
        targetRoutine: RoutineEntity? = null,
        customRequest: String = ""
    ): String {
        return AiCoachBridge.buildCoachContextPrompt(
            mode = mode,
            dashboard = dashboardData.value,
            templates = exerciseTemplates.value,
            prSummaries = exercisePrSummaries.value,
            folders = routineFolders.value,
            routines = routines.value,
            athleteNotes = credentials.athleteNotes,
            maxHrBpm = credentials.userMaxHrBpm,
            targetRoutine = targetRoutine,
            customRequest = customRequest
        )
    }

    fun importRoutineFromAiText(
        rawText: String,
        onImported: (RoutineDraft) -> Unit
    ) {
        viewModelScope.launch {
            _routineImportError.value = null
            val (tpls, flds) = withContext(Dispatchers.IO) {
                var t = dao.getAllExerciseTemplates()
                if (t.isEmpty()) {
                    runCatching { exerciseLibraryRepo.ensureSeededAndClassified() }
                    t = dao.getAllExerciseTemplates()
                }
                t to dao.getAllRoutineFolders()
            }
            val result = AiCoachBridge.parseRoutineImportText(rawText, tpls, flds)
            result.onSuccess { parsed ->
                _activeRoutineDraft.value = parsed.draft
                _routineSaveStatus.value = if (parsed.unmatchedCount > 0) {
                    "Imported \"${parsed.draft.title}\" (${parsed.matchedCount} matched, ${parsed.unmatchedCount} need matching or creation)"
                } else {
                    "Imported \"${parsed.draft.title}\" (${parsed.matchedCount} exercises matched)"
                }
                onImported(parsed.draft)
            }.onFailure { err ->
                _routineImportError.value = err.message ?: "Could not parse AI routine JSON."
            }
        }
    }

    fun onIncomingSharedText(sharedText: String) {
        val cleaned = sharedText.trim()
        if (cleaned.isBlank()) return
        viewModelScope.launch {
            _routineImportError.value = null
            val (tpls, flds) = withContext(Dispatchers.IO) {
                var t = dao.getAllExerciseTemplates()
                if (t.isEmpty()) {
                    runCatching { exerciseLibraryRepo.ensureSeededAndClassified() }
                    t = dao.getAllExerciseTemplates()
                }
                t to dao.getAllRoutineFolders()
            }
            val result = AiCoachBridge.parseRoutineImportText(cleaned, tpls, flds)
            result.onSuccess { parsed ->
                _activeRoutineDraft.value = parsed.draft
                _routineSaveStatus.value = if (parsed.unmatchedCount > 0) {
                    "Imported shared routine (${parsed.matchedCount} matched, ${parsed.unmatchedCount} need matching)"
                } else {
                    "Imported shared routine (${parsed.matchedCount} exercises matched)"
                }
                _pendingAutoOpenReview.value = true
            }.onFailure { err ->
                _routineImportError.value = err.message ?: "Could not parse shared routine JSON."
                _pendingImportDialogText.value = cleaned
            }
        }
    }

    // --- Settings & OAuth ---

    fun saveHevyKey(key: String) {
        credentials.hevyApiKey = key.trim()
        _settingsState.update {
            it.copy(hevyApiKey = credentials.hevyApiKey, statusBanner = "Hevy API key saved securely.")
        }
    }

    fun testHevyKey(key: String) {
        credentials.hevyApiKey = key.trim()
        viewModelScope.launch {
            _settingsState.update { it.copy(statusBanner = "Testing Hevy connection...") }
            val res = syncRepo.testHevyConnection(key)
            _settingsState.update {
                it.copy(
                    hevyApiKey = credentials.hevyApiKey,
                    statusBanner = res.fold(
                        onSuccess = { msg -> msg },
                        onFailure = { err -> "Hevy test failed: ${err.message}" }
                    )
                )
            }
        }
    }

    fun disconnectHevy() {
        credentials.hevyApiKey = ""
        _settingsState.update {
            it.copy(
                hevyApiKey = "",
                statusBanner = "Hevy disconnected. All imported workouts, PRs, exercises, and routines remain preserved locally."
            )
        }
    }

    fun saveStravaCredentials(clientId: String, clientSecret: String) {
        credentials.stravaClientId = clientId.trim()
        credentials.stravaClientSecret = clientSecret.trim()
        _settingsState.update {
            it.copy(
                stravaClientId = credentials.stravaClientId,
                stravaClientSecret = credentials.stravaClientSecret
            )
        }
    }

    fun buildStravaAuthorizeUri(clientId: String): Uri = stravaAuth.buildAuthorizeUrl(clientId)

    fun handleStravaOAuthRedirect(uri: Uri) {
        val code = uri.getQueryParameter("code")
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            _settingsState.update { it.copy(statusBanner = "Strava authorization cancelled: $error") }
            return
        }
        if (code.isNullOrBlank()) return

        viewModelScope.launch {
            _settingsState.update { it.copy(statusBanner = "Exchanging Strava authorization code...") }
            runCatching { stravaAuth.handleAuthCallback(code) }
                .onSuccess {
                    _settingsState.update {
                        it.copy(
                            isStravaConnected = credentials.isStravaConnected,
                            stravaAthleteName = credentials.stravaAthleteName,
                            statusBanner = "Strava connected! Syncing rides and lifting HR..."
                        )
                    }
                    syncNow(forceFull = false)
                }
                .onFailure { err ->
                    _settingsState.update {
                        it.copy(statusBanner = "Strava auth failed: ${err.message}")
                    }
                }
        }
    }

    fun disconnectStrava() {
        credentials.clearStravaTokens()
        _settingsState.update {
            it.copy(
                isStravaConnected = false,
                stravaAthleteName = "",
                statusBanner = "Strava disconnected. All historical rides remain preserved locally."
            )
        }
    }

    fun selectStravaBike(gearId: String, gearName: String) {
        credentials.stravaBikeGearId = gearId
        credentials.stravaBikeGearName = gearName
        _settingsState.update {
            it.copy(
                selectedBikeGearId = gearId,
                selectedBikeGearName = gearName,
                statusBanner = "Air-bike filter set to $gearName. Run Full Resync to refresh rides."
            )
        }
    }

    fun saveGeminiSettings(apiKey: String, model: String, athleteNotes: String) {
        credentials.geminiApiKey = apiKey.trim()
        credentials.geminiModel = model.trim().ifBlank { TrainingConfig.DEFAULT_GEMINI_MODEL }
        credentials.athleteNotes = athleteNotes.trim()
        _settingsState.update {
            it.copy(
                geminiApiKey = credentials.geminiApiKey,
                geminiModel = credentials.geminiModel,
                athleteNotes = credentials.athleteNotes,
                statusBanner = "Gemini settings saved."
            )
        }
    }

    fun fetchGeminiModels(apiKey: String) {
        if (apiKey.isNotBlank()) credentials.geminiApiKey = apiKey.trim()
        viewModelScope.launch {
            _settingsState.update { it.copy(statusBanner = "Fetching available Gemini models...") }
            val res = coachRepo.fetchAvailableModels(apiKey)
            res.onSuccess { models ->
                _settingsState.update {
                    it.copy(
                        availableModels = models,
                        statusBanner = "Loaded ${models.size} Gemini models. Tap Pick to choose."
                    )
                }
            }.onFailure { err ->
                _settingsState.update {
                    it.copy(statusBanner = "Could not fetch Gemini models: ${err.message}")
                }
            }
        }
    }

    // --- Direct BLE Heart Rate Strap & Recording ---

    fun startBleScan(filterHeartRateOnly: Boolean = true) {
        val uuid = if (filterHeartRateOnly) BleUuids.HEART_RATE_SERVICE else null
        bleManager.startScan(uuid)
    }

    fun stopBleScan() {
        bleManager.stopScan()
    }

    fun selectAndSaveHrDevice(address: String, name: String) {
        val cleanName = name.trim().ifBlank { "Garmin HRM" }
        userManuallyDisconnectedHr = false
        credentials.savedHrDeviceAddress = address.trim()
        credentials.savedHrDeviceName = cleanName
        credentials.savedHrBatteryPercent = -1
        _settingsState.update {
            it.copy(
                savedHrDeviceAddress = credentials.savedHrDeviceAddress,
                savedHrDeviceName = credentials.savedHrDeviceName,
                savedHrBatteryPercent = -1,
                statusBanner = "Saved $cleanName. Connecting to verify live BPM & battery..."
            )
        }
        bleManager.connectHeartRateDevice(
            address = credentials.savedHrDeviceAddress,
            name = cleanName,
            autoReconnect = credentials.autoConnectHrStrap,
            preferAutoConnect = false
        )
    }

    fun connectSavedHrDevice() {
        val addr = credentials.savedHrDeviceAddress
        if (addr.isBlank()) {
            _settingsState.update { it.copy(statusBanner = "Scan and select a BLE HR strap first.") }
            return
        }
        userManuallyDisconnectedHr = false
        bleManager.connectHeartRateDevice(
            address = addr,
            name = credentials.savedHrDeviceName,
            autoReconnect = credentials.autoConnectHrStrap,
            preferAutoConnect = false
        )
    }

    fun disconnectHrDevice() {
        if (hrRecorder.recordingState.value.isRecording) return
        userManuallyDisconnectedHr = true
        bleManager.disconnectHeartRate()
    }

    fun setAutoConnectHrStrap(enabled: Boolean) {
        credentials.autoConnectHrStrap = enabled
        _settingsState.update {
            it.copy(
                autoConnectHrStrap = enabled,
                statusBanner = if (enabled) {
                    "Auto-connect enabled: Training Hub will passively connect to your saved strap when open."
                } else {
                    "Auto-connect disabled: tap Connect or Record HR when you want to link your strap."
                }
            )
        }
        if (enabled) {
            userManuallyDisconnectedHr = false
            onAppForegrounded()
        } else if (!hrRecorder.recordingState.value.isRecording) {
            bleManager.setAutoReconnect(false)
        }
    }

    fun onAppForegrounded() {
        viewModelScope.launch {
            healthConnectRepo.refreshStatus()
        }
        if (credentials.autoConnectHrStrap && credentials.hasSavedHrDevice &&
            !userManuallyDisconnectedHr && !hrRecorder.recordingState.value.isRecording &&
            !airBikeRecorder.state.value.isRecording
        ) {
            bleManager.connectHeartRateDevice(
                address = credentials.savedHrDeviceAddress,
                name = credentials.savedHrDeviceName,
                autoReconnect = true,
                preferAutoConnect = true
            )
        }
        if (credentials.autoConnectBike && credentials.hasSavedBikeDevice &&
            !userManuallyDisconnectedBike && !airBikeRecorder.state.value.isRecording
        ) {
            bleBikeClient.connectBike(
                address = credentials.savedBikeDeviceAddress,
                name = credentials.savedBikeDeviceName,
                autoReconnect = true,
                preferAutoConnect = true
            )
        }
    }

    fun onAppBackgrounded() {
        // Never interrupt an active foreground HR or Air-Bike recording
        if (hrRecorder.recordingState.value.isRecording || airBikeRecorder.state.value.isRecording) return
        userManuallyDisconnectedHr = false
        userManuallyDisconnectedBike = false
        bleManager.disconnectHeartRate()
        bleBikeClient.disconnectBike()
    }

    fun forgetSavedHrDevice() {
        if (hrRecorder.recordingState.value.isRecording || airBikeRecorder.state.value.isRecording) {
            _settingsState.update { it.copy(statusBanner = "Stop the active recording before forgetting the strap.") }
            return
        }
        userManuallyDisconnectedHr = false
        bleManager.disconnectHeartRate()
        credentials.clearSavedHrDevice()
        _settingsState.update {
            it.copy(
                savedHrDeviceAddress = "",
                savedHrDeviceName = "",
                savedHrBatteryPercent = -1,
                statusBanner = "Forgot saved BLE HR strap."
            )
        }
    }

    fun saveUserMaxHr(bpm: Int) {
        credentials.userMaxHrBpm = bpm
        val clamped = credentials.userMaxHrBpm
        _userMaxHrBpm.value = clamped
        _settingsState.update {
            it.copy(
                userMaxHrBpm = clamped,
                statusBanner = "Max HR updated to $clamped bpm. Workout HR zones recalculated."
            )
        }
    }

    fun startHrRecording() {
        if (airBikeRecorder.state.value.isRecording) {
            _syncBanner.value = "Finish the active Air-Bike ride before starting a standalone HR recording."
            return
        }
        val addr = credentials.savedHrDeviceAddress
        val name = credentials.savedHrDeviceName.ifBlank { "Garmin HRM" }
        if (addr.isBlank()) {
            _syncBanner.value = "Pair your Garmin BLE HR strap in Settings first."
            return
        }
        userManuallyDisconnectedHr = false
        val started = hrRecorder.startRecording(addr, name)
        if (started) {
            _syncBanner.value = null
        }
    }

    fun stopHrRecording() {
        val sessionIdToMaybeShare = hrRecorder.recordingState.value.sessionId
        hrRecorder.stopRecordingAndSave { summary ->
            _syncBanner.value = summary
            if (credentials.healthConnectAutoShareBleWorkouts && sessionIdToMaybeShare != null) {
                viewModelScope.launch {
                    val entity = withContext(Dispatchers.IO) { dao.getHrSession(sessionIdToMaybeShare) }
                    val detail = entity?.let {
                        TrainingAnalyticsEngine.buildWorkoutHrDetail(it, credentials.userMaxHrBpm)
                    }
                    if (detail != null && healthConnectRepo.status.value.canWriteWorkouts) {
                        healthConnectRepo.shareStandaloneHrSession(detail).onSuccess { msg ->
                            _syncBanner.value = "$summary · $msg"
                        }
                    }
                }
            }
        }
    }

    fun deleteHrSession(sessionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteHrSession(sessionId)
        }
    }

    // --- Direct BLE REP Strive Air Bike (FTMS 0x1826) & Live Interval Rides ---

    fun startBikeScan(filterFtmsOnly: Boolean = true) {
        bleBikeClient.startScan(filterFtmsOnly)
    }

    fun stopBikeScan() {
        bleBikeClient.stopScan()
    }

    fun selectAndSaveBikeDevice(address: String, name: String) {
        val cleanName = name.trim().ifBlank { TrainingConfig.DEFAULT_AIRBIKE_GEAR_NAME }
        userManuallyDisconnectedBike = false
        credentials.savedBikeDeviceAddress = address.trim()
        credentials.savedBikeDeviceName = cleanName
        _settingsState.update {
            it.copy(
                savedBikeDeviceAddress = credentials.savedBikeDeviceAddress,
                savedBikeDeviceName = credentials.savedBikeDeviceName,
                statusBanner = "Saved $cleanName. Connecting via FTMS to verify live metrics & VPR resistance..."
            )
        }
        bleBikeClient.connectBike(
            address = credentials.savedBikeDeviceAddress,
            name = cleanName,
            autoReconnect = credentials.autoConnectBike,
            preferAutoConnect = false
        )
    }

    fun connectSavedBikeDevice() {
        val addr = credentials.savedBikeDeviceAddress
        if (addr.isBlank()) {
            _settingsState.update { it.copy(statusBanner = "Scan and select your REP Strive Air Bike first.") }
            return
        }
        userManuallyDisconnectedBike = false
        bleBikeClient.connectBike(
            address = addr,
            name = credentials.savedBikeDeviceName,
            autoReconnect = credentials.autoConnectBike,
            preferAutoConnect = false
        )
    }

    fun disconnectBikeDevice() {
        if (airBikeRecorder.state.value.isRecording) return
        userManuallyDisconnectedBike = true
        bleBikeClient.disconnectBike()
    }

    fun setAutoConnectBike(enabled: Boolean) {
        credentials.autoConnectBike = enabled
        _settingsState.update {
            it.copy(
                autoConnectBike = enabled,
                statusBanner = if (enabled) {
                    "Air-Bike auto-connect enabled: passively connects when your Strive console wakes up."
                } else {
                    "Air-Bike auto-connect disabled: tap Connect or Start Ride when ready."
                }
            )
        }
        if (enabled) {
            userManuallyDisconnectedBike = false
            onAppForegrounded()
        } else if (!airBikeRecorder.state.value.isRecording) {
            bleBikeClient.setAutoReconnect(false)
        }
    }

    fun forgetSavedBikeDevice() {
        if (airBikeRecorder.state.value.isRecording) {
            _settingsState.update { it.copy(statusBanner = "Finish the active Air-Bike ride before forgetting the bike.") }
            return
        }
        userManuallyDisconnectedBike = false
        bleBikeClient.disconnectBike()
        credentials.clearSavedBikeDevice()
        _settingsState.update {
            it.copy(
                savedBikeDeviceAddress = "",
                savedBikeDeviceName = "",
                statusBanner = "Forgot saved REP Strive Air Bike."
            )
        }
    }

    fun updateAirBikeConfig(config: AirBikeIntervalConfig) {
        airBikeRecorder.updateIntervalConfig(config)
    }

    fun setAirBikeManualVpr(level: Int?) {
        airBikeRecorder.setManualVprLevel(level)
    }

    fun startAirBikeRide() {
        if (hrRecorder.recordingState.value.isRecording) {
            _syncBanner.value = "Stop your active HR recording before starting an Air-Bike ride."
            return
        }
        val bikeAddr = credentials.savedBikeDeviceAddress
        val bikeName = credentials.savedBikeDeviceName.ifBlank { TrainingConfig.DEFAULT_AIRBIKE_GEAR_NAME }
        if (bikeAddr.isBlank()) {
            _syncBanner.value = "Pair your REP Strive Air Bike in Settings first."
            return
        }
        userManuallyDisconnectedBike = false
        userManuallyDisconnectedHr = false
        airBikeRecorder.startRide(
            bikeAddress = bikeAddr,
            bikeName = bikeName,
            hrAddress = credentials.savedHrDeviceAddress,
            hrName = credentials.savedHrDeviceName
        )
        _syncBanner.value = null
    }

    fun toggleAirBikePause() = airBikeRecorder.togglePause()
    fun skipAirBikePhase() = airBikeRecorder.skipCurrentPhase()
    fun addAirBikeInterval() = airBikeRecorder.addOneInterval()
    fun toggleAirBikeAudioCues() = airBikeRecorder.toggleAudioCues()

    fun finishAirBikeRide(
        customTitle: String?,
        discard: Boolean,
        onSavedRide: (String?) -> Unit
    ) {
        airBikeRecorder.stopAndSave(customTitle = customTitle, discard = discard) { savedId, summary ->
            _syncBanner.value = summary
            viewModelScope.launch {
                onSavedRide(savedId)
            }
        }
    }

    fun reportBlePermissionDenied(message: String) {
        _syncBanner.value = message
        _settingsState.update { it.copy(statusBanner = message) }
    }

    // --- Android Health Connect (Google Health / Fitbit bidirectional sync) ---

    fun onHealthConnectPermissionsResult(granted: Set<String>) {
        viewModelScope.launch {
            val st = healthConnectRepo.refreshStatus()
            val msg = if (st.isConnected) {
                "Health Connect connected (${st.readPermissionsGrantedCount}/${st.readPermissionsTotalCount} read, ${st.writePermissionsGrantedCount}/${st.writePermissionsTotalCount} write)."
            } else {
                "No Health Connect permissions were granted. You can enable them in Health Connect Settings."
            }
            _settingsState.update { it.copy(statusBanner = msg) }
            if (st.canReadAny) {
                syncHealthConnect(forceFull = false)
            }
        }
    }

    fun syncHealthConnect(forceFull: Boolean = false) {
        if (_isSyncingHealthConnect.value) return
        viewModelScope.launch {
            _isSyncingHealthConnect.value = true
            val res = healthConnectRepo.syncFromHealthConnect(forceFull = forceFull)
            val msg = res.fold(
                onSuccess = { it.toSummaryString() },
                onFailure = { "Health Connect sync error: ${it.message}" }
            )
            _syncBanner.value = msg
            _settingsState.update { it.copy(statusBanner = msg) }
            _isSyncingHealthConnect.value = false
        }
    }

    fun setHealthConnectAutoShare(enabled: Boolean) {
        healthConnectRepo.setAutoShareBleWorkouts(enabled)
        _settingsState.update {
            it.copy(
                statusBanner = if (enabled) {
                    "Auto-share enabled for standalone BLE HR recordings."
                } else {
                    "Auto-share disabled. You can still share any workout with one tap on the Dashboard."
                }
            )
        }
    }

    fun shareWorkoutToHealthConnect(workout: WorkoutLogRow) {
        val key = "workout_${workout.workoutId}"
        if (_sharingHealthConnectKey.value != null) return
        viewModelScope.launch {
            _sharingHealthConnectKey.value = key
            val res = healthConnectRepo.shareWorkout(workout)
            val msg = res.fold(
                onSuccess = { it },
                onFailure = { "Could not share workout: ${it.message}" }
            )
            _syncBanner.value = msg
            _sharingHealthConnectKey.value = null
        }
    }

    fun shareRideToHealthConnect(detail: RideDetailData) {
        val key = "ride_${detail.ride.rideId}"
        if (_sharingHealthConnectKey.value != null) return
        viewModelScope.launch {
            _sharingHealthConnectKey.value = key
            val res = healthConnectRepo.shareRide(detail)
            val msg = res.fold(
                onSuccess = { it },
                onFailure = { "Could not share ride: ${it.message}" }
            )
            _syncBanner.value = msg
            _sharingHealthConnectKey.value = null
        }
    }

    fun shareStandaloneHrToHealthConnect(detail: WorkoutHrDetail) {
        val key = "hr_${detail.sessionId}"
        if (_sharingHealthConnectKey.value != null) return
        viewModelScope.launch {
            _sharingHealthConnectKey.value = key
            val res = healthConnectRepo.shareStandaloneHrSession(detail)
            val msg = res.fold(
                onSuccess = { it },
                onFailure = { "Could not share HR recording: ${it.message}" }
            )
            _syncBanner.value = msg
            _sharingHealthConnectKey.value = null
        }
    }

    // --- Backup & Restore (Issue #9 Phase 1) ---

    fun defaultBackupFileName(): String = backupRepo.defaultBackupFileName()

    private fun isRecordingActive(): Boolean =
        hrRecorder.recordingState.value.isRecording || airBikeRecorder.state.value.isRecording

    fun exportBackupToUri(
        uri: Uri,
        includeCredentials: Boolean,
        passphrase: String?
    ) {
        if (_backupUiState.value.isBusy) return
        if (isRecordingActive()) {
            _settingsState.update {
                it.copy(statusBanner = "Stop your active BLE recording before exporting a backup.")
            }
            return
        }
        viewModelScope.launch {
            _backupUiState.value = BackupUiState(isBusy = true, busyMessage = "Exporting backup...")
            val res = backupRepo.exportToUri(uri, includeCredentials, passphrase)
            _backupUiState.value = BackupUiState()
            res.onSuccess { exported ->
                val summary = exported.toSummaryString()
                val msg = "Backup saved: $summary"
                _syncBanner.value = msg
                _settingsState.update {
                    it.copy(
                        lastBackupEpochMs = credentials.lastBackupEpochMs,
                        lastBackupSummary = credentials.lastBackupSummary,
                        statusBanner = msg
                    )
                }
            }.onFailure { err ->
                val msg = "Backup export failed: ${err.message ?: err.javaClass.simpleName}"
                _settingsState.update { it.copy(statusBanner = msg) }
            }
        }
    }

    fun exportBackupToShare(
        includeCredentials: Boolean,
        passphrase: String?,
        onShareFileReady: (File) -> Unit
    ) {
        if (_backupUiState.value.isBusy) return
        if (isRecordingActive()) {
            _settingsState.update {
                it.copy(statusBanner = "Stop your active BLE recording before exporting a backup.")
            }
            return
        }
        viewModelScope.launch {
            _backupUiState.value = BackupUiState(isBusy = true, busyMessage = "Preparing backup archive...")
            val res = backupRepo.exportToShareFile(includeCredentials, passphrase)
            _backupUiState.value = BackupUiState()
            res.onSuccess { (file, exported) ->
                val msg = "Backup ready to share: ${exported.toSummaryString()}"
                _settingsState.update {
                    it.copy(
                        lastBackupEpochMs = credentials.lastBackupEpochMs,
                        lastBackupSummary = credentials.lastBackupSummary,
                        statusBanner = msg
                    )
                }
                onShareFileReady(file)
            }.onFailure { err ->
                val msg = "Backup share failed: ${err.message ?: err.javaClass.simpleName}"
                _settingsState.update { it.copy(statusBanner = msg) }
            }
        }
    }

    fun inspectBackupUri(uri: Uri) {
        if (_backupUiState.value.isBusy) return
        if (isRecordingActive()) {
            _settingsState.update {
                it.copy(statusBanner = "Stop your active BLE recording before restoring a backup.")
            }
            return
        }
        viewModelScope.launch {
            _backupUiState.value = BackupUiState(isBusy = true, busyMessage = "Inspecting backup file...")
            val res = backupRepo.inspectBackupUri(uri)
            res.onSuccess { (preview, envelope) ->
                pendingRestoreEnvelope = envelope
                _backupUiState.value = BackupUiState(
                    isBusy = false,
                    pendingPreview = preview,
                    restoreError = null
                )
            }.onFailure { err ->
                pendingRestoreEnvelope = null
                _backupUiState.value = BackupUiState()
                _settingsState.update {
                    it.copy(statusBanner = "Could not read backup: ${err.message ?: "Invalid backup file"}")
                }
            }
        }
    }

    fun dismissRestorePreview() {
        if (_backupUiState.value.isBusy) return
        pendingRestoreEnvelope = null
        _backupUiState.value = BackupUiState()
    }

    fun clearRestoreError() {
        if (_backupUiState.value.restoreError != null) {
            _backupUiState.update { it.copy(restoreError = null) }
        }
    }

    fun confirmRestoreBackup(
        mode: RestoreMode,
        restorePreferences: Boolean,
        restoreCredentials: Boolean,
        passphrase: String?
    ) {
        val envelope = pendingRestoreEnvelope ?: return
        if (_backupUiState.value.isBusy) return
        if (isRecordingActive()) {
            _backupUiState.update {
                it.copy(restoreError = "Stop your active BLE recording before restoring.")
            }
            return
        }
        viewModelScope.launch {
            _backupUiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = if (mode == RestoreMode.MERGE) "Merging backup..." else "Restoring backup...",
                    restoreError = null
                )
            }
            val res = backupRepo.restoreFromEnvelope(
                envelope = envelope,
                mode = mode,
                restorePreferences = restorePreferences,
                restoreCredentials = restoreCredentials,
                passphrase = passphrase
            )
            res.onSuccess { restored ->
                pendingRestoreEnvelope = null
                _backupUiState.value = BackupUiState()

                // Refresh all in-memory ViewModel / controller state from newly restored store & DB
                _userMaxHrBpm.value = credentials.userMaxHrBpm
                _dashboardPreferences.value = credentials.dashboardLayoutPreferences
                _showTonalEquipmentPack.value = credentials.showTonalEquipmentPack
                airBikeRecorder.reloadSavedConfig()
                healthConnectRepo.refreshStatus()
                val latestThread = withContext(Dispatchers.IO) {
                    dao.getAllCoachThreads().firstOrNull()
                }
                if (latestThread != null) {
                    _activeThreadId.value = latestThread.id
                }

                val msg = restored.toSummaryString()
                _syncBanner.value = msg
                _settingsState.update { cur ->
                    cur.copy(
                        hevyApiKey = credentials.hevyApiKey,
                        stravaClientId = credentials.stravaClientId,
                        stravaClientSecret = credentials.stravaClientSecret,
                        isStravaConnected = credentials.isStravaConnected,
                        stravaAthleteName = credentials.stravaAthleteName,
                        selectedBikeGearId = credentials.stravaBikeGearId,
                        selectedBikeGearName = credentials.stravaBikeGearName,
                        geminiApiKey = credentials.geminiApiKey,
                        geminiModel = credentials.geminiModel,
                        athleteNotes = credentials.athleteNotes,
                        savedHrDeviceAddress = credentials.savedHrDeviceAddress,
                        savedHrDeviceName = credentials.savedHrDeviceName,
                        savedHrBatteryPercent = credentials.savedHrBatteryPercent,
                        autoConnectHrStrap = credentials.autoConnectHrStrap,
                        userMaxHrBpm = credentials.userMaxHrBpm,
                        savedBikeDeviceAddress = credentials.savedBikeDeviceAddress,
                        savedBikeDeviceName = credentials.savedBikeDeviceName,
                        autoConnectBike = credentials.autoConnectBike,
                        lastSyncEpochMs = credentials.lastSyncEpochMs,
                        lastSyncSummary = credentials.lastSyncSummary,
                        lastBackupEpochMs = credentials.lastBackupEpochMs,
                        lastBackupSummary = credentials.lastBackupSummary,
                        statusBanner = msg
                    )
                }
            }.onFailure { err ->
                // Keep preview dialog open so user can retry passphrase without re-picking file
                _backupUiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = null,
                        restoreError = err.message ?: "Restore failed."
                    )
                }
            }
        }
    }

    // --- Hevy CSV & One-Time Hevy API Import, Tonal Pack & Starter Routines (Issue #25) ---

    fun setShowTonalEquipmentPack(enabled: Boolean) {
        credentials.showTonalEquipmentPack = enabled
        _showTonalEquipmentPack.value = enabled
        _exerciseStatusBanner.value = if (enabled) {
            "Tonal equipment pack enabled (40 Tonal exercises added to library)."
        } else {
            "Tonal equipment pack hidden (any Tonal exercises you've logged remain visible)."
        }
    }

    fun inspectHevyCsvUri(uri: Uri) {
        if (_hevyImportUiState.value.isBusy) return
        viewModelScope.launch {
            _hevyImportUiState.value = HevyImportUiState(isBusy = true, busyMessage = "Reading Hevy CSV...")
            hevyImportRepo.parseCsvUri(uri).onSuccess { (fileName, doc) ->
                val plan = hevyImportRepo.previewImport(fileName, doc, doc.detectedWeightUnit)
                pendingCsvDocument = fileName to doc
                pendingCsvPlan = plan
                _hevyImportUiState.value = HevyImportUiState(preview = plan.preview)
            }.onFailure { err ->
                pendingCsvDocument = null
                pendingCsvPlan = null
                val msg = err.message ?: "Could not parse CSV file."
                _hevyImportUiState.value = HevyImportUiState(error = msg)
                _settingsState.update { it.copy(statusBanner = msg) }
            }
        }
    }

    fun changeHevyCsvWeightUnit(unit: CsvWeightUnit) {
        val docPair = pendingCsvDocument ?: return
        viewModelScope.launch {
            val plan = hevyImportRepo.previewImport(docPair.first, docPair.second, unit)
            pendingCsvPlan = plan
            _hevyImportUiState.update { it.copy(preview = plan.preview, error = null) }
        }
    }

    fun confirmHevyCsvImport() {
        val plan = pendingCsvPlan ?: return
        if (_hevyImportUiState.value.isBusy) return
        viewModelScope.launch {
            _hevyImportUiState.update { it.copy(isBusy = true, busyMessage = "Importing Hevy data...", error = null) }
            hevyImportRepo.commitImportPlan(plan).onSuccess { result ->
                pendingCsvDocument = null
                pendingCsvPlan = null
                val summary = result.toSummaryString()
                _hevyImportUiState.value = HevyImportUiState()
                _syncBanner.value = summary
                _settingsState.update { it.copy(statusBanner = summary) }
            }.onFailure { err ->
                val msg = err.message ?: "Hevy CSV import failed."
                _hevyImportUiState.update { it.copy(isBusy = false, busyMessage = null, error = msg) }
            }
        }
    }

    fun dismissHevyCsvPreview() {
        if (_hevyImportUiState.value.isBusy) return
        pendingCsvDocument = null
        pendingCsvPlan = null
        _hevyImportUiState.value = HevyImportUiState()
    }

    fun importFromHevyApi(apiKeyInput: String, options: HevyApiImportOptions) {
        if (_isSyncing.value) return
        val trimmedKey = apiKeyInput.trim().ifBlank { credentials.hevyApiKey.trim() }
        if (trimmedKey.isBlank()) {
            _settingsState.update { it.copy(statusBanner = "Enter your Hevy Pro API key first.") }
            return
        }
        if (!options.hasAnySelected()) {
            _settingsState.update { it.copy(statusBanner = "Select at least one data type to import.") }
            return
        }
        viewModelScope.launch {
            _isSyncing.value = true
            _syncBanner.value = null
            _settingsState.update { it.copy(statusBanner = "Importing selected data from Hevy...") }
            try {
                if (!options.disconnectAfterImport) {
                    credentials.hevyApiKey = trimmedKey
                }
                val res = syncRepo.syncHevy(
                    forceFull = true,
                    options = options,
                    apiKeyOverride = trimmedKey
                )
                val summary = res.toSummaryString()
                credentials.lastSyncEpochMs = System.currentTimeMillis()
                credentials.lastSyncSummary = summary
                _syncBanner.value = summary
                _settingsState.update {
                    it.copy(
                        hevyApiKey = credentials.hevyApiKey,
                        lastSyncEpochMs = credentials.lastSyncEpochMs,
                        lastSyncSummary = summary,
                        statusBanner = summary
                    )
                }
            } catch (e: Exception) {
                val msg = "Hevy API import failed: ${e.message ?: e.javaClass.simpleName}"
                _syncBanner.value = msg
                _settingsState.update { it.copy(statusBanner = msg) }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun installStarterRoutinePack(packId: String) {
        val pack = StarterRoutinesCatalog.PACKS.firstOrNull { it.id == packId } ?: return
        viewModelScope.launch {
            try {
                val existingRoutines = withContext(Dispatchers.IO) { dao.getAllRoutines() }
                val existingTitles = existingRoutines.map { it.title.trim().lowercase() }.toSet()
                val existingFolders = withContext(Dispatchers.IO) { dao.getAllRoutineFolders() }
                val folder = existingFolders.firstOrNull { it.title.equals("Starter Routines", ignoreCase = true) }
                    ?: routineRepo.createLocalFolder("Starter Routines").getOrNull()
                val allTemplates = withContext(Dispatchers.IO) { dao.getAllExerciseTemplates() }

                var created = 0
                var skipped = 0
                for (spec in pack.routines) {
                    if (spec.title.trim().lowercase() in existingTitles) {
                        skipped++
                        continue
                    }
                    val draft = StarterRoutinesCatalog.toRoutineDraft(
                        spec = spec,
                        availableTemplates = allTemplates,
                        folderId = folder?.id
                    )
                    if (routineRepo.saveLocalRoutine(draft).isSuccess) {
                        created++
                    }
                }
                _routineBanner.value = when {
                    created > 0 && skipped > 0 ->
                        "Added $created starter routine${if (created == 1) "" else "s"} from ${pack.title} ($skipped already existed)."
                    created > 0 ->
                        "Added $created starter routine${if (created == 1) "" else "s"} from ${pack.title}."
                    else ->
                        "All routines in ${pack.title} are already in your library."
                }
            } catch (e: Exception) {
                _routineBanner.value = "Could not load starter routines: ${e.message ?: "unknown error"}"
            }
        }
    }

    // --- Dashboard Layout & Configurable Main Lifts (Issue #24) ---

    private fun persistDashboardPreferences(transform: (DashboardLayoutPreferences) -> DashboardLayoutPreferences) {
        val next = transform(_dashboardPreferences.value).normalized()
        credentials.dashboardLayoutPreferences = next
        _dashboardPreferences.value = next
    }

    fun updateDashboardPreferences(updated: DashboardLayoutPreferences) {
        persistDashboardPreferences { updated }
    }

    fun toggleDashboardSectionCollapsed(section: DashboardSectionId) {
        persistDashboardPreferences { it.toggleSectionCollapsed(section) }
    }

    fun toggleDashboardSectionHidden(section: DashboardSectionId) {
        persistDashboardPreferences { it.toggleSectionHidden(section) }
    }

    fun moveDashboardSection(section: DashboardSectionId, direction: Int) {
        persistDashboardPreferences { it.moveSection(section, direction) }
    }

    fun setDashboardRecentCounts(
        ridesCount: Int? = null,
        workoutsCount: Int? = null,
        hcActivitiesCount: Int? = null
    ) {
        persistDashboardPreferences { cur ->
            cur.copy(
                recentRidesCount = ridesCount ?: cur.recentRidesCount,
                recentWorkoutsCount = workoutsCount ?: cur.recentWorkoutsCount,
                recentHcActivitiesCount = hcActivitiesCount ?: cur.recentHcActivitiesCount
            )
        }
    }

    fun saveTrackedMainLifts(lifts: List<TrackedMainLift>) {
        persistDashboardPreferences { cur ->
            cur.copy(
                trackedMainLifts = lifts.take(DashboardLayoutPreferences.MAX_TRACKED_MAIN_LIFTS),
                hasCustomizedMainLifts = true
            )
        }
    }

    fun togglePinExerciseToMainLifts(template: ExerciseTemplateEntity) {
        val current = _dashboardPreferences.value.trackedMainLifts
        val existingIdx = current.indexOfFirst { lift ->
            (lift.templateId != null && lift.templateId == template.id) ||
                lift.exerciseTitle.equals(template.title, ignoreCase = true)
        }
        if (existingIdx >= 0) {
            val updated = current.toMutableList().apply { removeAt(existingIdx) }
            saveTrackedMainLifts(updated)
            _exerciseStatusBanner.value = "Removed \"${template.title}\" from Dashboard Main Lifts."
        } else {
            if (current.size >= DashboardLayoutPreferences.MAX_TRACKED_MAIN_LIFTS) {
                _exerciseStatusBanner.value =
                    "Main Lifts supports up to ${DashboardLayoutPreferences.MAX_TRACKED_MAIN_LIFTS} exercises. Remove one on the Dashboard first."
                return
            }
            val added = TrackedMainLift(
                templateId = template.id,
                exerciseTitle = template.title,
                displayLabel = DashboardLayoutPreferences.suggestShortLabel(template.title)
            )
            saveTrackedMainLifts(current + added)
            _exerciseStatusBanner.value = "Pinned \"${template.title}\" to Dashboard Main Lifts."
        }
    }

    fun resetDashboardPreferencesToDefaults() {
        persistDashboardPreferences { DashboardLayoutPreferences() }
    }

    // --- Exercise Library & Local Bodyweight Actions ---

    fun openExerciseDetail(exerciseId: String) {
        _selectedExerciseId.value = exerciseId
    }

    fun saveExercise(
        existingId: String?,
        title: String,
        equipment: ExerciseEquipment,
        tonalAttachment: TonalAttachment?,
        variantTag: String?,
        primaryMuscle: MuscleGroup,
        loadBasis: LoadBasis,
        bodyweightFactor: Double,
        implementWeightLb: Double?,
        defaultRestSeconds: Int,
        notes: String?,
        applyToPastSets: Boolean = false
    ) {
        viewModelScope.launch {
            val res = exerciseLibraryRepo.saveExercise(
                existingId = existingId,
                title = title,
                equipment = equipment,
                tonalAttachment = tonalAttachment,
                variantTag = variantTag,
                primaryMuscle = primaryMuscle,
                loadBasis = loadBasis,
                bodyweightFactor = bodyweightFactor,
                implementWeightLb = implementWeightLb,
                defaultRestSeconds = defaultRestSeconds,
                notes = notes,
                applyToPastSets = applyToPastSets
            )
            res.onSuccess { saveRes ->
                val saved = saveRes.template
                if (activeWorkoutController.state.value.isActive) {
                    activeWorkoutController.dispatch(WorkoutCommand.SyncExerciseTemplate(saved))
                }
                val details = buildList {
                    if (saveRes.renamedSetsCount > 0) add("renamed ${saveRes.renamedSetsCount} past sets")
                    if (saveRes.updatedRoutinesCount > 0) add("updated ${saveRes.updatedRoutinesCount} routine(s)")
                    if (applyToPastSets) add("recalculated ${saveRes.updatedSetsVolumeCount} past sets")
                }
                _exerciseStatusBanner.value = when {
                    existingId == null -> "Added \"${saved.title}\" (${equipment.displayLabel})"
                    details.isNotEmpty() -> "Updated \"${saved.title}\" (${details.joinToString(", ")})"
                    else -> "Updated \"${saved.title}\""
                }
            }.onFailure { err ->
                _exerciseStatusBanner.value = err.message ?: "Failed to save exercise."
            }
        }
    }

    fun mergeExercises(sourceId: String, targetId: String) {
        viewModelScope.launch {
            exerciseLibraryRepo.mergeExercises(sourceId, targetId).onSuccess { merged ->
                _selectedExerciseId.value = merged.targetTemplate.id
                // Keep Dashboard Main Lifts pointing at the surviving target template if source was tracked
                val curLifts = _dashboardPreferences.value.trackedMainLifts
                val remapped = curLifts.map { lift ->
                    if (lift.templateId == sourceId || lift.exerciseTitle.equals(merged.sourceTitle, ignoreCase = true)) {
                        lift.copy(
                            templateId = merged.targetTemplate.id,
                            exerciseTitle = merged.targetTemplate.title,
                            displayLabel = if (lift.displayLabel.equals(
                                    DashboardLayoutPreferences.suggestShortLabel(merged.sourceTitle),
                                    ignoreCase = true
                                )
                            ) {
                                DashboardLayoutPreferences.suggestShortLabel(merged.targetTemplate.title)
                            } else {
                                lift.displayLabel
                            }
                        )
                    } else {
                        lift
                    }
                }
                if (remapped != curLifts) {
                    persistDashboardPreferences { it.copy(trackedMainLifts = remapped) }
                }
                val detailParts = buildList {
                    add("${merged.migratedSetsCount} sets migrated")
                    if (merged.updatedRoutinesCount > 0) add("${merged.updatedRoutinesCount} routine(s) updated")
                }
                _exerciseStatusBanner.value =
                    "Merged \"${merged.sourceTitle}\" into \"${merged.targetTemplate.title}\" (${detailParts.joinToString(", ")})."
            }.onFailure { err ->
                _exerciseStatusBanner.value = err.message ?: "Failed to merge exercises."
            }
        }
    }

    fun cleanLegacyTonalTitles() {
        viewModelScope.launch {
            exerciseLibraryRepo.cleanLegacyTonalTitles().onSuccess { cleaned ->
                _exerciseStatusBanner.value = if (cleaned.renamedExercisesCount == 0) {
                    "All Tonal exercise titles are already clean."
                } else {
                    "Cleaned ${cleaned.renamedExercisesCount} Tonal title(s) (${cleaned.updatedSetsCount} past sets, ${cleaned.updatedRoutinesCount} routine(s) updated)."
                }
            }.onFailure { err ->
                _exerciseStatusBanner.value = err.message ?: "Failed to clean Tonal titles."
            }
        }
    }

    fun recalculateExerciseHistory(templateId: String) {
        viewModelScope.launch {
            exerciseLibraryRepo.recalculatePastSetsForExercise(templateId).onSuccess { count ->
                _exerciseStatusBanner.value = "Recalculated $count past sets with current volume rule."
            }.onFailure { err ->
                _exerciseStatusBanner.value = err.message ?: "Failed to recalculate history."
            }
        }
    }

    fun cloneExerciseToEquipment(
        sourceId: String,
        newEquipment: ExerciseEquipment,
        newTonalAttachment: TonalAttachment?,
        newVariantTag: String?,
        newTitle: String?,
        onCloned: (String) -> Unit
    ) {
        viewModelScope.launch {
            val res = exerciseLibraryRepo.cloneExerciseForEquipment(
                sourceId = sourceId,
                newEquipment = newEquipment,
                newTonalAttachment = newTonalAttachment,
                newVariantTag = newVariantTag,
                newLoadBasis = null,
                newTitle = newTitle
            )
            res.onSuccess { cloned ->
                _selectedExerciseId.value = cloned.id
                _exerciseStatusBanner.value = "Created \"${cloned.title}\" (${newEquipment.displayLabel})"
                onCloned(cloned.id)
            }.onFailure { err ->
                _exerciseStatusBanner.value = err.message ?: "Failed to clone exercise."
            }
        }
    }

    fun setExerciseArchived(id: String, archived: Boolean) {
        viewModelScope.launch {
            exerciseLibraryRepo.setArchived(id, archived).onSuccess {
                _exerciseStatusBanner.value = if (archived) "Exercise archived." else "Exercise restored."
            }
        }
    }

    fun logLocalBodyweight(weightLb: Double, dateIso: String) {
        viewModelScope.launch {
            exerciseLibraryRepo.logBodyweight(weightLb, dateIso).onSuccess { saved ->
                _syncBanner.value = "Logged bodyweight ${"%.1f".format(saved.weightLb)} lb for ${saved.date}"
            }.onFailure { err ->
                _syncBanner.value = err.message ?: "Could not save bodyweight."
            }
        }
    }

    fun deleteLocalBodyweight(dateIso: String) {
        viewModelScope.launch {
            exerciseLibraryRepo.deleteBodyweight(dateIso).onSuccess {
                _syncBanner.value = "Removed bodyweight entry for $dateIso"
            }
        }
    }

    // --- Live Active Workout Runner & Workout History Editing ---

    fun isHealthConnectAutoShareEnabled(): Boolean = credentials.healthConnectAutoShareBleWorkouts

    fun startWorkoutFromRoutine(routine: RoutineEntity, onStarted: () -> Unit) {
        viewModelScope.launch {
            _workoutError.value = null
            if (activeWorkoutController.state.value.isActive) {
                onStarted()
                return@launch
            }
            val started = activeWorkoutController.startFromRoutine(routine)
            if (started) onStarted()
        }
    }

    fun startBlankWorkout(title: String = "Quick Workout", onStarted: () -> Unit) {
        viewModelScope.launch {
            _workoutError.value = null
            if (activeWorkoutController.state.value.isActive) {
                onStarted()
                return@launch
            }
            val started = activeWorkoutController.startBlankWorkout(title)
            if (started) onStarted()
        }
    }

    fun editCompletedWorkout(workoutId: String, onStarted: () -> Unit) {
        viewModelScope.launch {
            _workoutError.value = null
            if (activeWorkoutController.state.value.isActive) {
                _syncBanner.value = "Finish or discard your active workout before editing another workout."
                return@launch
            }
            val started = activeWorkoutController.startEditingCompletedWorkout(workoutId)
            if (started) onStarted()
            else _syncBanner.value = "Could not load workout for editing."
        }
    }

    fun deleteCompletedWorkout(
        workoutId: String,
        deleteLinkedHr: Boolean = false,
        linkedHrSessionId: String? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteWorkoutAndSets(
                workoutId = workoutId,
                deleteLinkedHr = deleteLinkedHr,
                linkedHrSessionId = linkedHrSessionId
            )
            _syncBanner.value = if (deleteLinkedHr) {
                "Deleted workout and linked BLE HR recording."
            } else {
                "Deleted workout."
            }
        }
    }

    fun dispatchWorkoutCommand(command: WorkoutCommand) {
        _workoutError.value = null
        activeWorkoutController.dispatch(command)
    }

    fun toggleWorkoutHrRecording() {
        activeWorkoutController.toggleWorkoutHrRecording()
    }

    fun addExerciseToActiveWorkout(template: ExerciseTemplateEntity) {
        activeWorkoutController.addExerciseByTemplate(template)
    }

    fun swapExerciseInActiveWorkout(exerciseIndex: Int, template: ExerciseTemplateEntity) {
        activeWorkoutController.swapExerciseByTemplate(exerciseIndex, template)
    }

    fun finishActiveWorkout(
        title: String,
        notes: String,
        updateSourceRoutine: Boolean,
        shareToHealthConnect: Boolean,
        onFinished: (wasEditingCompleted: Boolean) -> Unit
    ) {
        val wasEditing = activeWorkoutController.state.value.isEditingCompleted
        viewModelScope.launch {
            _workoutError.value = null
            val res = activeWorkoutController.finishWorkout(
                finalTitle = title,
                finalNotes = notes,
                updateSourceRoutine = updateSourceRoutine
            )
            res.onSuccess { summary ->
                if (wasEditing) {
                    activeWorkoutController.clearCompletedSummary()
                    _syncBanner.value = "Updated \"${summary.workoutRow.title}\"."
                } else {
                    _syncBanner.value = "Saved \"${summary.workoutRow.title}\" (${summary.workoutRow.workingSets} sets · ${Formatters.commaLong(summary.workoutRow.volumeLb)} lb)"
                    if (shareToHealthConnect) {
                        shareWorkoutToHealthConnect(summary.workoutRow)
                    }
                }
                onFinished(wasEditing)
            }.onFailure { err ->
                _workoutError.value = err.message ?: "Could not finish workout."
            }
        }
    }

    fun discardActiveWorkout(onDiscarded: () -> Unit) {
        viewModelScope.launch {
            _workoutError.value = null
            activeWorkoutController.discardWorkout()
            onDiscarded()
        }
    }

    fun clearCompletedWorkoutSummary() {
        activeWorkoutController.clearCompletedSummary()
    }

    // --- Hands-Free Voice Set Logging (Phase 5 / Issue #4) ---

    fun onVoiceMicTapped() {
        voiceController.onMicButtonTapped()
    }

    fun setVoiceTriggerMode(mode: VoiceTriggerMode) {
        voiceController.setTriggerMode(mode)
    }

    fun setVoiceReadbackEnabled(enabled: Boolean) {
        voiceController.setReadbackEnabled(enabled)
    }

    fun setVoiceGeminiFallbackEnabled(enabled: Boolean) {
        voiceController.setGeminiFallbackEnabled(enabled)
    }

    fun setVoiceRequireWakeWordInContinuous(enabled: Boolean) {
        voiceController.setRequireWakeWordInContinuous(enabled)
    }

    fun undoLastVoiceAction() {
        voiceController.undoLastVoiceAction()
    }

    fun clearVoiceFeedback() {
        voiceController.clearFeedbackBanner()
    }

    fun onVoicePermissionGranted(triggerAction: Boolean = false) {
        // Re-sync BT media session if Bluetooth Earbud mode is selected
        voiceController.setTriggerMode(voiceController.state.value.triggerMode)
        if (triggerAction) {
            voiceController.onMicButtonTapped()
        }
    }

    fun clearLocalCache() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearAllTrainingCache()
            credentials.lastSyncEpochMs = 0L
            credentials.lastStravaSyncEpochSec = 0L
            credentials.healthConnectLastSyncMs = 0L
            credentials.lastSyncSummary = ""
            healthConnectRepo.refreshStatus()
            _settingsState.update {
                it.copy(
                    lastSyncEpochMs = 0L,
                    lastSyncSummary = "",
                    statusBanner = "Cloud & Health Connect cache cleared (local workouts, routines, exercises, bodyweights, BLE HR & Air-Bike rides preserved). Tap Sync Now to re-download."
                )
            }
        }
    }

    private data class BaseTrainingInputs(
        val workouts: List<WorkoutEntity>,
        val sets: List<com.traininghub.app.data.local.WorkoutSetEntity>,
        val bodyweights: List<com.traininghub.app.data.local.BodyMeasurementEntity>,
        val rides: List<com.traininghub.app.data.local.StravaRideEntity>,
        val streams: List<com.traininghub.app.data.local.StravaRideStreamEntity>,
        val liftHr: List<com.traininghub.app.data.local.StravaLiftHrEntity>
    )

    private data class HealthConnectInputs(
        val daily: List<HealthConnectDailyEntity>,
        val exercises: List<HealthConnectExerciseEntity>,
        val exports: List<HealthConnectExportEntity>
    )

    private data class LocalCounts(
        val hrSessions: Int,
        val localRides: Int,
        val hcDays: Int,
        val hcExercises: Int,
        val coachThreads: Int
    )

    private data class SettingsCountsSnapshot(
        val workouts: Int,
        val rides: Int,
        val streams: Int,
        val templates: Int,
        val hrSessions: Int,
        val localRides: Int,
        val hcDays: Int,
        val hcExercises: Int,
        val coachThreads: Int,
        val bikes: List<com.traininghub.app.data.local.StravaBikeEntity>
    )

    class Factory(
        private val dao: TrainingDao,
        private val credentials: SecureCredentialStore,
        private val syncRepo: TrainingSyncRepository,
        private val coachRepo: GeminiCoachRepository,
        private val reportingEngine: ReportingEngine,
        private val exerciseLibraryRepo: ExerciseLibraryRepository,
        private val routineRepo: RoutineRepository,
        private val stravaAuth: StravaAuthManager,
        private val bleManager: BleConnectionManager,
        private val hrRecorder: HrRecordingController,
        private val bleBikeClient: BleBikeClient,
        private val airBikeRecorder: AirBikeRecordingController,
        private val activeWorkoutController: ActiveWorkoutController,
        private val voiceController: VoiceSessionController,
        private val healthConnectRepo: HealthConnectRepository,
        private val backupRepo: BackupRepository,
        private val hevyImportRepo: HevyImportRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                dao = dao,
                credentials = credentials,
                syncRepo = syncRepo,
                coachRepo = coachRepo,
                reportingEngine = reportingEngine,
                exerciseLibraryRepo = exerciseLibraryRepo,
                routineRepo = routineRepo,
                stravaAuth = stravaAuth,
                bleManager = bleManager,
                hrRecorder = hrRecorder,
                bleBikeClient = bleBikeClient,
                airBikeRecorder = airBikeRecorder,
                activeWorkoutController = activeWorkoutController,
                voiceController = voiceController,
                healthConnectRepo = healthConnectRepo,
                backupRepo = backupRepo,
                hevyImportRepo = hevyImportRepo
            ) as T
        }
    }
}
