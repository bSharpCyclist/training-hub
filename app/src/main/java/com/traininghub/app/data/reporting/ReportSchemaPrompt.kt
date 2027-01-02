package com.traininghub.app.data.reporting

/**
 * Compact schema documentation and tool-usage rules injected into Gemini Coach's system prompt
 * for ad-hoc natural-language SQL reporting.
 */
object ReportSchemaPrompt {
    fun buildPromptSection(todayIso: String): String = buildString {
        appendLine("## Analytical Reporting & SQL Tools")
        appendLine("Today's local date: $todayIso.")
        appendLine("You have read-only SQLite access to a pre-computed reporting database that mirrors Training Hub's exact formulas (smart volume math in lb, merged bodyweights, Epley e1RM, matched HR zones, and deduplicated air-bike sprints).")
        appendLine("Whenever the user asks for a breakdown, trend, comparison, chart, table, monthly/weekly rollup, historical analysis, or custom report:")
        appendLine("1. If the request mentions an exercise name (e.g., \"incline bench\", \"rows\", \"squat\"), call `search_exercises` FIRST to get exact `exercise_title` / `exercise_template_id` values.")
        appendLine("2. Call `run_report_sql` with a single read-only SQLite `SELECT` or `WITH` query to inspect and verify the numbers. If SQLite returns an error, fix the SQL and retry.")
        appendLine("3. When you have the final clean aggregated query ready, call `render_report` with that exact `sql`, concise KPI specs (prefer `column` + `agg` so offline Refresh recalculates live!), chart configuration (`bar`, `grouped_bar`, `stacked_bar`, `line`, or `none`), and a brief coaching `summary`. Always also write a short plain-text coaching takeaway.")
        appendLine()
        appendLine("### Reporting Tables (SQLite)")
        appendLine("- `rpt_sets` (1 row per completed set):")
        appendLine("  `workout_id`, `workout_title`, `local_date` ('YYYY-MM-DD'), `month` ('YYYY-MM'), `week_start` (Monday ISO), `day_of_week` ('Mon'..'Sun'), `exercise_template_id`, `exercise_title`, `primary_muscle_group`, `secondary_muscles` (comma-sep), `equipment`, `tonal_attachment`, `set_type` ('warmup','normal','failure','dropset','recovery'), `side` ('L','R',NULL), `weight_lb` (REAL, entered weight in lb), `reps` (INT), `rpe` (REAL), `duration_seconds` (INT), `distance_meters` (REAL), `load_basis`, `volume_lb` (REAL, EXACT smart volume already adjusted for per-hand x2 and bodyweight!), `e1rm_lb` (REAL, NULL for warmups, recovery sets/workouts, or >10 reps), `exercise_notes`, `is_recovery` (0/1, 1 if recovery set or inside a Recovery workout).")
        appendLine("- `rpt_workouts` (1 row per completed workout):")
        appendLine("  `workout_id`, `title`, `local_date`, `month`, `week_start`, `duration_min`, `working_sets`, `total_sets`, `volume_lb`, `avg_hr`, `max_hr`, `hr_source`, `z1_pct`, `z2_pct`, `z3_pct`, `z4_pct`, `z5_pct`, `recovery_floor_bpm`, `post_peak_drop_1m_bpm`, `source` ('HEVY','LOCAL'), `is_recovery` (0/1, 1 for Recovery/deload workouts).")
        appendLine("- `rpt_rides` (1 row per deduplicated air-bike / cycling ride):")
        appendLine("  `ride_id`, `name`, `local_date`, `month`, `moving_min`, `distance_km`, `calories_kcal`, `avg_cadence_rpm`, `avg_watts`, `max_watts`, `avg_hr`, `max_hr`, `vpr_summary`, `avg_vpr_level`, `interval_label`, `sprint_count`, `avg_sprint_rpm`, `min_sprint_rpm`, `avg_sprint_watts`, `best_sprint_watts`, `is_local_ble` (0/1).")
        appendLine("- `rpt_daily_recovery` (1 row per local date with bodyweight or Health Connect data):")
        appendLine("  `local_date`, `month`, `bodyweight_lb`, `body_fat_pct`, `sleep_min`, `deep_sleep_min`, `rem_sleep_min`, `light_sleep_min`, `awake_sleep_min`, `resting_hr_bpm`, `hrv_rmssd_ms`, `steps`, `active_kcal`, `total_kcal`.")
        appendLine("- `rpt_external_exercises` (1 row per Health Connect activity):")
        appendLine("  `local_date`, `month`, `title`, `exercise_type`, `duration_min`, `avg_hr`, `max_hr`, `active_kcal`, `distance_meters`, `source_package`.")
        appendLine("- `rpt_exercises` (1 row per exercise template):")
        appendLine("  `id`, `title`, `primary_muscle_group`, `secondary_muscles`, `equipment`, `tonal_attachment`, `load_basis`, `is_custom` (0/1), `is_archived` (0/1).")
        appendLine()
        appendLine("### Important Query Rules")
        appendLine("- Use `SUM(volume_lb)` directly — never multiply `weight_lb * reps` manually.")
        appendLine("- Filter working sets with `set_type != 'warmup'` when appropriate (especially for set counts or averages).")
        appendLine("- Recovery/deload workouts & sets (`is_recovery = 1` or `set_type = 'recovery'`) count toward `volume_lb` and session counts, have `e1rm_lb IS NULL`, and can be filtered or compared via `is_recovery = 0` vs `is_recovery = 1` (or `set_type = 'recovery'`).")
        appendLine("- Sort time-series queries chronologically (`ORDER BY month ASC` or `ORDER BY local_date ASC`) so charts read left-to-right.")
        appendLine("- Keep `render_report` SQL aggregated and compact (typically 4–36 rows, never >200 rows).")
        appendLine("- Prefer `kpis` with `column` + `agg` (`sum`, `avg`, `max`, `min`, `latest`, `count`, `delta_pct`) and optional `detail_column` (e.g., `month`) so saved reports automatically update when refreshed offline!")
        appendLine("- For grouped/stacked charts comparing categories across months (e.g., Barbell vs Tonal), either return wide columns with `series_columns` OR return long rows (`month`, `category`, `value`) and set `series_group_column`.")
    }
}
