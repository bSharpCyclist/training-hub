package com.traininghub.app

import com.traininghub.app.data.backup.BackupCoachMessage
import com.traininghub.app.data.backup.BackupCodec
import com.traininghub.app.data.backup.BackupCredentialsPayload
import com.traininghub.app.data.backup.BackupCrypto
import com.traininghub.app.data.backup.BackupDatabaseSnapshot
import com.traininghub.app.data.backup.BackupDecryptionException
import com.traininghub.app.data.backup.BackupEnvelope
import com.traininghub.app.data.backup.BackupMergePlanner
import com.traininghub.app.data.backup.BackupPreferencesSnapshot
import com.traininghub.app.data.backup.BackupSavedReport
import com.traininghub.app.data.backup.CURRENT_BACKUP_FORMAT_VERSION
import com.traininghub.app.data.backup.CURRENT_DB_SCHEMA_VERSION
import com.traininghub.app.data.backup.toBackup
import com.traininghub.app.data.backup.toEntity
import com.traininghub.app.data.backup.toPreview
import com.traininghub.app.data.local.BodyMeasurementEntity
import com.traininghub.app.data.local.CoachMessageEntity
import com.traininghub.app.data.local.CoachThreadEntity
import com.traininghub.app.data.local.ExerciseTemplateEntity
import com.traininghub.app.data.local.HealthConnectDailyEntity
import com.traininghub.app.data.local.HealthConnectExerciseEntity
import com.traininghub.app.data.local.HealthConnectExportEntity
import com.traininghub.app.data.local.HrSessionEntity
import com.traininghub.app.data.local.LocalRideEntity
import com.traininghub.app.data.local.RoutineEntity
import com.traininghub.app.data.local.RoutineFolderEntity
import com.traininghub.app.data.local.SavedReportEntity
import com.traininghub.app.data.local.StravaBikeEntity
import com.traininghub.app.data.local.StravaLiftHrEntity
import com.traininghub.app.data.local.StravaRideEntity
import com.traininghub.app.data.local.StravaRideStreamEntity
import com.traininghub.app.data.local.TrainingHubDatabase
import com.traininghub.app.data.local.WorkoutEntity
import com.traininghub.app.data.local.WorkoutSetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.lang.reflect.Modifier
import java.nio.charset.StandardCharsets
import java.util.Base64

class BackupRestoreTest {

    private fun declaredFieldNames(clazz: Class<*>): Set<String> =
        clazz.declaredFields
            .filter { !it.isSynthetic && !Modifier.isStatic(it.modifiers) }
            .map { it.name }
            .toSet()

    @Test
    fun `backup schema covers all 18 Room entities with 1-to-1 field parity`() {
        assertEquals(
            "CURRENT_DB_SCHEMA_VERSION must match latest Room migration",
            TrainingHubDatabase.MIGRATION_7_8.endVersion,
            CURRENT_DB_SCHEMA_VERSION
        )

        // Ensure BackupDatabaseSnapshot exposes all 18 Room tables
        val snapshotFields = declaredFieldNames(BackupDatabaseSnapshot::class.java)
        assertEquals(18, snapshotFields.size)

        val pairs = listOf(
            WorkoutEntity::class.java to com.traininghub.app.data.backup.BackupWorkout::class.java,
            WorkoutSetEntity::class.java to com.traininghub.app.data.backup.BackupWorkoutSet::class.java,
            ExerciseTemplateEntity::class.java to com.traininghub.app.data.backup.BackupExerciseTemplate::class.java,
            BodyMeasurementEntity::class.java to com.traininghub.app.data.backup.BackupBodyMeasurement::class.java,
            RoutineFolderEntity::class.java to com.traininghub.app.data.backup.BackupRoutineFolder::class.java,
            RoutineEntity::class.java to com.traininghub.app.data.backup.BackupRoutine::class.java,
            StravaRideEntity::class.java to com.traininghub.app.data.backup.BackupStravaRide::class.java,
            StravaRideStreamEntity::class.java to com.traininghub.app.data.backup.BackupStravaRideStream::class.java,
            StravaLiftHrEntity::class.java to com.traininghub.app.data.backup.BackupStravaLiftHr::class.java,
            StravaBikeEntity::class.java to com.traininghub.app.data.backup.BackupStravaBike::class.java,
            CoachThreadEntity::class.java to com.traininghub.app.data.backup.BackupCoachThread::class.java,
            CoachMessageEntity::class.java to BackupCoachMessage::class.java,
            HrSessionEntity::class.java to com.traininghub.app.data.backup.BackupHrSession::class.java,
            HealthConnectDailyEntity::class.java to com.traininghub.app.data.backup.BackupHealthConnectDaily::class.java,
            HealthConnectExerciseEntity::class.java to com.traininghub.app.data.backup.BackupHealthConnectExercise::class.java,
            HealthConnectExportEntity::class.java to com.traininghub.app.data.backup.BackupHealthConnectExport::class.java,
            LocalRideEntity::class.java to com.traininghub.app.data.backup.BackupLocalRide::class.java,
            SavedReportEntity::class.java to BackupSavedReport::class.java
        )
        assertEquals(18, pairs.size)

        pairs.forEach { (entityClass, dtoClass) ->
            assertEquals(
                "Field mismatch between ${entityClass.simpleName} and ${dtoClass.simpleName}",
                declaredFieldNames(entityClass),
                declaredFieldNames(dtoClass)
            )
        }
    }

