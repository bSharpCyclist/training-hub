package com.traininghub.app.ui.airbike

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.ble.AirBikeIntervalConfig
import com.traininghub.app.data.ble.AirBikeRecordingState
import com.traininghub.app.data.ble.AirBikeRideMode
import com.traininghub.app.data.ble.AirBikeSparkPoint
import com.traininghub.app.data.ble.BleBikeStatusSnapshot
import com.traininghub.app.data.ble.BleConnectionState
import com.traininghub.app.data.ble.BleHrStatusSnapshot
import com.traininghub.app.data.ble.BlePermissionsHelper
import com.traininghub.app.data.ble.FtmsIndoorBikeParser
import com.traininghub.app.data.ble.IntervalPhase
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.dashboard.SectionCard
import com.traininghub.app.ui.theme.ChartPalette

/**
 * Wahoo-style full-screen Live Air-Bike Workout & Interval Computer for the REP Strive Air Bike.
 *
 * - Keeps the screen awake while open so it can sit in the Strive's phone mount.
 * - Pre-ride: configure Free Ride or Intervals (N × Sprint / Easy + Warm-up / Cool-down + Audio Cues)
 *   and inspect live REP Strive FTMS + Garmin BLE HR strap connection status.
 * - Live ride: giant glanceable RPM (emerald ≥80 / gold ≥85), Watts, HR + Zone, VPR Resistance
 *   (auto-read from FTMS including fractional precision, with manual 1–8 tap fallback),
 *   color-coded interval countdown banner, Skip / +1 Interval / Pause / Finish controls, and
 *   a live 90-second power/cadence sparkline.
 */
