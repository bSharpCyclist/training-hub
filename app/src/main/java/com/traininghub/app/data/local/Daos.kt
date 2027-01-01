package com.traininghub.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TrainingDao {
    // --- Workouts & Sets ---
    @Query("SELECT * FROM workouts ORDER BY startEpochMs DESC")
    fun observeWorkouts(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts ORDER BY startEpochMs DESC")
    suspend fun getAllWorkouts(): List<WorkoutEntity>

    @Query("SELECT id FROM workouts")
    suspend fun getAllWorkoutIds(): List<String>

    @Query("SELECT * FROM workout_sets ORDER BY startEpochMs DESC, exerciseIndex ASC, setIndex ASC")
    fun observeAllSets(): Flow<List<WorkoutSetEntity>>

    @Query("SELECT * FROM workout_sets ORDER BY startEpochMs DESC, exerciseIndex ASC, setIndex ASC")
    suspend fun getAllSets(): List<WorkoutSetEntity>

    @Query("SELECT * FROM workout_sets WHERE workoutId = :workoutId ORDER BY exerciseIndex ASC, setIndex ASC")
    suspend fun getSetsForWorkout(workoutId: String): List<WorkoutSetEntity>

    @Query("SELECT * FROM workout_sets WHERE workoutId IN (:workoutIds)")
    suspend fun getSetsForWorkouts(workoutIds: List<String>): List<WorkoutSetEntity>

    @Query(
        """
        UPDATE workout_sets
        SET loadBasis = :loadBasis, bodyweightFactor = :bodyweightFactor
        WHERE exerciseTemplateId = :templateId
           OR (exerciseTemplateId IS NULL AND LOWER(exerciseTitle) = LOWER(:exerciseTitle))
        """
    )
    suspend fun updateSetVolumeRuleForExercise(
        templateId: String,
        exerciseTitle: String,
        loadBasis: String,
        bodyweightFactor: Double
    ): Int

    @Query(
        """
        UPDATE workout_sets
        SET exerciseTitle = :newTitle
        WHERE exerciseTemplateId = :templateId
           OR (exerciseTemplateId IS NULL AND LOWER(exerciseTitle) = LOWER(:oldTitle))
        """
    )
    suspend fun renameExerciseInWorkoutSets(
        templateId: String,
        oldTitle: String,
        newTitle: String
    ): Int

    @Query(
        """
        UPDATE workout_sets
        SET exerciseTemplateId = :toTemplateId, exerciseTitle = :toTitle
        WHERE exerciseTemplateId = :fromTemplateId
           OR (exerciseTemplateId IS NULL AND LOWER(exerciseTitle) = LOWER(:fromTitle))
        """
    )
    suspend fun reassignWorkoutSetsToTemplate(
        fromTemplateId: String,
        fromTitle: String,
        toTemplateId: String,
        toTitle: String
    ): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkouts(workouts: List<WorkoutEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkoutSets(sets: List<WorkoutSetEntity>)

    @Query("DELETE FROM workout_sets WHERE workoutId IN (:workoutIds)")
    suspend fun deleteSetsForWorkouts(workoutIds: List<String>)

    @Transaction
    suspend fun replaceWorkoutsAndSets(workouts: List<WorkoutEntity>, sets: List<WorkoutSetEntity>) {
        if (workouts.isNotEmpty()) {
            upsertWorkouts(workouts)
            deleteSetsForWorkouts(workouts.map { it.id })
        }
        if (sets.isNotEmpty()) {
            upsertWorkoutSets(sets)
        }
    }

    @Query("SELECT * FROM workouts WHERE id = :id")
    suspend fun getWorkoutById(id: String): WorkoutEntity?

    @Query("SELECT * FROM workouts WHERE isInProgress = 1 ORDER BY startEpochMs DESC LIMIT 1")
    suspend fun getInProgressWorkout(): WorkoutEntity?

    @Query("DELETE FROM workouts WHERE id = :workoutId")
    suspend fun deleteWorkoutById(workoutId: String)

    @Query("UPDATE hr_sessions SET linkedWorkoutId = NULL WHERE linkedWorkoutId = :workoutId")
    suspend fun unlinkHrSessionsForWorkout(workoutId: String)

    @Query("DELETE FROM hr_sessions WHERE linkedWorkoutId = :workoutId")
    suspend fun deleteHrSessionsForWorkout(workoutId: String)

    @Transaction
    suspend fun deleteWorkoutAndSets(
        workoutId: String,
        deleteLinkedHr: Boolean = false,
        linkedHrSessionId: String? = null
    ) {
        deleteSetsForWorkouts(listOf(workoutId))
        deleteWorkoutById(workoutId)
        if (deleteLinkedHr) {
            deleteHrSessionsForWorkout(workoutId)
            if (!linkedHrSessionId.isNullOrBlank()) {
                deleteHrSession(linkedHrSessionId)
            }
        } else {
            unlinkHrSessionsForWorkout(workoutId)
        }
    }

    @Query("DELETE FROM workouts")
    suspend fun clearWorkouts()

    @Query("DELETE FROM workout_sets")
    suspend fun clearWorkoutSets()

    @Query("DELETE FROM workout_sets WHERE workoutId IN (SELECT id FROM workouts WHERE source = 'HEVY')")
    suspend fun clearHevyWorkoutSets()

    @Query("DELETE FROM workouts WHERE source = 'HEVY'")
    suspend fun clearHevyWorkouts()

    // --- Exercise Templates ---
    @Query("SELECT * FROM exercise_templates ORDER BY title ASC")
    fun observeExerciseTemplates(): Flow<List<ExerciseTemplateEntity>>

    @Query("SELECT * FROM exercise_templates ORDER BY title ASC")
    suspend fun getAllExerciseTemplates(): List<ExerciseTemplateEntity>

    @Query("SELECT * FROM exercise_templates WHERE id = :id")
    suspend fun getExerciseTemplateById(id: String): ExerciseTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExerciseTemplate(template: ExerciseTemplateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExerciseTemplates(templates: List<ExerciseTemplateEntity>)

    @Query("UPDATE exercise_templates SET isArchived = :archived WHERE id = :id")
    suspend fun setExerciseTemplateArchived(id: String, archived: Boolean)

    @Query("DELETE FROM exercise_templates WHERE id = :id")
    suspend fun deleteExerciseTemplate(id: String)

    @Query("DELETE FROM exercise_templates WHERE source = 'HEVY'")
    suspend fun clearHevyExerciseTemplates()

    @Query("DELETE FROM exercise_templates")
    suspend fun clearExerciseTemplates()

    // --- Body Measurements ---
    @Query("SELECT * FROM body_measurements ORDER BY date ASC")
    fun observeBodyMeasurements(): Flow<List<BodyMeasurementEntity>>

    @Query("SELECT * FROM body_measurements ORDER BY date ASC")
    suspend fun getAllBodyMeasurements(): List<BodyMeasurementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBodyMeasurement(item: BodyMeasurementEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBodyMeasurements(items: List<BodyMeasurementEntity>)

    @Query("DELETE FROM body_measurements WHERE date = :date")
    suspend fun deleteBodyMeasurement(date: String)

    @Query("DELETE FROM body_measurements WHERE source = 'HEVY'")
    suspend fun clearHevyBodyMeasurements()

    @Query("DELETE FROM body_measurements")
    suspend fun clearBodyMeasurements()

    // --- Routines & Folders ---
    @Query("SELECT * FROM routine_folders ORDER BY indexOrder ASC, title ASC")
    fun observeRoutineFolders(): Flow<List<RoutineFolderEntity>>

    @Query("SELECT * FROM routine_folders ORDER BY indexOrder ASC, title ASC")
    suspend fun getAllRoutineFolders(): List<RoutineFolderEntity>

    @Query("SELECT MIN(id) FROM routine_folders")
    suspend fun getMinRoutineFolderId(): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutineFolder(folder: RoutineFolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutineFolders(folders: List<RoutineFolderEntity>)

    @Query("UPDATE routine_folders SET title = :title, source = 'LOCAL' WHERE id = :id")
    suspend fun renameRoutineFolder(id: Int, title: String)

    @Query("UPDATE routines SET folderId = NULL WHERE folderId = :folderId")
    suspend fun unassignRoutinesInFolder(folderId: Int)

    @Query("DELETE FROM routine_folders WHERE id = :id")
    suspend fun deleteRoutineFolder(id: Int)

    @Transaction
    suspend fun deleteRoutineFolderSafely(id: Int) {
        unassignRoutinesInFolder(id)
        deleteRoutineFolder(id)
    }

    @Query("DELETE FROM routine_folders WHERE source = 'HEVY'")
    suspend fun clearHevyRoutineFolders()

    @Query("DELETE FROM routine_folders")
    suspend fun clearRoutineFolders()

    @Query("SELECT * FROM routines ORDER BY title ASC")
    fun observeRoutines(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines ORDER BY title ASC")
    suspend fun getAllRoutines(): List<RoutineEntity>

    @Query("SELECT * FROM routines WHERE id = :id")
    suspend fun getRoutineById(id: String): RoutineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutine(routine: RoutineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutines(routines: List<RoutineEntity>)

    @Query("DELETE FROM routines WHERE id = :id")
    suspend fun deleteRoutine(id: String)

    @Query("DELETE FROM routines WHERE source = 'HEVY'")
    suspend fun clearHevyRoutines()

    @Query("DELETE FROM routines")
    suspend fun clearRoutines()

    // --- Strava Rides, Streams, Lifting HR & Bikes ---
    @Query("SELECT * FROM strava_rides ORDER BY startEpochMs DESC")
    fun observeStravaRides(): Flow<List<StravaRideEntity>>

    @Query("SELECT * FROM strava_rides ORDER BY startEpochMs DESC")
    suspend fun getAllStravaRides(): List<StravaRideEntity>

    @Query("SELECT * FROM strava_rides WHERE rideId = :rideId")
    suspend fun getStravaRide(rideId: String): StravaRideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStravaRides(rides: List<StravaRideEntity>)

    @Query("SELECT * FROM strava_ride_streams")
    fun observeStravaRideStreams(): Flow<List<StravaRideStreamEntity>>

    @Query("SELECT * FROM strava_ride_streams")
    suspend fun getAllStravaRideStreams(): List<StravaRideStreamEntity>

    @Query("SELECT * FROM strava_ride_streams WHERE rideId = :rideId")
    suspend fun getStravaRideStream(rideId: String): StravaRideStreamEntity?

    @Query("SELECT rideId FROM strava_ride_streams")
    suspend fun getStreamRideIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStravaRideStream(stream: StravaRideStreamEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStravaRideStreams(streams: List<StravaRideStreamEntity>)

    @Query("SELECT * FROM strava_lift_hr ORDER BY startEpochMs DESC")
    fun observeStravaLiftHr(): Flow<List<StravaLiftHrEntity>>

    @Query("SELECT * FROM strava_lift_hr ORDER BY startEpochMs DESC")
    suspend fun getAllStravaLiftHr(): List<StravaLiftHrEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStravaLiftHr(items: List<StravaLiftHrEntity>)

    @Query("SELECT * FROM strava_bikes ORDER BY isPrimary DESC, name ASC")
    fun observeStravaBikes(): Flow<List<StravaBikeEntity>>

    @Query("SELECT * FROM strava_bikes ORDER BY isPrimary DESC, name ASC")
    suspend fun getAllStravaBikes(): List<StravaBikeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStravaBikes(bikes: List<StravaBikeEntity>)

    @Query("DELETE FROM strava_rides")
    suspend fun clearStravaRides()

    @Query("DELETE FROM strava_ride_streams")
    suspend fun clearStravaRideStreams()

    @Query("DELETE FROM strava_lift_hr")
    suspend fun clearStravaLiftHr()

    @Query("DELETE FROM strava_bikes")
    suspend fun clearStravaBikes()

    // --- Coach Threads & Chat ---
    @Query("SELECT * FROM coach_threads ORDER BY updatedAtMs DESC")
    fun observeCoachThreads(): Flow<List<CoachThreadEntity>>

    @Query("SELECT * FROM coach_threads ORDER BY updatedAtMs DESC")
    suspend fun getAllCoachThreads(): List<CoachThreadEntity>

    @Query("SELECT * FROM coach_threads WHERE id = :threadId")
    suspend fun getCoachThread(threadId: String): CoachThreadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCoachThread(thread: CoachThreadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCoachThreads(threads: List<CoachThreadEntity>)

    @Query("UPDATE coach_threads SET title = :title, updatedAtMs = :updatedAtMs WHERE id = :threadId")
    suspend fun renameCoachThread(threadId: String, title: String, updatedAtMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM coach_threads WHERE id = :threadId")
    suspend fun deleteCoachThread(threadId: String)

    @Query("DELETE FROM coach_threads")
    suspend fun clearAllCoachThreads()

    @Query("SELECT * FROM coach_messages WHERE threadId = :threadId ORDER BY createdAtMs ASC, id ASC")
    fun observeCoachMessages(threadId: String): Flow<List<CoachMessageEntity>>

    @Query("SELECT * FROM coach_messages WHERE threadId = :threadId ORDER BY createdAtMs ASC, id ASC")
    suspend fun getCoachMessages(threadId: String): List<CoachMessageEntity>

    @Query("SELECT * FROM coach_messages ORDER BY createdAtMs ASC, id ASC")
    suspend fun getAllCoachMessages(): List<CoachMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoachMessage(message: CoachMessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCoachMessages(messages: List<CoachMessageEntity>)

    @Query("DELETE FROM coach_messages WHERE threadId = :threadId")
    suspend fun clearCoachThread(threadId: String)

    @Query("DELETE FROM coach_messages")
    suspend fun clearAllCoachMessages()

    @Transaction
    suspend fun deleteCoachThreadAndMessages(threadId: String) {
        clearCoachThread(threadId)
        deleteCoachThread(threadId)
    }

    // --- Direct BLE Heart Rate Sessions (local user recordings) ---
    @Query("SELECT * FROM hr_sessions ORDER BY startEpochMs DESC")
    fun observeHrSessions(): Flow<List<HrSessionEntity>>

    @Query("SELECT * FROM hr_sessions ORDER BY startEpochMs DESC")
    suspend fun getAllHrSessions(): List<HrSessionEntity>

    @Query("SELECT * FROM hr_sessions WHERE id = :id")
    suspend fun getHrSession(id: String): HrSessionEntity?

    @Query("SELECT * FROM hr_sessions WHERE isInProgress = 1 ORDER BY startEpochMs DESC")
    suspend fun getInProgressHrSessions(): List<HrSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHrSession(session: HrSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHrSessions(sessions: List<HrSessionEntity>)

    @Query("UPDATE hr_sessions SET linkedWorkoutId = :workoutId WHERE id = :sessionId")
    suspend fun linkHrSessionToWorkout(sessionId: String, workoutId: String?)

    @Query("DELETE FROM hr_sessions WHERE id = :sessionId")
    suspend fun deleteHrSession(sessionId: String)

    @Query("DELETE FROM hr_sessions")
    suspend fun clearAllHrSessions()

    // --- Android Health Connect (Google Health / Fitbit local cache & export log) ---
    @Query("SELECT * FROM hc_daily_metrics ORDER BY date DESC")
    fun observeHealthConnectDaily(): Flow<List<HealthConnectDailyEntity>>

    @Query("SELECT * FROM hc_daily_metrics ORDER BY date DESC")
    suspend fun getAllHealthConnectDaily(): List<HealthConnectDailyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHealthConnectDaily(items: List<HealthConnectDailyEntity>)

    @Query("DELETE FROM hc_daily_metrics")
    suspend fun clearHealthConnectDaily()

    @Query("SELECT * FROM hc_exercises ORDER BY startEpochMs DESC")
    fun observeHealthConnectExercises(): Flow<List<HealthConnectExerciseEntity>>

    @Query("SELECT * FROM hc_exercises ORDER BY startEpochMs DESC")
    suspend fun getAllHealthConnectExercises(): List<HealthConnectExerciseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHealthConnectExercises(items: List<HealthConnectExerciseEntity>)

    @Query("DELETE FROM hc_exercises")
    suspend fun clearHealthConnectExercises()

    @Query("SELECT * FROM hc_exports ORDER BY exportedAtMs DESC")
    fun observeHealthConnectExports(): Flow<List<HealthConnectExportEntity>>

    @Query("SELECT * FROM hc_exports ORDER BY exportedAtMs DESC")
    suspend fun getAllHealthConnectExports(): List<HealthConnectExportEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHealthConnectExport(item: HealthConnectExportEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHealthConnectExports(items: List<HealthConnectExportEntity>)

    @Query("DELETE FROM hc_exports")
    suspend fun clearAllHealthConnectExports()

    // --- Direct BLE Air-Bike Rides (local user recordings) ---
    @Query("SELECT * FROM local_rides ORDER BY startEpochMs DESC")
    fun observeLocalRides(): Flow<List<LocalRideEntity>>

    @Query("SELECT * FROM local_rides ORDER BY startEpochMs DESC")
    suspend fun getAllLocalRides(): List<LocalRideEntity>

    @Query("SELECT * FROM local_rides WHERE rideId = :rideId")
    suspend fun getLocalRide(rideId: String): LocalRideEntity?

    @Query("SELECT * FROM local_rides WHERE isInProgress = 1 ORDER BY startEpochMs DESC")
    suspend fun getInProgressLocalRides(): List<LocalRideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalRide(ride: LocalRideEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalRides(rides: List<LocalRideEntity>)

    @Query("DELETE FROM local_rides WHERE rideId = :rideId")
    suspend fun deleteLocalRide(rideId: String)

    @Query("DELETE FROM local_rides")
    suspend fun clearAllLocalRides()

    // --- Saved Natural-Language Reports (local user data) ---
    @Query("SELECT * FROM saved_reports ORDER BY updatedAtMs DESC")
    fun observeSavedReports(): Flow<List<SavedReportEntity>>

    @Query("SELECT * FROM saved_reports ORDER BY updatedAtMs DESC")
    suspend fun getAllSavedReports(): List<SavedReportEntity>

    @Query("SELECT * FROM saved_reports WHERE id = :id")
    suspend fun getSavedReport(id: String): SavedReportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedReport(report: SavedReportEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedReports(reports: List<SavedReportEntity>)

    @Query("UPDATE saved_reports SET title = :title, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun renameSavedReport(id: String, title: String, updatedAtMs: Long)

    @Query("DELETE FROM saved_reports WHERE id = :id")
    suspend fun deleteSavedReport(id: String)

    @Query("DELETE FROM saved_reports")
    suspend fun clearAllSavedReports()

    @Transaction
    suspend fun clearAllTrainingCache() {
        clearHevyWorkoutSets()
        clearHevyWorkouts()
        clearHevyExerciseTemplates()
        clearHevyBodyMeasurements()
        clearHevyRoutines()
        clearHevyRoutineFolders()
        clearStravaRideStreams()
        clearStravaRides()
        clearStravaLiftHr()
        clearStravaBikes()
        clearHealthConnectDaily()
        clearHealthConnectExercises()
        // Note: LOCAL/SEED user data (local workouts, local/seed exercises, local bodyweights,
        // local routines, hr_sessions, local_rides, hc_exports, and saved_reports) is intentionally preserved.
    }

    /**
     * Used exclusively by user-confirmed Replace-All backup restore inside a transaction.
     */
    @Transaction
    suspend fun clearAllTablesForRestore() {
        clearWorkoutSets()
        clearWorkouts()
        clearExerciseTemplates()
        clearBodyMeasurements()
        clearRoutines()
        clearRoutineFolders()
        clearStravaRideStreams()
        clearStravaRides()
        clearStravaLiftHr()
        clearStravaBikes()
        clearHealthConnectDaily()
        clearHealthConnectExercises()
        clearAllCoachMessages()
        clearAllCoachThreads()
        clearAllHrSessions()
        clearAllHealthConnectExports()
        clearAllLocalRides()
        clearAllSavedReports()
    }
}
