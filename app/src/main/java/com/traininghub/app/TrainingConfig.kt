package com.traininghub.app

/**
 * Central training configuration.
 * Keep future tweaks (like adding Trap Bar Deadlift to MAIN_LIFTS or adjusting
 * air-bike sprint targets) in this one file.
 */
object TrainingConfig {
    const val LB_PER_KG = 2.20462262185
    const val KG_PER_LB = 1.0 / LB_PER_KG

    /**
     * Exact Hevy exercise title -> short display label for Main Lift Progress.
     * Order here controls legend and summary table order.
     */
    val MAIN_LIFTS: LinkedHashMap<String, String> = linkedMapOf(
        "Bench Press (Barbell)" to "Bench",
        "Squat (Barbell)" to "Squat",
        "Deadlift (Barbell)" to "Deadlift",
        "Incline Bench Press (Barbell)" to "Incline bench"
    )

    const val MAX_E1RM_REPS = 10
    const val KPI_WINDOW_DAYS = 28L
    const val RECENT_WORKOUTS_LIMIT = 20

    // Air-bike sprint detection parameters (matching Claude dashboard)
    const val SPRINT_MIN_WATTS = 200.0
    const val SPRINT_MEDIAN_MULTIPLIER = 1.6
    const val SPRINT_MAX_DIP_SECONDS = 2
    const val SPRINT_MIN_DURATION_SECONDS = 8
    const val SPRINT_MAX_DURATION_SECONDS = 45
    const val AIRBIKE_TARGET_RPM = 80
    const val AIRBIKE_LEVEL_UP_RPM = 85
    const val DEFAULT_AIRBIKE_GEAR_NAME = "REP Strive Airbike"

    // Strava OAuth
    const val STRAVA_CALLBACK_DOMAIN = "traininghub.local"
    const val STRAVA_REDIRECT_URI = "traininghub://traininghub.local/oauth/strava"
    const val STRAVA_HR_MATCH_WINDOW_MS = 120_000L // +/- 2 minutes

    // Direct BLE Heart Rate Strap (Garmin HRM / standard GATT 0x180D)
    const val DEFAULT_MAX_HR_BPM = 185
    const val MIN_CONFIGURABLE_MAX_HR_BPM = 120
    const val MAX_CONFIGURABLE_MAX_HR_BPM = 230
    const val BLE_SCAN_TIMEOUT_MS = 15_000L
    const val BLE_HR_WORKOUT_MATCH_BUFFER_MS = 300_000L // +/- 5 minutes around Hevy workout window
    const val BLE_HR_MAX_SAMPLE_GAP_SEC = 5
    const val BLE_HR_CHECKPOINT_INTERVAL_MS = 30_000L

    // Gemini defaults (user can pick any live model in Settings)
    const val DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"
    val FALLBACK_GEMINI_MODELS = listOf(
        "gemini-4-hydrogen",
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite"
    )

    val DEFAULT_ATHLETE_NOTES = """
        - Preferred weight units: lb (Hevy stores kg internally).
        - Typical lifting schedule: heavy compound sessions (e.g., Saturday & Wednesday) plus shorter Ab/Core sessions.
        - Equipment note: Rogue TB-3 Trap Bar weighs 56 lb; always include the 56 lb bar in proposed trap bar weights.
        - Air-bike protocol: REP Strive Airbike, typically 8 intervals of 20s hard sprint (80 rpm target, 85 rpm to move up a level) and 60s easy rest (50-55 rpm).
        - Routine formatting: always include suggested weights in lb for every weighted set, clearly distinguish warm-up vs. working sets, and keep rep ranges consistent across an exercise.
    """.trimIndent()
}
