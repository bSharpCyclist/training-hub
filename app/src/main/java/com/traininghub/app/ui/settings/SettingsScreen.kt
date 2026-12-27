package com.traininghub.app.ui.settings

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.ble.BleBikeStatusSnapshot
import com.traininghub.app.data.ble.BleConnectionState
import com.traininghub.app.data.ble.BleHrStatusSnapshot
import com.traininghub.app.data.ble.BlePermissionsHelper
import com.traininghub.app.data.ble.FtmsIndoorBikeParser
import com.traininghub.app.data.healthconnect.HealthConnectAvailability
import com.traininghub.app.data.healthconnect.HealthConnectRepository
import com.traininghub.app.data.healthconnect.HealthConnectStatus
import com.traininghub.app.data.local.StravaBikeEntity
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.dashboard.SectionCard
import com.traininghub.app.ui.theme.ChartPalette

data class SettingsUiState(
    val hevyApiKey: String = "",
    val stravaClientId: String = "",
    val stravaClientSecret: String = "",
    val isStravaConnected: Boolean = false,
    val stravaAthleteName: String = "",
    val selectedBikeGearId: String = "",
    val selectedBikeGearName: String = TrainingConfig.DEFAULT_AIRBIKE_GEAR_NAME,
    val bikes: List<StravaBikeEntity> = emptyList(),
    val geminiApiKey: String = "",
    val geminiModel: String = TrainingConfig.DEFAULT_GEMINI_MODEL,
    val availableModels: List<String> = TrainingConfig.FALLBACK_GEMINI_MODELS,
    val athleteNotes: String = TrainingConfig.DEFAULT_ATHLETE_NOTES,
    val savedHrDeviceAddress: String = "",
    val savedHrDeviceName: String = "",
    val savedHrBatteryPercent: Int = -1,
    val autoConnectHrStrap: Boolean = true,
    val userMaxHrBpm: Int = TrainingConfig.DEFAULT_MAX_HR_BPM,
    val savedBikeDeviceAddress: String = "",
    val savedBikeDeviceName: String = "",
    val autoConnectBike: Boolean = true,
    val lastSyncEpochMs: Long = 0L,
    val lastSyncSummary: String = "",
    val cachedWorkoutCount: Int = 0,
    val cachedRideCount: Int = 0,
    val cachedStreamCount: Int = 0,
    val cachedTemplateCount: Int = 0,
    val cachedHrSessionCount: Int = 0,
    val cachedLocalRideCount: Int = 0,
    val cachedHealthConnectDays: Int = 0,
    val cachedHealthConnectExercises: Int = 0,
    val statusBanner: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    bleHrStatus: BleHrStatusSnapshot,
    isHrRecording: Boolean,
    isSyncing: Boolean,
    bleBikeStatus: BleBikeStatusSnapshot = BleBikeStatusSnapshot(),
    isAirBikeRecording: Boolean = false,
    healthConnectStatus: HealthConnectStatus = HealthConnectStatus(),
    isSyncingHealthConnect: Boolean = false,
    onSaveHevyKey: (String) -> Unit,
    onTestHevy: (String) -> Unit,
    onSaveStravaCredentials: (clientId: String, clientSecret: String) -> Unit,
    onConnectStrava: (clientId: String, clientSecret: String) -> Unit,
    onDisconnectStrava: () -> Unit,
    onSelectBike: (gearId: String, gearName: String) -> Unit,
    onSaveGeminiSettings: (apiKey: String, model: String, athleteNotes: String) -> Unit,
    onRefreshGeminiModels: (String) -> Unit,
    onStartBleScan: (filterHeartRateOnly: Boolean) -> Unit,
    onStopBleScan: () -> Unit,
    onSelectBleDevice: (address: String, name: String) -> Unit,
    onConnectSavedHr: () -> Unit,
    onDisconnectHr: () -> Unit,
    onToggleAutoConnectHr: (Boolean) -> Unit,
    onForgetHrDevice: () -> Unit,
    onSaveMaxHr: (Int) -> Unit,
    onStartBikeScan: (filterFtmsOnly: Boolean) -> Unit = {},
    onStopBikeScan: () -> Unit = {},
    onSelectBikeDevice: (address: String, name: String) -> Unit = { _, _ -> },
    onConnectSavedBike: () -> Unit = {},
    onDisconnectBike: () -> Unit = {},
    onToggleAutoConnectBike: (Boolean) -> Unit = {},
    onForgetBikeDevice: () -> Unit = {},
    onBlePermissionDenied: (String) -> Unit,
    onHealthConnectPermissionsResult: (Set<String>) -> Unit = {},
    onSyncHealthConnect: () -> Unit = {},
    onToggleHealthConnectAutoShare: (Boolean) -> Unit = {},
    onOpenHealthConnectSettings: () -> Unit = {},
    onSyncNow: (forceFull: Boolean) -> Unit,
    onClearCache: () -> Unit
) {
    val context: Context = LocalContext.current

    var hevyKey by remember(state.hevyApiKey) { mutableStateOf(state.hevyApiKey) }
    var showHevyKey by remember { mutableStateOf(false) }

    var stravaId by remember(state.stravaClientId) { mutableStateOf(state.stravaClientId) }
    var stravaSecret by remember(state.stravaClientSecret) { mutableStateOf(state.stravaClientSecret) }
    var showStravaSecret by remember { mutableStateOf(false) }
    var bikeMenuOpen by remember { mutableStateOf(false) }

    var geminiKey by remember(state.geminiApiKey) { mutableStateOf(state.geminiApiKey) }
    var showGeminiKey by remember { mutableStateOf(false) }
    var geminiModel by remember(state.geminiModel) { mutableStateOf(state.geminiModel) }
    var modelMenuOpen by remember { mutableStateOf(false) }
    var athleteNotes by remember(state.athleteNotes) { mutableStateOf(state.athleteNotes) }

    var maxHrInput by remember(state.userMaxHrBpm) { mutableStateOf(state.userMaxHrBpm.toString()) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var showBikePicker by remember { mutableStateOf(false) }
    var pendingBleAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        val action = pendingBleAction
        pendingBleAction = null
        if (allGranted) {
            action?.invoke()
        } else {
            onBlePermissionDenied("Bluetooth permission is required to scan and connect to your Garmin HR strap.")
        }
    }

    val healthConnectPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        onHealthConnectPermissionsResult(granted)
    }

    fun runWithBlePermission(action: () -> Unit) {
        if (BlePermissionsHelper.hasAllBlePermissions(context)) {
            action()
        } else {
            pendingBleAction = action
            blePermissionLauncher.launch(BlePermissionsHelper.requiredScanAndConnectPermissions())
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        com.traininghub.app.ui.components.TrainingHubTopBar(
            title = "Settings & Connections",
            subtitle = "Credentials stay encrypted locally in Android Keystore"
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!state.statusBanner.isNullOrBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.statusBanner,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // 1. Hevy Pro API
            item {
                SectionCard {
                    Text("1. Hevy Pro API", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Get your key at hevy.com/settings?developer (or Hevy app → Settings → Developer). One key covers workouts, bodyweight, routines, and custom exercises.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = hevyKey,
                        onValueChange = { hevyKey = it },
                        label = { Text("Hevy Pro API Key") },
                        singleLine = true,
                        visualTransformation = if (showHevyKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showHevyKey = !showHevyKey }) {
                                Icon(
                                    if (showHevyKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSaveHevyKey(hevyKey) }) {
                            Text("Save Key")
                        }
                        OutlinedButton(onClick = { onTestHevy(hevyKey) }) {
                            Text("Test Connection")
                        }
                    }
                }
            }

            // 2. Strava API (Personal App)
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("2. Strava Personal API", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (state.isStravaConnected) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = "Connected",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Create a free personal app at strava.com/settings/api and set Authorization Callback Domain to: ${TrainingConfig.STRAVA_CALLBACK_DOMAIN}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.isStravaConnected) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Connected${state.stravaAthleteName.takeIf { it.isNotBlank() }?.let { " as $it" }.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = stravaId,
                        onValueChange = { stravaId = it },
                        label = { Text("Strava Client ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = stravaSecret,
                        onValueChange = { stravaSecret = it },
                        label = { Text("Strava Client Secret") },
                        singleLine = true,
                        visualTransformation = if (showStravaSecret) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showStravaSecret = !showStravaSecret }) {
                                Icon(
                                    if (showStravaSecret) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSaveStravaCredentials(stravaId, stravaSecret)
                                onConnectStrava(stravaId, stravaSecret)
                            },
                            enabled = stravaId.isNotBlank() && stravaSecret.isNotBlank()
                        ) {
                            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.isStravaConnected) "Reconnect Strava" else "Connect Strava")
                        }
                        if (state.isStravaConnected) {
                            OutlinedButton(onClick = onDisconnectStrava) {
                                Text("Disconnect")
                            }
                        }
                    }

                    if (state.bikes.isNotEmpty() || state.selectedBikeGearId.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(10.dp))
                        Text("Air-Bike Gear Filter", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        Box {
                            OutlinedButton(onClick = { bikeMenuOpen = true }) {
                                Text(
                                    if (state.selectedBikeGearId.isBlank()) "All indoor rides with cadence"
                                    else "${state.selectedBikeGearName} (${state.selectedBikeGearId})"
                                )
                            }
                            DropdownMenu(
                                expanded = bikeMenuOpen,
                                onDismissRequest = { bikeMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("All rides with cadence (no gear filter)") },
                                    onClick = {
                                        onSelectBike("", "All rides")
                                        bikeMenuOpen = false
                                    }
                                )
                                state.bikes.forEach { b ->
                                    DropdownMenuItem(
                                        text = { Text("${b.name} (${b.id})") },
                                        onClick = {
                                            onSelectBike(b.id, b.name)
                                            bikeMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Gemini Coach
            item {
                SectionCard {
                    Text("3. Gemini AI Coach", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Use your Gemini API key from Google AI Studio. Models can be refreshed live so the app stays current.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = geminiKey,
                        onValueChange = { geminiKey = it },
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                Icon(
                                    if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            OutlinedTextField(
                                value = geminiModel,
                                onValueChange = { geminiModel = it },
                                label = { Text("Gemini Model ID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            DropdownMenu(
                                expanded = modelMenuOpen,
                                onDismissRequest = { modelMenuOpen = false }
                            ) {
                                state.availableModels.forEach { m ->
                                    DropdownMenuItem(
                                        text = { Text(m) },
                                        onClick = {
                                            geminiModel = m
                                            modelMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                        TextButton(onClick = { modelMenuOpen = true }) {
                            Text("Pick")
                        }
                        IconButton(onClick = { onRefreshGeminiModels(geminiKey) }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Fetch live Gemini models")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = athleteNotes,
                        onValueChange = { athleteNotes = it },
                        label = { Text("Athlete & Equipment Notes (sent to Gemini)") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { onSaveGeminiSettings(geminiKey, geminiModel, athleteNotes) }) {
                        Text("Save Gemini Settings")
                    }
                }
            }

            // 4. Bluetooth Heart Rate Strap (BLE 0x180D)
            item {
                val hasSavedStrap = state.savedHrDeviceAddress.isNotBlank()
                val isConnected = bleHrStatus.connectionState is BleConnectionState.Connected
                val isBusyConnecting = bleHrStatus.connectionState is BleConnectionState.Connecting ||
                    bleHrStatus.connectionState is BleConnectionState.Reconnecting
                val batteryPct = bleHrStatus.batteryPercent
                    ?: state.savedHrBatteryPercent.takeIf { it in 0..100 }

                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isConnected) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
                            contentDescription = null,
                            tint = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "4. Garmin / BLE Heart Rate Strap",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (isConnected) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = "Connected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Pair any standard BLE heart rate strap (Garmin HRM-Dual, HRM-Pro, HRM-Pro Plus, HRM 200/600) broadcasting GATT 0x180D. Works concurrently alongside Hevy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (hasSavedStrap) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = state.savedHrDeviceName.ifBlank { "Garmin HRM" },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${state.savedHrDeviceAddress} · ${bleHrStatus.connectionState.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (bleHrStatus.liveBpm != null) {
                                        Surface(
                                            color = ChartPalette.SeriesRose.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Favorite,
                                                    contentDescription = null,
                                                    tint = ChartPalette.SeriesRose,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = "${bleHrStatus.liveBpm} bpm",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = ChartPalette.SeriesRose
                                                )
                                            }
                                        }
                                    }
                                }

                                if (batteryPct != null || bleHrStatus.sensorContactDetected != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (batteryPct != null) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.Default.BatteryFull,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(Modifier.width(3.dp))
                                                Text(
                                                    text = "Battery $batteryPct%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        bleHrStatus.sensorContactDetected?.let { contact ->
                                            Text(
                                                text = if (contact) "Strap contact: good" else "Strap contact: not detected",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (contact) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!bleHrStatus.lastError.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = bleHrStatus.lastError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hasSavedStrap) {
                            if (isConnected || isBusyConnecting) {
                                OutlinedButton(
                                    onClick = onDisconnectHr,
                                    enabled = !isHrRecording
                                ) {
                                    Text(if (isHrRecording) "Recording..." else "Disconnect")
                                }
                            } else {
                                Button(
                                    onClick = { runWithBlePermission { onConnectSavedHr() } }
                                ) {
                                    Text("Connect")
                                }
                            }
                        }

                        if (bleHrStatus.isScanning) {
                            OutlinedButton(onClick = onStopBleScan) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Stop Scan")
                            }
                        } else {
                            if (hasSavedStrap) {
                                OutlinedButton(
                                    onClick = {
                                        showDevicePicker = true
                                        runWithBlePermission { onStartBleScan(true) }
                                    },
                                    enabled = !isHrRecording
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.BluetoothSearching, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Change Strap")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        showDevicePicker = true
                                        runWithBlePermission { onStartBleScan(true) }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scan for HR Straps")
                                }
                            }
                        }
                    }

                    if (hasSavedStrap) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-connect when app opens",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Passively connects when your strap wakes up; disconnects on app close unless recording.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = state.autoConnectHrStrap,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        runWithBlePermission { onToggleAutoConnectHr(true) }
                                    } else {
                                        onToggleAutoConnectHr(false)
                                    }
                                }
                            )
                        }
                    }

                    if (hasSavedStrap && !isHrRecording) {
                        TextButton(onClick = onForgetHrDevice) {
                            Text("Forget Saved Strap", color = MaterialTheme.colorScheme.error)
                        }
                    }

                    if (showDevicePicker || bleHrStatus.isScanning || bleHrStatus.scannedDevices.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (bleHrStatus.isScanning) "Scanning nearby HR straps (0x180D)..." else "Discovered BLE Straps",
                                style = MaterialTheme.typography.labelMedium
                            )
                            TextButton(
                                onClick = {
                                    runWithBlePermission { onStartBleScan(false) }
                                }
                            ) {
                                Text("Show all BLE")
                            }
                        }

                        if (bleHrStatus.scannedDevices.isEmpty()) {
                            Text(
                                text = if (bleHrStatus.isScanning) {
                                    "Put on or wet your Garmin HRM electrodes so it wakes up and advertises BLE."
                                } else {
                                    "No HR straps found yet. Wake your strap and tap Scan, or tap 'Show all BLE'."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                bleHrStatus.scannedDevices.forEach { dev ->
                                    val isCurrent = dev.address == state.savedHrDeviceAddress
                                    Surface(
                                        color = if (isCurrent) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                showDevicePicker = false
                                                onStopBleScan()
                                                runWithBlePermission {
                                                    onSelectBleDevice(dev.address, dev.name)
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .background(
                                                        if (dev.hasHeartRateService) ChartPalette.SeriesRose else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        CircleShape
                                                    )
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = dev.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    text = "${dev.address} · ${dev.rssi} dBm",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = if (isCurrent) "Saved" else "Pair",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Heart Rate Zones (Max HR)",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = maxHrInput,
                            onValueChange = { maxHrInput = it.filter { ch -> ch.isDigit() }.take(3) },
                            label = { Text("Max HR (bpm)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val parsed = maxHrInput.toIntOrNull()
                                if (parsed != null) {
                                    onSaveMaxHr(parsed)
                                }
                            }
                        ) {
                            Text("Save")
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Used to calculate 5-zone lifting breakdown (Z1 <60%, Z2 60–70%, Z3 70–80%, Z4 80–90%, Z5 ≥90%).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 5. REP Strive Air Bike (BLE FTMS 0x1826)
            item {
                val hasSavedBike = state.savedBikeDeviceAddress.isNotBlank()
                val bikeConnected = bleBikeStatus.connectionState is BleConnectionState.Connected
                val bikeBusyConnecting = bleBikeStatus.connectionState is BleConnectionState.Connecting ||
                    bleBikeStatus.connectionState is BleConnectionState.Reconnecting
                val live = bleBikeStatus.liveData

                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.DirectionsBike,
                            contentDescription = null,
                            tint = if (bikeConnected) ChartPalette.SeriesEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "5. REP Strive Air Bike (FTMS)",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (bikeConnected) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = "Connected",
                                tint = ChartPalette.SeriesEmerald,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Pair your REP Strive Air Bike over Bluetooth FTMS (0x1826 / 0x2AD2) to record live Watts, RPM, VPR resistance level, distance, and calories alongside your Garmin BLE HR strap.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (hasSavedBike) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = state.savedBikeDeviceName.ifBlank { TrainingConfig.DEFAULT_AIRBIKE_GEAR_NAME },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${state.savedBikeDeviceAddress} · ${bleBikeStatus.connectionState.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (live != null) {
                                        Surface(
                                            color = ChartPalette.SeriesOrange.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Text(
                                                text = "${live.instantPowerWatts ?: 0} W · ${live.instantCadenceRpm?.toInt() ?: 0} rpm",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = ChartPalette.SeriesOrange,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                // Live FTMS Diagnostics (verifies exact VPR resistance scaling & flags on hardware!)
                                if (bikeConnected) {
                                    Spacer(Modifier.height(8.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "FTMS Diagnostics (${bleBikeStatus.packetCount} packets)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (bleBikeStatus.resistanceRange != null) {
                                        val rg = bleBikeStatus.resistanceRange
                                        Text(
                                            text = "0x2AD6 Range: ${FtmsIndoorBikeParser.formatResistanceValue(rg.minLevel)}–${FtmsIndoorBikeParser.formatResistanceValue(rg.maxLevel)} (step ${rg.increment}; raw ${rg.rawMin}..${rg.rawMax} inc ${rg.rawIncrement})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (live != null) {
                                        val vprLine = if (live.resistanceLevel != null) {
                                            "VPR: ${FtmsIndoorBikeParser.formatResistanceValue(live.resistanceLevel)} (raw=${live.resistanceLevelRaw})"
                                        } else {
                                            "VPR: not in flags"
                                        }
                                        val hrLine = live.heartRateBpm?.let { " · Bike HR $it bpm" }.orEmpty()
                                        val spdLine = live.instantSpeedKmh?.let { " · ${"%.1f".format(it)} km/h" }.orEmpty()
                                        val distLine = live.totalDistanceMeters?.let { " · ${it}m" }.orEmpty()
                                        val calLine = live.totalEnergyKcal?.let { " · ${it} kcal" }.orEmpty()
                                        Text(
                                            text = "$vprLine$hrLine$spdLine$distLine$calLine",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Flags: ${FtmsIndoorBikeParser.formatFlagsDiagnostic(live.flags)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Raw: ${live.rawHex}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Text(
                                            text = "Connected — pedal once or move the VPR lever to view live FTMS flags & raw resistance.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!bleBikeStatus.lastError.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = bleBikeStatus.lastError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hasSavedBike) {
                            if (bikeConnected || bikeBusyConnecting) {
                                OutlinedButton(
                                    onClick = onDisconnectBike,
                                    enabled = !isAirBikeRecording
                                ) {
                                    Text(if (isAirBikeRecording) "Riding..." else "Disconnect")
                                }
                            } else {
                                Button(
                                    onClick = { runWithBlePermission { onConnectSavedBike() } }
                                ) {
                                    Text("Connect")
                                }
                            }
                        }

                        if (bleBikeStatus.isScanning) {
                            OutlinedButton(onClick = onStopBikeScan) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Stop Scan")
                            }
                        } else {
                            if (hasSavedBike) {
                                OutlinedButton(
                                    onClick = {
                                        showBikePicker = true
                                        runWithBlePermission { onStartBikeScan(true) }
                                    },
                                    enabled = !isAirBikeRecording
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.BluetoothSearching, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Change Bike")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        showBikePicker = true
                                        runWithBlePermission { onStartBikeScan(true) }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scan for Air Bike")
                                }
                            }
                        }
                    }

                    if (hasSavedBike) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-connect when app opens",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Passively connects when your Strive console wakes up; disconnects on app close unless riding.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = state.autoConnectBike,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        runWithBlePermission { onToggleAutoConnectBike(true) }
                                    } else {
                                        onToggleAutoConnectBike(false)
                                    }
                                }
                            )
                        }
                    }

                    if (hasSavedBike && !isAirBikeRecording) {
                        TextButton(onClick = onForgetBikeDevice) {
                            Text("Forget Saved Bike", color = MaterialTheme.colorScheme.error)
                        }
                    }

                    if (showBikePicker || bleBikeStatus.isScanning || bleBikeStatus.scannedDevices.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (bleBikeStatus.isScanning) "Scanning FTMS bikes (0x1826)..." else "Discovered Bikes",
                                style = MaterialTheme.typography.labelMedium
                            )
                            TextButton(
                                onClick = { runWithBlePermission { onStartBikeScan(false) } }
                            ) {
                                Text("Show all BLE")
                            }
                        }

                        if (bleBikeStatus.scannedDevices.isEmpty()) {
                            Text(
                                text = if (bleBikeStatus.isScanning) {
                                    "Pedal your REP Strive Air Bike briefly to wake the console so it advertises BLE FTMS."
                                } else {
                                    "No FTMS bikes found yet. Wake the console and tap Scan, or tap 'Show all BLE'."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                bleBikeStatus.scannedDevices.forEach { dev ->
                                    val isCurrent = dev.address == state.savedBikeDeviceAddress
                                    Surface(
                                        color = if (isCurrent) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                showBikePicker = false
                                                onStopBikeScan()
                                                runWithBlePermission {
                                                    onSelectBikeDevice(dev.address, dev.name)
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .background(
                                                        if (dev.hasFtmsService) ChartPalette.SeriesEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        CircleShape
                                                    )
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = dev.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    text = "${dev.address} · ${dev.rssi} dBm${if (dev.hasFtmsService) " · FTMS" else ""}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = if (isCurrent) "Saved" else "Pair",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Google Health / Android Health Connect
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.HealthAndSafety,
                            contentDescription = null,
                            tint = if (healthConnectStatus.isConnected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "6. Google Health / Health Connect",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (healthConnectStatus.isConnected) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = "Connected",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Pull sleep, resting HR, overnight HRV, steps, body composition, and activities from Google Health (Fitbit), and share Training Hub workouts + 1 Hz Garmin HR curves back.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))

                    when (healthConnectStatus.availability) {
                        HealthConnectAvailability.UNSUPPORTED -> {
                            Text(
                                text = "Android Health Connect is not supported on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        HealthConnectAvailability.UPDATE_OR_INSTALL_REQUIRED -> {
                            Text(
                                text = "Health Connect needs to be installed or updated from Google Play to connect Google Health.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = onOpenHealthConnectSettings) {
                                Text("Install / Update Health Connect")
                            }
                        }
                        HealthConnectAvailability.AVAILABLE -> {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = if (healthConnectStatus.isConnected) {
                                            "Connected · Read ${healthConnectStatus.readPermissionsGrantedCount}/${healthConnectStatus.readPermissionsTotalCount} · Write ${healthConnectStatus.writePermissionsGrantedCount}/${healthConnectStatus.writePermissionsTotalCount}"
                                        } else {
                                            "Available on this device · Not yet connected"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (healthConnectStatus.isConnected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (healthConnectStatus.isConnected) {
                                        Spacer(Modifier.height(3.dp))
                                        val historyText = if (healthConnectStatus.historyReadGranted) {
                                            "Full history (>30d) enabled"
                                        } else {
                                            "Standard 30-day read window"
                                        }
                                        Text(
                                            text = "Last sync: ${Formatters.syncTimestamp(healthConnectStatus.lastSyncEpochMs)} · $historyText",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Cached: ${state.cachedHealthConnectDays} recovery days · ${state.cachedHealthConnectExercises} external activities",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        healthConnectPermissionLauncher.launch(HealthConnectRepository.CORE_PERMISSIONS)
                                    }
                                ) {
                                    Text(if (healthConnectStatus.isConnected) "Permissions" else "Connect Health Connect")
                                }
                                if (healthConnectStatus.canReadAny) {
                                    OutlinedButton(
                                        onClick = onSyncHealthConnect,
                                        enabled = !isSyncingHealthConnect && !isSyncing
                                    ) {
                                        if (isSyncingHealthConnect) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Syncing...")
                                        } else {
                                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Sync Now")
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (healthConnectStatus.historyReadSupported && !healthConnectStatus.historyReadGranted && healthConnectStatus.canReadAny) {
                                    OutlinedButton(
                                        onClick = {
                                            healthConnectPermissionLauncher.launch(setOf(HealthConnectRepository.PERM_READ_HISTORY))
                                        }
                                    ) {
                                        Text("Enable >30d History")
                                    }
                                }
                                TextButton(onClick = onOpenHealthConnectSettings) {
                                    Text("Open Health Connect Settings")
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto-share standalone BLE HR recordings",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Keep off while Hevy also syncs workouts to avoid duplicates. You can always share any workout or ride with one tap on the Dashboard.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = healthConnectStatus.autoShareBleWorkouts,
                                    onCheckedChange = onToggleHealthConnectAutoShare
                                )
                            }

                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Tip: In Google Health → Profile/Settings → Connections → Health Connect, make sure both Read and Write are enabled so recovery metrics flow in and shared workouts appear in Google Health.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 7. Sync & Local Cache
            item {
                SectionCard {
                    Text("7. Local Sync & Cache", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Last sync: ${Formatters.syncTimestamp(state.lastSyncEpochMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.lastSyncSummary.isNotBlank()) {
                        Text(
                            text = state.lastSyncSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Cached locally: ${state.cachedWorkoutCount} workouts · ${state.cachedRideCount} Strava rides (${state.cachedStreamCount} streams) · ${state.cachedLocalRideCount} BLE rides · ${state.cachedTemplateCount} exercises · ${state.cachedHrSessionCount} BLE HR recordings · ${state.cachedHealthConnectDays} HC days",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSyncNow(false) }, enabled = !isSyncing) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isSyncing) "Syncing..." else "Sync Now")
                        }
                        OutlinedButton(onClick = { onSyncNow(true) }, enabled = !isSyncing) {
                            Text("Full Resync")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onClearCache, enabled = !isSyncing) {
                        Icon(
                            Icons.Default.DeleteForever,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Cached Cloud Data (keeps BLE HR & Rides)", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
