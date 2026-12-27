package com.traininghub.app.ui.healthconnect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.dashboard.SectionCard
import com.traininghub.app.ui.theme.TrainingHubTheme

/**
 * Displays Training Hub's local-first Health Connect privacy rationale when launched from
 * Android's Health Connect permissions dialog (required on Android 13 and Android 14+).
 */
class HealthConnectRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TrainingHubTheme {
                Scaffold { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = innerPadding.calculateBottomPadding())
                    ) {
                        TrainingHubTopBar(
                            title = "Health Connect Privacy",
                            subtitle = "Local-first personal training app"
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SectionCard {
                                Text(
                                    text = "How Training Hub uses Health Connect",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Training Hub is a personal, local-first Android app with no external backend server. Health Connect data stays encrypted in your phone's local Room SQLite database and is only sent to Gemini if you actively ask Gemini Coach for training feedback.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Data read from Google Health / Health Connect:",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "• Sleep sessions & stages, Resting Heart Rate, and overnight HRV (for Dashboard recovery trends & Gemini Coach readiness context)\n• Weight & body fat % (for lifting bodyweight volume math)\n• Aggregated daily steps, calories, and external cardio sessions",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Data written to Google Health / Health Connect:",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "• Workouts and 1 Hz Garmin BLE heart rate streams that you explicitly share (or opt in to auto-share) so they appear in Google Health.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { finish() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Close")
                            }
                        }
                    }
                }
            }
        }
    }
}
