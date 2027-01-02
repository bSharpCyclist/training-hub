package com.traininghub.app.data.repository

import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.local.StravaBikeEntity
import com.traininghub.app.data.local.StravaLiftHrEntity
import com.traininghub.app.data.local.StravaRideEntity
import com.traininghub.app.data.local.StravaRideStreamEntity
import com.traininghub.app.data.local.TrainingDao
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import com.traininghub.app.data.remote.NetworkModule
import com.traininghub.app.data.remote.hevy.HevyApiService
import com.traininghub.app.data.remote.hevy.HevyCreateCustomExerciseRequest
import com.traininghub.app.data.remote.hevy.HevyCustomExercisePayload
import com.traininghub.app.data.remote.hevy.HevyPostRoutineFolderRequest
import com.traininghub.app.data.remote.hevy.HevyPostRoutineRequest
import com.traininghub.app.data.remote.hevy.HevyPutRoutineRequest
import com.traininghub.app.data.remote.hevy.HevyRoutineExerciseDto
import com.traininghub.app.data.remote.hevy.HevyRoutineFolderPayload
import com.traininghub.app.data.remote.strava.StravaApiService
import com.traininghub.app.data.remote.strava.StravaAuthManager
import com.traininghub.app.domain.model.RoutineDraft
import com.traininghub.app.domain.model.toHevyPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt

data class HevyApiImportOptions(
    val importWorkouts: Boolean = true,
    val importRoutines: Boolean = true,
    val importExercises: Boolean = true,
    val onlyUsedAndCustomExercises: Boolean = true,
    val importBodyMeasurements: Boolean = true,
    val disconnectAfterImport: Boolean = false
) {
    fun hasAnySelected(): Boolean =
        importWorkouts || importRoutines || importExercises || importBodyMeasurements
}

data class SyncResult(
    val hevyWorkoutsSynced: Int = 0,
    val hevyTemplatesSynced: Int = 0,
    val hevyMeasurementsSynced: Int = 0,
    val hevyRoutinesSynced: Int = 0,
    val hevyDisconnectedAfterImport: Boolean = false,
    val stravaRidesSynced: Int = 0,
    val stravaStreamsFetched: Int = 0,
    val stravaLiftHrSynced: Int = 0,
    val errors: List<String> = emptyList()
) {
    fun toSummaryString(): String {
        val parts = mutableListOf<String>()
        val hevyBits = mutableListOf<String>()
        if (hevyWorkoutsSynced > 0) hevyBits += "$hevyWorkoutsSynced workouts"
        if (hevyRoutinesSynced > 0) hevyBits += "$hevyRoutinesSynced routines"
        if (hevyTemplatesSynced > 0) hevyBits += "$hevyTemplatesSynced exercises"
        if (hevyMeasurementsSynced > 0) hevyBits += "$hevyMeasurementsSynced weigh-ins"
        if (hevyBits.isNotEmpty()) {
            val suffix = if (hevyDisconnectedAfterImport) " (key cleared)" else ""
            parts += "Hevy: ${hevyBits.joinToString(", ")}$suffix"
        } else if (hevyDisconnectedAfterImport) {
            parts += "Hevy import complete (key cleared)"
        }
        if (stravaRidesSynced > 0 || stravaStreamsFetched > 0 || stravaLiftHrSynced > 0) {
            parts += "Strava: $stravaRidesSynced rides ($stravaStreamsFetched streams), $stravaLiftHrSynced lift HRs"
        }
        if (errors.isNotEmpty()) {
            parts += "Warnings: ${errors.joinToString("; ")}"
        }
        return if (parts.isEmpty()) "Up to date" else parts.joinToString(" · ")
    }
}

