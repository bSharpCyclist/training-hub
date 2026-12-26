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
import kotlinx.coroutines.launch

/**
 * Android Foreground Service (`connectedDevice`) that keeps BLE heart rate streaming alive
 * reliably while the user switches to Hevy or locks the phone screen, displaying live BPM
 * and a one-tap Stop & Save action in an ongoing notification.
 *
 * Designed to be reused directly for Issue #5 (REP Strive Airbike FTMS) live sessions.
 */
class BleRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var lastNotificationUpdateMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as TrainingHubApp
        val controller = app.hrRecordingController

        when (intent?.action) {
            ACTION_STOP -> {
                controller.stopRecordingAndSave()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                ensureNotificationChannel()
                val initial = buildNotification(controller.recordingState.value)
                startForegroundCompat(initial)
                startObservingState(controller)
                return START_STICKY
            }
        }
    }

    private fun startObservingState(controller: HrRecordingController) {
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            controller.recordingState.collect { state ->
                if (!state.isRecording) {
                    stopForegroundCompat()
                    stopSelf()
                    return@collect
                }
                val now = System.currentTimeMillis()
                if (now - lastNotificationUpdateMs >= 900L) {
                    lastNotificationUpdateMs = now
                    nm.notify(NOTIFICATION_ID, buildNotification(state))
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
            // Fallback for older devices or restricted FGS transitions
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
                    "Live Heart Rate Recording",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows live heart rate from your Garmin BLE strap while recording workouts."
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(state: HrRecordingState): Notification {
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

        val deviceLabel = state.deviceName.ifBlank { "Garmin HRM" }
        val title = when {
            state.liveBpm != null -> "${state.liveBpm} bpm · $deviceLabel"
            state.connectionState is BleConnectionState.Reconnecting ->
                "Reconnecting · $deviceLabel"
            state.connectionState is BleConnectionState.Connecting ->
                "Connecting · $deviceLabel"
            else -> "Recording HR · $deviceLabel"
        }

        val elapsed = Formatters.mmss(state.elapsedSec)
        val details = buildString {
            append(elapsed)
            if (state.avgBpm != null) {
                append(" · Avg ${state.avgBpm} · Max ${state.maxBpm ?: state.avgBpm} bpm")
            } else {
                append(" · Waiting for HR signal...")
            }
            state.batteryPercent?.let { append(" · $it%") }
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_hr_notification)
            .setContentTitle(title)
            .setContentText(details)
            .setContentIntent(contentPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Stop & Save",
                stopPi
            )
            .build()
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
    }
}
