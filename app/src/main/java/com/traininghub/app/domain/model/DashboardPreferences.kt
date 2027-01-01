package com.traininghub.app.domain.model

import com.traininghub.app.TrainingConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class DashboardSectionId(
    val key: String,
    val displayTitle: String,
    val subtitle: String
) {
    QUICK_LAUNCHERS(
        key = "quick_launchers",
        displayTitle = "Quick Launchers",
        subtitle = "Start Workout & REP Strive Air Bike cards"
    ),
    SUMMARY_KPIS(
        key = "summary_kpis",
        displayTitle = "28-Day Summary & KPIs",
        subtitle = "Sessions, rides, avg duration & working sets"
    ),
    PINNED_REPORTS(
        key = "pinned_reports",
        displayTitle = "Pinned Reports",
        subtitle = "Saved AI reports pinned to your Dashboard"
    ),
    MAIN_LIFTS(
        key = "main_lifts",
        displayTitle = "Main Lift Progress",
        subtitle = "e1RM progression chart & best/latest summary"
    ),
    WEEKLY_VOLUME(
        key = "weekly_volume",
        displayTitle = "Weekly Volume & Frequency",
        subtitle = "Monday-start sessions & weekly volume charts"
    ),
    AIR_BIKE(
        key = "air_bike",
        displayTitle = "Air-Bike Intervals",
        subtitle = "Sprint RPM/power charts & recent rides"
    ),
    RECENT_WORKOUTS(
        key = "recent_workouts",
        displayTitle = "Recent Workouts",
        subtitle = "Completed lifting sessions & HR curves"
    ),
    RECOVERY_HEALTH(
        key = "recovery_health",
        displayTitle = "Recovery & Daily Activity",
        subtitle = "Health Connect sleep, RHR, HRV, steps & activities"
    );

    companion object {
        fun fromKey(key: String): DashboardSectionId? = entries.firstOrNull { it.key == key }
    }
}

@Serializable
data class TrackedMainLift(
    val templateId: String? = null,
    val exerciseTitle: String,
    val displayLabel: String
) {
    fun stableKey(): String = templateId?.takeIf { it.isNotBlank() } ?: "title:${exerciseTitle.lowercase().trim()}"
}