    @Test
    fun `full 17-table gzip backup round-trips losslessly and normalizes in-progress flags`() {
        val workout = WorkoutEntity(
            id = "w1",
            title = "Upper Push",
            description = "Solid session",
            startTimeIso = "2026-12-20T09:00:00Z",
            endTimeIso = "2026-12-20T10:00:00Z",
            startEpochMs = 1_766_221_200_000L,
            endEpochMs = 1_766_224_800_000L,
            updatedAtIso = "2026-12-20T10:01:00Z"
        )
        val set = WorkoutSetEntity(
            id = "w1_0_0",
            workoutId = "w1",
            workoutTitle = "Upper Push",
            startTimeIso = "2026-12-20T09:00:00Z",
            endTimeIso = "2026-12-20T10:00:00Z",
            startEpochMs = 1_766_221_200_000L,
            endEpochMs = 1_766_224_800_000L,
            exerciseIndex = 0,
            exerciseTitle = "Bench Press (Barbell)",
            exerciseTemplateId = "tpl_bench",
            exerciseType = "weight_reps",
            exerciseNotes = "Paused reps",
            setIndex = 0,
            setType = "normal",
            weightKg = 100.0,
            reps = 5,
            rpe = 8.5,
            durationSeconds = null,
            distanceMeters = null
        )
        val template = ExerciseTemplateEntity(
            id = "tpl_bench",
            title = "Bench Press (Barbell)",
            type = "weight_reps",
            primaryMuscleGroup = "chest",
            equipment = "barbell",
            isCustom = false
        )
        val bw = BodyMeasurementEntity(date = "2026-12-20", weightKg = 82.5, weightLb = 181.9)
        val folder = RoutineFolderEntity(id = 10, indexOrder = 0, title = "Strength")
        val routine = RoutineEntity(
            id = "r1",
            title = "Push A",
            folderId = 10,
            notes = "Focus on bar speed",
            updatedAtIso = "2026-12-19T12:00:00Z",
            exercisesJson = "[{\"title\":\"Bench Press\"}]"
        )
        val stravaRide = StravaRideEntity(
            rideId = "sr_1",
            name = "REP Strive Sprints",
            gearId = "b_air",
            startLocalIso = "2026-12-21T07:30:00",
            startEpochMs = 1_766_302_200_000L,
            movingTimeSec = 900,
            distanceMeters = 5200.0,
            avgCadenceRpm = 72.5,
            avgWatts = 240.0,
            weightedAvgWatts = 310.0,
            avgHr = 148.0,
            maxHr = 176.0,
            sufferScore = 42.0,
            hasStreams = true
        )
        val stravaStream = StravaRideStreamEntity(
            rideId = "sr_1",
            startLocalIso = "2026-12-21T07:30:00",
            timeJson = "[0,1,2]",
            wattsJson = "[150,420,450]",
            cadenceJson = "[65,82,85]",
            heartRateJson = "[120,145,160]"
        )
        val liftHr = StravaLiftHrEntity(
            activityId = "lh_1",
            name = "Weight Training",
            startLocalIso = "2026-12-20T09:00:00",
            startEpochMs = 1_766_221_200_000L,
            avgHr = 118.0,
            maxHr = 152.0,
            sufferScore = 25.0,
            isHevyTagged = true
        )
        val bike = StravaBikeEntity(id = "b_air", name = "REP Strive Air Bike", isPrimary = true)
        val thread = CoachThreadEntity(
            id = "t1",
            title = "Air Bike Progression",
            createdAtMs = 1_766_000_000_000L,
            updatedAtMs = 1_766_300_000_000L
        )
        val message = CoachMessageEntity(
            id = 42L,
            threadId = "t1",
            role = "model",
            text = "Bump VPR from 4 to 5 when you clear 85 rpm across sprints.",
            proposalJson = null,
            reportJson = """{"title":"Sprint RPM","summary":"Upward trend."}""",
            createdAtMs = 1_766_300_000_000L
        )
        val savedReport = SavedReportEntity(
            id = "rep_1",
            title = "Monthly Bench Volume",
            subtitle = "Jan–Jun 2026",
            prompt = "Show monthly bench volume",
            sqlQuery = "SELECT month, SUM(volume_lb) AS vol FROM rpt_sets GROUP BY month",
            reportSpecJson = """{"title":"Monthly Bench Volume","sql":"SELECT month, SUM(volume_lb) AS vol FROM rpt_sets GROUP BY month"}""",
            createdAtMs = 1_766_300_000_000L,
            updatedAtMs = 1_766_350_000_000L,
            lastRunAtMs = 1_766_350_000_000L
        )
        val hrSession = HrSessionEntity(
            id = "hr_1",
            deviceAddress = "AA:BB:CC:DD:EE:FF",
            deviceName = "Garmin HRM-Pro",
            startEpochMs = 1_766_221_200_000L,
            endEpochMs = 1_766_224_800_000L,
            avgHr = 124,
            maxHr = 159,
            minHr = 78,
            sampleCount = 3,
            timeSecJson = "[0,1,2]",
            bpmJson = "[90,120,150]",
            rrMsJson = "[660,500,400]",
            linkedWorkoutId = "w1",
            isInProgress = true // should normalize to false on restore
        )
        val hcDaily = HealthConnectDailyEntity(
            date = "2026-12-21",
            sleepDurationMin = 455,
            deepSleepMin = 95,
            remSleepMin = 105,
            lightSleepMin = 230,
            awakeSleepMin = 25,
            restingHrBpm = 52,
            hrvRmssdMs = 64.5,
            steps = 9800L,
            activeCaloriesKcal = 620,
            totalCaloriesKcal = 2550,
            weightKg = 82.4,
            weightLb = 181.7,
            bodyFatPercent = 15.2,
            updatedAtMs = 1_766_310_000_000L
        )
        val hcExercise = HealthConnectExerciseEntity(
            id = "hce_1",
            title = "Morning Walk",
            exerciseType = 79,
            exerciseTypeLabel = "Walking",
            startEpochMs = 1_766_300_000_000L,
            endEpochMs = 1_766_301_800_000L,
            durationMin = 30,
            avgHr = 102,
            maxHr = 115,
            activeCaloriesKcal = 180,
            distanceMeters = 2600.0,
            sourcePackage = "com.fitbit.FitbitMobile",
            notes = "Outdoor"
        )
        val hcExport = HealthConnectExportEntity(
            clientRecordId = "th_ride_local_1",
            sourceKind = "ride",
            sourceId = "local_ride_1",
            exportedAtMs = 1_766_305_000_000L,
            hcRecordId = "hc_uuid_99",
            hrSampleCount = 900
        )
        val localRide = LocalRideEntity(
            rideId = "local_ride_1",
            name = "REP Strive 8x20/60",
            deviceAddress = "11:22:33:44:55:66",
            deviceName = "REP-ABIKE-5500-00001",
            startLocalIso = "2026-12-22T08:00:00",
            startEpochMs = 1_766_390_400_000L,
            endEpochMs = 1_766_391_300_000L,
            movingTimeSec = 900,
            distanceMeters = 5800.0,
            totalCaloriesKcal = 195,
            avgCadenceRpm = 74.0,
            avgWatts = 255.0,
            maxWatts = 780,
            avgHr = 152,
            maxHr = 181,
            hrSource = "BLE_STRAP",
            vprLevelSummary = "4–5",
            avgVprLevel = 4.4,
            intervalConfigLabel = "8 × 20s/60s",
            timeJson = "[0,1,2]",
            wattsJson = "[120,650,720]",
            cadenceJson = "[60,82,86]",
            heartRateJson = "[125,165,178]",
            resistanceTenthsJson = "[40,40,50]",
            isInProgress = true // should normalize to false on restore
        )

        val prefs = BackupPreferencesSnapshot(
            stravaAthleteName = "Alex",
            stravaBikeGearId = "b_air",
            stravaBikeGearName = "REP Strive Air Bike",
            geminiModel = "gemini-2.5-pro",
            athleteNotes = "Train 4x/wk",
            savedHrDeviceAddress = "AA:BB:CC:DD:EE:FF",
            savedHrDeviceName = "Garmin HRM-Pro",
            autoConnectHrStrap = true,
            userMaxHrBpm = 188,
            savedBikeDeviceAddress = "11:22:33:44:55:66",
            savedBikeDeviceName = "REP-ABIKE-5500-00001",
            autoConnectBike = true,
            airBikeRideMode = "INTERVALS",
            airBikeIntervalsCount = 10,
            airBikeSprintSec = 20,
            airBikeEasySec = 60,
            airBikeWarmupSec = 180,
            airBikeCooldownSec = 120,
            airBikeAudioCues = true,
            healthConnectAutoShareBleWorkouts = true,
            healthConnectLastSyncMs = 1_766_310_000_000L,
            lastSyncEpochMs = 1_766_310_000_000L,
            lastStravaSyncEpochSec = 1_766_310_000L,
            lastSyncSummary = "Synced"
        )

        val envelope = BackupEnvelope(
            formatVersion = CURRENT_BACKUP_FORMAT_VERSION,
            dbSchemaVersion = CURRENT_DB_SCHEMA_VERSION,
            appVersionName = "1.0.8",
            appVersionCode = 9,
            exportedAtEpochMs = 1_766_400_000_000L,
            deviceLabel = "Google Pixel 9",
            database = BackupDatabaseSnapshot(
                workouts = listOf(workout.toBackup()),
                workoutSets = listOf(set.toBackup()),
                exerciseTemplates = listOf(template.toBackup()),
                bodyMeasurements = listOf(bw.toBackup()),
                routineFolders = listOf(folder.toBackup()),
                routines = listOf(routine.toBackup()),
                stravaRides = listOf(stravaRide.toBackup()),
                stravaRideStreams = listOf(stravaStream.toBackup()),
                stravaLiftHr = listOf(liftHr.toBackup()),
                stravaBikes = listOf(bike.toBackup()),
                coachThreads = listOf(thread.toBackup()),
                coachMessages = listOf(message.toBackup()),
                hrSessions = listOf(hrSession.toBackup()),
                hcDailyMetrics = listOf(hcDaily.toBackup()),
                hcExercises = listOf(hcExercise.toBackup()),
                hcExports = listOf(hcExport.toBackup()),
                localRides = listOf(localRide.toBackup()),
                savedReports = listOf(savedReport.toBackup())
            ),
            preferences = prefs,
            encryptedCredentials = null
        )

        val gzBytes = BackupCodec.encodeGzipBytes(envelope)
        assertTrue(gzBytes.size > 20)
        assertEquals(0x1F.toByte(), gzBytes[0])
        assertEquals(0x8B.toByte(), gzBytes[1])

        val decoded = BackupCodec.readEnvelope(ByteArrayInputStream(gzBytes))
        assertEquals(envelope, decoded)
        assertNull(decoded.encryptedCredentials)

        // Entity restoration parity & isInProgress normalization
        assertEquals(workout, decoded.database.workouts.single().toEntity())
        assertEquals(set, decoded.database.workoutSets.single().toEntity())
        assertEquals(template, decoded.database.exerciseTemplates.single().toEntity())
        assertEquals(bw, decoded.database.bodyMeasurements.single().toEntity())
        assertEquals(folder, decoded.database.routineFolders.single().toEntity())
        assertEquals(routine, decoded.database.routines.single().toEntity())
        assertEquals(stravaRide, decoded.database.stravaRides.single().toEntity())
        assertEquals(stravaStream, decoded.database.stravaRideStreams.single().toEntity())
        assertEquals(liftHr, decoded.database.stravaLiftHr.single().toEntity())
        assertEquals(bike, decoded.database.stravaBikes.single().toEntity())
        assertEquals(thread, decoded.database.coachThreads.single().toEntity())
        assertEquals(message.copy(id = 0L), decoded.database.coachMessages.single().toEntity(preserveId = false))
        assertEquals(hrSession.copy(isInProgress = false), decoded.database.hrSessions.single().toEntity())
        assertEquals(hcDaily, decoded.database.hcDailyMetrics.single().toEntity())
        assertEquals(hcExercise, decoded.database.hcExercises.single().toEntity())
        assertEquals(hcExport, decoded.database.hcExports.single().toEntity())
        assertEquals(localRide.copy(isInProgress = false), decoded.database.localRides.single().toEntity())
        assertEquals(savedReport, decoded.database.savedReports.single().toEntity())

        // Verify v6 backups without savedReports or reportJson decode cleanly
        val legacyV6Json = """
            {
              "formatVersion": 1,
              "dbSchemaVersion": 6,
              "database": {
                "coachMessages": [{"id": 1, "threadId": "t1", "role": "model", "text": "Hi", "createdAtMs": 1000}]
              }
            }
        """.trimIndent()
        val decodedV6 = BackupCodec.readEnvelope(ByteArrayInputStream(legacyV6Json.toByteArray(StandardCharsets.UTF_8)))
        assertTrue(decodedV6.database.savedReports.isEmpty())
        assertNull(decodedV6.database.coachMessages.single().reportJson)

        val preview = decoded.toPreview("training-hub-backup-2026-12-28.json.gz")
        assertEquals(1, preview.workoutCount)
        assertEquals(1, preview.localRideCount)
        assertEquals(1, preview.hrSessionCount)
        assertEquals(1, preview.coachThreadCount)
        assertEquals(1, preview.coachMessageCount)
        assertFalse(preview.hasEncryptedCredentials)
        assertFalse(preview.isNewerSchemaWarning)
    }

