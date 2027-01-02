package com.traininghub.app.ui.exercises

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.repository.ExerciseCatalogClassifier
import com.traininghub.app.domain.model.ExerciseDetailData
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExerciseHistorySession
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.MuscleGroup
import com.traininghub.app.domain.model.TonalAttachment
import com.traininghub.app.domain.model.equipmentBadgeLabel
import com.traininghub.app.domain.model.equipmentEnum
import com.traininghub.app.domain.model.loadBasisEnum
import com.traininghub.app.domain.model.muscleEnum
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.InteractiveLineChart
import com.traininghub.app.ui.components.LineChartPoint
import com.traininghub.app.ui.components.LineChartSeries
import com.traininghub.app.ui.components.RecoveryBadge
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.theme.ChartPalette
import kotlin.math.roundToInt

@Composable
fun ExerciseDetailScreen(
    detail: ExerciseDetailData?,
    allTemplates: List<ExerciseTemplateEntity> = emptyList(),
    statusMessage: String? = null,
    onBack: () -> Unit,
    onSaveExercise: (
        existingId: String?,
        title: String,
        equipment: ExerciseEquipment,
        tonalAttachment: TonalAttachment?,
        variantTag: String?,
        primaryMuscle: MuscleGroup,
        loadBasis: LoadBasis,
        bodyweightFactor: Double,
        implementWeightLb: Double?,
        defaultRestSeconds: Int,
        notes: String?,
        applyToPastSets: Boolean
    ) -> Unit,
    onRecalculateHistory: (templateId: String) -> Unit = {},
    onCloneToEquipment: (
        sourceId: String,
        newEquipment: ExerciseEquipment,
        newTonalAttachment: TonalAttachment?,
        newVariantTag: String?,
        newTitle: String?
    ) -> Unit,
    onMergeInto: (sourceId: String, targetId: String) -> Unit = { _, _ -> },
    onToggleArchive: (id: String, archived: Boolean) -> Unit,
    isPinnedToMainLifts: Boolean = false,
    onTogglePinToMainLifts: ((ExerciseTemplateEntity) -> Unit)? = null
) {
    if (detail == null) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TrainingHubTopBar(
                    title = "Exercise Detail",
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { pad ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Exercise not found.", style = MaterialTheme.typography.titleMedium)
            }
        }
        return
    }

    val tpl = detail.template
    val pr = detail.prSummary
    val eq = tpl.equipmentEnum()
    val basis = tpl.loadBasisEnum()

    var showEditDialog by remember { mutableStateOf(false) }
    var showCloneDialog by remember { mutableStateOf(false) }
    var showMergePicker by remember { mutableStateOf(false) }
    var pendingMergeTarget by remember { mutableStateOf<ExerciseTemplateEntity?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TrainingHubTopBar(
                title = tpl.title,
                subtitle = "${tpl.equipmentBadgeLabel()} · ${tpl.muscleEnum().displayLabel}",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val canPinMainLift = basis != LoadBasis.DURATION_ONLY && basis != LoadBasis.REPS_ONLY
                    if (canPinMainLift && onTogglePinToMainLifts != null) {
                        IconButton(onClick = { onTogglePinToMainLifts(tpl) }) {
                            Icon(
                                imageVector = if (isPinnedToMainLifts) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = if (isPinnedToMainLifts) {
                                    "Unpin from Dashboard Main Lifts"
                                } else {
                                    "Pin to Dashboard Main Lifts"
                                },
                                tint = if (isPinnedToMainLifts) ChartPalette.SeriesGold else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { showCloneDialog = true }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Clone to another equipment")
                    }
                    IconButton(onClick = { showEditDialog = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit exercise")
                    }
                    IconButton(onClick = { onToggleArchive(tpl.id, !tpl.isArchived) }) {
                        Icon(
                            if (tpl.isArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                            contentDescription = if (tpl.isArchived) "Unarchive" else "Archive"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!statusMessage.isNullOrBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // 1. Setup & Volume Rule Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EquipmentPill(label = tpl.equipmentBadgeLabel(), color = equipmentBadgeColor(eq))
                            tpl.variantTag?.takeIf { it.isNotBlank() }?.let { tag ->
                                EquipmentPill(label = tag, color = ChartPalette.ReferenceLine)
                            }
                            if (tpl.isArchived) {
                                EquipmentPill(label = "Archived", color = MaterialTheme.colorScheme.error)
                            }
                        }

                        Text(
                            text = "Volume rule: ${basis.displayLabel} (${basis.volumeFormulaDescription})",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        val metaParts = buildList {
                            add("Rest ${tpl.defaultRestSeconds}s")
                            tpl.implementWeightLb?.takeIf { it > 0.0 }?.let { bar ->
                                val barStr = if (bar % 1.0 == 0.0) "${bar.toInt()} lb" else "${"%.1f".format(bar)} lb"
                                add("Bar $barStr")
                            }
                            if (basis in setOf(LoadBasis.BODYWEIGHT_ONLY, LoadBasis.BODYWEIGHT_WEIGHTED, LoadBasis.BODYWEIGHT_ASSISTED)) {
                                add("BW factor ${(tpl.bodyweightFactor * 100).roundToInt()}%")
                            }
                            add("Source: ${tpl.source}")
                        }
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        tpl.notes?.takeIf { it.isNotBlank() }?.let { note ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Setup note: $note",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (detail.sessions.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { onRecalculateHistory(tpl.id) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Apply Volume Rule to Past Workouts (${detail.sessions.size})")
                            }
                        }

                        OutlinedButton(
                            onClick = { showCloneDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clone to Tonal / Another Equipment")
                        }

                        if (allTemplates.any { it.id != tpl.id }) {
                            OutlinedButton(
                                onClick = { showMergePicker = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Merge Into Another Exercise")
                            }
                        }
                    }
                }
            }

            // 2. Personal Records Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.EmojiEvents,
                                contentDescription = null,
                                tint = ChartPalette.SeriesGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Personal Records", style = MaterialTheme.typography.titleMedium)
                        }

                        if (pr.totalSessions == 0) {
                            Text(
                                text = "No logged sessions yet for this exact equipment variant.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val weightSuffix = if (basis == LoadBasis.PER_HAND_BILATERAL) "/hand" else ""
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PrTile(
                                    label = "Max Weight",
                                    value = pr.heaviestWeightLb?.let { "${Formatters.weightLb(it)}$weightSuffix" } ?: "—",
                                    sub = pr.heaviestWeightReps?.let { "× $it · ${Formatters.shortDate(pr.heaviestWeightDateMs ?: 0L)}" } ?: "",
                                    modifier = Modifier.weight(1f)
                                )
                                PrTile(
                                    label = "Best e1RM",
                                    value = pr.bestE1rmLb?.let { "$it lb$weightSuffix" } ?: "—",
                                    sub = pr.bestE1rmSetLabel?.let { "$it · ${Formatters.shortDate(pr.bestE1rmDateMs ?: 0L)}" } ?: "",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PrTile(
                                    label = "Best Set Vol",
                                    value = pr.bestSetVolumeLb?.let { "${Formatters.commaLong(it)} lb" } ?: "—",
                                    sub = pr.bestSetVolumeLabel.orEmpty(),
                                    modifier = Modifier.weight(1f)
                                )
                                PrTile(
                                    label = "Best Session Vol",
                                    value = pr.bestSessionVolumeLb?.let { "${Formatters.commaLong(it)} lb" } ?: "—",
                                    sub = pr.bestSessionVolumeDateMs?.let { Formatters.shortDate(it) } ?: "",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(
                                text = "${pr.totalSessions} sessions · ${pr.totalWorkingSets} working sets" +
                                    (pr.bestReps?.let { " · Max reps: $it" }.orEmpty()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 3. e1RM Trend Chart
            if (detail.e1rmHistory.size >= 2) {
                item {
                    val series = remember(detail.e1rmHistory) {
                        listOf(
                            LineChartSeries(
                                name = "e1RM (lb)",
                                color = equipmentBadgeColor(eq),
                                points = detail.e1rmHistory.map { pt ->
                                    LineChartPoint(
                                        x = pt.startEpochMs,
                                        y = pt.e1rmLb.toDouble(),
                                        tooltipLines = listOf(
                                            Formatters.dayWithDow(pt.startEpochMs),
                                            "e1RM: ${pt.e1rmLb} lb",
                                            "Top set: ${Formatters.weightLb(pt.topWeightLb)} × ${pt.topReps}"
                                        )
                                    )
                                }
                            )
                        )
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Estimated 1RM Trend", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            InteractiveLineChart(
                                series = series,
                                yLabelFormatter = { "${it.roundToInt()}" },
                                xLabelFormatter = { Formatters.shortDate(it) }
                            )
                        }
                    }
                }
            }

            // 4. Session History
            if (detail.sessions.isNotEmpty()) {
                item {
                    Text(
                        text = "History (${detail.sessions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(detail.sessions, key = { it.workoutId }) { sess ->
                    ExerciseHistoryCard(session = sess)
                }
            }

            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    if (showEditDialog) {
        ExerciseEditorDialog(
            initial = tpl,
            onDismiss = { showEditDialog = false },
            onSave = { title, newEq, att, variant, muscle, newBasis, bwFactor, barLb, restSec, notes, applyToPast ->
                onSaveExercise(tpl.id, title, newEq, att, variant, muscle, newBasis, bwFactor, barLb, restSec, notes, applyToPast)
                showEditDialog = false
            }
        )
    }

    if (showCloneDialog) {
        CloneToEquipmentDialog(
            sourceTitle = tpl.title,
            sourceEquipment = eq,
            onDismiss = { showCloneDialog = false },
            onClone = { newEq, att, variant, newTitle ->
                onCloneToEquipment(tpl.id, newEq, att, variant, newTitle)
                showCloneDialog = false
            }
        )
    }

    if (showMergePicker) {
        var mergeQuery by remember { mutableStateOf("") }
        val candidates = remember(allTemplates, tpl.id, mergeQuery) {
            val q = mergeQuery.trim().lowercase()
            allTemplates
                .asSequence()
                .filter { it.id != tpl.id && !it.isArchived }
                .filter { cand ->
                    q.isBlank() ||
                        cand.title.lowercase().contains(q) ||
                        cand.equipmentBadgeLabel().lowercase().contains(q) ||
                        (cand.variantTag?.lowercase()?.contains(q) == true)
                }
                .sortedWith(
                    compareByDescending<ExerciseTemplateEntity> { it.primaryMuscleGroup == tpl.primaryMuscleGroup }
                        .thenByDescending { it.equipment == tpl.equipment }
                        .thenBy { it.title.lowercase() }
                )
                .take(50)
                .toList()
        }

        AlertDialog(
            onDismissRequest = { showMergePicker = false },
            title = { Text("Merge \"${tpl.title}\" Into...") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Pick the exercise you want to keep. All past sets, PRs, and routines from \"${tpl.title}\" will move into it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = mergeQuery,
                        onValueChange = { mergeQuery = it },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        placeholder = { Text("Search target exercise...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(candidates, key = { it.id }) { cand ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showMergePicker = false
                                        pendingMergeTarget = cand
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = cand.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    EquipmentPill(
                                        label = cand.equipmentBadgeLabel(),
                                        color = equipmentBadgeColor(cand.equipmentEnum())
                                    )
                                }
                                val variantStr = cand.variantTag?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                                Text(
                                    text = "${cand.muscleEnum().displayLabel}$variantStr · ${cand.loadBasisEnum().inputHint}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showMergePicker = false }) { Text("Cancel") }
            }
        )
    }

    pendingMergeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingMergeTarget = null },
            title = { Text("Confirm Exercise Merge") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Merge \"${tpl.title}\" (${tpl.equipmentBadgeLabel()}) into \"${target.title}\" (${target.equipmentBadgeLabel()})?",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "• All ${detail.sessions.size} past workout session(s) and PRs will move to \"${target.title}\" (preserving historical set volumes).\n" +
                            "• Saved routines using \"${tpl.title}\" will automatically update.\n" +
                            "• \"${tpl.title}\" will be removed as a duplicate.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targetId = target.id
                        pendingMergeTarget = null
                        onMergeInto(tpl.id, targetId)
                    }
                ) { Text("Merge Exercises") }
            },
            dismissButton = {
                TextButton(onClick = { pendingMergeTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PrTile(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ExerciseHistoryCard(session: ExerciseHistorySession) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = session.workoutTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (session.isRecovery) {
                            RecoveryBadge()
                        }
                    }
                    Text(
                        text = Formatters.dayWithDow(session.startEpochMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (session.totalVolumeLb > 0L) {
                        Text(
                            text = "${Formatters.commaLong(session.totalVolumeLb)} lb",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (session.bestE1rmLb != null) {
                        Text(
                            text = "e1RM ${session.bestE1rmLb} lb",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (session.isRecovery) {
                        Text(
                            text = "Excluded from e1RM",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChartPalette.SeriesTeal
                        )
                    }
                }
            }

            session.notes?.let { n ->
                Text(
                    text = "Note: $n",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider()

            session.sets.forEachIndexed { idx, s ->
                val isRecSet = s.setType.equals("recovery", true)
                val tag = when {
                    s.setType.equals("warmup", true) -> "W"
                    s.setType.equals("dropset", true) -> "D"
                    s.setType.equals("failure", true) -> "F"
                    isRecSet -> "R"
                    else -> "${idx + 1}"
                }
                val sideStr = s.side?.let { " [$it]" }.orEmpty()
                val setStr = buildString {
                    append(Formatters.weightLb(s.weightLb))
                    when {
                        s.reps != null -> append(" × ${s.reps}")
                        s.durationSeconds != null -> append(" · ${s.durationSeconds}s")
                    }
                    s.rpe?.let { append(" @ RPE $it") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$tag$sideStr  $setStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isRecSet) ChartPalette.SeriesTeal else MaterialTheme.colorScheme.onSurface
                    )
                    if (s.volumeLb > 0L) {
                        Text(
                            text = "${Formatters.commaLong(s.volumeLb)} lb",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CloneToEquipmentDialog(
    sourceTitle: String,
    sourceEquipment: ExerciseEquipment,
    onDismiss: () -> Unit,
    onClone: (
        newEquipment: ExerciseEquipment,
        newTonalAttachment: TonalAttachment?,
        newVariantTag: String?,
        newTitle: String?
    ) -> Unit
) {
    var title by remember { mutableStateOf(ExerciseCatalogClassifier.cleanDisplayTitleForClone(sourceTitle)) }
    var targetEq by remember {
        mutableStateOf(
            if (sourceEquipment == ExerciseEquipment.TONAL) ExerciseEquipment.CABLE else ExerciseEquipment.TONAL
        )
    }
    var attachment by remember { mutableStateOf(TonalAttachment.HANDLES) }
    var variantTag by remember { mutableStateOf("") }

    val previewBasis = LoadBasis.defaultFor(
        equipment = targetEq,
        tonalAttachment = if (targetEq == ExerciseEquipment.TONAL) attachment else null
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clone to Another Equipment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Creates an independent sibling exercise with isolated weights, history, and PRs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Movement Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Target Equipment", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExerciseEquipment.entries.forEach { eq ->
                        FilterChip(
                            selected = targetEq == eq,
                            onClick = { targetEq = eq },
                            label = { Text(eq.displayLabel) }
                        )
                    }
                }
                if (targetEq == ExerciseEquipment.TONAL) {
                    Text("Tonal Attachment", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TonalAttachment.entries.forEach { att ->
                            FilterChip(
                                selected = attachment == att,
                                onClick = { attachment = att },
                                label = { Text(att.displayLabel) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = variantTag,
                    onValueChange = { variantTag = it },
                    label = { Text("Variant Tag (optional)") },
                    placeholder = { Text("e.g. Commercial Gym, Neutral Grip") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Auto volume rule: ${previewBasis.displayLabel} (${previewBasis.volumeFormulaDescription})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onClone(
                        targetEq,
                        if (targetEq == ExerciseEquipment.TONAL) attachment else null,
                        variantTag.trim().ifBlank { null },
                        title.trim().ifBlank { null }
                    )
                },
                enabled = title.trim().isNotBlank()
            ) {
                Text("Create Copy")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
