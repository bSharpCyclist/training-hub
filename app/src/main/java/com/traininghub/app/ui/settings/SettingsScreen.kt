package com.traininghub.app.ui.settings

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.StravaBikeEntity
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.dashboard.SectionCard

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
    val lastSyncEpochMs: Long = 0L,
    val lastSyncSummary: String = "",
    val cachedWorkoutCount: Int = 0,
    val cachedRideCount: Int = 0,
    val cachedStreamCount: Int = 0,
    val cachedTemplateCount: Int = 0,
    val statusBanner: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    isSyncing: Boolean,
    onSaveHevyKey: (String) -> Unit,
    onTestHevy: (String) -> Unit,
    onSaveStravaCredentials: (clientId: String, clientSecret: String) -> Unit,
    onConnectStrava: (clientId: String, clientSecret: String) -> Unit,
    onDisconnectStrava: () -> Unit,
    onSelectBike: (gearId: String, gearName: String) -> Unit,
    onSaveGeminiSettings: (apiKey: String, model: String, athleteNotes: String) -> Unit,
    onRefreshGeminiModels: (String) -> Unit,
    onSyncNow: (forceFull: Boolean) -> Unit,
    onClearCache: () -> Unit
) {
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

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("Settings & Connections", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Credentials stay encrypted locally in Android Keystore",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

            // 4. Sync & Local Cache
            item {
                SectionCard {
                    Text("4. Local Sync & Cache", style = MaterialTheme.typography.titleMedium)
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
                        text = "Cached locally: ${state.cachedWorkoutCount} workouts · ${state.cachedRideCount} rides (${state.cachedStreamCount} streams) · ${state.cachedTemplateCount} exercises",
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
                        Text("Clear Cached Training Data", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