    @Test
    fun `passphrase crypto encrypts credentials with unique salt and iv and rejects wrong passphrase or tampering`() {
        val creds = BackupCredentialsPayload(
            hevyApiKey = "hevy_live_secret_123",
            stravaClientId = "98765",
            stravaClientSecret = "strava_secret_xyz",
            stravaAccessToken = "access_abc",
            stravaRefreshToken = "refresh_def",
            stravaTokenExpiresAtEpochSec = 1_770_000_000L,
            geminiApiKey = "AIzaSyExampleKey"
        )

        val block1 = BackupCodec.encryptCredentials(creds, "my-strong-passphrase!")
        val block2 = BackupCodec.encryptCredentials(creds, "my-strong-passphrase!")

        assertEquals(BackupCrypto.ALGORITHM_ID, block1.algorithm)
        assertNotEquals("Each encryption must use a fresh random salt", block1.saltBase64, block2.saltBase64)
        assertNotEquals("Each encryption must use a fresh random IV", block1.ivBase64, block2.ivBase64)
        assertNotEquals("Ciphertexts must differ", block1.ciphertextBase64, block2.ciphertextBase64)
        assertFalse("Plaintext secret must never appear in ciphertext", block1.ciphertextBase64.contains("hevy_live"))

        val decrypted = BackupCodec.decryptCredentials(block1, "my-strong-passphrase!")
        assertEquals(creds, decrypted)

        // Wrong passphrase must fail GCM authentication cleanly
        try {
            BackupCodec.decryptCredentials(block1, "wrong-passphrase")
            fail("Expected BackupDecryptionException for wrong passphrase")
        } catch (_: BackupDecryptionException) {
            // expected
        }

        // Tampered ciphertext must fail GCM authentication cleanly
        val rawCt = Base64.getDecoder().decode(block1.ciphertextBase64)
        rawCt[0] = (rawCt[0].toInt() xor 0xFF).toByte()
        val tampered = block1.copy(ciphertextBase64 = Base64.getEncoder().encodeToString(rawCt))
        try {
            BackupCodec.decryptCredentials(tampered, "my-strong-passphrase!")
            fail("Expected BackupDecryptionException for tampered ciphertext")
        } catch (_: BackupDecryptionException) {
            // expected
        }
    }

