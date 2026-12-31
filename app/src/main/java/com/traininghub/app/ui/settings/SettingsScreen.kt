package com.traininghub.app.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import com.traininghub.app.BuildConfig
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.backup.BackupPreview
import com.traininghub.app.data.backup.BackupRepository
import com.traininghub.app.data.backup.CURRENT_DB_SCHEMA_VERSION
import com.traininghub.app.data.backup.MIN_BACKUP_PASSPHRASE_LENGTH
import com.traininghub.app.data.backup.RestoreMode
import com.traininghub.app.data.ble.BleBikeStatusSnapshot
import com.traininghub.app.data.ble.BleConnectionState
import com.traininghub.app.data.ble.BleHrStatusSnapshot
import com.traininghub.app.data.ble.BlePermissionsHelper
import com.traininghub.app.data.ble.FtmsIndoorBikeParser
import com.traininghub.app.data.healthconnect.HealthConnectAvailability
import com.traininghub.app.data.healthconnect.HealthConnectRepository
import com.traininghub.app.data.healthconnect.HealthConnectStatus
import com.traininghub.app.data.importdata.CsvWeightUnit
import com.traininghub.app.data.local.StravaBikeEntity
import com.traininghub.app.data.repository.HevyApiImportOptions
import com.traininghub.app.data.voice.VoiceSessionState
import com.traininghub.app.data.voice.VoiceTriggerMode
import com.traininghub.app.ui.BackupUiState
import com.traininghub.app.ui.HevyImportUiState
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.dashboard.SectionCard
import com.traininghub.app.ui.theme.ChartPalette
import com.traininghub.app.ui.theme.LocalAppChromeColors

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
    val lastBackupEpochMs: Long = 0L,
    val lastBackupSummary: String = "",
    val cachedWorkoutCount: Int = 0,
    val cachedRideCount: Int = 0,
    val cachedStreamCount: Int = 0,
    val cachedTemplateCount: Int = 0,
    val cachedHrSessionCount: Int = 0,
    val cachedLocalRideCount: Int = 0,
    val cachedHealthConnectDays: Int = 0,
    val cachedHealthConnectExercises: Int = 0,
    val cachedCoachThreadCount: Int = 0,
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
    backupUiState: BackupUiState = BackupUiState(),
    hevyImportUiState: HevyImportUiState = HevyImportUiState(),
    showTonalPack: Boolean = false,
    voiceState: VoiceSessionState = VoiceSessionState(),
    onToggleTonalPack: (Boolean) -> Unit = {},
    onInspectHevyCsvUri: (Uri) -> Unit = {},
    onChangeHevyCsvWeightUnit: (CsvWeightUnit) -> Unit = {},
    onConfirmHevyCsvImport: () -> Unit = {},
    onDismissHevyCsvPreview: () -> Unit = {},
    onImportFromHevyApi: (apiKey: String, options: HevyApiImportOptions) -> Unit = { _, _ -> },
    onSelectVoiceTriggerMode: (VoiceTriggerMode) -> Unit = {},
    onToggleVoiceReadback: (Boolean) -> Unit = {},
    onToggleVoiceGeminiFallback: (Boolean) -> Unit = {},
    onToggleVoiceWakeWord: (Boolean) -> Unit = {},
    onSaveHevyKey: (String) -> Unit,
    onTestHevy: (String) -> Unit,
    onDisconnectHevy: () -> Unit = {},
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
    onDefaultBackupFileName: () -> String = { "training-hub-backup.json.gz" },
    onExportBackupToUri: (uri: Uri, includeCredentials: Boolean, passphrase: String?) -> Unit = { _, _, _ -> },
    onExportBackupToShare: (includeCredentials: Boolean, passphrase: String?) -> Unit = { _, _ -> },
    onInspectBackupUri: (uri: Uri) -> Unit = {},
    onConfirmRestoreBackup: (mode: RestoreMode, restorePreferences: Boolean, restoreCredentials: Boolean, passphrase: String?) -> Unit = { _, _, _, _ -> },
    onClearRestoreError: () -> Unit = {},
    onDismissRestorePreview: () -> Unit = {},
    onSyncNow: (forceFull: Boolean) -> Unit,
    onClearCache: () -> Unit
) {
    val context: Context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val chrome = LocalAppChromeColors.current

    var hevyKey by remember(state.hevyApiKey) { mutableStateOf(state.hevyApiKey) }
    var showHevyKey by remember { mutableStateOf(false) }
    var hevyImportWorkouts by remember { mutableStateOf(true) }
    var hevyImportRoutines by remember { mutableStateOf(true) }
    var hevyImportExercises by remember { mutableStateOf(true) }
    var hevyOnlyUsedExercises by remember { mutableStateOf(true) }
    var hevyImportMeasurements by remember { mutableStateOf(true) }
    var hevyDisconnectAfterImport by remember { mutableStateOf(true) }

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
    var showLegacyCloudSync by remember { mutableStateOf(false) }
    var showDisconnectHevyConfirm by remember { mutableStateOf(false) }

    // Backup & Restore dialog/SAF state
    var showExportDialog by remember { mutableStateOf(false) }
    var pendingExportIncludeCreds by remember { mutableStateOf(false) }
    var pendingExportPassphrase by remember { mutableStateOf<String?>(null) }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BackupRepository.MIME_GZIP)
    ) { uri ->
        val includeCreds = pendingExportIncludeCreds
        val pass = pendingExportPassphrase
        pendingExportIncludeCreds = false
        pendingExportPassphrase = null
        if (uri != null) {
            onExportBackupToUri(uri, includeCreds, pass)
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onInspectBackupUri(uri)
        }
    }

    val openHevyCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onInspectHevyCsvUri(uri)
        }
    }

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
            subtitle = "Credentials stay encrypted locally in Android Keystore",
            actions = {
                Surface(
                    color = chrome.navIndicator.copy(alpha = 0.75f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(
                        text = formatVersionBadge(BuildConfig.VERSION_NAME, BuildConfig.DEBUG),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = chrome.headerIcon,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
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

            // 1. Bluetooth Heart Rate Strap (BLE 0x180D)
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
                            text = "1. Garmin / BLE Heart Rate Strap",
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
                        text = "Pair any standard BLE heart rate strap (Garmin HRM-Dual, HRM-Pro, HRM-Pro Plus, HRM 200/600) broadcasting GATT 0x180D. Auto-links to live Training Hub workouts for HR + Exercise timeline overlays.",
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
                            text = "2. REP Strive Air Bike (FTMS)",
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
                            text = "3. Google Health / Health Connect",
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
                                        text = "Auto-share workouts & BLE HR to Google Health",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Pre-checks Google Health sharing when finishing a workout and auto-shares standalone BLE HR recordings. You can also share any workout or ride with one tap on the Dashboard.",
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

            // 4. Gemini AI Coach
            item {
                SectionCard {
                    Text("4. Gemini AI Coach", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Use your Gemini API key from Google AI Studio for built-in coaching and routine proposals. Models can be refreshed live so the app stays current.",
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

            // 5. Hands-Free Voice Logging (Phase 5 / Issue #4)
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "5. Hands-Free Voice Logging",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Log sets, weights, reps, RPE, and rest timers hands-free during active workouts using fast offline speech parsing + optional Gemini fallback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    VoiceTriggerMode.entries.forEach { mode ->
                        val selected = voiceState.triggerMode == mode
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectVoiceTriggerMode(mode) }
                                .padding(vertical = 3.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelectVoiceTriggerMode(mode) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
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
                                text = "Spoken TTS confirmation",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Reads back \"Logged 215 by 6\" after each voice command.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = voiceState.readbackEnabled,
                            onCheckedChange = onToggleVoiceReadback
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Gemini Flash fallback",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (state.geminiApiKey.isNotBlank()) {
                                    "Uses Gemini when free-form speech isn't matched by the offline parser."
                                } else {
                                    "Add a Gemini API key above to enable natural-language fallback."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = voiceState.geminiFallbackEnabled && state.geminiApiKey.isNotBlank(),
                            enabled = state.geminiApiKey.isNotBlank(),
                            onCheckedChange = onToggleVoiceGeminiFallback
                        )
                    }
                    if (voiceState.triggerMode == VoiceTriggerMode.CONTINUOUS_HANDS_FREE) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Require wake word in Continuous mode",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Start phrases with \"Log ...\" or \"Hey Hub ...\" to ignore ambient chatter.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = voiceState.requireWakeWordInContinuous,
                                onCheckedChange = onToggleVoiceWakeWord
                            )
                        }
                    }
                }
            }

            // 6. Backup & Restore (Google Drive & Portable Export)
            item {
                val recordingActive = isHrRecording || isAirBikeRecording
                val controlsEnabled = !backupUiState.isBusy && !isSyncing && !recordingActive
                val lastBackupLabel = if (state.lastBackupEpochMs > 0L) {
                    Formatters.syncTimestamp(state.lastBackupEpochMs)
                } else {
                    "Never backed up"
                }

                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "6. Backup & Restore",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Export a compressed snapshot (.json.gz) of all workouts, BLE rides, 1 Hz HR streams, Coach chats, Health Connect history, and settings directly to Google Drive, local storage, or Quick Share to a tablet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Last backup: $lastBackupLabel",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (state.lastBackupSummary.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = state.lastBackupSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "On this device: ${state.cachedWorkoutCount} workouts · ${state.cachedLocalRideCount} BLE rides · ${state.cachedRideCount} Strava rides · ${state.cachedHrSessionCount} HR sessions · ${state.cachedCoachThreadCount} Coach chats · ${state.cachedHealthConnectDays} HC days",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (recordingActive) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Finish or stop your active BLE recording before exporting or restoring a backup.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (backupUiState.isBusy && !backupUiState.busyMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = backupUiState.busyMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { showExportDialog = true },
                            enabled = controlsEnabled
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export Backup")
                        }
                        OutlinedButton(
                            onClick = { openBackupLauncher.launch(arrayOf("*/*")) },
                            enabled = controlsEnabled
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Tip: Pick Google Drive in the file picker to save/open backups across your phone and tablet, or use Quick Share to transfer directly between devices. Backups exclude API keys unless you opt in with a passphrase.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 6b. Exercise Catalog Equipment Pack (Tonal — Optional)
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Tonal Equipment Pack",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (showTonalPack) {
                                    "Enabled — showing 40 Tonal attachment exercises alongside general gym movements."
                                } else {
                                    "Hidden — showing general Barbell, Dumbbell, Cable, Machine & Bodyweight catalog. Any logged Tonal history stays visible."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = showTonalPack,
                            onCheckedChange = onToggleTonalPack
                        )
                    }
                }
            }

            // 7. Import Data & Migration (Hevy CSV, One-Time Hevy Pro API & Optional Strava)
            item {
                val hevyConnected = state.hevyApiKey.isNotBlank()
                val legacyStatusSummary = buildList {
                    if (hevyConnected) add("Hevy key saved")
                    if (state.isStravaConnected) add("Strava connected")
                }.joinToString(" · ").ifBlank { "Standalone mode" }

                SectionCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showLegacyCloudSync = !showLegacyCloudSync }
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "7. Import Data & Migration (Optional)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Hevy CSV (Free/Pro), One-Time Hevy API & Strava · $legacyStatusSummary",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (showLegacyCloudSync) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showLegacyCloudSync) "Collapse import options" else "Expand import options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = showLegacyCloudSync) {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            Text(
                                text = "Training Hub works 100% standalone with unlimited custom exercises. Migrating from Hevy? Import your workout history via CSV (works on Hevy Free!) or run a one-time Hevy Pro API import — everything stays stored locally on your device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(12.dp))

                            // Option 1: Hevy CSV Import (Free & Pro)
                            Text(
                                text = "Import from Hevy CSV (Free & Pro)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "In Hevy: Profile → Settings → Export & Import Data → Export Workouts (or Export Measurements). Pick the saved .csv file below — no Hevy Pro subscription or API key needed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    openHevyCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/*", "*/*"))
                                },
                                enabled = !hevyImportUiState.isBusy && !isSyncing,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (hevyImportUiState.isBusy) {
                                        hevyImportUiState.busyMessage ?: "Reading CSV..."
                                    } else {
                                        "Pick Hevy CSV (workouts.csv / measurements.csv)"
                                    }
                                )
                            }
                            if (!hevyImportUiState.error.isNullOrBlank() && hevyImportUiState.preview == null) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = hevyImportUiState.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Heart rate note: Hevy CSV & API exports don't include HR streams. Connect Google Health / Health Connect above to automatically attach historical workout HR.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(12.dp))

                            // Option 2: One-Time Hevy Pro API Import Wizard
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "One-Time Hevy Pro API Import",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (hevyConnected) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "Key saved",
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Imports workouts, routines, folders, custom exercises & weigh-ins from hevy.com/settings?developer.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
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
                            Spacer(Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                ImportOptionCheckRow("Workouts & set history", hevyImportWorkouts) { hevyImportWorkouts = it }
                                ImportOptionCheckRow("Routines & folders", hevyImportRoutines) { hevyImportRoutines = it }
                                ImportOptionCheckRow("Exercise library & custom exercises", hevyImportExercises) { hevyImportExercises = it }
                                if (hevyImportExercises) {
                                    Column(modifier = Modifier.padding(start = 24.dp)) {
                                        ImportOptionCheckRow(
                                            "Only exercises used in workouts/routines (+ custom)",
                                            hevyOnlyUsedExercises
                                        ) { hevyOnlyUsedExercises = it }
                                        Text(
                                            text = if (hevyOnlyUsedExercises) {
                                                "Keeps your library clean by skipping unused built-in Hevy exercises."
                                            } else {
                                                "Imports the full built-in Hevy exercise catalog in addition to your custom exercises."
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
                                        )
                                    }
                                }
                                ImportOptionCheckRow("Bodyweight measurements", hevyImportMeasurements) { hevyImportMeasurements = it }
                                ImportOptionCheckRow(
                                    "Disconnect & clear API key after import (recommended)",
                                    hevyDisconnectAfterImport
                                ) { hevyDisconnectAfterImport = it }
                            }
                            Spacer(Modifier.height(8.dp))
                            val anyHevyOption = hevyImportWorkouts || hevyImportRoutines || hevyImportExercises || hevyImportMeasurements
                            Button(
                                onClick = {
                                    onImportFromHevyApi(
                                        hevyKey,
                                        HevyApiImportOptions(
                                            importWorkouts = hevyImportWorkouts,
                                            importRoutines = hevyImportRoutines,
                                            importExercises = hevyImportExercises,
                                            onlyUsedAndCustomExercises = hevyOnlyUsedExercises,
                                            importBodyMeasurements = hevyImportMeasurements,
                                            disconnectAfterImport = hevyDisconnectAfterImport
                                        )
                                    )
                                },
                                enabled = !isSyncing && (hevyKey.isNotBlank() || hevyConnected) && anyHevyOption,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isSyncing) "Importing from Hevy..." else "Import Selected from Hevy API")
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onTestHevy(hevyKey) },
                                    enabled = hevyKey.isNotBlank() && !isSyncing
                                ) {
                                    Text("Test Key")
                                }
                                OutlinedButton(
                                    onClick = { onSaveHevyKey(hevyKey) },
                                    enabled = hevyKey.isNotBlank() && !isSyncing
                                ) {
                                    Text("Save Key")
                                }
                                if (hevyConnected) {
                                    TextButton(onClick = { showDisconnectHevyConfirm = true }) {
                                        Text("Disconnect", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }

                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(12.dp))

                            // Strava Personal API
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Strava Personal API (Legacy Rides)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (state.isStravaConnected) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "Connected",
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Optional historical ride import from strava.com/settings/api (Callback Domain: ${TrainingConfig.STRAVA_CALLBACK_DOMAIN}).",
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
                            Spacer(Modifier.height(8.dp))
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
                            Spacer(Modifier.height(8.dp))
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

                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(12.dp))

                            // Cloud Sync & Cache controls
                            Text("Sync Status & Local Cache", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Stored locally: ${state.cachedWorkoutCount} workouts · ${state.cachedRideCount} Strava rides (${state.cachedStreamCount} streams) · ${state.cachedLocalRideCount} BLE rides · ${state.cachedTemplateCount} exercises · ${state.cachedHrSessionCount} BLE HR sessions · ${state.cachedHealthConnectDays} HC days",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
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
                            Spacer(Modifier.height(6.dp))
                            TextButton(onClick = onClearCache, enabled = !isSyncing) {
                                Icon(
                                    Icons.Default.DeleteForever,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Clear Cached Cloud Data (keeps local workouts, BLE HR & Rides)", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // About Training Hub (App Version & Build Diagnostics)
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "About Training Hub",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Version ${formatVersionLabel(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.DEBUG)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Local DB schema v$CURRENT_DB_SCHEMA_VERSION · 100% local-first · MIT License",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Package: ${BuildConfig.APPLICATION_ID}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val text = buildVersionDiagnosticsText(
                                    versionName = BuildConfig.VERSION_NAME,
                                    versionCode = BuildConfig.VERSION_CODE,
                                    dbSchemaVersion = CURRENT_DB_SCHEMA_VERSION,
                                    isDebug = BuildConfig.DEBUG,
                                    androidRelease = Build.VERSION.RELEASE ?: "unknown",
                                    sdkInt = Build.VERSION.SDK_INT
                                )
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Training Hub Version", text))
                                Toast.makeText(context, "Copied version info", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Version")
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching { uriHandler.openUri(TrainingConfig.GITHUB_REPO_URL) }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("GitHub")
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    hevyImportUiState.preview?.let { preview ->
        HevyCsvImportPreviewDialog(
            preview = preview,
            isBusy = hevyImportUiState.isBusy,
            errorMessage = hevyImportUiState.error,
            onSelectWeightUnit = onChangeHevyCsvWeightUnit,
            onConfirmImport = onConfirmHevyCsvImport,
            onDismiss = onDismissHevyCsvPreview
        )
    }

    if (showDisconnectHevyConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectHevyConfirm = false },
            title = { Text("Disconnect Hevy?") },
            text = {
                Text(
                    "This removes your Hevy API key from Training Hub so the app no longer syncs with Hevy.\n\n" +
                        "100% of your imported workouts, PRs, exercises, and routines remain safely stored on your phone."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectHevyConfirm = false
                        hevyKey = ""
                        onDisconnectHevy()
                    }
                ) { Text("Disconnect Hevy") }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectHevyConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showExportDialog) {
        val hasAnySavedSecrets = state.hevyApiKey.isNotBlank() ||
            state.geminiApiKey.isNotBlank() ||
            state.stravaClientId.isNotBlank() ||
            state.stravaClientSecret.isNotBlank() ||
            state.isStravaConnected

        ExportBackupDialog(
            hasAnySavedSecrets = hasAnySavedSecrets,
            onDismiss = { showExportDialog = false },
            onSaveToDriveOrFiles = { includeCreds, passphrase ->
                showExportDialog = false
                pendingExportIncludeCreds = includeCreds
                pendingExportPassphrase = passphrase
                createBackupLauncher.launch(onDefaultBackupFileName())
            },
            onQuickShare = { includeCreds, passphrase ->
                showExportDialog = false
                onExportBackupToShare(includeCreds, passphrase)
            }
        )
    }

    val preview = backupUiState.pendingPreview
    if (preview != null) {
        val hasLocalDataOnDevice = state.cachedWorkoutCount > 0 ||
            state.cachedLocalRideCount > 0 ||
            state.cachedRideCount > 0 ||
            state.cachedHrSessionCount > 0 ||
            state.cachedCoachThreadCount > 0

        RestoreBackupDialog(
            preview = preview,
            defaultMode = if (hasLocalDataOnDevice) RestoreMode.MERGE else RestoreMode.REPLACE,
            isBusy = backupUiState.isBusy,
            errorMessage = backupUiState.restoreError,
            onClearError = onClearRestoreError,
            onDismiss = onDismissRestorePreview,
            onConfirm = { mode, restorePrefs, restoreCreds, passphrase ->
                onConfirmRestoreBackup(mode, restorePrefs, restoreCreds, passphrase)
            }
        )
    }
}

@Composable
private fun ExportBackupDialog(
    hasAnySavedSecrets: Boolean,
    onDismiss: () -> Unit,
    onSaveToDriveOrFiles: (includeCredentials: Boolean, passphrase: String?) -> Unit,
    onQuickShare: (includeCredentials: Boolean, passphrase: String?) -> Unit
) {
    var includeCredentials by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }

    val passphraseValid = !includeCredentials ||
        (passphrase.length >= MIN_BACKUP_PASSPHRASE_LENGTH && passphrase == confirmPassphrase)
    val validationHint = when {
        !includeCredentials -> null
        passphrase.isEmpty() -> "Enter a passphrase (at least $MIN_BACKUP_PASSPHRASE_LENGTH characters)."
        passphrase.length < MIN_BACKUP_PASSPHRASE_LENGTH ->
            "Passphrase must be at least $MIN_BACKUP_PASSPHRASE_LENGTH characters."
        confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase ->
            "Passphrases do not match."
        confirmPassphrase.isEmpty() -> "Confirm your passphrase to continue."
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export Training Hub Backup") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Exports all 17 local database tables (workouts, sets, routines, exercise templates, BLE air-bike rides, Strava rides/streams, 1 Hz HR recordings, Coach threads, Health Connect history) plus your app & BLE settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Include API keys & Strava login",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text(
                            text = if (hasAnySavedSecrets) {
                                "Optional. Encrypts Hevy, Gemini & Strava credentials with AES-256-GCM so a new phone or tablet works immediately."
                            } else {
                                "No API keys configured on this device yet."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = includeCredentials,
                        enabled = hasAnySavedSecrets,
                        onCheckedChange = { includeCredentials = it }
                    )
                }

                if (includeCredentials) {
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Encryption Passphrase") },
                        singleLine = true,
                        visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                Icon(
                                    imageVector = if (showPassphrase) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPassphrase,
                        onValueChange = { confirmPassphrase = it },
                        label = { Text("Confirm Passphrase") },
                        singleLine = true,
                        visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (validationHint != null) {
                        Text(
                            text = validationHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveToDriveOrFiles(
                                includeCredentials,
                                passphrase.takeIf { includeCredentials }
                            )
                        },
                        enabled = passphraseValid,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save to Google Drive / Files")
                    }
                    OutlinedButton(
                        onClick = {
                            onQuickShare(
                                includeCredentials,
                                passphrase.takeIf { includeCredentials }
                            )
                        },
                        enabled = passphraseValid,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Quick Share / Send to Tablet")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun RestoreBackupDialog(
    preview: BackupPreview,
    defaultMode: RestoreMode,
    isBusy: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (mode: RestoreMode, restorePreferences: Boolean, restoreCredentials: Boolean, passphrase: String?) -> Unit
) {
    var selectedMode by remember(preview) { mutableStateOf(defaultMode) }
    var restorePreferences by remember(preview) { mutableStateOf(true) }
    var restoreCredentials by remember(preview) { mutableStateOf(preview.hasEncryptedCredentials) }
    var passphrase by remember(preview) { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val hasError = !errorMessage.isNullOrBlank()

    LaunchedEffect(errorMessage) {
        if (!errorMessage.isNullOrBlank()) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val canSubmit = !isBusy && (!preview.hasEncryptedCredentials || !restoreCredentials || passphrase.isNotEmpty())

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text("Restore Backup") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Pinned outside the scroll viewport so wrong-passphrase errors are always visible
                if (hasError) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = preview.sourceFileName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "From ${preview.deviceLabel} · ${Formatters.syncTimestamp(preview.exportedAtEpochMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "App v${preview.appVersionName} · DB schema v${preview.dbSchemaVersion}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = buildString {
                                    append("${preview.workoutCount} workouts (${preview.setCount} sets)")
                                    append(" · ${preview.routineCount} routines")
                                    append(" · ${preview.templateCount} exercises\n")
                                    append("${preview.localRideCount} BLE rides · ${preview.stravaRideCount} Strava rides (${preview.stravaStreamCount} streams)\n")
                                    append("${preview.hrSessionCount} BLE HR sessions · ${preview.coachThreadCount} Coach chats (${preview.coachMessageCount} msgs)\n")
                                    append("${preview.hcDailyCount} HC recovery days · ${preview.hcExerciseCount} HC activities")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (preview.isNewerSchemaWarning) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "This backup was created by a newer database schema (v${preview.dbSchemaVersion}). Updating Training Hub first is recommended so newer fields aren't skipped.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    Text(
                        text = "Restore Mode",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isBusy) { selectedMode = RestoreMode.MERGE },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedMode == RestoreMode.MERGE,
                            onClick = { if (!isBusy) selectedMode = RestoreMode.MERGE }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Merge with this device",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Best for phone ↔ tablet. Imports everything from the backup while keeping existing local rides, HR sessions, and Coach chats on this device.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isBusy) { selectedMode = RestoreMode.REPLACE },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedMode == RestoreMode.REPLACE,
                            onClick = { if (!isBusy) selectedMode = RestoreMode.REPLACE }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Replace all local data",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Best for a fresh device or full rollback. Clears local database tables and restores the exact backup snapshot.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Restore settings & paired BLE devices",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Athlete notes, Max HR, Gemini model, Air-Bike intervals, and saved BLE strap/bike addresses.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = restorePreferences,
                            enabled = !isBusy,
                            onCheckedChange = { restorePreferences = it }
                        )
                    }

                    if (preview.hasEncryptedCredentials) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Restore encrypted API keys & Strava login",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Decrypts keys in memory and re-encrypts them under this device's Android Keystore.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = restoreCredentials,
                                enabled = !isBusy,
                                onCheckedChange = {
                                    restoreCredentials = it
                                    onClearError()
                                }
                            )
                        }

                        if (restoreCredentials) {
                            OutlinedTextField(
                                value = passphrase,
                                onValueChange = {
                                    passphrase = it
                                    if (hasError) onClearError()
                                },
                                label = { Text("Backup Passphrase") },
                                singleLine = true,
                                enabled = !isBusy,
                                isError = hasError,
                                supportingText = if (hasError) {
                                    {
                                        Text(
                                            text = errorMessage.orEmpty(),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                } else {
                                    null
                                },
                                visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                        Icon(
                                            imageVector = if (showPassphrase) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase"
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Text(
                            text = "This backup does not include API keys (your existing keys on this device won't be changed).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        selectedMode,
                        restorePreferences,
                        preview.hasEncryptedCredentials && restoreCredentials,
                        passphrase.takeIf { preview.hasEncryptedCredentials && restoreCredentials }
                    )
                },
                enabled = canSubmit
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Restoring...")
                } else {
                    Text(if (selectedMode == RestoreMode.MERGE) "Merge Backup" else "Replace & Restore")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ImportOptionCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

internal fun formatVersionBadge(versionName: String, isDebug: Boolean): String =
    if (isDebug) "v$versionName · debug" else "v$versionName"

internal fun formatVersionLabel(versionName: String, versionCode: Int, isDebug: Boolean): String =
    buildString {
        append("v$versionName (Build $versionCode)")
        if (isDebug) append(" · Debug")
    }

internal fun buildVersionDiagnosticsText(
    versionName: String,
    versionCode: Int,
    dbSchemaVersion: Int,
    isDebug: Boolean,
    androidRelease: String,
    sdkInt: Int
): String = buildString {
    append("Training Hub v$versionName (Build $versionCode)")
    if (isDebug) append(" · Debug")
    append(" · DB v$dbSchemaVersion · Android $androidRelease (API $sdkInt)")
}
