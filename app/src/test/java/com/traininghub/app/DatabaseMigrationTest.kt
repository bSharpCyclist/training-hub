package com.traininghub.app

import androidx.sqlite.db.SupportSQLiteDatabase
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.HealthConnectExportEntity
import com.traininghub.app.data.local.HrSessionEntity
import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.SavedReportEntity
import com.traininghub.app.data.local.TrainingHubDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class DatabaseMigrationTest {

    private fun recordMigrationSql(migration: androidx.room.migration.Migration): List<String> {
        val executedSql = mutableListOf<String>()
        val recordingDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql += args[0] as String
            }
            null
        } as SupportSQLiteDatabase
        migration.migrate(recordingDb)
        return executedSql
    }

    private fun declaredNonStaticFieldNames(clazz: Class<*>): List<String> =
        clazz.declaredFields
            .filter { !it.isSynthetic && !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.name }

    @Test
    fun `migrations form a contiguous chain from v1 to v8`() {
        val m12 = TrainingHubDatabase.MIGRATION_1_2
        val m23 = TrainingHubDatabase.MIGRATION_2_3
        val m34 = TrainingHubDatabase.MIGRATION_3_4
        val m45 = TrainingHubDatabase.MIGRATION_4_5
        val m56 = TrainingHubDatabase.MIGRATION_5_6
        val m67 = TrainingHubDatabase.MIGRATION_6_7
        val m78 = TrainingHubDatabase.MIGRATION_7_8
        assertEquals(1, m12.startVersion)
        assertEquals(2, m12.endVersion)
        assertEquals(m12.endVersion, m23.startVersion)
        assertEquals(3, m23.endVersion)
        assertEquals(m23.endVersion, m34.startVersion)
        assertEquals(4, m34.endVersion)
        assertEquals(m34.endVersion, m45.startVersion)
        assertEquals(5, m45.endVersion)
        assertEquals(m45.endVersion, m56.startVersion)
        assertEquals(6, m56.endVersion)
        assertEquals(m56.endVersion, m67.startVersion)
        assertEquals(7, m67.endVersion)
        assertEquals(m67.endVersion, m78.startVersion)
        assertEquals(8, m78.endVersion)
    }

    @Test
    fun `MIGRATION_2_3 losslessly creates hr_sessions table and indices matching Room schema`() {
        val migration = TrainingHubDatabase.MIGRATION_2_3
        val executedSql = recordMigrationSql(migration)

        assertEquals(
            "Expected CREATE TABLE + 2 CREATE INDEX statements",
            3,
            executedSql.size
        )

        val joinedUpper = executedSql.joinToString("\n").uppercase()
        assertFalse("Migration must never DROP tables", joinedUpper.contains("DROP TABLE"))
        assertFalse("Migration must never DELETE rows", joinedUpper.contains("DELETE FROM"))
        assertFalse("Migration must never TRUNCATE data", joinedUpper.contains("TRUNCATE"))

        val createTableSql = executedSql[0].replace(Regex("\\s+"), " ").trim()
        assertTrue(createTableSql.startsWith("CREATE TABLE IF NOT EXISTS `hr_sessions` ("))
        assertTrue(createTableSql.contains("PRIMARY KEY(`id`)"))

        val expectedColumns = listOf(
            "`id` TEXT NOT NULL",
            "`deviceAddress` TEXT NOT NULL",
            "`deviceName` TEXT NOT NULL",
            "`startEpochMs` INTEGER NOT NULL",
            "`endEpochMs` INTEGER NOT NULL",
            "`avgHr` INTEGER",
            "`maxHr` INTEGER",
            "`minHr` INTEGER",
            "`sampleCount` INTEGER NOT NULL",
            "`timeSecJson` TEXT NOT NULL",
            "`bpmJson` TEXT NOT NULL",
            "`rrMsJson` TEXT NOT NULL",
            "`linkedWorkoutId` TEXT",
            "`isInProgress` INTEGER NOT NULL"
        )
        expectedColumns.forEach { colDef ->
            assertTrue("Missing or mismatched column definition: $colDef", createTableSql.contains(colDef))
        }

        val entityFieldNames = declaredNonStaticFieldNames(HrSessionEntity::class.java)
        assertEquals(expectedColumns.size, entityFieldNames.size)
        entityFieldNames.forEach { fieldName ->
            assertTrue("Entity field `$fieldName` missing from MIGRATION_2_3", createTableSql.contains("`$fieldName`"))
        }

        assertEquals(
            "CREATE INDEX IF NOT EXISTS `index_hr_sessions_startEpochMs` ON `hr_sessions` (`startEpochMs`)",
            executedSql[1].trim()
        )
        assertEquals(
            "CREATE INDEX IF NOT EXISTS `index_hr_sessions_linkedWorkoutId` ON `hr_sessions` (`linkedWorkoutId`)",
            executedSql[2].trim()
        )
    }

    @Test
    fun `MIGRATION_3_4 losslessly creates Health Connect tables and index matching Room schema`() {
        val migration = TrainingHubDatabase.MIGRATION_3_4
        val executedSql = recordMigrationSql(migration)

        assertEquals(
            "Expected 3 CREATE TABLE statements + 1 CREATE INDEX statement",
            4,
            executedSql.size
        )

        val joinedUpper = executedSql.joinToString("\n").uppercase()
        assertFalse("Migration must never DROP tables", joinedUpper.contains("DROP TABLE"))
        assertFalse("Migration must never DELETE rows", joinedUpper.contains("DELETE FROM"))
        assertFalse("Migration must never TRUNCATE data", joinedUpper.contains("TRUNCATE"))

        // 1. hc_daily_metrics
        val dailySql = executedSql[0].replace(Regex("\\s+"), " ").trim()
        assertTrue(dailySql.startsWith("CREATE TABLE IF NOT EXISTS `hc_daily_metrics` ("))
        assertTrue(dailySql.contains("PRIMARY KEY(`date`)"))
        val dailyExpectedCols = listOf(
            "`date` TEXT NOT NULL",
            "`sleepDurationMin` INTEGER",
            "`deepSleepMin` INTEGER",
            "`remSleepMin` INTEGER",
            "`lightSleepMin` INTEGER",
            "`awakeSleepMin` INTEGER",
            "`restingHrBpm` INTEGER",
            "`hrvRmssdMs` REAL",
            "`steps` INTEGER",
            "`activeCaloriesKcal` INTEGER",
            "`totalCaloriesKcal` INTEGER",
            "`weightKg` REAL",
            "`weightLb` REAL",
            "`bodyFatPercent` REAL",
            "`updatedAtMs` INTEGER NOT NULL"
        )
        dailyExpectedCols.forEach { col ->
            assertTrue("hc_daily_metrics missing column: $col", dailySql.contains(col))
        }
        val dailyFields = declaredNonStaticFieldNames(HealthConnectDailyEntity::class.java)
        assertEquals(dailyExpectedCols.size, dailyFields.size)
        dailyFields.forEach { f ->
            assertTrue("HealthConnectDailyEntity field `$f` missing in MIGRATION_3_4", dailySql.contains("`$f`"))
        }

        // 2. hc_exercises + index
        val exSql = executedSql[1].replace(Regex("\\s+"), " ").trim()
        assertTrue(exSql.startsWith("CREATE TABLE IF NOT EXISTS `hc_exercises` ("))
        assertTrue(exSql.contains("PRIMARY KEY(`id`)"))
        val exExpectedCols = listOf(
            "`id` TEXT NOT NULL",
            "`title` TEXT NOT NULL",
            "`exerciseType` INTEGER NOT NULL",
            "`exerciseTypeLabel` TEXT NOT NULL",
            "`startEpochMs` INTEGER NOT NULL",
            "`endEpochMs` INTEGER NOT NULL",
            "`durationMin` INTEGER NOT NULL",
            "`avgHr` INTEGER",
            "`maxHr` INTEGER",
            "`activeCaloriesKcal` INTEGER",
            "`distanceMeters` REAL",
            "`sourcePackage` TEXT NOT NULL",
            "`notes` TEXT"
        )
        exExpectedCols.forEach { col ->
            assertTrue("hc_exercises missing column: $col", exSql.contains(col))
        }
        val exFields = declaredNonStaticFieldNames(HealthConnectExerciseEntity::class.java)
        assertEquals(exExpectedCols.size, exFields.size)
        exFields.forEach { f ->
            assertTrue("HealthConnectExerciseEntity field `$f` missing in MIGRATION_3_4", exSql.contains("`$f`"))
        }
        assertEquals(
            "CREATE INDEX IF NOT EXISTS `index_hc_exercises_startEpochMs` ON `hc_exercises` (`startEpochMs`)",
            executedSql[2].trim()
        )

        // 3. hc_exports
        val exportSql = executedSql[3].replace(Regex("\\s+"), " ").trim()
        assertTrue(exportSql.startsWith("CREATE TABLE IF NOT EXISTS `hc_exports` ("))
        assertTrue(exportSql.contains("PRIMARY KEY(`clientRecordId`)"))
        val exportExpectedCols = listOf(
            "`clientRecordId` TEXT NOT NULL",
            "`sourceKind` TEXT NOT NULL",
            "`sourceId` TEXT NOT NULL",
            "`exportedAtMs` INTEGER NOT NULL",
            "`hcRecordId` TEXT",
            "`hrSampleCount` INTEGER NOT NULL"
        )
        exportExpectedCols.forEach { col ->
            assertTrue("hc_exports missing column: $col", exportSql.contains(col))
        }
        val exportFields = declaredNonStaticFieldNames(HealthConnectExportEntity::class.java)
        assertEquals(exportExpectedCols.size, exportFields.size)
        exportFields.forEach { f ->
            assertTrue("HealthConnectExportEntity field `$f` missing in MIGRATION_3_4", exportSql.contains("`$f`"))
        }
    }

    @Test
    fun `MIGRATION_4_5 losslessly creates local_rides table and index matching Room schema`() {
        val migration = TrainingHubDatabase.MIGRATION_4_5
        val executedSql = recordMigrationSql(migration)

        assertEquals(
            "Expected CREATE TABLE + 1 CREATE INDEX statement",
            2,
            executedSql.size
        )

        val joinedUpper = executedSql.joinToString("\n").uppercase()
        assertFalse("Migration must never DROP tables", joinedUpper.contains("DROP TABLE"))
        assertFalse("Migration must never DELETE rows", joinedUpper.contains("DELETE FROM"))
        assertFalse("Migration must never TRUNCATE data", joinedUpper.contains("TRUNCATE"))

        val tableSql = executedSql[0].replace(Regex("\\s+"), " ").trim()
        assertTrue(tableSql.startsWith("CREATE TABLE IF NOT EXISTS `local_rides` ("))
        assertTrue(tableSql.contains("PRIMARY KEY(`rideId`)"))

        val expectedCols = listOf(
            "`rideId` TEXT NOT NULL",
            "`name` TEXT NOT NULL",
            "`deviceAddress` TEXT NOT NULL",
            "`deviceName` TEXT NOT NULL",
            "`startLocalIso` TEXT NOT NULL",
            "`startEpochMs` INTEGER NOT NULL",
            "`endEpochMs` INTEGER NOT NULL",
            "`movingTimeSec` INTEGER NOT NULL",
            "`distanceMeters` REAL NOT NULL",
            "`totalCaloriesKcal` INTEGER",
            "`avgCadenceRpm` REAL",
            "`avgWatts` REAL",
            "`maxWatts` INTEGER",
            "`avgHr` INTEGER",
            "`maxHr` INTEGER",
            "`hrSource` TEXT NOT NULL",
            "`vprLevelSummary` TEXT",
            "`avgVprLevel` REAL",
            "`intervalConfigLabel` TEXT",
            "`timeJson` TEXT NOT NULL",
            "`wattsJson` TEXT NOT NULL",
            "`cadenceJson` TEXT NOT NULL",
            "`heartRateJson` TEXT NOT NULL",
            "`resistanceTenthsJson` TEXT NOT NULL",
            "`isInProgress` INTEGER NOT NULL"
        )
        expectedCols.forEach { col ->
            assertTrue("local_rides missing column: $col", tableSql.contains(col))
        }
        val fields = declaredNonStaticFieldNames(LocalRideEntity::class.java)
        assertEquals(expectedCols.size, fields.size)
        fields.forEach { f ->
            assertTrue("LocalRideEntity field `$f` missing in MIGRATION_4_5", tableSql.contains("`$f`"))
        }

        assertEquals(
            "CREATE INDEX IF NOT EXISTS `index_local_rides_startEpochMs` ON `local_rides` (`startEpochMs`)",
            executedSql[1].trim()
        )
    }

    @Test
    fun `MIGRATION_5_6 losslessly adds v6 columns with defaults matching Room schema`() {
        val migration = TrainingHubDatabase.MIGRATION_5_6
        val executedSql = recordMigrationSql(migration)

        assertEquals("Expected 21 ALTER TABLE ADD COLUMN statements", 21, executedSql.size)

        val joinedUpper = executedSql.joinToString("\n").uppercase()
        assertFalse("Migration must never DROP tables", joinedUpper.contains("DROP TABLE"))
        assertFalse("Migration must never DELETE rows", joinedUpper.contains("DELETE FROM"))
        assertFalse("Migration must never TRUNCATE data", joinedUpper.contains("TRUNCATE"))
        assertTrue("All statements must be ALTER TABLE ADD COLUMN", executedSql.all {
            it.trim().startsWith("ALTER TABLE `") && it.contains("ADD COLUMN `")
        })

        val expectedStatements = listOf(
            "ALTER TABLE `workouts` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'",
            "ALTER TABLE `workouts` ADD COLUMN `routineId` TEXT",
            "ALTER TABLE `workouts` ADD COLUMN `isInProgress` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `workout_sets` ADD COLUMN `loadBasis` TEXT NOT NULL DEFAULT 'LEGACY_HEVY'",
            "ALTER TABLE `workout_sets` ADD COLUMN `bodyweightFactor` REAL NOT NULL DEFAULT 1.0",
            "ALTER TABLE `workout_sets` ADD COLUMN `side` TEXT",
            "ALTER TABLE `workout_sets` ADD COLUMN `completedAtEpochMs` INTEGER",
            "ALTER TABLE `workout_sets` ADD COLUMN `isCompleted` INTEGER NOT NULL DEFAULT 1",
            "ALTER TABLE `exercise_templates` ADD COLUMN `loadBasis` TEXT NOT NULL DEFAULT 'TOTAL_LOAD'",
            "ALTER TABLE `exercise_templates` ADD COLUMN `bodyweightFactor` REAL NOT NULL DEFAULT 1.0",
            "ALTER TABLE `exercise_templates` ADD COLUMN `implementWeightLb` REAL",
            "ALTER TABLE `exercise_templates` ADD COLUMN `tonalAttachment` TEXT",
            "ALTER TABLE `exercise_templates` ADD COLUMN `variantTag` TEXT",
            "ALTER TABLE `exercise_templates` ADD COLUMN `secondaryMusclesJson` TEXT NOT NULL DEFAULT '[]'",
            "ALTER TABLE `exercise_templates` ADD COLUMN `defaultRestSeconds` INTEGER NOT NULL DEFAULT 90",
            "ALTER TABLE `exercise_templates` ADD COLUMN `notes` TEXT",
            "ALTER TABLE `exercise_templates` ADD COLUMN `isArchived` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `exercise_templates` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'",
            "ALTER TABLE `body_measurements` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'",
            "ALTER TABLE `routine_folders` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'",
            "ALTER TABLE `routines` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'"
        )
        assertEquals(expectedStatements, executedSql.map { it.trim() })
    }

    @Test
    fun `MIGRATION_6_7 losslessly adds coach_messages reportJson and saved_reports table and index`() {
        val migration = TrainingHubDatabase.MIGRATION_6_7
        val executedSql = recordMigrationSql(migration)

        assertEquals("Expected ALTER TABLE + CREATE TABLE + CREATE INDEX", 3, executedSql.size)

        val joinedUpper = executedSql.joinToString("\n").uppercase()
        assertFalse("Migration must never DROP tables", joinedUpper.contains("DROP TABLE"))
        assertFalse("Migration must never DELETE rows", joinedUpper.contains("DELETE FROM"))
        assertFalse("Migration must never TRUNCATE data", joinedUpper.contains("TRUNCATE"))

        assertEquals(
            "ALTER TABLE `coach_messages` ADD COLUMN `reportJson` TEXT",
            executedSql[0].trim()
        )

        val tableSql = executedSql[1].replace(Regex("\\s+"), " ").trim()
        assertTrue(tableSql.startsWith("CREATE TABLE IF NOT EXISTS `saved_reports` ("))
        assertTrue(tableSql.contains("PRIMARY KEY(`id`)"))
        val expectedCols = listOf(
            "`id` TEXT NOT NULL",
            "`title` TEXT NOT NULL",
            "`subtitle` TEXT",
            "`prompt` TEXT NOT NULL",
            "`sqlQuery` TEXT NOT NULL",
            "`reportSpecJson` TEXT NOT NULL",
            "`createdAtMs` INTEGER NOT NULL",
            "`updatedAtMs` INTEGER NOT NULL",
            "`lastRunAtMs` INTEGER NOT NULL"
        )
        expectedCols.forEach { col ->
            assertTrue("saved_reports missing column: $col", tableSql.contains(col))
        }
        val fields = declaredNonStaticFieldNames(SavedReportEntity::class.java)
        assertEquals(expectedCols.size, fields.size)
        fields.forEach { f ->
            assertTrue("SavedReportEntity field `$f` missing in MIGRATION_6_7", tableSql.contains("`$f`"))
        }

        assertEquals(
            "CREATE INDEX IF NOT EXISTS `index_saved_reports_updatedAtMs` ON `saved_reports` (`updatedAtMs`)",
            executedSql[2].trim()
        )
    }

    @Test
    fun `MIGRATION_7_8 losslessly adds isRecovery column with default 0 to workouts and routines`() {
        val migration = TrainingHubDatabase.MIGRATION_7_8
        val executedSql = recordMigrationSql(migration)

        assertEquals("Expected 2 ALTER TABLE ADD COLUMN statements", 2, executedSql.size)

        val joinedUpper = executedSql.joinToString("\n").uppercase()
        assertFalse("Migration must never DROP tables", joinedUpper.contains("DROP TABLE"))
        assertFalse("Migration must never DELETE rows", joinedUpper.contains("DELETE FROM"))
        assertFalse("Migration must never TRUNCATE data", joinedUpper.contains("TRUNCATE"))

        assertEquals(
            listOf(
                "ALTER TABLE `workouts` ADD COLUMN `isRecovery` INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE `routines` ADD COLUMN `isRecovery` INTEGER NOT NULL DEFAULT 0"
            ),
            executedSql.map { it.trim() }
        )

        val workoutFields = declaredNonStaticFieldNames(com.traininghub.app.data.local.WorkoutEntity::class.java)
        val routineFields = declaredNonStaticFieldNames(com.traininghub.app.data.local.RoutineEntity::class.java)
        assertTrue("WorkoutEntity must declare isRecovery", "isRecovery" in workoutFields)
        assertTrue("RoutineEntity must declare isRecovery", "isRecovery" in routineFields)
    }
}
