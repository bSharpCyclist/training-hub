package com.traininghub.app.ui.history

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.traininghub.app.TrainingConfig
import com.traininghub.app.domain.model.RideSummaryRow
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.dashboard.RideRowItem
import com.traininghub.app.ui.dashboard.SectionCard

private enum class RideHistoryFilter(val label: String) {
    ALL("All"),
    BLE_DIRECT("BLE Direct"),
    IMPORTED("Imported"),
    TARGET_RPM("≥ ${TrainingConfig.AIRBIKE_TARGET_RPM} rpm"),
    LEVEL_UP_RPM("≥ ${TrainingConfig.AIRBIKE_LEVEL_UP_RPM} rpm")
}

@Composable
fun AllRidesHistoryScreen(
    rides: List<RideSummaryRow>,
    onBack: () -> Unit,
    onRideClick: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(RideHistoryFilter.ALL) }

    val filtered = remember(rides, searchQuery, filter) {
        val q = searchQuery.trim().lowercase()
        rides.filter { r ->
            val matchesFilter = when (filter) {
                RideHistoryFilter.ALL -> true
                RideHistoryFilter.BLE_DIRECT -> r.isLocalBleRide
                RideHistoryFilter.IMPORTED -> !r.isLocalBleRide
                RideHistoryFilter.TARGET_RPM -> (r.sprintRpm ?: 0) >= TrainingConfig.AIRBIKE_TARGET_RPM
                RideHistoryFilter.LEVEL_UP_RPM -> (r.sprintRpm ?: 0) >= TrainingConfig.AIRBIKE_LEVEL_UP_RPM
            }
            if (!matchesFilter) return@filter false
            if (q.isBlank()) return@filter true
            val dateText = Formatters.localIsoDayWithDow(r.startLocalIso).lowercase()
            r.name.lowercase().contains(q) ||
                dateText.contains(q) ||
                r.startLocalIso.lowercase().contains(q) ||
                (r.vprLevelSummary?.lowercase()?.contains(q) == true) ||
                ("vpr ${r.vprLevelSummary}".lowercase().contains(q))
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TrainingHubTopBar(
                title = "Air-Bike Rides",
                subtitle = "${filtered.size} of ${rides.size} rides · tap for sprint breakdown",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search ride date, name, or VPR...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RideHistoryFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(option.label) }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        SectionCard {
                            Text(
                                text = if (rides.isEmpty()) {
                                    "No air-bike rides logged yet."
                                } else {
                                    "No rides match your search or filter."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.rideId }) { ride ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                                RideRowItem(ride = ride, onClick = { onRideClick(ride.rideId) })
                            }
                        }
                    }
                }
                item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}
