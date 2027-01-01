package com.traininghub.app

import com.traininghub.app.data.backup.BackupCodec
import com.traininghub.app.data.backup.BackupEnvelope
import com.traininghub.app.data.backup.BackupPreferencesSnapshot
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.domain.analytics.TrainingAnalyticsEngine
import com.traininghub.app.domain.model.DashboardLayoutPreferences
import com.traininghub.app.domain.model.DashboardPreferencesCodec
import com.traininghub.app.domain.model.DashboardSectionId
import com.traininghub.app.domain.model.LoadBasis
import com.traininghub.app.domain.model.TrackedMainLift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.ZoneOffset

class DashboardCustomizationTest {

    @Test
    fun defaultPreferences_placeRecoveryAtBottomAndDefaultTopThree() {
        val prefs = DashboardLayoutPreferences()
        val order = prefs.orderedSections()

        assertEquals(DashboardSectionId.entries.size, order.size)
        assertEquals(DashboardSectionId.QUICK_LAUNCHERS, order.first())
        assertEquals(DashboardSectionId.RECOVERY_HEALTH, order.last())
        assertTrue(prefs.isCollapsed(DashboardSectionId.RECOVERY_HEALTH))
        assertFalse(prefs.isCollapsed(DashboardSectionId.MAIN_LIFTS))
        assertEquals(3, prefs.recentRidesCount)
        assertEquals(3, prefs.recentWorkoutsCount)
        assertEquals(3, prefs.recentHcActivitiesCount)
        assertEquals(4, prefs.trackedMainLifts.size)
    }

    @Test
    fun sectionReorderingVisibilityCollapseAndJsonRoundTrip() {
        var prefs = DashboardLayoutPreferences()
        prefs = prefs.moveSection(DashboardSectionId.RECOVERY_HEALTH, -1)
        assertEquals(DashboardSectionId.RECENT_WORKOUTS, prefs.orderedSections().last())
        assertEquals(DashboardSectionId.RECOVERY_HEALTH, prefs.orderedSections()[prefs.orderedSections().lastIndex - 1])

        prefs = prefs.toggleSectionHidden(DashboardSectionId.AIR_BIKE)
        assertTrue(prefs.isHidden(DashboardSectionId.AIR_BIKE))

        prefs = prefs.toggleSectionCollapsed(DashboardSectionId.RECOVERY_HEALTH)
        assertFalse(prefs.isCollapsed(DashboardSectionId.RECOVERY_HEALTH))

        prefs = prefs.copy(
            recentRidesCount = 5,
            recentWorkoutsCount = 10,
            recentHcActivitiesCount = 5,
            trackedMainLifts = listOf(
                TrackedMainLift("tpl_trap", "Trap Bar Deadlift (Trap Bar)", "Trap Bar"),
                TrackedMainLift("tpl_ohp", "Overhead Press (Barbell)", "OHP")
            ),
            hasCustomizedMainLifts = true
        )

        val encoded = DashboardPreferencesCodec.encode(prefs)
        val decoded = DashboardPreferencesCodec.decode(encoded)

        assertEquals(prefs.normalized(), decoded)
        assertTrue(decoded.isHidden(DashboardSectionId.AIR_BIKE))
        assertEquals(5, decoded.recentRidesCount)
        assertEquals(10, decoded.recentWorkoutsCount)
        assertEquals(listOf("Trap Bar", "OHP"), decoded.trackedMainLifts.map { it.displayLabel })
    }

    @Test
    fun normalization_recoversFromMissingDuplicatesAndInvalidJson() {
        val raw = DashboardLayoutPreferences(
            sectionOrder = listOf("unknown_section", DashboardSectionId.MAIN_LIFTS.key, DashboardSectionId.MAIN_LIFTS.key),
            hiddenSections = setOf("unknown_section", DashboardSectionId.AIR_BIKE.key),
            recentRidesCount = 999,
            recentWorkoutsCount = 0
        ).normalized()

        assertEquals(DashboardSectionId.entries.size, raw.orderedSections().size)
        assertEquals(DashboardSectionId.MAIN_LIFTS, raw.orderedSections().first())
        assertEquals(setOf(DashboardSectionId.AIR_BIKE.key), raw.hiddenSections)
        assertEquals(DashboardLayoutPreferences.MAX_RECENT_COUNT, raw.recentRidesCount)
        assertEquals(DashboardLayoutPreferences.MIN_RECENT_COUNT, raw.recentWorkoutsCount)

        // Malformed JSON safely returns defaults
        assertEquals(DashboardLayoutPreferences(), DashboardPreferencesCodec.decode("{not-valid-json"))
    }

