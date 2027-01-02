package com.traininghub.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WorkoutEntity::class,
        WorkoutSetEntity::class,
        ExerciseTemplateEntity::class,
        BodyMeasurementEntity::class,
        RoutineFolderEntity::class,
        RoutineEntity::class,
        StravaRideEntity::class,
        StravaRideStreamEntity::class,
        StravaLiftHrEntity::class,
        StravaBikeEntity::class,
        CoachThreadEntity::class,
        CoachMessageEntity::class,
        HrSessionEntity::class,
        HealthConnectDailyEntity::class,
        HealthConnectExerciseEntity::class,
        HealthConnectExportEntity::class,
        LocalRideEntity::class,
        SavedReportEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class TrainingHubDatabase : RoomDatabase() {
    abstract fun trainingDao(): TrainingDao

    companion object {
        /**
         * Lossless migration from v1 (single Coach chat) to v2 (multiple saved Coach threads).
         * Preserves all synced Hevy/Strava data and migrates any existing v1 Coach messages
         * into a saved thread automatically.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `coach_threads` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `coach_threads` (`id`, `title`, `createdAtMs`, `updatedAtMs`)
                    SELECT `threadId`, 'Previous Coaching Chat', MIN(`createdAtMs`), MAX(`createdAtMs`)
                    FROM `coach_messages`
                    GROUP BY `threadId`
                    """.trimIndent()
                )
            }
        }

        /**
         * Lossless migration from v2 to v3 adding local 1 Hz BLE heart rate recording storage.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hr_sessions` (
                        `id` TEXT NOT NULL,
                        `deviceAddress` TEXT NOT NULL,
                        `deviceName` TEXT NOT NULL,
                        `startEpochMs` INTEGER NOT NULL,
                        `endEpochMs` INTEGER NOT NULL,
                        `avgHr` INTEGER,
                        `maxHr` INTEGER,
                        `minHr` INTEGER,
                        `sampleCount` INTEGER NOT NULL,
                        `timeSecJson` TEXT NOT NULL,
                        `bpmJson` TEXT NOT NULL,
                        `rrMsJson` TEXT NOT NULL,
                        `linkedWorkoutId` TEXT,
                        `isInProgress` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_hr_sessions_startEpochMs` ON `hr_sessions` (`startEpochMs`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_hr_sessions_linkedWorkoutId` ON `hr_sessions` (`linkedWorkoutId`)"
                )
            }
        }

        /**
         * Lossless migration from v3 to v4 adding Health Connect recovery, external exercise,
         * and workout export tracking tables.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hc_daily_metrics` (
                        `date` TEXT NOT NULL,
                        `sleepDurationMin` INTEGER,
                        `deepSleepMin` INTEGER,
                        `remSleepMin` INTEGER,
                        `lightSleepMin` INTEGER,
                        `awakeSleepMin` INTEGER,
                        `restingHrBpm` INTEGER,
                        `hrvRmssdMs` REAL,
                        `steps` INTEGER,
                        `activeCaloriesKcal` INTEGER,
                        `totalCaloriesKcal` INTEGER,
                        `weightKg` REAL,
                        `weightLb` REAL,
                        `bodyFatPercent` REAL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`date`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hc_exercises` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `exerciseType` INTEGER NOT NULL,
                        `exerciseTypeLabel` TEXT NOT NULL,
                        `startEpochMs` INTEGER NOT NULL,
                        `endEpochMs` INTEGER NOT NULL,
                        `durationMin` INTEGER NOT NULL,
                        `avgHr` INTEGER,
                        `maxHr` INTEGER,
                        `activeCaloriesKcal` INTEGER,
                        `distanceMeters` REAL,
                        `sourcePackage` TEXT NOT NULL,
                        `notes` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_hc_exercises_startEpochMs` ON `hc_exercises` (`startEpochMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hc_exports` (
                        `clientRecordId` TEXT NOT NULL,
                        `sourceKind` TEXT NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `exportedAtMs` INTEGER NOT NULL,
                        `hcRecordId` TEXT,
                        `hrSampleCount` INTEGER NOT NULL,
                        PRIMARY KEY(`clientRecordId`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Lossless migration from v4 to v5 adding local direct BLE FTMS air-bike ride storage.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_rides` (
                        `rideId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `deviceAddress` TEXT NOT NULL,
                        `deviceName` TEXT NOT NULL,
                        `startLocalIso` TEXT NOT NULL,
                        `startEpochMs` INTEGER NOT NULL,
                        `endEpochMs` INTEGER NOT NULL,
                        `movingTimeSec` INTEGER NOT NULL,
                        `distanceMeters` REAL NOT NULL,
                        `totalCaloriesKcal` INTEGER,
                        `avgCadenceRpm` REAL,
                        `avgWatts` REAL,
                        `maxWatts` INTEGER,
                        `avgHr` INTEGER,
                        `maxHr` INTEGER,
                        `hrSource` TEXT NOT NULL,
                        `vprLevelSummary` TEXT,
                        `avgVprLevel` REAL,
                        `intervalConfigLabel` TEXT,
                        `timeJson` TEXT NOT NULL,
                        `wattsJson` TEXT NOT NULL,
                        `cadenceJson` TEXT NOT NULL,
                        `heartRateJson` TEXT NOT NULL,
                        `resistanceTenthsJson` TEXT NOT NULL,
                        `isInProgress` INTEGER NOT NULL,
                        PRIMARY KEY(`rideId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_local_rides_startEpochMs` ON `local_rides` (`startEpochMs`)"
                )
            }
        }

        /**
         * Lossless migration from v5 to v6 adding standalone exercise metadata (Tonal, dumbbells,
         * unilateral, bodyweight factors), smart volume fields, set completion timestamps, and
         * local-first source ownership flags while preserving all historical Hevy data untouched.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // workouts
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'")
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `routineId` TEXT")
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `isInProgress` INTEGER NOT NULL DEFAULT 0")

                // workout_sets (preserve historical Hevy volume via LEGACY_HEVY)
                db.execSQL("ALTER TABLE `workout_sets` ADD COLUMN `loadBasis` TEXT NOT NULL DEFAULT 'LEGACY_HEVY'")
                db.execSQL("ALTER TABLE `workout_sets` ADD COLUMN `bodyweightFactor` REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE `workout_sets` ADD COLUMN `side` TEXT")
                db.execSQL("ALTER TABLE `workout_sets` ADD COLUMN `completedAtEpochMs` INTEGER")
                db.execSQL("ALTER TABLE `workout_sets` ADD COLUMN `isCompleted` INTEGER NOT NULL DEFAULT 1")

                // exercise_templates
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `loadBasis` TEXT NOT NULL DEFAULT 'TOTAL_LOAD'")
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `bodyweightFactor` REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `implementWeightLb` REAL")
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `tonalAttachment` TEXT")
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `variantTag` TEXT")
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `secondaryMusclesJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `defaultRestSeconds` INTEGER NOT NULL DEFAULT 90")
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `notes` TEXT")
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `isArchived` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `exercise_templates` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'")

                // body_measurements, routine_folders, routines
                db.execSQL("ALTER TABLE `body_measurements` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'")
                db.execSQL("ALTER TABLE `routine_folders` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'")
                db.execSQL("ALTER TABLE `routines` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'HEVY'")
            }
        }

        /**
         * Lossless migration from v6 to v7 adding natural-language report storage on Coach messages
         * and offline-refreshable saved reports.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `coach_messages` ADD COLUMN `reportJson` TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_reports` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT,
                        `prompt` TEXT NOT NULL,
                        `sqlQuery` TEXT NOT NULL,
                        `reportSpecJson` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        `lastRunAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_saved_reports_updatedAtMs` ON `saved_reports` (`updatedAtMs`)"
                )
            }
        }

        /**
         * Lossless migration from v7 to v8 adding Recovery / Deload flags on workouts and routines.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `isRecovery` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `routines` ADD COLUMN `isRecovery` INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun build(context: Context): TrainingHubDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                TrainingHubDatabase::class.java,
                "training_hub.db"
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8
                )
                .fallbackToDestructiveMigration()
                .build()
    }
}
