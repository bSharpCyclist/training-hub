package com.traininghub.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
        CoachMessageEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class TrainingHubDatabase : RoomDatabase() {
    abstract fun trainingDao(): TrainingDao

    companion object {
        fun build(context: Context): TrainingHubDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                TrainingHubDatabase::class.java,
                "training_hub.db"
            )
                .fallbackToDestructiveMigration()
                .build()
    }
}