    @Test
    fun backupEnvelope_preservesDashboardPreferencesAndRemainsBackwardCompatible() {
        val custom = DashboardLayoutPreferences(
            hiddenSections = setOf(DashboardSectionId.AIR_BIKE.key),
            recentWorkoutsCount = 5,
            trackedMainLifts = listOf(TrackedMainLift("id1", "Trap Bar Deadlift", "Trap Bar")),
            hasCustomizedMainLifts = true
        )
        val env = BackupEnvelope(
            exportedAtEpochMs = 1_700_000_000_000L,
            preferences = BackupPreferencesSnapshot(
                dashboardPreferencesJson = DashboardPreferencesCodec.encode(custom)
            )
        )
        val bytes = BackupCodec.encodeGzipBytes(env)
        val restored = BackupCodec.readEnvelope(ByteArrayInputStream(bytes))
        val decoded = DashboardPreferencesCodec.decode(restored.preferences.dashboardPreferencesJson)

        assertTrue(decoded.isHidden(DashboardSectionId.AIR_BIKE))
        assertEquals(5, decoded.recentWorkoutsCount)
        assertEquals(listOf("Trap Bar"), decoded.trackedMainLifts.map { it.displayLabel })
    }

    @Test
    fun pinnedReports_toggleAutoUnhidesReorderUnpinDedupeAndBackwardCompat() {
        var prefs = DashboardLayoutPreferences(
            hiddenSections = setOf(DashboardSectionId.PINNED_REPORTS.key)
        )
        assertTrue(prefs.isHidden(DashboardSectionId.PINNED_REPORTS))

        // Pinning a report automatically unhides PINNED_REPORTS
        prefs = prefs.togglePinnedReport("r1")
        assertFalse(prefs.isHidden(DashboardSectionId.PINNED_REPORTS))
        assertTrue(prefs.isReportPinned("r1"))
        assertEquals(listOf("r1"), prefs.pinnedReportIds)

        prefs = prefs.togglePinnedReport("r2")
        prefs = prefs.togglePinnedReport("r3")
        assertEquals(listOf("r1", "r2", "r3"), prefs.pinnedReportIds)

        // Move r3 up, move r1 down
        prefs = prefs.movePinnedReport("r3", -1)
        assertEquals(listOf("r1", "r3", "r2"), prefs.pinnedReportIds)
        prefs = prefs.movePinnedReport("r1", +1)
        assertEquals(listOf("r3", "r1", "r2"), prefs.pinnedReportIds)
        // Out-of-bounds move is a safe no-op
        prefs = prefs.movePinnedReport("r3", -1)
        assertEquals(listOf("r3", "r1", "r2"), prefs.pinnedReportIds)

        // Toggle off and explicit unpin
        prefs = prefs.togglePinnedReport("r1")
        assertFalse(prefs.isReportPinned("r1"))
        assertEquals(listOf("r3", "r2"), prefs.pinnedReportIds)
        prefs = prefs.unpinReport("r3")
        assertEquals(listOf("r2"), prefs.pinnedReportIds)

        // Normalization trims, removes blanks, and deduplicates preserving order
        val dirty = prefs.copy(pinnedReportIds = listOf(" r2 ", "", "r4", "r2", "  ", "r4"))
            .normalized()
        assertEquals(listOf("r2", "r4"), dirty.pinnedReportIds)

        // Round-trip via DashboardPreferencesCodec & BackupEnvelope
        val encoded = DashboardPreferencesCodec.encode(dirty)
        val decoded = DashboardPreferencesCodec.decode(encoded)
        assertEquals(listOf("r2", "r4"), decoded.pinnedReportIds)

        // Backward-compat: legacy JSON without pinnedReportIds decodes safely with empty list
        val legacyJson = """
            {"sectionOrder":["quick_launchers","summary_kpis","main_lifts","weekly_volume","air_bike","recent_workouts","recovery_health"],"hiddenSections":[],"collapsedSections":["recovery_health"],"recentRidesCount":3,"recentWorkoutsCount":3,"recentHcActivitiesCount":3}
        """.trimIndent()
        val legacyDecoded = DashboardPreferencesCodec.decode(legacyJson)
        assertTrue(legacyDecoded.pinnedReportIds.isEmpty())
        assertTrue(DashboardSectionId.PINNED_REPORTS in legacyDecoded.orderedSections())
    }

