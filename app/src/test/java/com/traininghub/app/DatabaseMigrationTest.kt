package com.traininghub.app

import androidx.sqlite.db.SupportSQLiteDatabase
import com.traininghub.app.data.local.HrSessionEntity
import com.traininghub.app.data.local.TrainingHubDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class DatabaseMigrationTest {

    @Test
    fun `migrations form a contiguous chain from v1 to v3`() {
        val m12 = TrainingHubDatabase.MIGRATION_1_2
        val m23 = TrainingHubDatabase.MIGRATION_2_3
        assertEquals(1, m12.startVersion)
        assertEquals(2, m12.endVersion)
        assertEquals(m12.endVersion, m23.startVersion)
        assertEquals(3, m23.endVersion)
    }

    @Test
    fun `MIGRATION_2_3 losslessly creates hr_sessions table and indices matching Room schema`() {
        val migration = TrainingHubDatabase.MIGRATION_2_3
        assertEquals(2, migration.startVersion)
        assertEquals(3, migration.endVersion)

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

        assertEquals(
            "Expected CREATE TABLE + 2 CREATE INDEX statements",
            3,
            executedSql.size
        )

        // Ensure zero destructive operations on any existing v2 tables (workouts, Strava, Coach threads, etc.)
        val joinedUpper = executedSql.joinToString("\n").uppercase()
        assertFalse("Migration must never DROP tables", joinedUpper.contains("DROP TABLE"))
        assertFalse("Migration must never DELETE rows", joinedUpper.contains("DELETE FROM"))
        assertFalse("Migration must never TRUNCATE data", joinedUpper.contains("TRUNCATE"))

        val createTableSql = executedSql[0].replace(Regex("\\s+"), " ").trim()
        assertTrue(createTableSql.startsWith("CREATE TABLE IF NOT EXISTS `hr_sessions` ("))
        assertTrue(createTableSql.contains("PRIMARY KEY(`id`)"))

        // Verify every column definition matches Room's generated TableInfo for HrSessionEntity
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

        // Verify every declared field on HrSessionEntity is accounted for in MIGRATION_2_3
        val entityFieldNames = HrSessionEntity::class.java.declaredFields
            .filter { !it.isSynthetic && !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.name }
        assertEquals(expectedColumns.size, entityFieldNames.size)
        entityFieldNames.forEach { fieldName ->
            assertTrue("Entity field `$fieldName` missing from MIGRATION_2_3", createTableSql.contains("`$fieldName`"))
        }

        // Verify both Room indices match exact Room naming conventions
        assertEquals(
            "CREATE INDEX IF NOT EXISTS `index_hr_sessions_startEpochMs` ON `hr_sessions` (`startEpochMs`)",
            executedSql[1].trim()
        )
        assertEquals(
            "CREATE INDEX IF NOT EXISTS `index_hr_sessions_linkedWorkoutId` ON `hr_sessions` (`linkedWorkoutId`)",
            executedSql[2].trim()
        )
    }
}