@Serializable
data class DashboardLayoutPreferences(
    val sectionOrder: List<String> = DEFAULT_SECTION_ORDER,
    val hiddenSections: Set<String> = emptySet(),
    val collapsedSections: Set<String> = setOf(DashboardSectionId.RECOVERY_HEALTH.key),
    val recentRidesCount: Int = DEFAULT_RECENT_RIDES_COUNT,
    val recentWorkoutsCount: Int = DEFAULT_RECENT_WORKOUTS_COUNT,
    val recentHcActivitiesCount: Int = DEFAULT_RECENT_HC_ACTIVITIES_COUNT,
    val trackedMainLifts: List<TrackedMainLift> = DEFAULT_TRACKED_MAIN_LIFTS,
    val hasCustomizedMainLifts: Boolean = false,
    val pinnedReportIds: List<String> = emptyList()
) {
    fun orderedSections(): List<DashboardSectionId> {
        val seen = linkedSetOf<DashboardSectionId>()
        sectionOrder.forEach { key ->
            DashboardSectionId.fromKey(key)?.let { seen += it }
        }
        DashboardSectionId.entries.forEach { seen += it }
        return seen.toList()
    }

    fun isHidden(section: DashboardSectionId): Boolean = section.key in hiddenSections

    fun isCollapsed(section: DashboardSectionId): Boolean = section.key in collapsedSections

    fun isReportPinned(reportId: String): Boolean = reportId in pinnedReportIds

    fun normalized(): DashboardLayoutPreferences {
        val validKeys = DashboardSectionId.entries.map { it.key }.toSet()
        val cleanOrder = orderedSections().map { it.key }
        val cleanHidden = hiddenSections.filterTo(linkedSetOf()) { it in validKeys }
        val cleanCollapsed = collapsedSections.filterTo(linkedSetOf()) { it in validKeys }
        val cleanPinned = pinnedReportIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()

        val dedupedLifts = mutableListOf<TrackedMainLift>()
        val seenKeys = mutableSetOf<String>()
        for (lift in trackedMainLifts) {
            val cleanTitle = lift.exerciseTitle.trim()
            if (cleanTitle.isBlank()) continue
            val cleanId = lift.templateId?.trim()?.takeIf { it.isNotBlank() }
            val cleanLabel = lift.displayLabel.trim().ifBlank { suggestShortLabel(cleanTitle) }
            val normalizedLift = TrackedMainLift(
                templateId = cleanId,
                exerciseTitle = cleanTitle,
                displayLabel = cleanLabel
            )
            if (seenKeys.add(normalizedLift.stableKey())) {
                dedupedLifts += normalizedLift
            }
            if (dedupedLifts.size >= MAX_TRACKED_MAIN_LIFTS) break
        }

        val finalLifts = if (dedupedLifts.isEmpty() && !hasCustomizedMainLifts) {
            DEFAULT_TRACKED_MAIN_LIFTS
        } else {
            dedupedLifts
        }

        return copy(
            sectionOrder = cleanOrder,
            hiddenSections = cleanHidden,
            collapsedSections = cleanCollapsed,
            recentRidesCount = recentRidesCount.coerceIn(MIN_RECENT_COUNT, MAX_RECENT_COUNT),
            recentWorkoutsCount = recentWorkoutsCount.coerceIn(MIN_RECENT_COUNT, MAX_RECENT_COUNT),
            recentHcActivitiesCount = recentHcActivitiesCount.coerceIn(MIN_RECENT_COUNT, MAX_RECENT_COUNT),
            trackedMainLifts = finalLifts,
            pinnedReportIds = cleanPinned
        )
    }

    fun moveSection(section: DashboardSectionId, direction: Int): DashboardLayoutPreferences {
        val current = orderedSections().toMutableList()
        val idx = current.indexOf(section)
        if (idx < 0) return this
        val target = (idx + direction).coerceIn(0, current.lastIndex)
        if (target == idx) return this
        val item = current.removeAt(idx)
        current.add(target, item)
        return copy(sectionOrder = current.map { it.key }).normalized()
    }

    fun toggleSectionHidden(section: DashboardSectionId): DashboardLayoutPreferences {
        val updated = hiddenSections.toMutableSet()
        if (!updated.add(section.key)) updated.remove(section.key)
        return copy(hiddenSections = updated).normalized()
    }

    fun toggleSectionCollapsed(section: DashboardSectionId): DashboardLayoutPreferences {
        val updated = collapsedSections.toMutableSet()
        if (!updated.add(section.key)) updated.remove(section.key)
        return copy(collapsedSections = updated).normalized()
    }

    fun togglePinnedReport(reportId: String): DashboardLayoutPreferences {
        val clean = reportId.trim()
        if (clean.isBlank()) return this
        val updated = pinnedReportIds.toMutableList()
        return if (updated.remove(clean)) {
            copy(pinnedReportIds = updated).normalized()
        } else {
            updated += clean
            val unhidden = hiddenSections - DashboardSectionId.PINNED_REPORTS.key
            copy(pinnedReportIds = updated, hiddenSections = unhidden).normalized()
        }
    }

    fun unpinReport(reportId: String): DashboardLayoutPreferences {
        val clean = reportId.trim()
        if (clean !in pinnedReportIds) return this
        return copy(pinnedReportIds = pinnedReportIds - clean).normalized()
    }

    fun movePinnedReport(reportId: String, direction: Int): DashboardLayoutPreferences {
        val current = pinnedReportIds.toMutableList()
        val idx = current.indexOf(reportId)
        if (idx < 0) return this
        val target = (idx + direction).coerceIn(0, current.lastIndex)
        if (target == idx) return this
        val item = current.removeAt(idx)
        current.add(target, item)
        return copy(pinnedReportIds = current).normalized()
    }

    companion object {
        const val MAX_TRACKED_MAIN_LIFTS = 6
        const val MIN_RECENT_COUNT = 1
        const val MAX_RECENT_COUNT = 20
        const val DEFAULT_RECENT_RIDES_COUNT = 3
        const val DEFAULT_RECENT_WORKOUTS_COUNT = 3
        const val DEFAULT_RECENT_HC_ACTIVITIES_COUNT = 3
        val PRESET_RECENT_COUNTS = listOf(3, 5, 10)

        val DEFAULT_SECTION_ORDER: List<String> = DashboardSectionId.entries.map { it.key }

        val DEFAULT_TRACKED_MAIN_LIFTS: List<TrackedMainLift> =
            TrainingConfig.MAIN_LIFTS.entries.map { (title, label) ->
                TrackedMainLift(
                    templateId = null,
                    exerciseTitle = title,
                    displayLabel = label
                )
            }

        fun suggestShortLabel(exerciseTitle: String): String {
            val trimmed = exerciseTitle.trim()
            if (trimmed.isBlank()) return "Lift"
            TrainingConfig.MAIN_LIFTS[trimmed]?.let { return it }
            val withoutParens = trimmed.replace(Regex("""\s*\([^)]*\)\s*$"""), "").trim()
            return if (withoutParens.length >= 3) withoutParens else trimmed
        }
    }
}

object DashboardPreferencesCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(prefs: DashboardLayoutPreferences): String =
        json.encodeToString(prefs.normalized())

    fun decode(raw: String?): DashboardLayoutPreferences {
        if (raw.isNullOrBlank()) return DashboardLayoutPreferences()
        return runCatching {
            json.decodeFromString<DashboardLayoutPreferences>(raw).normalized()
        }.getOrElse {
            DashboardLayoutPreferences()
        }
    }
}