    @Test
    fun customMainLifts_tracksNonBarbellWeightedAndSurvivesExerciseRename() {
        val day1 = 1_700_000_000_000L
        val day2 = day1 + 7L * 86_400_000L
        val trapBarId = "tpl_trap_bar"
        val pullUpId = "tpl_weighted_pullup"

        // User originally pinned "Trap Bar Deadlift (Trap Bar)" then renamed template to "Hex Bar Deadlift"
        val templates = listOf(
            ExerciseTemplateEntity(
                id = trapBarId,
                title = "Hex Bar Deadlift",
                type = "weight_reps",
                primaryMuscleGroup = "hamstrings",
                equipment = "TRAP_BAR",
                isCustom = false,
                loadBasis = LoadBasis.TOTAL_LOAD.key
            ),
            ExerciseTemplateEntity(
                id = pullUpId,
                title = "Weighted Pull-Up",
                type = "bodyweight_weighted",
                primaryMuscleGroup = "lats",
                equipment = "BODYWEIGHT",
                isCustom = false,
                loadBasis = LoadBasis.BODYWEIGHT_WEIGHTED.key,
                bodyweightFactor = 1.0
            )
        )

        val tracked = listOf(
            TrackedMainLift(
                templateId = trapBarId,
                exerciseTitle = "Trap Bar Deadlift (Trap Bar)",
                displayLabel = DashboardLayoutPreferences.suggestShortLabel("Trap Bar Deadlift (Trap Bar)")
            ),
            TrackedMainLift(
                templateId = pullUpId,
                exerciseTitle = "Weighted Pull-Up",
                displayLabel = "Pull-Up"
            )
        )

        val sets = listOf(
            WorkoutSetEntity(
                id = "w1_s1",
                workoutId = "w1",
                workoutTitle = "Lower A",
                startTimeIso = "2026-01-10T10:00:00Z",
                endTimeIso = "2026-01-10T11:00:00Z",
                startEpochMs = day1,
                endEpochMs = day1 + 3_600_000L,
                exerciseIndex = 0,
                exerciseTitle = "Hex Bar Deadlift",
                exerciseTemplateId = trapBarId,
                exerciseType = "weight_reps",
                exerciseNotes = null,
                setIndex = 0,
                setType = "normal",
                weightKg = 300.0 * TrainingConfig.KG_PER_LB,
                reps = 5,
                rpe = null,
                durationSeconds = null,
                distanceMeters = null,
                loadBasis = LoadBasis.TOTAL_LOAD.key
            ),
            WorkoutSetEntity(
                id = "w2_s1",
                workoutId = "w2",
                workoutTitle = "Upper A",
                startTimeIso = "2026-01-17T10:00:00Z",
                endTimeIso = "2026-01-17T11:00:00Z",
                startEpochMs = day2,
                endEpochMs = day2 + 3_600_000L,
                exerciseIndex = 0,
                exerciseTitle = "Weighted Pull-Up",
                exerciseTemplateId = pullUpId,
                exerciseType = "bodyweight_weighted",
                exerciseNotes = null,
                setIndex = 0,
                setType = "normal",
                weightKg = 45.0 * TrainingConfig.KG_PER_LB,
                reps = 5,
                rpe = null,
                durationSeconds = null,
                distanceMeters = null,
                loadBasis = LoadBasis.BODYWEIGHT_WEIGHTED.key,
                bodyweightFactor = 1.0
            )
        )
        val bodyweights = listOf(
            BodyMeasurementEntity(
                date = "2026-01-01",
                weightKg = 180.0 * TrainingConfig.KG_PER_LB,
                weightLb = 180.0,
                source = "LOCAL"
            )
        )

        val dashboard = TrainingAnalyticsEngine.buildDashboard(
            sets = sets,
            bodyweights = bodyweights,
            rides = emptyList(),
            streams = emptyList(),
            liftHr = emptyList(),
            exerciseTemplates = templates,
            trackedMainLifts = tracked,
            zoneId = ZoneOffset.UTC
        )

        // Auto-shortened label updates to renamed template title ("Hex Bar Deadlift"), custom label ("Pull-Up") stays
        assertEquals(listOf("Hex Bar Deadlift", "Pull-Up"), dashboard.trackedMainLiftLabels)
        assertEquals(2, dashboard.mainLiftSummaries.size)
        assertEquals("Hex Bar Deadlift", dashboard.mainLiftSummaries[0].lift)
        assertEquals(350, dashboard.mainLiftSummaries[0].bestE1rmLb) // 300 * (1 + 5/30) = 350
        assertEquals("Pull-Up", dashboard.mainLiftSummaries[1].lift)
        // Effective load = 180 BW + 45 added = 225 lb -> 225 * (1 + 5/30) = 262.5 -> 263 lb
        assertEquals(263, dashboard.mainLiftSummaries[1].bestE1rmLb)
    }