    @Test
    fun `codec supports uncompressed json, ignores unknown future fields, and rejects unsupported formatVersion`() {
        val rawJson = """
            {
              "formatVersion": 1,
              "dbSchemaVersion": ${CURRENT_DB_SCHEMA_VERSION + 1},
              "appVersionName": "1.2.0",
              "deviceLabel": "Pixel Tablet",
              "futureTopLevelField": "ignored",
              "database": {
                "workouts": [],
                "futureTable": [{"id": "x"}]
              },
              "preferences": {
                "userMaxHrBpm": 186,
                "futurePrefFlag": true
              }
            }
        """.trimIndent()

        val decoded = BackupCodec.readEnvelope(ByteArrayInputStream(rawJson.toByteArray(StandardCharsets.UTF_8)))
        assertEquals(186, decoded.preferences.userMaxHrBpm)
        assertTrue(decoded.toPreview("tablet.json").isNewerSchemaWarning)

        val futureFormatJson = """{"formatVersion": 99, "dbSchemaVersion": 5}"""
        try {
            BackupCodec.readEnvelope(ByteArrayInputStream(futureFormatJson.toByteArray(StandardCharsets.UTF_8)))
            fail("Expected IllegalArgumentException for unsupported future formatVersion")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("newer format v99"))
        }
    }

    @Test
    fun `coach thread and message merge deduplicates across phone and tablet without ID collisions`() {
        val existingThreads = listOf(
            CoachThreadEntity(id = "t1", title = "Old Title", createdAtMs = 1_000L, updatedAtMs = 5_000L)
        )
        val incomingThreads = listOf(
            CoachThreadEntity(id = "t1", title = "Renamed On Tablet", createdAtMs = 2_000L, updatedAtMs = 9_000L),
            CoachThreadEntity(id = "t2", title = "Tablet Only Chat", createdAtMs = 8_000L, updatedAtMs = 8_500L)
        )

        val mergedThreads = BackupMergePlanner.mergeCoachThreads(existingThreads, incomingThreads)
        assertEquals(2, mergedThreads.size)
        val t1 = mergedThreads.first { it.id == "t1" }
        assertEquals("Renamed On Tablet", t1.title)
        assertEquals(1_000L, t1.createdAtMs)
        assertEquals(9_000L, t1.updatedAtMs)

        val existingMessages = listOf(
            CoachMessageEntity(id = 1L, threadId = "t1", role = "user", text = "How is my HRV?", createdAtMs = 1_000L),
            CoachMessageEntity(id = 2L, threadId = "t1", role = "model", text = "Trending up.", createdAtMs = 1_500L),
            CoachMessageEntity(id = 3L, threadId = "t1", role = "user", text = "Phone follow-up", createdAtMs = 4_000L)
        )
        // Tablet backup has different auto-increment IDs for the first two messages + one new message
        val incomingMessages = listOf(
            BackupCoachMessage(id = 10L, threadId = "t1", role = "user", text = "How is my HRV?", createdAtMs = 1_000L),
            BackupCoachMessage(id = 11L, threadId = "t1", role = "model", text = "Trending up.", createdAtMs = 1_500L),
            BackupCoachMessage(id = 12L, threadId = "t1", role = "user", text = "Tablet follow-up", createdAtMs = 9_000L)
        )

        val toInsert = BackupMergePlanner.filterNewCoachMessages(existingMessages, incomingMessages)
        assertEquals(1, toInsert.size)
        assertEquals("Tablet follow-up", toInsert.single().text)
        assertEquals(0L, toInsert.single().id) // Room will assign a fresh non-colliding ID
    }

    @Test
    fun `recovery workout, setType, and routine round-trip and legacy v7 backup defaults isRecovery false`() {
        val recoveryWorkout = WorkoutEntity(
            id = "wk_rec",
            title = "Deload Full Body",
            description = "Easy technique day",
            startTimeIso = "2026-12-28T09:00:00Z",
            endTimeIso = "2026-12-28T09:45:00Z",
            startEpochMs = 1_766_912_400_000L,
            endEpochMs = 1_766_915_100_000L,
            updatedAtIso = "2026-12-28T09:45:00Z",
            source = "LOCAL",
            isRecovery = true
        )
        val recoverySet = WorkoutSetEntity(
            id = "wk_rec_0_0",
            workoutId = "wk_rec",
            workoutTitle = "Deload Full Body",
            startTimeIso = "2026-12-28T09:00:00Z",
            endTimeIso = "2026-12-28T09:45:00Z",
            startEpochMs = 1_766_912_400_000L,
            endEpochMs = 1_766_915_100_000L,
            exerciseIndex = 0,
            exerciseTitle = "Squat (Barbell)",
            exerciseTemplateId = "tpl_squat",
            exerciseType = "weight_reps",
            exerciseNotes = null,
            setIndex = 0,
            setType = "recovery",
            weightKg = 61.23,
            reps = 8,
            rpe = 5.0,
            durationSeconds = null,
            distanceMeters = null
        )
        val recoveryRoutine = RoutineEntity(
            id = "rt_rec",
            title = "Deload A",
            folderId = null,
            notes = "Keep RPE <= 6",
            updatedAtIso = "2026-12-28T08:00:00Z",
            exercisesJson = "[]",
            source = "LOCAL",
            isRecovery = true
        )

        val envelope = BackupEnvelope(
            formatVersion = CURRENT_BACKUP_FORMAT_VERSION,
            dbSchemaVersion = CURRENT_DB_SCHEMA_VERSION,
            appVersionName = "1.0.18",
            deviceLabel = "Unit Test",
            database = BackupDatabaseSnapshot(
                workouts = listOf(recoveryWorkout.toBackup()),
                workoutSets = listOf(recoverySet.toBackup()),
                routines = listOf(recoveryRoutine.toBackup())
            )
        )
        val bytes = BackupCodec.encodeGzipBytes(envelope)
        val decoded = BackupCodec.readEnvelope(ByteArrayInputStream(bytes))
        assertTrue(decoded.database.workouts.single().toEntity().isRecovery)
        assertEquals("recovery", decoded.database.workoutSets.single().toEntity().setType)
        assertTrue(decoded.database.routines.single().toEntity().isRecovery)

        // Legacy v7 JSON missing isRecovery must decode cleanly with isRecovery = false
        val legacyV7Json = """
            {
              "formatVersion": 1,
              "dbSchemaVersion": 7,
              "appVersionName": "1.0.17",
              "deviceLabel": "Old Phone",
              "database": {
                "workouts": [{
                  "id": "w_old",
                  "title": "Old Workout",
                  "startTimeIso": "2026-12-01T09:00:00Z",
                  "endTimeIso": "2026-12-01T10:00:00Z",
                  "startEpochMs": 1764579600000,
                  "endEpochMs": 1764583200000
                }],
                "routines": [{
                  "id": "r_old",
                  "title": "Old Routine",
                  "exercisesJson": "[]"
                }]
              }
            }
        """.trimIndent()
        val legacyDecoded = BackupCodec.readEnvelope(ByteArrayInputStream(legacyV7Json.toByteArray(StandardCharsets.UTF_8)))
        assertFalse(legacyDecoded.database.workouts.single().toEntity().isRecovery)
        assertFalse(legacyDecoded.database.routines.single().toEntity().isRecovery)
    }
}
