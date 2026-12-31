package com.traininghub.app.ui.exercises

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.repository.ExerciseCatalogClassifier
import com.traininghub.app.domain.model.ExerciseEquipment
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.ExerciseSource
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.MuscleGroup
import com.traininghub.app.domain.model.TonalAttachment
import com.traininghub.app.domain.model.equipmentBadgeLabel
import com.traininghub.app.domain.model.equipmentEnum
import com.traininghub.app.domain.model.loadBasisEnum
import com.traininghub.app.domain.model.muscleEnum
import com.traininghub.app.domain.model.tonalAttachmentEnum
import com.traininghub.app.ui.components.Formatters
import com.traininghub.app.ui.components.TrainingHubTopBar
import com.traininghub.app.ui.theme.ChartPalette

private enum class LibraryFilter(val label: String) {
    ALL("All"),
    USED("Used"),
    TONAL("Tonal"),
    FREE_WEIGHT("Free Weight"),
    BODYWEIGHT("Bodyweight"),
    CABLE_MACHINE("Cable / Machine"),
    CUSTOM("Custom")
}

@Composable
fun ExerciseLibraryScreen(
    templates: List<ExerciseTemplateEntity>,
    prSummaries: Map<String, ExercisePrSummary>,
    statusMessage: String?,
    showTonalPack: Boolean = true,
    onToggleTonalPack: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onSelectExercise: (String) -> Unit,
    onCleanLegacyTonalTitles: () -> Unit = {},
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
    ) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(LibraryFilter.ALL) }
    var selectedMuscle by remember { mutableStateOf<MuscleGroup?>(null) }
    var muscleMenuExpanded by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showCleanTonalDialog by remember { mutableStateOf(false) }

    val activeCount = remember(templates) { templates.count { !it.isArchived } }
    val tonalCount = remember(templates) {
        templates.count { !it.isArchived && it.equipmentEnum() == ExerciseEquipment.TONAL }
    }
    val legacyTonalTemplates = remember(templates) {
        templates.filter { ExerciseCatalogClassifier.hasLegacyTonalSuffix(it) }
    }

    val filtered = remember(templates, prSummaries, query, selectedFilter, selectedMuscle, showArchived) {
        val q = query.trim().lowercase()
        templates
            .asSequence()
            .filter { showArchived || !it.isArchived }
            .filter { tpl ->
                when (selectedFilter) {
                    LibraryFilter.ALL -> true
                    LibraryFilter.USED -> (prSummaries[tpl.id]?.totalSessions ?: 0) > 0
                    LibraryFilter.TONAL -> tpl.equipmentEnum() == ExerciseEquipment.TONAL
                    LibraryFilter.FREE_WEIGHT -> tpl.equipmentEnum().filterGroup == "Free Weight"
                    LibraryFilter.BODYWEIGHT -> tpl.equipmentEnum() == ExerciseEquipment.BODYWEIGHT
                    LibraryFilter.CABLE_MACHINE -> tpl.equipmentEnum().filterGroup == "Cable / Machine"
                    LibraryFilter.CUSTOM -> tpl.source == ExerciseSource.LOCAL || tpl.isCustom
                }
            }
            .filter { tpl ->
                selectedMuscle == null || tpl.muscleEnum() == selectedMuscle
            }
            .filter { tpl ->
                if (q.isBlank()) true
                else {
                    tpl.title.lowercase().contains(q) ||
                        tpl.equipmentBadgeLabel().lowercase().contains(q) ||
                        tpl.muscleEnum().displayLabel.lowercase().contains(q) ||
                        (tpl.variantTag?.lowercase()?.contains(q) == true) ||
                        (tpl.notes?.lowercase()?.contains(q) == true)
                }
            }
            .sortedWith(
                compareByDescending<ExerciseTemplateEntity> { prSummaries[it.id]?.lastPerformedMs ?: 0L }
                    .thenBy { it.title.lowercase() }
                    .thenBy { it.equipmentBadgeLabel().lowercase() }
            )
            .toList()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TrainingHubTopBar(
                title = "Exercise Library",
                subtitle = if (showTonalPack || tonalCount > 0) {
                    "$activeCount exercises · $tonalCount Tonal"
                } else {
                    "$activeCount exercises · Free Weights, Bodyweight, Cable & Machine"
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (legacyTonalTemplates.isNotEmpty()) {
                        IconButton(onClick = { showCleanTonalDialog = true }) {
                            Icon(
                                Icons.Default.CleaningServices,
                                contentDescription = "Clean legacy Tonal titles",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(onClick = { showArchived = !showArchived }) {
                        Icon(
                            Icons.Default.Inventory2,
                            contentDescription = if (showArchived) "Hide archived" else "Show archived",
                            tint = if (showArchived) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "New Exercise")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Search & Filter Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!statusMessage.isNullOrBlank()) {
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

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search exercises, Tonal, barbell, muscle...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LibraryFilter.entries
                        .filter { it != LibraryFilter.TONAL || showTonalPack || tonalCount > 0 }
                        .forEach { f ->
                            FilterChip(
                                selected = selectedFilter == f,
                                onClick = { selectedFilter = f },
                                label = { Text(f.label) }
                            )
                        }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box {
                        OutlinedButton(
                            onClick = { muscleMenuExpanded = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = selectedMuscle?.displayLabel?.let { "Muscle: $it" } ?: "Muscle: All",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        DropdownMenu(
                            expanded = muscleMenuExpanded,
                            onDismissRequest = { muscleMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All Muscles") },
                                onClick = {
                                    selectedMuscle = null
                                    muscleMenuExpanded = false
                                }
                            )
                            MuscleGroup.entries.forEach { m ->
                                DropdownMenuItem(
                                    text = { Text(m.displayLabel) },
                                    onClick = {
                                        selectedMuscle = m
                                        muscleMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    FilterChip(
                        selected = showTonalPack,
                        onClick = {
                            val next = !showTonalPack
                            if (!next && selectedFilter == LibraryFilter.TONAL) {
                                selectedFilter = LibraryFilter.ALL
                            }
                            onToggleTonalPack(next)
                        },
                        label = { Text(if (showTonalPack) "Tonal Pack: On" else "Tonal Pack: Off") }
                    )

                    Spacer(Modifier.weight(1f))

                    Text(
                        text = "${filtered.size} shown" + if (showArchived) " (incl. archived)" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (legacyTonalTemplates.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCleanTonalDialog = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.CleaningServices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${legacyTonalTemplates.size} Tonal exercises still have \"- Tonal\" in the name. Tap to clean titles everywhere.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("No matching exercises", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Adjust filters or tap + to add a custom Free Weight, Bodyweight, or Tonal movement.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { tpl ->
                        val pr = prSummaries[tpl.id]
                        ExerciseListCard(
                            template = tpl,
                            prSummary = pr,
                            onClick = { onSelectExercise(tpl.id) }
                        )
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }

    if (showCleanTonalDialog) {
        AlertDialog(
            onDismissRequest = { showCleanTonalDialog = false },
            title = { Text("Clean Legacy Tonal Titles?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Removes redundant \"- Tonal\" / \"(Tonal)\" text from ${legacyTonalTemplates.size} Tonal exercises (your Tonal equipment badge remains). Updates past workout logs and saved routines automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            legacyTonalTemplates.take(6).forEach { tpl ->
                                Text(
                                    text = "${tpl.title}  →  ${ExerciseCatalogClassifier.cleanLegacyTonalTitle(tpl.title)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (legacyTonalTemplates.size > 6) {
                                Text(
                                    text = "+ ${legacyTonalTemplates.size - 6} more…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCleanTonalDialog = false
                        onCleanLegacyTonalTitles()
                    }
                ) { Text("Clean Titles") }
            },
            dismissButton = {
                TextButton(onClick = { showCleanTonalDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCreateDialog) {
        ExerciseEditorDialog(
            initial = null,
            onDismiss = { showCreateDialog = false },
            onSave = { title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, applyToPast ->
                onSaveExercise(null, title, eq, att, variant, muscle, basis, bwFactor, barLb, restSec, notes, applyToPast)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun ExerciseListCard(
    template: ExerciseTemplateEntity,
    prSummary: ExercisePrSummary?,
    onClick: () -> Unit
) {
    val eq = template.equipmentEnum()
    val badgeColor = equipmentBadgeColor(eq)
    val basis = template.loadBasisEnum()

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (template.isArchived) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = template.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                EquipmentPill(label = template.equipmentBadgeLabel(), color = badgeColor)
            }

            Spacer(Modifier.height(5.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val variantPart = template.variantTag?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                val archivedPart = if (template.isArchived) " · Archived" else ""
                Text(
                    text = "${template.muscleEnum().displayLabel}$variantPart · ${basis.inputHint}$archivedPart",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (prSummary != null && prSummary.totalSessions > 0) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.EmojiEvents,
                        contentDescription = null,
                        tint = ChartPalette.SeriesGold,
                        modifier = Modifier.size(14.dp)
                    )
                    val prText = buildList {
                        prSummary.heaviestWeightLb?.let { w ->
                            val suffix = if (basis == LoadBasis.PER_HAND_BILATERAL) "/hand" else ""
                            add("Max ${Formatters.weightLb(w)}$suffix")
                        }
                        prSummary.bestE1rmLb?.let { add("e1RM ${it} lb") }
                        if (prSummary.heaviestWeightLb == null && prSummary.bestReps != null) {
                            add("Best ${prSummary.bestReps} reps")
                        }
                        add("${prSummary.totalSessions} ${if (prSummary.totalSessions == 1) "session" else "sessions"}")
                    }.joinToString(" · ")
                    Text(
                        text = prText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun EquipmentPill(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

fun equipmentBadgeColor(eq: ExerciseEquipment): Color = when (eq) {
    ExerciseEquipment.TONAL -> ChartPalette.SeriesViolet
    ExerciseEquipment.BARBELL, ExerciseEquipment.TRAP_BAR, ExerciseEquipment.EZ_BAR -> ChartPalette.SeriesEmerald
    ExerciseEquipment.DUMBBELL, ExerciseEquipment.KETTLEBELL -> ChartPalette.SeriesBlue
    ExerciseEquipment.BODYWEIGHT -> ChartPalette.SeriesOrange
    ExerciseEquipment.CABLE, ExerciseEquipment.MACHINE -> ChartPalette.SeriesTeal
    ExerciseEquipment.BAND, ExerciseEquipment.OTHER -> ChartPalette.ReferenceLine
}

@Composable
fun ExerciseEditorDialog(
    initial: ExerciseTemplateEntity?,
    prefillTitle: String? = null,
    onDismiss: () -> Unit,
    onSave: (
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
    ) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title ?: prefillTitle.orEmpty()) }
    var equipment by remember { mutableStateOf(initial?.equipmentEnum() ?: ExerciseEquipment.TONAL) }
    var tonalAttachment by remember {
        mutableStateOf(initial?.tonalAttachmentEnum() ?: TonalAttachment.HANDLES)
    }
    var variantTag by remember { mutableStateOf(initial?.variantTag.orEmpty()) }
    var primaryMuscle by remember { mutableStateOf(initial?.muscleEnum() ?: MuscleGroup.CHEST) }
    var loadBasis by remember {
        mutableStateOf(
            initial?.loadBasisEnum()?.takeIf { it != LoadBasis.LEGACY_HEVY }
                ?: LoadBasis.defaultFor(equipment, tonalAttachment)
        )
    }
    var bwFactorText by remember {
        mutableStateOf((initial?.bodyweightFactor ?: 1.0).toString())
    }
    var implementLbText by remember {
        mutableStateOf(initial?.implementWeightLb?.let {
            if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
        }.orEmpty())
    }
    var restSecText by remember {
        mutableStateOf((initial?.defaultRestSeconds ?: 90).toString())
    }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var applyToPastSets by remember { mutableStateOf(false) }

    var muscleMenuExpanded by remember { mutableStateOf(false) }
    var basisMenuExpanded by remember { mutableStateOf(false) }

    val isBodyweightBasis = loadBasis in setOf(
        LoadBasis.BODYWEIGHT_ONLY,
        LoadBasis.BODYWEIGHT_WEIGHTED,
        LoadBasis.BODYWEIGHT_ASSISTED
    )
    val showBarWeight = equipment in setOf(
        ExerciseEquipment.BARBELL,
        ExerciseEquipment.TRAP_BAR,
        ExerciseEquipment.EZ_BAR
    )

    fun applySmartDefaultsForEquipment(newEq: ExerciseEquipment, newAtt: TonalAttachment?) {
        equipment = newEq
        if (newEq == ExerciseEquipment.TONAL) {
            tonalAttachment = newAtt ?: TonalAttachment.HANDLES
        }
        val autoBasis = LoadBasis.defaultFor(newEq, if (newEq == ExerciseEquipment.TONAL) tonalAttachment else null)
        loadBasis = autoBasis
        if (initial == null || implementLbText.isBlank()) {
            implementLbText = when (newEq) {
                ExerciseEquipment.TRAP_BAR -> "56"
                ExerciseEquipment.BARBELL -> "45"
                ExerciseEquipment.EZ_BAR -> "25"
                else -> ""
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New Exercise" else "Edit Exercise") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Movement Name") },
                    placeholder = { Text("e.g. Bicep Curl, Pull-Up, Bench Press") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Equipment / Platform", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExerciseEquipment.entries.forEach { eq ->
                        FilterChip(
                            selected = equipment == eq,
                            onClick = { applySmartDefaultsForEquipment(eq, tonalAttachment) },
                            label = { Text(eq.displayLabel) }
                        )
                    }
                }

                if (equipment == ExerciseEquipment.TONAL) {
                    Text("Tonal Attachment", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TonalAttachment.entries.forEach { att ->
                            FilterChip(
                                selected = tonalAttachment == att,
                                onClick = {
                                    tonalAttachment = att
                                    loadBasis = LoadBasis.defaultFor(ExerciseEquipment.TONAL, att)
                                },
                                label = { Text(att.displayLabel) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = variantTag,
                    onValueChange = { variantTag = it },
                    label = { Text("Variant Tag (optional)") },
                    placeholder = { Text("e.g. Rogue TB-3, Gym Cable, Neutral Grip") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Primary Muscle Group dropdown
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { muscleMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Primary Muscle: ${primaryMuscle.displayLabel}")
                    }
                    DropdownMenu(
                        expanded = muscleMenuExpanded,
                        onDismissRequest = { muscleMenuExpanded = false }
                    ) {
                        MuscleGroup.entries.forEach { m ->
                            DropdownMenuItem(
                                text = { Text(m.displayLabel) },
                                onClick = {
                                    primaryMuscle = m
                                    muscleMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                // Explicit Include/Exclude from Volume toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Count toward lifting volume", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = if (loadBasis.countsTowardVolume()) {
                                "Included in session & weekly volume totals"
                            } else {
                                "Excluded (0 lb volume — e.g. hanging raises, core, planks)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = loadBasis.countsTowardVolume(),
                        onCheckedChange = { include ->
                            if (!include) {
                                loadBasis = if (loadBasis == LoadBasis.DURATION_ONLY || loadBasis == LoadBasis.WEIGHT_DURATION) {
                                    loadBasis
                                } else {
                                    LoadBasis.REPS_ONLY
                                }
                                bwFactorText = "0.0"
                            } else {
                                loadBasis = LoadBasis.defaultFor(
                                    equipment = equipment,
                                    tonalAttachment = if (equipment == ExerciseEquipment.TONAL) tonalAttachment else null
                                )
                                if (bwFactorText.toDoubleOrNull() == 0.0) {
                                    bwFactorText = "1.0"
                                }
                            }
                        }
                    )
                }

                // Load & Volume Rule dropdown
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { basisMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Volume Rule: ${loadBasis.displayLabel}")
                        }
                        DropdownMenu(
                            expanded = basisMenuExpanded,
                            onDismissRequest = { basisMenuExpanded = false }
                        ) {
                            LoadBasis.selectableValues.forEach { b ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(b.displayLabel, fontWeight = FontWeight.Medium)
                                            Text(
                                                b.volumeFormulaDescription,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        loadBasis = b
                                        if (b == LoadBasis.REPS_ONLY || b == LoadBasis.DURATION_ONLY) {
                                            bwFactorText = "0.0"
                                        }
                                        basisMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Text(
                        text = "Formula: ${loadBasis.volumeFormulaDescription} (input: ${loadBasis.inputHint})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (isBodyweightBasis) {
                    OutlinedTextField(
                        value = bwFactorText,
                        onValueChange = { bwFactorText = it },
                        label = { Text("Bodyweight Factor (0.0 – 1.0)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("1.0" to "100% Pull-Up/Dip", "0.65" to "65% Push-Up", "0.6" to "60% Row", "0.0" to "0% Core").forEach { (valStr, lbl) ->
                            FilterChip(
                                selected = bwFactorText == valStr,
                                onClick = { bwFactorText = valStr },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }

                if (showBarWeight) {
                    OutlinedTextField(
                        value = implementLbText,
                        onValueChange = { implementLbText = it },
                        label = { Text("Bar / Implement Weight (lb, optional)") },
                        placeholder = { Text("45 Olympic · 56 Rogue TB-3 · 25 EZ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = restSecText,
                    onValueChange = { restSecText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Default Rest Timer (sec)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(60, 90, 120, 150, 180).forEach { sec ->
                        FilterChip(
                            selected = restSecText == sec.toString(),
                            onClick = { restSecText = sec.toString() },
                            label = { Text("${sec}s") }
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Pinned Setup / Coaching Notes (optional)") },
                    placeholder = { Text("e.g. Tonal arm middle, 2 clicks down; include 56 lb bar") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                if (initial != null) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Also recalculate past workouts",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Apply this volume rule to already-logged sets for this exercise",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = applyToPastSets,
                            onCheckedChange = { applyToPastSets = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bwFactor = bwFactorText.toDoubleOrNull()?.coerceIn(0.0, 1.5) ?: 1.0
                    val barLb = implementLbText.toDoubleOrNull()?.takeIf { it > 0.0 }
                    val restSec = restSecText.toIntOrNull()?.coerceIn(15, 600) ?: 90
                    onSave(
                        title.trim(),
                        equipment,
                        if (equipment == ExerciseEquipment.TONAL) tonalAttachment else null,
                        variantTag.trim().ifBlank { null },
                        primaryMuscle,
                        loadBasis,
                        bwFactor,
                        barLb,
                        restSec,
                        notes.trim().ifBlank { null },
                        applyToPastSets
                    )
                },
                enabled = title.trim().isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