    @Test
    fun customMainLifts_disambiguatesCollidingShortLabels() {
        val t1 = ExerciseTemplateEntity(
            id = "t1",
            title = "Bench Press (Barbell)",
            type = "weight_reps",
            primaryMuscleGroup = "chest",
            equipment = "BARBELL",
            isCustom = false
        )
        val t2 = ExerciseTemplateEntity(
            id = "t2",
            title = "Bench Press (Dumbbell)",
            type = "weight_reps",
            primaryMuscleGroup = "chest",
            equipment = "DUMBBELL",
            isCustom = false
        )
        val tracked = listOf(
            TrackedMainLift("t1", "Bench Press (Barbell)", "Bench Press"),
            TrackedMainLift("t2", "Bench Press (Dumbbell)", "Bench Press")
        )
        val dashboard = TrainingAnalyticsEngine.buildDashboard(
            sets = emptyList(),
            bodyweights = emptyList(),
            rides = emptyList(),
            streams = emptyList(),
            liftHr = emptyList(),
            exerciseTemplates = listOf(t1, t2),
            trackedMainLifts = tracked
        )
        assertEquals(listOf("Bench Press (Barbell)", "Bench Press (Dumbbell)"), dashboard.trackedMainLiftLabels)
    }

    @Test
    fun buildDashboard_exposesAllWorkoutsBeyondTwentyWhilePreservingRecentCap() {
        val baseMs = 1_700_000_000_000L
        val sets = (1..25).map { idx ->
            val start = baseMs + idx * 86_400_000L
            WorkoutSetEntity(
                id = "s_$idx",
                workoutId = "wk_$idx",
                workoutTitle = "Session #$idx",
                startTimeIso = "2026-01-${"%02d".format(idx)}T10:00:00Z",
                endTimeIso = "2026-01-${"%02d".format(idx)}T10:45:00Z",
                startEpochMs = start,
                endEpochMs = start + 2_700_000L,
                exerciseIndex = 0,
                exerciseTitle = "Squat (Barbell)",
                exerciseTemplateId = "tpl_squat",
                exerciseType = "weight_reps",
                exerciseNotes = null,
                setIndex = 0,
                setType = "normal",
                weightKg = 100.0,
                reps = 5,
                rpe = null,
                durationSeconds = null,
                distanceMeters = null
            )
        }
        val dashboard = TrainingAnalyticsEngine.buildDashboard(
            sets = sets,
            bodyweights = emptyList(),
            rides = emptyList(),
            streams = emptyList(),
            liftHr = emptyList(),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(25, dashboard.allWorkouts.size)
        assertEquals(TrainingConfig.RECENT_WORKOUTS_LIMIT, dashboard.recentWorkouts.size)
        assertEquals("Session #25", dashboard.allWorkouts.first().title)
        assertEquals("Session #1", dashboard.allWorkouts.last().title)
    }
}
