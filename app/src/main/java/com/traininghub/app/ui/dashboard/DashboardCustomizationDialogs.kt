package com.traininghub.app.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.domain.model.DashboardLayoutPreferences
import com.traininghub.app.domain.model.DashboardSectionId
import com.traininghub.app.domain.model.ExercisePrSummary
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.TrackedMainLift
import com.traininghub.app.domain.model.equipmentBadgeLabel
import com.traininghub.app.domain.model.loadBasisEnum
import com.traininghub.app.domain.model.muscleEnum
import com.traininghub.app.ui.theme.ChartPalette

@Composable
fun CustomizeDashboardDialog(
    preferences: DashboardLayoutPreferences,
    onMoveSection: (DashboardSectionId, Int) -> Unit,
    onToggleSectionHidden: (DashboardSectionId) -> Unit,
    onToggleSectionCollapsed: (DashboardSectionId) -> Unit,
    onSetRecentCounts: (ridesCount: Int?, workoutsCount: Int?, hcActivitiesCount: Int?) -> Unit,
    onOpenEditMainLifts: () -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val ordered = remember(preferences.sectionOrder) { preferences.orderedSections() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Customize Dashboard")
                Text(
                    text = "Reorder, show/hide, or collapse sections and adjust list lengths.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Sections & order",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ordered.forEachIndexed { idx, section ->
                        val isVisible = !preferences.isHidden(section)
                        val isCollapsed = preferences.isCollapsed(section)
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(
                                alpha = if (isVisible) 0.5f else 0.25f
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = section.displayTitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isVisible) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            !isVisible -> "Hidden"
                                            isCollapsed -> "Collapsed · tap to expand on Dashboard"
                                            else -> section.subtitle
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isVisible) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (isCollapsed) "Expand" else "Collapse",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier
                                                    .clickable { onToggleSectionCollapsed(section) }
                                                    .padding(top = 2.dp, bottom = 2.dp, end = 4.dp)
                                            )
                                            if (section == DashboardSectionId.MAIN_LIFTS) {
                                                Text(
                                                    text = "· Edit lifts (${preferences.trackedMainLifts.size})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier
                                                        .clickable {
                                                            onDismiss()
                                                            onOpenEditMainLifts()
                                                        }
                                                        .padding(vertical = 2.dp)
                                                )
                                            }
                                            if (section == DashboardSectionId.PINNED_REPORTS) {
                                                Text(
                                                    text = "· ${preferences.pinnedReportIds.size} pinned",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    IconButton(
                                        onClick = { onMoveSection(section, -1) },
                                        enabled = idx > 0,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowUp,
                                            contentDescription = "Move up",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMoveSection(section, +1) },
                                        enabled = idx < ordered.lastIndex,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowDown,
                                            contentDescription = "Move down",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(4.dp))
                                Switch(
                                    checked = isVisible,
                                    onCheckedChange = { onToggleSectionHidden(section) }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Items shown on Dashboard",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                RecentCountSelectorRow(
                    label = "Recent workouts",
                    selected = preferences.recentWorkoutsCount,
                    onSelect = { onSetRecentCounts(null, it, null) }
                )
                RecentCountSelectorRow(
                    label = "Air-bike rides",
                    selected = preferences.recentRidesCount,
                    onSelect = { onSetRecentCounts(it, null, null) }
                )
                RecentCountSelectorRow(
                    label = "Health Connect activities",
                    selected = preferences.recentHcActivitiesCount,
                    onSelect = { onSetRecentCounts(null, null, it) }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onResetDefaults) {
                Text("Reset defaults")
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun RecentCountSelectorRow(
    label: String,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DashboardLayoutPreferences.PRESET_RECENT_COUNTS.forEach { count ->
                FilterChip(
                    selected = selected == count,
                    onClick = { onSelect(count) },
                    label = { Text("$count") }
                )
            }
        }
    }
}

@Composable
fun EditMainLiftsDialog(
    currentLifts: List<TrackedMainLift>,
    templates: List<ExerciseTemplateEntity>,
    prSummaries: Map<String, ExercisePrSummary>,
    onSave: (List<TrackedMainLift>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedLifts by remember(currentLifts) { mutableStateOf(currentLifts) }
    var searchQuery by remember { mutableStateOf("") }
    var editingLabelIndex by remember { mutableStateOf<Int?>(null) }
    var labelDraft by remember { mutableStateOf("") }

    val selectedKeys = remember(selectedLifts) {
        selectedLifts.map { it.stableKey() }.toSet()
    }
    val selectedTitlesLower = remember(selectedLifts) {
        selectedLifts.map { it.exerciseTitle.lowercase().trim() }.toSet()
    }

    val eligibleTemplates = remember(templates, prSummaries, searchQuery, selectedKeys, selectedTitlesLower) {
        val q = searchQuery.trim().lowercase()
        templates
            .asSequence()
            .filter { !it.isArchived }
            .filter { tpl ->
                val basis = tpl.loadBasisEnum()
                basis != LoadBasis.DURATION_ONLY && basis != LoadBasis.REPS_ONLY
            }
            .filter { tpl ->
                tpl.id !in selectedKeys && tpl.title.lowercase().trim() !in selectedTitlesLower
            }
            .filter { tpl ->
                if (q.isBlank()) true
                else tpl.title.lowercase().contains(q) ||
                    tpl.muscleEnum().displayLabel.lowercase().contains(q) ||
                    tpl.equipmentBadgeLabel().lowercase().contains(q)
            }
            .sortedWith(
                compareByDescending<ExerciseTemplateEntity> {
                    (prSummaries[it.id]?.totalWorkingSets ?: 0) > 0
                }.thenByDescending {
                    prSummaries[it.id]?.totalWorkingSets ?: 0
                }.thenBy { it.title.lowercase() }
            )
            .toList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Main Lift Progress")
                Text(
                    text = "Choose up to ${DashboardLayoutPreferences.MAX_TRACKED_MAIN_LIFTS} weighted exercises to track e1RM progression.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Selected (${selectedLifts.size}/${DashboardLayoutPreferences.MAX_TRACKED_MAIN_LIFTS})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                if (selectedLifts.isEmpty()) {
                    Text(
                        text = "No lifts selected yet. Pick exercises below to plot their e1RM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        selectedLifts.forEachIndexed { idx, lift ->
                            val dotColor = ChartPalette.MainLiftColors.getOrElse(idx) { ChartPalette.SeriesBlue }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(dotColor, CircleShape)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = lift.displayLabel,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!lift.displayLabel.equals(lift.exerciseTitle, ignoreCase = true)) {
                                            Text(
                                                text = lift.exerciseTitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            editingLabelIndex = idx
                                            labelDraft = lift.displayLabel
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = "Edit chart label",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (idx > 0) {
                                                selectedLifts = selectedLifts.toMutableList().apply {
                                                    val item = removeAt(idx)
                                                    add(idx - 1, item)
                                                }
                                            }
                                        },
                                        enabled = idx > 0,
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowUp,
                                            contentDescription = "Move up",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (idx < selectedLifts.lastIndex) {
                                                selectedLifts = selectedLifts.toMutableList().apply {
                                                    val item = removeAt(idx)
                                                    add(idx + 1, item)
                                                }
                                            }
                                        },
                                        enabled = idx < selectedLifts.lastIndex,
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowDown,
                                            contentDescription = "Move down",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            selectedLifts = selectedLifts.toMutableList().apply { removeAt(idx) }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove lift",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search exercises to add...") },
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

                val canAddMore = selectedLifts.size < DashboardLayoutPreferences.MAX_TRACKED_MAIN_LIFTS
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 120.dp, max = 210.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (eligibleTemplates.isEmpty()) {
                        item {
                            Text(
                                text = "No matching exercises found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    } else {
                        items(eligibleTemplates.take(60), key = { it.id }) { tpl ->
                            val setsLogged = prSummaries[tpl.id]?.totalWorkingSets ?: 0
                            val bestE1rm = prSummaries[tpl.id]?.bestE1rmLb
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = canAddMore) {
                                        selectedLifts = selectedLifts + TrackedMainLift(
                                            templateId = tpl.id,
                                            exerciseTitle = tpl.title,
                                            displayLabel = DashboardLayoutPreferences.suggestShortLabel(tpl.title)
                                        )
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tpl.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = buildList {
                                        add(tpl.equipmentBadgeLabel())
                                        add(tpl.muscleEnum().displayLabel)
                                        if (bestE1rm != null) add("Best e1RM $bestE1rm lb")
                                        else if (setsLogged > 0) add("$setsLogged sets")
                                    }.joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add lift",
                                    tint = if (canAddMore) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        selectedLifts = DashboardLayoutPreferences.DEFAULT_TRACKED_MAIN_LIFTS
                    }
                ) {
                    Text("Defaults")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(selectedLifts)
                    onDismiss()
                }
            ) {
                Text("Save")
            }
        }
    )

    val editIdx = editingLabelIndex
    if (editIdx != null && editIdx in selectedLifts.indices) {
        val target = selectedLifts[editIdx]
        AlertDialog(
            onDismissRequest = { editingLabelIndex = null },
            title = { Text("Short Chart Label") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = target.exerciseTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = labelDraft,
                        onValueChange = { labelDraft = it },
                        label = { Text("Display label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { editingLabelIndex = null }) { Text("Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = labelDraft.trim().ifBlank {
                            DashboardLayoutPreferences.suggestShortLabel(target.exerciseTitle)
                        }
                        selectedLifts = selectedLifts.toMutableList().apply {
                            this[editIdx] = target.copy(displayLabel = clean)
                        }
                        editingLabelIndex = null
                    }
                ) { Text("Update") }
            }
        )
    }
}