class TrainingSyncRepository(
    private val dao: TrainingDao,
    private val credentials: SecureCredentialStore,
    private val hevyApi: HevyApiService,
    private val stravaApi: StravaApiService,
    private val stravaAuth: StravaAuthManager
) {
    private val json = NetworkModule.json

    suspend fun testHevyConnection(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = apiKey.trim()
            require(trimmed.isNotBlank()) { "Please enter your Hevy Pro API key." }
            val resp = hevyApi.getUserInfo(trimmed)
            if (resp.isSuccessful) {
                val name = resp.body()?.data?.name?.takeIf { it.isNotBlank() } ?: "Hevy Pro account"
                "Connected to $name"
            } else {
                // Fallback check against /v1/workouts in case /v1/user/info is unavailable on some keys
                val workouts = hevyApi.getWorkouts(trimmed, page = 1, pageSize = 1)
                "Connected (${workouts.pageCount} workout pages found)"
            }
        }
    }

    suspend fun syncAll(forceFull: Boolean = false): SyncResult = withContext(Dispatchers.IO) {
        var hevyWorkouts = 0
        var hevyTemplates = 0
        var hevyMeasurements = 0
        var hevyRoutines = 0
        var stravaRides = 0
        var stravaStreams = 0
        var stravaLiftHr = 0
        val errors = mutableListOf<String>()

        if (credentials.hevyApiKey.isNotBlank()) {
            try {
                val h = syncHevy(forceFull)
                hevyWorkouts = h.hevyWorkoutsSynced
                hevyTemplates = h.hevyTemplatesSynced
                hevyMeasurements = h.hevyMeasurementsSynced
                hevyRoutines = h.hevyRoutinesSynced
                errors += h.errors
            } catch (e: Exception) {
                errors += "Hevy sync failed: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        if (credentials.isStravaConnected) {
            try {
                val s = syncStrava(forceFull)
                stravaRides = s.stravaRidesSynced
                stravaStreams = s.stravaStreamsFetched
                stravaLiftHr = s.stravaLiftHrSynced
                errors += s.errors
            } catch (e: Exception) {
                errors += "Strava sync failed: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        val result = SyncResult(
            hevyWorkoutsSynced = hevyWorkouts,
            hevyTemplatesSynced = hevyTemplates,
            hevyMeasurementsSynced = hevyMeasurements,
            hevyRoutinesSynced = hevyRoutines,
            stravaRidesSynced = stravaRides,
            stravaStreamsFetched = stravaStreams,
            stravaLiftHrSynced = stravaLiftHr,
            errors = errors
        )
        credentials.lastSyncEpochMs = System.currentTimeMillis()
        credentials.lastSyncSummary = result.toSummaryString()
        result
    }

    suspend fun syncHevy(
        forceFull: Boolean = false,
        options: HevyApiImportOptions = HevyApiImportOptions(),
        apiKeyOverride: String? = null
    ): SyncResult = withContext(Dispatchers.IO) {
        val apiKey = (apiKeyOverride ?: credentials.hevyApiKey).trim()
        require(apiKey.isNotBlank()) { "Hevy Pro API key is not configured." }
        require(options.hasAnySelected()) { "Select at least one category to import." }
        val errors = mutableListOf<String>()

        // 1. Fetch Hevy exercise templates into memory first so workouts/routines get exact
        // Hevy exercise types (e.g. bodyweight_weighted) without blindly dumping ~400+ unused
        // built-in Hevy catalog exercises into the local library when onlyUsedAndCustomExercises is on.
        val existingTemplates = dao.getAllExerciseTemplates()
        val existingById = existingTemplates.associateBy { it.id }
        val templateTypeById = existingTemplates.associate { it.id to it.type }.toMutableMap()
        val templateTypeByTitle = existingTemplates.associate { it.title to it.type }.toMutableMap()
        var syncedTemplatesCount = 0

        val hasHevyTemplates = existingTemplates.any { it.source == com.traininghub.app.domain.model.ExerciseSource.HEVY }
        val shouldFetchTemplates = (options.importExercises && (forceFull || !hasHevyTemplates)) ||
            (forceFull && (options.importWorkouts || options.importRoutines))
        val fetchedTemplates = mutableListOf<ExerciseTemplateEntity>()
        if (shouldFetchTemplates) {
            try {
                var page = 1
                var pageCount = 1
                while (page <= pageCount && page <= 50) {
                    val resp = hevyApi.getExerciseTemplates(apiKey, page = page, pageSize = 100)
                    pageCount = resp.pageCount.coerceAtLeast(1)
                    resp.exerciseTemplates.forEach { t ->
                        val prev = existingById[t.id]
                        val entity = if (prev != null) {
                            // Preserve user's v6 metadata AND any local renames/cleaned titles
                            prev.copy(
                                title = prev.title.ifBlank { t.title },
                                type = t.type,
                                isCustom = t.isCustom
                            )
                        } else {
                            ExerciseCatalogClassifier.classifyLegacyTemplate(
                                ExerciseTemplateEntity(
                                    id = t.id,
                                    title = t.title,
                                    type = t.type,
                                    primaryMuscleGroup = t.primaryMuscleGroup,
                                    equipment = t.equipment,
                                    isCustom = t.isCustom,
                                    source = com.traininghub.app.domain.model.ExerciseSource.HEVY
                                )
                            )
                        }
                        fetchedTemplates += entity
                        templateTypeById[t.id] = t.type
                        templateTypeByTitle[t.title] = t.type
                    }
                    page++
                }
            } catch (e: Exception) {
                if (options.importExercises) {
                    errors += "Exercise templates: ${e.message}"
                }
            }
        }

        // 2. Body measurements (dated weigh-ins for Hevy-accurate volume; never overwrite local entries)
        var measurementsCount = 0
        if (options.importBodyMeasurements) {
            try {
                val localBwDates = dao.getAllBodyMeasurements()
                    .filter { it.source == com.traininghub.app.domain.model.ExerciseSource.LOCAL }
                    .map { it.date }
                    .toSet()
                val fetchedBw = mutableListOf<BodyMeasurementEntity>()
                var page = 1
                var pageCount = 1
                while (page <= pageCount && page <= 50) {
                    val resp = hevyApi.getBodyMeasurements(apiKey, page = page, pageSize = 10)
                    pageCount = resp.pageCount.coerceAtLeast(1)
                    resp.bodyMeasurements.forEach { m ->
                        val kg = m.weightKg
                        if (m.date.length >= 10 && kg != null && kg > 0.0) {
                            val day = m.date.take(10)
                            if (day !in localBwDates) {
                                fetchedBw += BodyMeasurementEntity(
                                    date = day,
                                    weightKg = kg,
                                    weightLb = kg * TrainingConfig.LB_PER_KG,
                                    source = com.traininghub.app.domain.model.ExerciseSource.HEVY
                                )
                            }
                        }
                    }
                    page++
                }
                if (fetchedBw.isNotEmpty()) {
                    dao.upsertBodyMeasurements(fetchedBw)
                    measurementsCount = fetchedBw.size
                }
            } catch (e: Exception) {
                errors += "Body measurements: ${e.message}"
            }
        }

        // 3. Workouts (incremental: stop once we hit a full page of already-known workouts)
        val workoutsToSave = mutableListOf<WorkoutEntity>()
        var importedWorkoutSets: List<WorkoutSetEntity> = emptyList()
        val referencedTemplateIds = mutableSetOf<String>()
        if (options.importWorkouts) {
            val existingWorkoutIds = if (forceFull) emptySet() else dao.getAllWorkoutIds().toSet()
            val setsToSave = mutableListOf<WorkoutSetEntity>()

            var page = 1
            var pageCount = 1
            while (page <= pageCount && page <= 60) {
                val resp = hevyApi.getWorkouts(apiKey, page = page, pageSize = 10)
                pageCount = resp.pageCount.coerceAtLeast(1)
                var allAlreadyKnown = resp.workouts.isNotEmpty()
                for (w in resp.workouts) {
                    if (w.id !in existingWorkoutIds) {
                        allAlreadyKnown = false
                    }
                    val startMs = parseIsoToEpochMs(w.startTime)
                    val endMs = parseIsoToEpochMs(w.endTime).let { if (it > 0) it else startMs }
                    workoutsToSave += WorkoutEntity(
                        id = w.id,
                        title = w.title.ifBlank { "Workout" },
                        description = w.description,
                        startTimeIso = w.startTime,
                        endTimeIso = w.endTime,
                        startEpochMs = startMs,
                        endEpochMs = endMs,
                        updatedAtIso = w.updatedAt,
                        source = com.traininghub.app.domain.model.ExerciseSource.HEVY
                    )
                    for (ex in w.exercises) {
                        ex.exerciseTemplateId?.takeIf { it.isNotBlank() }?.let { referencedTemplateIds += it }
                        val exType = ex.exerciseTemplateId?.let { templateTypeById[it] }
                            ?: templateTypeByTitle[ex.title]
                        for (s in ex.sets) {
                            setsToSave += WorkoutSetEntity(
                                id = "${w.id}_${ex.index}_${s.index}",
                                workoutId = w.id,
                                workoutTitle = w.title.ifBlank { "Workout" },
                                startTimeIso = w.startTime,
                                endTimeIso = w.endTime,
                                startEpochMs = startMs,
                                endEpochMs = endMs,
                                exerciseIndex = ex.index,
                                exerciseTitle = ex.title,
                                exerciseTemplateId = ex.exerciseTemplateId,
                                exerciseType = exType,
                                exerciseNotes = ex.notes,
                                setIndex = s.index,
                                setType = s.type.lowercase(),
                                weightKg = s.weightKg,
                                reps = s.reps,
                                rpe = s.rpe,
                                durationSeconds = s.durationSeconds,
                                distanceMeters = s.distanceMeters,
                                loadBasis = com.traininghub.app.domain.model.LoadBasis.LEGACY_HEVY.key
                            )
                        }
                    }
                }
                // Always fetch page 1 to catch recent edits, stop on subsequent pages if all known
                if (!forceFull && page >= 2 && allAlreadyKnown) break
                page++
            }
            if (workoutsToSave.isNotEmpty()) {
                // Preserve any local Recovery workout flags and custom per-exercise volume rules / recovery set flags
                val existingWorkoutsById = dao.getAllWorkouts().associateBy { it.id }
                val mergedWorkouts = workoutsToSave.map { incoming ->
                    val prev = existingWorkoutsById[incoming.id]
                    if (prev != null && prev.isRecovery) {
                        incoming.copy(isRecovery = true)
                    } else {
                        incoming
                    }
                }
                val existingSetsById = dao.getSetsForWorkouts(workoutsToSave.map { it.id })
                    .associateBy { it.id }
                val mergedSets = setsToSave.map { incoming ->
                    val prev = existingSetsById[incoming.id] ?: return@map incoming
                    var updated = incoming
                    if (prev.loadBasis != com.traininghub.app.domain.model.LoadBasis.LEGACY_HEVY.key) {
                        updated = updated.copy(
                            loadBasis = prev.loadBasis,
                            bodyweightFactor = prev.bodyweightFactor
                        )
                    }
                    if (prev.setType.equals("recovery", ignoreCase = true)) {
                        updated = updated.copy(setType = "recovery")
                    }
                    updated
                }
                dao.replaceWorkoutsAndSets(mergedWorkouts, mergedSets)
                importedWorkoutSets = mergedSets
            }
        }

        // 4. Routine Folders & Routines
        var routinesCount = 0
        if (options.importRoutines) {
            try {
                val (count, routineTemplateIds) = syncHevyRoutinesAndFoldersInternal(apiKey)
                routinesCount = count
                referencedTemplateIds += routineTemplateIds
            } catch (e: Exception) {
                errors += "Routines: ${e.message}"
            }
        }

        // 5. Save Hevy exercise templates (filtered to used + custom by default)
        if (fetchedTemplates.isNotEmpty()) {
            // Also include any templates already referenced in local Room workouts/routines
            // (e.g., if the user imports workouts first and exercises in a second pass).
            dao.getAllSets().forEach { s ->
                s.exerciseTemplateId?.takeIf { it.isNotBlank() }?.let { referencedTemplateIds += it }
            }
            dao.getAllRoutines().forEach { r ->
                runCatching {
                    json.decodeFromString<List<HevyRoutineExerciseDto>>(r.exercisesJson)
                }.getOrDefault(emptyList()).forEach { ex ->
                    if (ex.exerciseTemplateId.isNotBlank()) {
                        referencedTemplateIds += ex.exerciseTemplateId
                    }
                }
            }

            if (options.importExercises) {
                val templatesToSave = selectHevyTemplatesToImport(
                    fetchedTemplates = fetchedTemplates,
                    referencedTemplateIds = referencedTemplateIds,
                    onlyUsedAndCustom = options.onlyUsedAndCustomExercises
                )
                if (templatesToSave.isNotEmpty()) {
                    dao.upsertExerciseTemplates(templatesToSave)
                    syncedTemplatesCount += templatesToSave.size
                }
            } else if (options.importWorkouts || options.importRoutines) {
                // Workouts/routines were imported without the full library toggle — still fill in
                // exact Hevy metadata for any newly referenced template IDs missing locally.
                val missingReferenced = fetchedTemplates.filter {
                    it.id in referencedTemplateIds && it.id !in existingById
                }
                if (missingReferenced.isNotEmpty()) {
                    dao.upsertExerciseTemplates(missingReferenced)
                    syncedTemplatesCount += missingReferenced.size
                }
            }
        }

        // 6. Backfill any remaining template IDs referenced in imported workout sets that weren't
        // returned by /v1/exercise_templates (e.g. deleted custom exercises).
        if (importedWorkoutSets.isNotEmpty()) {
            val missingTemplates = ExerciseCatalogClassifier.backfillMissingTemplatesFromSets(
                existingTemplates = dao.getAllExerciseTemplates(),
                allSets = importedWorkoutSets
            )
            if (missingTemplates.isNotEmpty()) {
                dao.upsertExerciseTemplates(missingTemplates)
                syncedTemplatesCount += missingTemplates.size
            }
        }

        val disconnected = if (options.disconnectAfterImport && errors.isEmpty()) {
            credentials.hevyApiKey = ""
            true
        } else {
            false
        }

        SyncResult(
            hevyWorkoutsSynced = workoutsToSave.size,
            hevyTemplatesSynced = syncedTemplatesCount,
            hevyMeasurementsSynced = measurementsCount,
            hevyRoutinesSynced = routinesCount,
            hevyDisconnectedAfterImport = disconnected,
            errors = errors
        )
    }

    suspend fun syncHevyRoutinesAndFolders(apiKey: String = credentials.hevyApiKey): Int =
        syncHevyRoutinesAndFoldersInternal(apiKey).first

    private suspend fun syncHevyRoutinesAndFoldersInternal(
        apiKey: String
    ): Pair<Int, Set<String>> =
        withContext(Dispatchers.IO) {
            val folders = mutableListOf<RoutineFolderEntity>()
            var fPage = 1
            var fPages = 1
            while (fPage <= fPages && fPage <= 20) {
                val resp = hevyApi.getRoutineFolders(apiKey, page = fPage, pageSize = 10)
                fPages = resp.pageCount.coerceAtLeast(1)
                resp.routineFolders.forEach { f ->
                    folders += RoutineFolderEntity(
                        id = f.id,
                        indexOrder = f.index,
                        title = f.title,
                        source = com.traininghub.app.domain.model.ExerciseSource.HEVY
                    )
                }
                fPage++
            }
            val localFolderIds = dao.getAllRoutineFolders()
                .filter { it.source == com.traininghub.app.domain.model.ExerciseSource.LOCAL }
                .map { it.id }
                .toSet()
            val foldersToUpsert = folders.filterNot { it.id in localFolderIds }
            dao.clearHevyRoutineFolders()
            if (foldersToUpsert.isNotEmpty()) dao.upsertRoutineFolders(foldersToUpsert)

            val routines = mutableListOf<RoutineEntity>()
            val referencedTemplateIds = mutableSetOf<String>()
            var rPage = 1
            var rPages = 1
            while (rPage <= rPages && rPage <= 30) {
                val resp = hevyApi.getRoutines(apiKey, page = rPage, pageSize = 10)
                rPages = resp.pageCount.coerceAtLeast(1)
                resp.routines.forEach { r ->
                    r.exercises.forEach { ex ->
                        if (ex.exerciseTemplateId.isNotBlank()) {
                            referencedTemplateIds += ex.exerciseTemplateId
                        }
                    }
                    routines += RoutineEntity(
                        id = r.id,
                        title = r.title,
                        folderId = r.folderId,
                        notes = r.notes,
                        updatedAtIso = r.updatedAt,
                        exercisesJson = json.encodeToString<List<HevyRoutineExerciseDto>>(r.exercises),
                        source = com.traininghub.app.domain.model.ExerciseSource.HEVY
                    )
                }
                rPage++
            }
            val localRoutineIds = dao.getAllRoutines()
                .filter { it.source == com.traininghub.app.domain.model.ExerciseSource.LOCAL }
                .map { it.id }
                .toSet()
            val routinesToUpsert = routines.filterNot { it.id in localRoutineIds }
            dao.clearHevyRoutines()
            if (routinesToUpsert.isNotEmpty()) dao.upsertRoutines(routinesToUpsert)
            routinesToUpsert.size to referencedTemplateIds
        }

    suspend fun syncStrava(forceFull: Boolean = false): SyncResult = withContext(Dispatchers.IO) {
        val bearer = stravaAuth.getValidBearerToken()
        val errors = mutableListOf<String>()

        // 1. Discover athlete bikes (auto-select REP Strive Airbike if present)
        try {
            val athlete = stravaApi.getAthlete(bearer)
            val name = listOfNotNull(athlete.firstname, athlete.lastname)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            if (name.isNotBlank()) credentials.stravaAthleteName = name

            val bikes = athlete.bikes.map { b ->
                StravaBikeEntity(id = b.id, name = b.name, isPrimary = b.primary)
            }
            if (bikes.isNotEmpty()) {
                dao.upsertStravaBikes(bikes)
                if (credentials.stravaBikeGearId.isBlank()) {
                    val airbike = bikes.find {
                        it.name.contains("airbike", ignoreCase = true) ||
                            it.name.contains("strive", ignoreCase = true) ||
                            it.name.equals(TrainingConfig.DEFAULT_AIRBIKE_GEAR_NAME, ignoreCase = true)
                    }
                    if (airbike != null) {
                        credentials.stravaBikeGearId = airbike.id
                        credentials.stravaBikeGearName = airbike.name
                    }
                }
            }
        } catch (e: Exception) {
            errors += "Strava profile/gear: ${e.message}"
        }

        val selectedGearId = credentials.stravaBikeGearId
        // Incremental fetch: 1 day overlap buffer to catch recently tagged rides
        val afterEpochSec: Long? = if (forceFull || credentials.lastStravaSyncEpochSec <= 0L) {
            null
        } else {
            (credentials.lastStravaSyncEpochSec - 86_400L).coerceAtLeast(0L)
        }

        val existingStreamIds = dao.getStreamRideIds().toMutableSet()
        val ridesToSave = mutableListOf<StravaRideEntity>()
        val liftHrToSave = mutableListOf<StravaLiftHrEntity>()

        var page = 1
        while (page <= 10) {
            val activities = stravaApi.getActivities(
                bearer = bearer,
                afterEpochSec = afterEpochSec,
                page = page,
                perPage = 100
            )
            if (activities.isEmpty()) break

            for (a in activities) {
                val sport = a.sportType.ifBlank { a.type }
                val startEpochMs = parseIsoToEpochMs(a.startDate).let {
                    if (it > 0) it else parseLocalIsoToEpochMs(a.startDateLocal)
                }

                // A. Air-bike rides: matched by selected gear ID (or Ride/VirtualRide if no gear selected),
                // filtered to Wahoo recordings (has cadence + distance > 1m)
                val isRideSport = sport.equals("Ride", ignoreCase = true) ||
                    sport.equals("VirtualRide", ignoreCase = true)
                val matchesGear = if (selectedGearId.isNotBlank()) {
                    a.gearId == selectedGearId
                } else {
                    isRideSport
                }

                if (matchesGear && a.averageCadence != null && a.distance > 1.0) {
                    val rid = a.id.toString()
                    ridesToSave += StravaRideEntity(
                        rideId = rid,
                        name = a.name,
                        gearId = a.gearId,
                        startLocalIso = a.startDateLocal.removeSuffix("Z"),
                        startEpochMs = startEpochMs,
                        movingTimeSec = a.movingTime,
                        distanceMeters = a.distance,
                        avgCadenceRpm = a.averageCadence,
                        avgWatts = a.averageWatts,
                        weightedAvgWatts = a.weightedAverageWatts,
                        avgHr = if (a.hasHeartrate) a.averageHeartrate else null,
                        maxHr = if (a.hasHeartrate) a.maxHeartrate else null,
                        sufferScore = a.sufferScore,
                        hasStreams = rid in existingStreamIds
                    )
                }

                // B. Lifting HR (WeightTraining activities posted by Hevy to Strava)
                if (sport.equals("WeightTraining", ignoreCase = true) && a.hasHeartrate) {
                    liftHrToSave += StravaLiftHrEntity(
                        activityId = a.id.toString(),
                        name = a.name,
                        startLocalIso = a.startDateLocal.removeSuffix("Z"),
                        startEpochMs = startEpochMs,
                        avgHr = a.averageHeartrate,
                        maxHr = a.maxHeartrate,
                        sufferScore = a.sufferScore,
                        isHevyTagged = true
                    )
                }
            }

            if (activities.size < 100) break
            page++
        }

        if (ridesToSave.isNotEmpty()) dao.upsertStravaRides(ridesToSave)
        if (liftHrToSave.isNotEmpty()) dao.upsertStravaLiftHr(liftHrToSave)

        // 2. Fetch second-by-second streams ONLY for rides missing cached streams (cap at 16 newest per sync)
        val allCachedRides = dao.getAllStravaRides()
        val missingStreams = allCachedRides
            .filter { it.rideId !in existingStreamIds }
            .take(16)

        var streamsFetched = 0
        for (ride in missingStreams) {
            try {
                val s = stravaApi.getActivityStreams(bearer = bearer, activityId = ride.rideId.toLong())
                val wattsRaw = s.watts?.data ?: emptyList()
                if (wattsRaw.isNotEmpty()) {
                    val n = wattsRaw.size
                    val times = s.time?.data ?: List(n) { it }
                    val watts = wattsRaw.map { it?.roundToInt() ?: 0 }
                    val cadence = s.cadence?.data?.map { it?.roundToInt() ?: -1 } ?: List(n) { -1 }
                    val hr = s.heartrate?.data?.map { it?.roundToInt() ?: -1 } ?: List(n) { -1 }

                    dao.upsertStravaRideStream(
                        StravaRideStreamEntity(
                            rideId = ride.rideId,
                            startLocalIso = ride.startLocalIso,
                            timeJson = json.encodeToString(times),
                            wattsJson = json.encodeToString(watts),
                            cadenceJson = json.encodeToString(cadence),
                            heartRateJson = json.encodeToString(hr)
                        )
                    )
                    dao.upsertStravaRides(listOf(ride.copy(hasStreams = true)))
                    streamsFetched++
                }
            } catch (e: Exception) {
                errors += "Stream for ride ${ride.rideId}: ${e.message}"
                if (e.message?.contains("429") == true) break // respect Strava rate limit
            }
        }

        credentials.lastStravaSyncEpochSec = System.currentTimeMillis() / 1000L

        SyncResult(
            stravaRidesSynced = ridesToSave.size,
            stravaStreamsFetched = streamsFetched,
            stravaLiftHrSynced = liftHrToSave.size,
            errors = errors
        )
    }

    // --- Hevy Write-Back Operations (used by Review & Approve Editor) ---

    suspend fun createHevyFolder(title: String): Result<RoutineFolderEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = credentials.hevyApiKey
            require(apiKey.isNotBlank()) { "Hevy API key is required." }
            val resp = hevyApi.createRoutineFolder(
                apiKey = apiKey,
                body = HevyPostRoutineFolderRequest(HevyRoutineFolderPayload(title.trim()))
            )
            val created = resp.routineFolder ?: error("Hevy did not return created folder.")
            val entity = RoutineFolderEntity(created.id, created.index, created.title)
            dao.upsertRoutineFolders(listOf(entity))
            entity
        }
    }

    suspend fun createHevyCustomExercise(
        title: String,
        exerciseType: String,
        equipmentCategory: String,
        muscleGroup: String
    ): Result<ExerciseTemplateEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = credentials.hevyApiKey
            require(apiKey.isNotBlank()) { "Hevy API key is required." }
            val resp = hevyApi.createCustomExercise(
                apiKey = apiKey,
                body = HevyCreateCustomExerciseRequest(
                    exercise = HevyCustomExercisePayload(
                        title = title.trim(),
                        exerciseType = exerciseType,
                        equipmentCategory = equipmentCategory,
                        muscleGroup = muscleGroup
                    )
                )
            )
            if (!resp.isSuccessful) {
                error("Hevy rejected custom exercise (${resp.code()}): ${resp.errorBody()?.string().orEmpty()}")
            }
            val rawId = resp.body()?.id
            val idStr = when (rawId) {
                is JsonPrimitive -> rawId.content
                else -> rawId?.toString()?.trim('"')
            } ?: error("Hevy did not return new exercise ID.")

            val entity = ExerciseTemplateEntity(
                id = idStr,
                title = title.trim(),
                type = exerciseType,
                primaryMuscleGroup = muscleGroup,
                equipment = equipmentCategory,
                isCustom = true
            )
            dao.upsertExerciseTemplates(listOf(entity))
            entity
        }
    }

    suspend fun saveRoutineToHevy(draft: RoutineDraft): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = credentials.hevyApiKey
            require(apiKey.isNotBlank()) { "Hevy API key is required." }
            require(draft.title.isNotBlank()) { "Routine title cannot be empty." }
            require(draft.exercises.isNotEmpty()) { "Add at least one exercise before saving." }
            val unresolved = draft.exercises.filter { it.exerciseTemplateId.isBlank() }
            require(unresolved.isEmpty()) {
                "Map or create custom exercise first for: ${unresolved.joinToString { it.title }}"
            }

            val payload = draft.toHevyPayload()
            val response = if (draft.existingRoutineId.isNullOrBlank()) {
                hevyApi.createRoutine(apiKey, HevyPostRoutineRequest(payload))
            } else {
                hevyApi.updateRoutine(apiKey, draft.existingRoutineId, HevyPutRoutineRequest(payload))
            }

            if (!response.isSuccessful) {
                val errBody = response.errorBody()?.string().orEmpty()
                error("Hevy API error (${response.code()}): ${errBody.ifBlank { response.message() }}")
            }

            // Refresh local routines cache so the Routines tab & Coach see the update immediately
            runCatching { syncHevyRoutinesAndFolders(apiKey) }

            if (draft.existingRoutineId.isNullOrBlank()) {
                "Created \"${draft.title}\" in Hevy"
            } else {
                "Updated \"${draft.title}\" in Hevy"
            }
        }
    }

    companion object {
        /**
         * Filters fetched Hevy catalog templates for local import.
         *
         * When [onlyUsedAndCustom] is true (default), keeps only exercises referenced in the
         * user's workouts or routines plus all user-created custom exercises (`isCustom == true`),
         * avoiding cluttering the library with ~400+ unused built-in Hevy catalog items.
         */
        fun selectHevyTemplatesToImport(
            fetchedTemplates: List<ExerciseTemplateEntity>,
            referencedTemplateIds: Set<String>,
            onlyUsedAndCustom: Boolean
        ): List<ExerciseTemplateEntity> {
            if (!onlyUsedAndCustom) return fetchedTemplates
            return fetchedTemplates.filter { template ->
                template.isCustom || template.id in referencedTemplateIds
            }
        }

        fun parseIsoToEpochMs(iso: String?): Long {
            if (iso.isNullOrBlank()) return 0L
            return runCatching { Instant.parse(iso).toEpochMilli() }
                .getOrElse { parseLocalIsoToEpochMs(iso) }
        }

        fun parseLocalIsoToEpochMs(iso: String?): Long {
            if (iso.isNullOrBlank()) return 0L
            return runCatching {
                val clean = iso.removeSuffix("Z").take(19)
                LocalDateTime.parse(clean).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrDefault(0L)
        }
    }
}
