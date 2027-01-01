package com.traininghub.app

import android.app.Application
import com.traininghub.app.data.backup.BackupRepository
import com.traininghub.app.data.ble.AirBikeRecordingController
import com.traininghub.app.data.ble.BleBikeClient
import com.traininghub.app.data.ble.BleConnectionManager
import com.traininghub.app.data.ble.HrRecordingController
import com.traininghub.app.data.healthconnect.HealthConnectRepository
import com.traininghub.app.data.importdata.HevyImportRepository
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.local.TrainingHubDatabase
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.strava.StravaAuthManager
import com.traininghub.app.data.reporting.ReportingEngine
import com.traininghub.app.data.repository.ExerciseLibraryRepository
import com.traininghub.app.data.repository.GeminiCoachRepository
import com.traininghub.app.data.repository.RoutineRepository
import com.traininghub.app.data.repository.TrainingSyncRepository
import com.traininghub.app.data.voice.VoiceGeminiFallbackParser
import com.traininghub.app.data.voice.VoiceSessionController
import com.traininghub.app.data.workout.ActiveWorkoutController

class TrainingHubApp : Application() {
    lateinit var database: TrainingHubDatabase
        private set
    lateinit var credentials: SecureCredentialStore
        private set
    lateinit var stravaAuth: StravaAuthManager
        private set
    lateinit var syncRepository: TrainingSyncRepository
        private set
    lateinit var reportingEngine: ReportingEngine
        private set
    lateinit var coachRepository: GeminiCoachRepository
        private set
    lateinit var exerciseLibraryRepository: ExerciseLibraryRepository
        private set
    lateinit var routineRepository: RoutineRepository
        private set
    lateinit var bleConnectionManager: BleConnectionManager
        private set
    lateinit var hrRecordingController: HrRecordingController
        private set
    lateinit var bleBikeClient: BleBikeClient
        private set
    lateinit var airBikeRecordingController: AirBikeRecordingController
        private set
    lateinit var activeWorkoutController: ActiveWorkoutController
        private set
    lateinit var voiceSessionController: VoiceSessionController
        private set
    lateinit var healthConnectRepository: HealthConnectRepository
        private set
    lateinit var backupRepository: BackupRepository
        private set
    lateinit var hevyImportRepository: HevyImportRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = TrainingHubDatabase.build(this)
        credentials = SecureCredentialStore(this)

        val hevyApi = NetworkModule.createHevyApi()
        val stravaApi = NetworkModule.createStravaApi()
        val geminiApi = NetworkModule.createGeminiApi()

        stravaAuth = StravaAuthManager(stravaApi, credentials)
        syncRepository = TrainingSyncRepository(
            dao = database.trainingDao(),
            credentials = credentials,
            hevyApi = hevyApi,
            stravaApi = stravaApi,
            stravaAuth = stravaAuth
        )
        reportingEngine = ReportingEngine(
            dao = database.trainingDao(),
            credentials = credentials
        )
        coachRepository = GeminiCoachRepository(
            dao = database.trainingDao(),
            credentials = credentials,
            geminiApi = geminiApi,
            reportSessionFactory = reportingEngine
        )
        exerciseLibraryRepository = ExerciseLibraryRepository(
            context = this,
            dao = database.trainingDao(),
            credentials = credentials
        )
        routineRepository = RoutineRepository(
            dao = database.trainingDao()
        )
        bleConnectionManager = BleConnectionManager(
            context = this,
            credentials = credentials
        )
        hrRecordingController = HrRecordingController(
            context = this,
            dao = database.trainingDao(),
            bleManager = bleConnectionManager
        ).also { it.recoverDanglingSessions() }
        bleBikeClient = BleBikeClient(context = this)
        airBikeRecordingController = AirBikeRecordingController(
            context = this,
            dao = database.trainingDao(),
            credentials = credentials,
            bikeClient = bleBikeClient,
            hrManager = bleConnectionManager
        ).also { it.recoverDanglingRides() }
        activeWorkoutController = ActiveWorkoutController(
            context = this,
            dao = database.trainingDao(),
            credentials = credentials,
            hrRecorder = hrRecordingController,
            airBikeRecorder = airBikeRecordingController,
            routineRepository = routineRepository
        ).also { it.recoverInProgressWorkout() }
        val voiceGeminiParser = VoiceGeminiFallbackParser(
            geminiApi = geminiApi,
            credentials = credentials
        )
        voiceSessionController = VoiceSessionController(
            context = this,
            credentials = credentials,
            activeWorkoutController = activeWorkoutController,
            geminiFallbackParser = voiceGeminiParser
        )
        healthConnectRepository = HealthConnectRepository(
            context = this,
            dao = database.trainingDao(),
            credentials = credentials
        )
        backupRepository = BackupRepository(
            context = this,
            database = database,
            credentials = credentials
        )
        hevyImportRepository = HevyImportRepository(
            context = this,
            dao = database.trainingDao()
        )
    }
}