@Composable
fun AirBikeRideScreen(
    recordingState: AirBikeRecordingState,
    bikeStatus: BleBikeStatusSnapshot,
    hrStatus: BleHrStatusSnapshot,
    savedBikeName: String,
    hasSavedBike: Boolean,
    savedHrName: String,
    hasSavedHr: Boolean,
    userMaxHrBpm: Int,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onConnectBike: () -> Unit,
    onConnectHr: () -> Unit,
    onUpdateConfig: (AirBikeIntervalConfig) -> Unit,
    onSetManualVpr: (Int?) -> Unit,
    onStartRide: () -> Unit,
    onTogglePause: () -> Unit,
    onSkipPhase: () -> Unit,
    onAddInterval: () -> Unit,
    onToggleAudioCues: () -> Unit,
    onFinishRide: (customTitle: String?, discard: Boolean) -> Unit,
    onBlePermissionDenied: (String) -> Unit
) {
    val context = LocalContext.current

    // Keep screen awake while using the live ride computer
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val action = pendingAction
        pendingAction = null
        if (BlePermissionsHelper.hasAllBlePermissions(context)) {
            action?.invoke()
        } else {
            onBlePermissionDenied("Bluetooth permission is required to connect to your REP Strive Air Bike and Garmin HR strap.")
        }
    }

    fun runWithBlePermission(action: () -> Unit) {
        if (BlePermissionsHelper.hasAllBlePermissions(context)) {
            action()
        } else {
            pendingAction = action
            blePermissionLauncher.launch(BlePermissionsHelper.requiredRecordingPermissions())
        }
    }

    var showFinishDialog by remember { mutableStateOf(false) }
    var showVprPicker by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TrainingHubTopBar(
            title = if (recordingState.isRecording) "Air-Bike Live Ride" else "REP Strive Air Bike",
            subtitle = if (recordingState.isRecording) {
                "${recordingState.config.summaryLabel()} · ${Formatters.mmss(recordingState.elapsedSec)}"
            } else {
                savedBikeName.ifBlank { "Pair bike in Settings to stream FTMS" }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                if (recordingState.isRecording && recordingState.config.mode == AirBikeRideMode.INTERVALS) {
                    IconButton(onClick = onToggleAudioCues) {
                        Icon(
                            imageVector = if (recordingState.config.audioCuesEnabled) {
                                Icons.AutoMirrored.Filled.VolumeUp
                            } else {
                                Icons.AutoMirrored.Filled.VolumeOff
                            },
                            contentDescription = "Toggle audio cues"
                        )
                    }
                } else if (!recordingState.isRecording) {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Bike Settings")
                    }
                }
            }
        )

        if (recordingState.isRecording) {
            ActiveAirBikeRideContent(
                state = recordingState,
                userMaxHrBpm = userMaxHrBpm,
                onTogglePause = onTogglePause,
                onSkipPhase = onSkipPhase,
                onAddInterval = onAddInterval,
                onOpenVprPicker = { showVprPicker = true },
                onRequestFinish = { showFinishDialog = true }
            )
        } else {
            AirBikeSetupContent(
                config = recordingState.config,
                bikeStatus = bikeStatus,
                hrStatus = hrStatus,
                savedBikeName = savedBikeName,
                hasSavedBike = hasSavedBike,
                savedHrName = savedHrName,
                hasSavedHr = hasSavedHr,
                manualVprLevel = recordingState.manualVprLevel,
                onUpdateConfig = onUpdateConfig,
                onSetManualVpr = onSetManualVpr,
                onConnectBike = { runWithBlePermission { onConnectBike() } },
                onConnectHr = { runWithBlePermission { onConnectHr() } },
                onOpenSettings = onOpenSettings,
                onStartRide = { runWithBlePermission { onStartRide() } }
            )
        }
    }

    if (showFinishDialog) {
        val defaultTitle = when (recordingState.config.mode) {
            AirBikeRideMode.INTERVALS -> "Air-Bike ${recordingState.config.summaryLabel()}"
            AirBikeRideMode.FREE_RIDE -> "Air-Bike Ride"
        }
        var rideTitle by remember(showFinishDialog) { mutableStateOf(defaultTitle) }

        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            title = { Text("Finish Air-Bike Ride?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val vprStr = recordingState.liveResistanceLevel?.let {
                        " · VPR ${FtmsIndoorBikeParser.formatResistanceValue(it)}"
                    }.orEmpty()
                    Text(
                        text = "${Formatters.mmss(recordingState.elapsedSec)} · Avg ${recordingState.avgWatts} W · Peak ${recordingState.maxWatts} W$vprStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = rideTitle,
                        onValueChange = { rideTitle = it },
                        label = { Text("Ride title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFinishDialog = false
                        onFinishRide(rideTitle, false)
                    }
                ) {
                    Text("Save Ride")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showFinishDialog = false
                            onFinishRide(null, true)
                        }
                    ) {
                        Text("Discard", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { showFinishDialog = false }) {
                        Text("Keep Riding")
                    }
                }
            }
        )
    }

    if (showVprPicker) {
        AlertDialog(
            onDismissRequest = { showVprPicker = false },
            title = { Text("Manual VPR Resistance (1–8)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (recordingState.isResistanceFromBike) {
                            "Your REP Strive console is reporting VPR automatically over FTMS."
                        } else {
                            "Select your current VPR lever level (1–8) to log with this ride."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..4).forEach { lvl ->
                            FilterChip(
                                selected = recordingState.manualVprLevel == lvl,
                                onClick = {
                                    onSetManualVpr(lvl)
                                    showVprPicker = false
                                },
                                label = { Text("$lvl") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (5..8).forEach { lvl ->
                            FilterChip(
                                selected = recordingState.manualVprLevel == lvl,
                                onClick = {
                                    onSetManualVpr(lvl)
                                    showVprPicker = false
                                },
                                label = { Text("$lvl") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVprPicker = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun AirBikeSetupContent(
    config: AirBikeIntervalConfig,
    bikeStatus: BleBikeStatusSnapshot,
    hrStatus: BleHrStatusSnapshot,
    savedBikeName: String,
    hasSavedBike: Boolean,
    savedHrName: String,
    hasSavedHr: Boolean,
    manualVprLevel: Int?,
    onUpdateConfig: (AirBikeIntervalConfig) -> Unit,
    onSetManualVpr: (Int?) -> Unit,
    onConnectBike: () -> Unit,
    onConnectHr: () -> Unit,
    onOpenSettings: () -> Unit,
    onStartRide: () -> Unit
) {
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 16.dp,
            end = 16.dp,
            bottom = 16.dp + navBarBottom
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Sensor Connection Card (Bike FTMS + Garmin BLE HR)
        item {
            SectionCard {
                Text("Sensors", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))

                // Bike row
                val bikeConnected = bikeStatus.connectionState is BleConnectionState.Connected
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.DirectionsBike,
                        contentDescription = null,
                        tint = if (bikeConnected) ChartPalette.SeriesEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasSavedBike) savedBikeName.ifBlank { "REP Strive Airbike" } else "No Air Bike paired",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val bikeSub = when {
                            !hasSavedBike -> "Pair your REP Strive in Settings → 5. Air Bike"
                            bikeConnected -> {
                                val d = bikeStatus.liveData
                                val vpr = d?.resistanceLevel?.let { " · VPR ${FtmsIndoorBikeParser.formatResistanceValue(it)}" }.orEmpty()
                                "Connected · ${d?.instantPowerWatts ?: 0} W · ${d?.instantCadenceRpm?.toInt() ?: 0} rpm$vpr"
                            }
                            else -> "${bikeStatus.connectionState.label} · Pedal briefly to wake console"
                        }
                        Text(
                            text = bikeSub,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!hasSavedBike) {
                        TextButton(onClick = onOpenSettings) { Text("Pair") }
                    } else if (!bikeConnected) {
                        OutlinedButton(onClick = onConnectBike) { Text("Connect") }
                    } else {
                        Text(
                            text = "Live",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ChartPalette.SeriesEmerald
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(10.dp))

                // Garmin HR row
                val hrConnected = hrStatus.connectionState is BleConnectionState.Connected
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = null,
                        tint = if (hrConnected) ChartPalette.SeriesRose else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasSavedHr) savedHrName.ifBlank { "Garmin HRM" } else "HR Strap (optional)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val hrSub = when {
                            hrConnected -> "${hrStatus.liveBpm ?: "—"} bpm live (Direct BLE · priority over bike HR)"
                            hasSavedHr -> "${hrStatus.connectionState.label} · Auto-falls back to bike FTMS HR if disconnected"
                            else -> "Will use bike FTMS HR if broadcast, or pair Garmin HRM in Settings"
                        }
                        Text(
                            text = hrSub,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (hasSavedHr && !hrConnected) {
                        OutlinedButton(onClick = onConnectHr) { Text("Connect") }
                    } else if (hrConnected) {
                        Text(
                            text = "${hrStatus.liveBpm ?: "—"} bpm",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ChartPalette.SeriesRose
                        )
                    }
                }
            }
        }

        // 2. Workout Mode & Configurable Interval Builder
        item {
            SectionCard {
                Text("Workout Setup", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = config.mode == AirBikeRideMode.INTERVALS,
                        onClick = { onUpdateConfig(config.copy(mode = AirBikeRideMode.INTERVALS)) },
                        label = { Text("Intervals") }
                    )
                    FilterChip(
                        selected = config.mode == AirBikeRideMode.FREE_RIDE,
                        onClick = { onUpdateConfig(config.copy(mode = AirBikeRideMode.FREE_RIDE)) },
                        label = { Text("Free Ride") }
                    )
                }

                if (config.mode == AirBikeRideMode.INTERVALS) {
                    Spacer(Modifier.height(10.dp))
                    IntervalStepperRow(
                        label = "Intervals",
                        valueText = "${config.intervalsCount}",
                        onDecrement = { onUpdateConfig(config.copy(intervalsCount = config.intervalsCount - 1)) },
                        onIncrement = { onUpdateConfig(config.copy(intervalsCount = config.intervalsCount + 1)) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(6, 8, 10, 12).forEach { preset ->
                            FilterChip(
                                selected = config.intervalsCount == preset,
                                onClick = { onUpdateConfig(config.copy(intervalsCount = preset)) },
                                label = { Text("$preset") }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    IntervalStepperRow(
                        label = "Sprint (hard)",
                        valueText = "${config.sprintSec}s",
                        onDecrement = { onUpdateConfig(config.copy(sprintSec = config.sprintSec - 5)) },
                        onIncrement = { onUpdateConfig(config.copy(sprintSec = config.sprintSec + 5)) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 20, 30, 40).forEach { preset ->
                            FilterChip(
                                selected = config.sprintSec == preset,
                                onClick = { onUpdateConfig(config.copy(sprintSec = preset)) },
                                label = { Text("${preset}s") }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    IntervalStepperRow(
                        label = "Easy (rest)",
                        valueText = "${config.easySec}s",
                        onDecrement = { onUpdateConfig(config.copy(easySec = config.easySec - 5)) },
                        onIncrement = { onUpdateConfig(config.copy(easySec = config.easySec + 5)) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(30, 40, 60, 90).forEach { preset ->
                            FilterChip(
                                selected = config.easySec == preset,
                                onClick = { onUpdateConfig(config.copy(easySec = preset)) },
                                label = { Text("${preset}s") }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    IntervalStepperRow(
                        label = "Warm-up",
                        valueText = if (config.warmupSec == 0) "Off" else Formatters.mmss(config.warmupSec),
                        onDecrement = { onUpdateConfig(config.copy(warmupSec = (config.warmupSec - 30).coerceAtLeast(0))) },
                        onIncrement = { onUpdateConfig(config.copy(warmupSec = config.warmupSec + 30)) }
                    )
                    IntervalStepperRow(
                        label = "Cool-down",
                        valueText = if (config.cooldownSec == 0) "Off" else Formatters.mmss(config.cooldownSec),
                        onDecrement = { onUpdateConfig(config.copy(cooldownSec = (config.cooldownSec - 30).coerceAtLeast(0))) },
                        onIncrement = { onUpdateConfig(config.copy(cooldownSec = config.cooldownSec + 30)) }
                    )

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("3-2-1 Audio Countdown Beeps", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Total planned time: ${Formatters.mmss(config.totalPlannedSec)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.audioCuesEnabled,
                            onCheckedChange = { onUpdateConfig(config.copy(audioCuesEnabled = it)) }
                        )
                    }
                } else {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Records continuous 1 Hz watts, RPM, VPR resistance, distance, calories, and heart rate with no interval countdown.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "VPR Resistance Note (auto-read from bike; optional manual tag)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (1..8).forEach { lvl ->
                        val selected = manualVprLevel == lvl
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onSetManualVpr(if (selected) null else lvl) }
                        ) {
                            Text(
                                text = "$lvl",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3. Big Start Ride CTA
        item {
            Button(
                onClick = onStartRide,
                enabled = hasSavedBike,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (hasSavedBike) "Start Air-Bike Ride" else "Pair REP Strive in Settings First",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun IntervalStepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDecrement) {
            Icon(Icons.Default.Remove, contentDescription = "Decrease $label")
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(56.dp),
            textAlign = TextAlign.Center
        )
        IconButton(onClick = onIncrement) {
            Icon(Icons.Default.Add, contentDescription = "Increase $label")
        }
    }
}

@Composable
private fun ActiveAirBikeRideContent(
    state: AirBikeRecordingState,
    userMaxHrBpm: Int,
    onTogglePause: () -> Unit,
    onSkipPhase: () -> Unit,
    onAddInterval: () -> Unit,
    onOpenVprPicker: () -> Unit,
    onRequestFinish: () -> Unit
) {
    val prog = state.intervalProgress
    val phaseColor = when (prog.phase) {
        IntervalPhase.SPRINT -> ChartPalette.SeriesOrange
        IntervalPhase.EASY -> ChartPalette.SeriesBlue
        IntervalPhase.WARMUP -> ChartPalette.SeriesTeal
        IntervalPhase.COOLDOWN -> ChartPalette.SeriesEmerald
        IntervalPhase.COMPLETED -> ChartPalette.SeriesEmerald
        IntervalPhase.FREE_RIDE -> MaterialTheme.colorScheme.primary
    }

    val rpmColor = when {
        state.liveCadenceRpm >= TrainingConfig.AIRBIKE_LEVEL_UP_RPM -> ChartPalette.SeriesGold
        state.liveCadenceRpm >= TrainingConfig.AIRBIKE_TARGET_RPM -> ChartPalette.SeriesEmerald
        else -> MaterialTheme.colorScheme.onSurface
    }

    val liveHrZone = state.liveHrBpm?.let { TrainingAnalyticsEngine.hrZoneForBpm(it, userMaxHrBpm) }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Interval Phase & Countdown Banner (Wahoo-style high-visibility header)
            if (state.config.mode == AirBikeRideMode.INTERVALS) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = phaseColor.copy(alpha = 0.14f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(phaseColor, CircleShape)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (state.isPaused) "${prog.phaseTitle} · PAUSED" else prog.phaseTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = phaseColor,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (prog.phase == IntervalPhase.COMPLETED) "DONE" else Formatters.mmss(prog.phaseRemainingSec),
                                fontSize = 34.sp,
                                lineHeight = 36.sp,
                                fontWeight = FontWeight.Black,
                                color = phaseColor
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { prog.phaseProgress },
                            color = phaseColor,
                            trackColor = phaseColor.copy(alpha = 0.2f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val cueHint = when (prog.phase) {
                                IntervalPhase.SPRINT -> "Target ${TrainingConfig.AIRBIKE_TARGET_RPM}+ rpm (${TrainingConfig.AIRBIKE_LEVEL_UP_RPM} to level up)"
                                IntervalPhase.EASY -> "Spin easy 50–55 rpm · Recover"
                                IntervalPhase.WARMUP -> "Build rhythm before Sprint 1"
                                IntervalPhase.COOLDOWN -> "Easy spin to bring HR down"
                                else -> "Intervals complete — tap Finish to save"
                            }
                            Text(
                                text = cueHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = onAddInterval,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text("+1 Int", style = MaterialTheme.typography.labelMedium)
                                }
                                if (prog.phase != IntervalPhase.COMPLETED) {
                                    TextButton(
                                        onClick = onSkipPhase,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text("Skip", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Hero Metrics Row: RPM + WATTS (Wahoo large glanceable tiles)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.08f),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HeroMetricTile(
                    label = "CADENCE (RPM)",
                    value = "${state.liveCadenceRpm}",
                    sub = when {
                        state.liveCadenceRpm >= TrainingConfig.AIRBIKE_LEVEL_UP_RPM -> "LEVEL UP PACE (≥85)"
                        state.liveCadenceRpm >= TrainingConfig.AIRBIKE_TARGET_RPM -> "ON TARGET (≥80)"
                        else -> "Target ${TrainingConfig.AIRBIKE_TARGET_RPM} rpm"
                    },
                    valueColor = rpmColor,
                    modifier = Modifier.weight(1f)
                )
                HeroMetricTile(
                    label = "POWER (WATTS)",
                    value = "${state.liveWatts}",
                    sub = "Avg ${state.avgWatts} W · Peak ${state.maxWatts} W",
                    valueColor = ChartPalette.SeriesOrange,
                    modifier = Modifier.weight(1f)
                )
            }

            // 3. Secondary Metrics Row: HEART RATE + VPR RESISTANCE
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.96f),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val hrSrcLabel = when (state.activeHrSource) {
                    "BLE_STRAP" -> "Garmin BLE"
                    "BIKE_FTMS" -> "Bike FTMS"
                    else -> "Waiting..."
                }
                val hrZoneText = liveHrZone?.let { "Z$it ${TrainingAnalyticsEngine.hrZoneLabel(it)}" } ?: hrSrcLabel
                HeroMetricTile(
                    label = "HEART RATE ($hrSrcLabel)",
                    value = state.liveHrBpm?.toString() ?: "—",
                    sub = "$hrZoneText · Avg ${state.avgHrBpm ?: "—"}/${state.maxHrBpm ?: "—"}",
                    valueColor = ChartPalette.SeriesRose,
                    modifier = Modifier.weight(1f)
                )

                val vprDisplay = FtmsIndoorBikeParser.formatResistanceValue(state.liveResistanceLevel)
                val vprSub = when {
                    state.isResistanceFromBike -> {
                        val rawNote = state.liveResistanceRaw?.let { " (raw $it)" }.orEmpty()
                        "Live FTMS$rawNote"
                    }
                    state.manualVprLevel != null -> "Manual · Tap to change"
                    else -> "Tap to log level (1–8)"
                }
                HeroMetricTile(
                    label = "VPR LEVEL",
                    value = vprDisplay,
                    sub = vprSub,
                    valueColor = MaterialTheme.colorScheme.primary,
                    onClick = onOpenVprPicker,
                    modifier = Modifier.weight(1f)
                )
            }

            // 4. Compact Totals Row: Elapsed · Distance · Calories · Bike Link
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    CompactStatCol("ELAPSED", Formatters.mmss(state.elapsedSec))
                    val miles = state.distanceMeters / 1609.344
                    CompactStatCol("DISTANCE", "${"%.2f".format(miles)} mi")
                    CompactStatCol("CALORIES", "${state.caloriesKcal} kcal")
                    CompactStatCol(
                        "BIKE",
                        if (state.bikeConnectionState is BleConnectionState.Connected) "FTMS OK" else state.bikeConnectionState.label
                    )
                }
            }

            // 5. Live 90-second Power/RPM Sparkline
            LivePowerSparkline(
                points = state.recentSparkline,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            )
        }

        // 6. Dedicated Navigation-Bar-Safe Control Dock: tall 56dp Pause/Resume + Finish & Save
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.isPaused) {
                        Button(
                            onClick = onTogglePause,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ChartPalette.SeriesEmerald,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Resume",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onTogglePause,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Pause",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Button(
                        onClick = onRequestFinish,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChartPalette.SeriesRose,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.15f)
                            .height(56.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Finish & Save",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricTile(
    label: String,
    value: String,
    sub: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxSize()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = 46.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.Black,
                color = valueColor,
                maxLines = 1
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CompactStatCol(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun LivePowerSparkline(
    points: List<AirBikeSparkPoint>,
    modifier: Modifier = Modifier
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val wattsColor = ChartPalette.SeriesOrange
    val rpmColor = ChartPalette.SeriesBlue

    Surface(
        color = surfaceColor,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        if (points.size < 2) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Live 90s power (orange) & cadence (blue) trace",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                val maxW = maxOf(300f, points.maxOf { it.watts }.toFloat() * 1.1f)
                val maxRpm = maxOf(100f, points.maxOf { it.cadenceRpm }.toFloat() * 1.1f)
                val w = size.width
                val h = size.height

                // Midline guide
                drawLine(
                    color = gridColor,
                    start = Offset(0f, h * 0.5f),
                    end = Offset(w, h * 0.5f),
                    strokeWidth = 1.5f
                )

                val wattsPath = Path()
                val rpmPath = Path()
                val denom = (points.size - 1).coerceAtLeast(1).toFloat()

                points.forEachIndexed { idx, pt ->
                    val x = (idx / denom) * w
                    val yW = h - (pt.watts.coerceAtLeast(0) / maxW) * h
                    val yR = h - (pt.cadenceRpm.coerceAtLeast(0) / maxRpm) * h
                    if (idx == 0) {
                        wattsPath.moveTo(x, yW)
                        rpmPath.moveTo(x, yR)
                    } else {
                        wattsPath.lineTo(x, yW)
                        rpmPath.lineTo(x, yR)
                    }
                }

                drawPath(
                    path = rpmPath,
                    color = rpmColor.copy(alpha = 0.7f),
                    style = Stroke(width = 3f, cap = StrokeCap.Round)
                )
                drawPath(
                    path = wattsPath,
                    color = wattsColor,
                    style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                )
            }
        }
    }
}
