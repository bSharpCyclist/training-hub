package com.traininghub.app.ui.workout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.voice.VoiceSessionState
import com.traininghub.app.data.voice.VoiceTriggerMode
import com.traininghub.app.ui.theme.ChartPalette

@Composable
fun VoiceLoggingBottomDock(
    voiceState: VoiceSessionState,
    focusedExerciseTitle: String?,
    onMicTap: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onUndoVoiceAction: () -> Unit,
    onDismissBanner: () -> Unit
) {
    val isLive = voiceState.isListening || voiceState.isContinuousRunning
    val modeIcon = when (voiceState.triggerMode) {
        VoiceTriggerMode.TAP_TO_TALK -> Icons.Default.Mic
        VoiceTriggerMode.BLUETOOTH_BUTTON -> Icons.Default.HeadsetMic
        VoiceTriggerMode.CONTINUOUS_HANDS_FREE -> Icons.Default.Hearing
    }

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

            // 1. Voice Confirmation + 1-Tap Undo Banner
            AnimatedVisibility(visible = !voiceState.lastActionSummary.isNullOrBlank()) {
                Surface(
                    color = ChartPalette.SeriesEmerald.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = ChartPalette.SeriesEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = voiceState.lastActionSummary.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (voiceState.lastActionFromGemini) {
                                Text(
                                    text = "Parsed with Gemini fallback",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (voiceState.canUndoLastVoiceAction) {
                            TextButton(
                                onClick = onUndoVoiceAction,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text("Undo")
                            }
                        }
                        IconButton(
                            onClick = onDismissBanner,
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }

            // 2. Voice Error Banner
            AnimatedVisibility(visible = !voiceState.lastError.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = voiceState.lastError.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismissBanner,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            // 3. Live Listening / Speaking / Fallback Status Strip
            AnimatedVisibility(
                visible = voiceState.isListening || voiceState.isProcessingFallback || voiceState.isSpeaking
            ) {
                Surface(
                    color = if (voiceState.isListening) {
                        ChartPalette.SeriesRose.copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (voiceState.isProcessingFallback) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = if (voiceState.isSpeaking) Icons.Default.RecordVoiceOver else Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = if (voiceState.isListening) ChartPalette.SeriesRose else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        val statusText = when {
                            voiceState.isProcessingFallback -> "Understanding with Gemini..."
                            voiceState.isSpeaking -> "Speaking confirmation..."
                            voiceState.partialTranscript.isNotBlank() -> "\"${voiceState.partialTranscript}\""
                            voiceState.isContinuousRunning && voiceState.requireWakeWordInContinuous ->
                                "Hands-free listening (say \"Log ...\" or \"Hey Hub ...\")"
                            else -> "Listening${focusedExerciseTitle?.let { " · $it" }.orEmpty()}..."
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (voiceState.isListening) ChartPalette.SeriesRose else MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4. Primary Bottom Action Row (Mode Pill + Mic Button)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (voiceState.isBluetoothSessionActive || voiceState.isContinuousRunning) {
                            ChartPalette.SeriesEmerald.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier.clickable(onClick = onOpenVoiceSettings)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = modeIcon,
                            contentDescription = "Voice settings",
                            tint = if (voiceState.isBluetoothSessionActive || voiceState.isContinuousRunning) {
                                ChartPalette.SeriesEmerald
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = voiceState.triggerMode.shortLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (voiceState.isBluetoothSessionActive || voiceState.isContinuousRunning) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(ChartPalette.SeriesEmerald, CircleShape)
                                    )
                                }
                            }
                            Text(
                                text = when {
                                    voiceState.triggerMode == VoiceTriggerMode.BLUETOOTH_BUTTON && voiceState.isBluetoothSessionActive ->
                                        "Earbud button live"
                                    voiceState.triggerMode == VoiceTriggerMode.CONTINUOUS_HANDS_FREE && voiceState.isContinuousRunning ->
                                        if (voiceState.requireWakeWordInContinuous) "Wake word ON" else "Always listening"
                                    else -> "Voice & guide"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                val buttonColors = when {
                    voiceState.isListening -> ButtonDefaults.buttonColors(
                        containerColor = ChartPalette.SeriesRose,
                        contentColor = Color.White
                    )
                    voiceState.isContinuousRunning -> ButtonDefaults.buttonColors(
                        containerColor = ChartPalette.SeriesEmerald,
                        contentColor = Color.White
                    )
                    else -> ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                }

                Button(
                    onClick = onMicTap,
                    colors = buttonColors,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when {
                            voiceState.isListening -> Icons.Default.GraphicEq
                            voiceState.isContinuousRunning -> Icons.Default.MicOff
                            else -> Icons.Default.Mic
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            voiceState.triggerMode == VoiceTriggerMode.CONTINUOUS_HANDS_FREE && voiceState.isContinuousRunning ->
                                "Stop Hands-Free"
                            voiceState.triggerMode == VoiceTriggerMode.CONTINUOUS_HANDS_FREE ->
                                "Start Hands-Free"
                            isLive -> "Listening · Tap to Stop"
                            else -> "Speak Set"
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun VoiceSettingsAndGuideDialog(
    voiceState: VoiceSessionState,
    hasGeminiKey: Boolean,
    onSelectTriggerMode: (VoiceTriggerMode) -> Unit,
    onToggleReadback: (Boolean) -> Unit,
    onToggleGeminiFallback: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hands-Free Voice Logging") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Trigger Mode",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                VoiceTriggerMode.entries.forEach { mode ->
                    val selected = voiceState.triggerMode == mode
                    Surface(
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectTriggerMode(mode) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = { onSelectTriggerMode(mode) })
                            Spacer(Modifier.width(4.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Spoken confirmation (TTS)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = "Reads back \"Logged 215 by 6\" so you don't need to look at your phone.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = voiceState.readbackEnabled, onCheckedChange = onToggleReadback)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Gemini Flash fallback", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = if (hasGeminiKey) {
                                "Parses free-form phrases when the 0 ms offline parser doesn't recognize them."
                            } else {
                                "Add a Gemini API key in Settings to enable natural-language fallback."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = voiceState.geminiFallbackEnabled && hasGeminiKey,
                        enabled = hasGeminiKey,
                        onCheckedChange = onToggleGeminiFallback
                    )
                }

                if (voiceState.triggerMode == VoiceTriggerMode.CONTINUOUS_HANDS_FREE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Require wake word in Hands-Free", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = "When ON, start phrases with \"Log ...\" or \"Hey Hub ...\" to ignore background chatter.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = voiceState.requireWakeWordInContinuous,
                            onCheckedChange = onToggleWakeWord
                        )
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Example Voice Commands (Works Offline)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val examples = listOf(
                            "\"215 for 6\"  or  \"215 pounds 6 reps, RPE 8.5\"",
                            "\"Exercise 1, set 2, 185 for 8\"",
                            "\"20 each hand for 12\"  (dumbbells / Tonal handles)",
                            "\"Left 25 for 10\"  /  \"Right 25 for 10\"",
                            "\"Same weight, 8 reps\"  or  \"Done\"",
                            "\"Warmup 135 for 8\"  /  \"Dropset 155 for 10\"",
                            "\"Rest 90 seconds\"  /  \"Add 30 seconds\"  /  \"Skip rest\"",
                            "\"Next exercise\"  /  \"Note elbows felt tight\"  /  \"Undo\""
                        )
                        examples.forEach { ex ->
                            Text(
                                text = "• $ex",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
