package com.traininghub.app.ui.coach

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.traininghub.app.data.local.CoachMessageEntity
import com.traininghub.app.data.local.CoachThreadEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.reporting.ReportSpec
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.MarkdownText
import com.traininghub.app.ui.components.RecoveryBadge
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.reports.ReportCard
import com.traininghub.app.ui.theme.ChartPalette
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoachScreen(
    threads: List<CoachThreadEntity>,
    activeThreadId: String,
    messages: List<CoachMessageEntity>,
    isSending: Boolean,
    statusText: String? = null,
    errorMessage: String?,
    hasGeminiKey: Boolean,
    activeModel: String,
    prefillPrompt: String?,
    savedReportKeys: Set<String> = emptySet(),
    onPrefillConsumed: () -> Unit,
    onSendMessage: (String) -> Unit,
    onNewThread: () -> Unit,
    onSelectThread: (String) -> Unit,
    onRenameThread: (String, String) -> Unit,
    onDeleteThread: (String) -> Unit,
    onReviewProposal: (RoutineDraft) -> Unit,
    onSaveReport: (ReportSpec) -> Unit = {},
    onShareReportGraphic: (ReportSpec) -> Unit = {},
    onCopyReportSummary: (ReportSpec) -> Unit = {},
    onOpenSavedReports: () -> Unit = {},
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var showThreadsSheet by remember { mutableStateOf(false) }
    var renamingThread by remember { mutableStateOf<CoachThreadEntity?>(null) }
    val listState = rememberLazyListState()

    // Voice dictation state for hands-free prompts & routine building (#20)
    var isDictating by remember { mutableStateOf(false) }
    var dictationHint by remember { mutableStateOf<String?>(null) }
    var dictationBaseText by remember { mutableStateOf("") }
    var preferOfflineDictation by remember { mutableStateOf(true) }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun stopDictation() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
        isDictating = false
    }

    fun startDictation(useOffline: Boolean = preferOfflineDictation, allowOnlineRetry: Boolean = true) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            dictationHint = "Speech recognition is not available on this device."
            isDictating = false
            return
        }
        stopDictation()
        dictationBaseText = input
        dictationHint = null

        runCatching {
            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isDictating = true
                    dictationHint = null
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    isDictating = false
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        input = mergeCoachDictatedText(dictationBaseText, partial)
                    }
                }

                override fun onResults(results: Bundle?) {
                    val best = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (best.isNotBlank()) {
                        input = mergeCoachDictatedText(dictationBaseText, best)
                    }
                    stopDictation()
                }

                override fun onError(error: Int) {
                    val canFallbackOnline = allowOnlineRetry && useOffline && (
                        error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                            error == SpeechRecognizer.ERROR_NETWORK ||
                            error == SpeechRecognizer.ERROR_SERVER
                        )
                    if (canFallbackOnline) {
                        preferOfflineDictation = false
                        startDictation(useOffline = false, allowOnlineRetry = false)
                        return
                    }
                    stopDictation()
                    dictationHint = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that — tap the mic to try again."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for voice input."
                        SpeechRecognizer.ERROR_AUDIO -> "Microphone is busy or unavailable."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
                        else -> "Voice input stopped (code $error)."
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                if (useOffline) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            }
            speechRecognizer = sr
            isDictating = true
            sr.startListening(intent)
        }.onFailure { err ->
            stopDictation()
            dictationHint = "Could not start voice input: ${err.message}"
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDictation()
        } else {
            dictationHint = "Microphone permission denied — enable it in Android Settings to dictate prompts."
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopDictation() }
    }

    val activeThreadTitle = remember(threads, activeThreadId) {
        threads.find { it.id == activeThreadId }?.title ?: "New Chat"
    }

    LaunchedEffect(prefillPrompt) {
        if (!prefillPrompt.isNullOrBlank()) {
            input = prefillPrompt
            onPrefillConsumed()
        }
    }

    LaunchedEffect(messages.size, isSending, activeThreadId) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        TrainingHubTopBar(
            title = "Gemini Coach",
            subtitle = "$activeThreadTitle · $activeModel",
            actions = {
                IconButton(onClick = onOpenSavedReports) {
                    Icon(Icons.Default.BarChart, contentDescription = "Saved reports")
                }
                IconButton(onClick = { showThreadsSheet = true }) {
                    Icon(Icons.Default.Forum, contentDescription = "Conversations")
                }
                IconButton(onClick = onNewThread) {
                    Icon(Icons.Default.AddComment, contentDescription = "New conversation")
                }
            }
        )

        if (!hasGeminiKey) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Gemini API Key Needed",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Add your personal Gemini API key in Settings for in-app coaching, or use Share to AI on the Routines tab with your Claude, Gemini, or ChatGPT subscription.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onOpenSettings) {
                        Text("Open Settings")
                    }
                }
            }
        }

        // Quick-action prompt chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val quickPrompts = listOf(
                "Monthly volume report" to "Generate a report showing my monthly lifting volume (lb) broken down by my top 4 most-logged exercises over the last 6 months.",
                "Muscle group balance" to "Generate a report of my working sets by primary muscle group over the last 90 days.",
                "Review latest workout" to "Provide feedback on my latest strength workout and suggest any adjustments for next time.",
                "Should I deload?" to "Based on my recent weekly volume, days since my last recovery workout, RPEs, e1RM trends, and Health Connect sleep/RHR/HRV, should I take a recovery or deload workout soon? If so, propose a recovery routine.",
                "Analyze last air-bike" to "Analyze my latest REP Strive Airbike ride and tell me how my sprint RPM, power, and HR look.",
                "Build Saturday routine" to "Recommend and build a Saturday workout routine in my Saturday folder based on my recent workouts, PRs, and recovery. Include warm-ups and working weights in lb.",
                "Build Wednesday routine" to "Recommend and build a Wednesday routine in my Wednesday folder consistent with my past Wednesday sessions, including warm-ups and suggested weights in lb."
            )
            quickPrompts.forEach { (label, prompt) ->
                AssistChip(
                    onClick = {
                        if (!isSending && hasGeminiKey) onSendMessage(prompt)
                        else input = prompt
                    },
                    label = { Text(label, style = MaterialTheme.typography.labelMedium) }
                )
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Chat message list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Ask your training coach anything",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Ask for workout feedback, custom routines, or natural-language reports & charts (e.g., \"monthly volume by exercise\"). Gemini queries your local Training Hub database and builds shareable report cards.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                CoachMessageBubble(
                    message = msg,
                    savedReportKeys = savedReportKeys,
                    onReviewProposal = onReviewProposal,
                    onSaveReport = onSaveReport,
                    onShareReportGraphic = onShareReportGraphic,
                    onCopyReportSummary = onCopyReportSummary
                )
            }

            if (isSending) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = statusText?.takeIf { it.isNotBlank() }
                                ?: "Gemini is analyzing your training data...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (isDictating) {
            Surface(
                color = ChartPalette.SeriesRose.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Mic,
                        contentDescription = null,
                        tint = ChartPalette.SeriesRose,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Listening — speak your question or routine request...",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = ChartPalette.SeriesRose,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { stopDictation() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Done", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        } else if (!dictationHint.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dictationHint.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { dictationHint = null },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Dismiss voice notice",
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        // Input bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = {
                    if (isDictating) stopDictation()
                    input = it
                },
                placeholder = {
                    Text(
                        if (isDictating) "Listening..." else "Ask or tap mic to speak a prompt..."
                    )
                },
                modifier = Modifier.weight(1f),
                maxLines = 4,
                shape = RoundedCornerShape(22.dp)
            )
            Spacer(Modifier.width(6.dp))
            Surface(
                color = if (isDictating) {
                    ChartPalette.SeriesRose
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                shape = CircleShape,
                modifier = Modifier.size(42.dp)
            ) {
                IconButton(
                    onClick = {
                        if (isDictating) {
                            stopDictation()
                        } else {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                startDictation()
                            } else {
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    enabled = !isSending
                ) {
                    Icon(
                        imageVector = if (isDictating) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = if (isDictating) "Stop voice input" else "Voice input",
                        tint = if (isDictating) {
                            MaterialTheme.colorScheme.onError
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = {
                    if (isDictating) stopDictation()
                    val trimmed = input.trim()
                    if (trimmed.isNotBlank() && !isSending) {
                        input = ""
                        dictationHint = null
                        onSendMessage(trimmed)
                    }
                },
                enabled = input.isNotBlank() && !isSending && hasGeminiKey
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (input.isNotBlank() && !isSending && hasGeminiKey) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }

    // Saved Conversations Bottom Sheet
    if (showThreadsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showThreadsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Coach Conversations",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onNewThread()
                            showThreadsSheet = false
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Chat")
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (threads.isEmpty()) {
                    Text(
                        text = "No saved conversations yet. Send a message to start your first thread.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(threads, key = { it.id }) { thread ->
                            val isActive = thread.id == activeThreadId
                            Surface(
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectThread(thread.id)
                                        showThreadsSheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = thread.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isActive) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = Formatters.syncTimestamp(thread.updatedAtMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { renamingThread = thread },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = "Rename",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteThread(thread.id) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete conversation",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Rename Thread Dialog
    renamingThread?.let { target ->
        var newTitle by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renamingThread = null },
            title = { Text("Rename Conversation") },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Conversation title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newTitle.trim()
                        if (trimmed.isNotBlank()) {
                            onRenameThread(target.id, trimmed)
                        }
                        renamingThread = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingThread = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CoachMessageBubble(
    message: CoachMessageEntity,
    savedReportKeys: Set<String>,
    onReviewProposal: (RoutineDraft) -> Unit,
    onSaveReport: (ReportSpec) -> Unit,
    onShareReportGraphic: (ReportSpec) -> Unit,
    onCopyReportSummary: (ReportSpec) -> Unit
) {
    val isUser = message.role == "user"
    val proposal = remember(message.proposalJson) {
        message.proposalJson?.let { raw ->
            runCatching { NetworkModule.json.decodeFromString<RoutineDraft>(raw) }.getOrNull()
        }
    }
    val report = remember(message.reportJson) {
        message.reportJson?.let { raw ->
            runCatching { NetworkModule.json.decodeFromString<ReportSpec>(raw) }.getOrNull()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            contentColor = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            tonalElevation = if (isUser) 0.dp else 1.dp,
            modifier = Modifier.fillMaxWidth(if (isUser) 0.85f else 0.96f)
        ) {
            if (isUser) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            } else {
                MarkdownText(
                    markdown = message.text,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        if (report != null) {
            val reportKey = remember(report.title, report.sql) {
                "${report.title.trim().lowercase()}|${report.sql.orEmpty().trim()}"
            }
            Spacer(Modifier.height(8.dp))
            ReportCard(
                report = report,
                isSaved = reportKey in savedReportKeys,
                onSave = { onSaveReport(report) },
                onShareGraphic = { onShareReportGraphic(report) },
                onCopySummary = { onCopyReportSummary(report) },
                modifier = Modifier.fillMaxWidth(0.98f)
            )
        }

        if (proposal != null) {
            Spacer(Modifier.height(8.dp))
            RoutineProposalCard(
                draft = proposal,
                onReview = { onReviewProposal(proposal) }
            )
        }
    }
}

@Composable
private fun RoutineProposalCard(
    draft: RoutineDraft,
    onReview: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(0.96f)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.EditNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (draft.existingRoutineId.isNullOrBlank()) "PROPOSED NEW ROUTINE" else "PROPOSED ROUTINE UPDATE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (draft.isRecovery) {
                    Spacer(Modifier.width(6.dp))
                    RecoveryBadge()
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(draft.title, style = MaterialTheme.typography.titleMedium)
            if (!draft.folderNameHint.isNullOrBlank()) {
                Text(
                    text = "Folder: ${draft.folderNameHint}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))

            draft.exercises.forEach { ex ->
                val setsSummary = ex.sets.joinToString(", ") { s ->
                    val prefix = when (s.type.lowercase()) {
                        "warmup" -> "W:"
                        "recovery" -> "R:"
                        else -> ""
                    }
                    val w = if ((s.weightLb ?: 0.0) > 0.0) "${s.weightLb!!.toInt()}" else "BW"
                    val rep = when {
                        s.repRangeStart != null && s.repRangeEnd != null && s.repRangeStart != s.repRangeEnd ->
                            "×${s.repRangeStart}-${s.repRangeEnd}"
                        s.reps != null -> "×${s.reps}"
                        s.durationSeconds != null -> "${s.durationSeconds}s"
                        else -> ""
                    }
                    "$prefix$w$rep"
                }
                Row(
                    modifier = Modifier.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (ex.exerciseTemplateId.isNotBlank()) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Matched in Exercise Library",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = "${ex.title}: ",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = setsSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 19.dp, bottom = 4.dp)
                )
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onReview,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Review, Edit & Save Routine")
            }
        }
    }
}

/**
 * Cleanly appends [spoken] voice dictation text onto any [existing] text in the Coach prompt box.
 */
internal fun mergeCoachDictatedText(existing: String, spoken: String): String {
    val cleanSpoken = spoken.trim()
    if (cleanSpoken.isEmpty()) return existing
    val cleanBase = existing.trimEnd()
    return if (cleanBase.isEmpty()) {
        cleanSpoken
    } else {
        "$cleanBase $cleanSpoken"
    }
}
