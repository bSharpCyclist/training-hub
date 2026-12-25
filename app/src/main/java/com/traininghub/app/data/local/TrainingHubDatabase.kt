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
        CoachMessageEntity::class
    ],
    version = 2,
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

        fun build(context: Context): TrainingHubDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                TrainingHubDatabase::class.java,
                "training_hub.db"
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration()
                .build()
    }
}
