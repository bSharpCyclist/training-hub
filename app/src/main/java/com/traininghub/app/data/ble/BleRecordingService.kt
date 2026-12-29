package com.traininghub.app.data.ble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.traininghub.app.MainActivity
import com.traininghub.app.R
import com.traininghub.app.TrainingHubApp
import com.traininghub.app.ui.components.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Android Foreground Service (`connectedDevice`) that keeps BLE streaming alive reliably
 * for both lifting HR recordings (Garmin HRM) and live REP Strive Air-Bike FTMS sessions,
 * displaying live metrics and a one-tap Stop & Save action in an ongoing notification.
 */
class BleRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var lastNotificationUpdateMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as TrainingHubApp
        val hrController = app.hrRecordingController
        val bikeController = app.airBikeRecordingController
        val workoutController = app.activeWorkoutController

        when (intent?.action) {
            ACTION_STOP -> {
                if (bikeController.state.value.isRecording) {
                    bikeController.stopAndSave()
                }
                if (hrController.recordingState.value.isRecording) {
                    hrController.stopRecordingAndSave()
                }
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                ensureNotificationChannel()
                val initial = buildNotification(
                    hrState = hrController.recordingState.value,
                    bikeState = bikeController.state.value,
                    workoutState = workoutController.state.value
                )
                startForegroundCompat(initial)
                startObservingState(hrController, bikeController, workoutController)
                return START_STICKY
            }
        }
    }

    private fun startObservingState(
        hrController: HrRecordingController,
        bikeController: AirBikeRecordingController,
        workoutController: com.traininghub.app.data.workout.ActiveWorkoutController
    ) {
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            combine(
                hrController.recordingState,
                bikeController.state,
                workoutController.state
            ) { hr, bike, wk ->
                Triple(hr, bike, wk)
            }.collect { (hrState, bikeState, wkState) ->
                val activeLiveWorkout = wkState.isActive && !wkState.isEditingCompleted
                if (!hrState.isRecording && !bikeState.isRecording && !activeLiveWorkout) {
                    stopForegroundCompat()
                    stopSelf()
                    return@collect
                }
                val now = System.currentTimeMillis()
                if (now - lastNotificationUpdateMs >= 900L) {
                    lastNotificationUpdateMs = now
                    nm.notify(NOTIFICATION_ID, buildNotification(hrState, bikeState, wkState))
                }
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        }.onFailure {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Live BLE Workout Recording",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows live workout, rest timer, heart rate, and air-bike metrics."
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(
        hrState: HrRecordingState,
        bikeState: AirBikeRecordingState,
        workoutState: com.traininghub.app.data.workout.ActiveWorkoutState
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, BleRecordingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val details: String
        val activeLiveWorkout = workoutState.isActive && !workoutState.isEditingCompleted

        if (bikeState.isRecording) {
            val phaseLabel = bikeState.intervalProgress.phaseTitle
            title = "${bikeState.liveWatts} W · ${bikeState.liveCadenceRpm} rpm · $phaseLabel"
            details = buildString {
                append(Formatters.mmss(bikeState.elapsedSec))
                bikeState.liveHrBpm?.let { append(" · $it bpm") }
                bikeState.liveResistanceLevel?.let {
                    append(" · VPR ${FtmsIndoorBikeParser.formatResistanceValue(it)}")
                }
                if (bikeState.isPaused) append(" · PAUSED")
            }
        } else if (activeLiveWorkout) {
            title = buildString {
                append(workoutState.title.ifBlank { "Active Workout" })
                if (workoutState.restTimer.isRunning) {
                    append(" · Rest ${Formatters.mmss(workoutState.restTimer.remainingSec)}")
                }
            }
            details = buildString {
                append(Formatters.mmss(workoutState.elapsedSec))
                append(" · ${workoutState.completedWorkingSets} sets")
                if (workoutState.totalVolumeLb > 0L) {
                    append(" · ${Formatters.commaLong(workoutState.totalVolumeLb)} lb")
                }
                if (hrState.isRecording) {
                    hrState.liveBpm?.let { append(" · $it bpm") }
                }
            }
        } else {
            val deviceLabel = hrState.deviceName.ifBlank { "Garmin HRM" }
            title = when {
                hrState.liveBpm != null -> "${hrState.liveBpm} bpm · $deviceLabel"
                hrState.connectionState is BleConnectionState.Reconnecting ->
                    "Reconnecting · $deviceLabel"
                hrState.connectionState is BleConnectionState.Connecting ->
                    "Connecting · $deviceLabel"
                else -> "Recording HR · $deviceLabel"
            }

            val elapsed = Formatters.mmss(hrState.elapsedSec)
            details = buildString {
                append(elapsed)
                if (hrState.avgBpm != null) {
                    append(" · Avg ${hrState.avgBpm} · Max ${hrState.maxBpm ?: hrState.avgBpm} bpm")
                } else {
                    append(" · Waiting for HR signal...")
                }
                hrState.batteryPercent?.let { append(" · $it%") }
            }
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_hr_notification)
            .setContentTitle(title)
            .setContentText(details)
            .setContentIntent(contentPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (!activeLiveWorkout) {
            builder.addAction(
                android.R.drawable.ic_media_pause,
                "Stop & Save",
                stopPi
            )
        }
        return builder.build()
    }

    override fun onDestroy() {
        observerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "training_hub_ble_hr_recording"
        private const val NOTIFICATION_ID = 6001
        private const val ACTION_START = "com.traininghub.app.ble.ACTION_START_HR_RECORDING"
        private const val ACTION_STOP = "com.traininghub.app.ble.ACTION_STOP_HR_RECORDING"

        fun start(context: Context) {
            val intent = Intent(context, BleRecordingService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BleRecordingService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
        }

        fun stopIfIdle(context: Context) {
            val app = context.applicationContext as? TrainingHubApp ?: return
            val wk = app.activeWorkoutController.state.value
            val liveWorkout = wk.isActive && !wk.isEditingCompleted
            if (!app.hrRecordingController.recordingState.value.isRecording &&
                !app.airBikeRecordingController.state.value.isRecording &&
                !liveWorkout
            ) {
                stop(context)
            }
        }
    }
}
