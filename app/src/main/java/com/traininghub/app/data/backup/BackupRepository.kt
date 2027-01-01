package com.traininghub.app.data.backup

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.traininghub.app.BuildConfig
import com.traininghub.app.data.local.SecureCredentialStore
import com.traininghub.app.data.local.TrainingHubDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Portable Backup & Restore repository for Training Hub (Issue #9 Phase 1).
 *
 * Exports and restores all Room tables, non-secret preferences, and optional
 * passphrase-encrypted credentials via Android Storage Access Framework (Google Drive / Files)
 * or temporary FileProvider shares (Quick Share / Nearby Share).
 */
class BackupRepository(
    private val context: Context,
    private val database: TrainingHubDatabase,
    private val credentials: SecureCredentialStore
) {
    private val dao get() = database.trainingDao()

    fun defaultBackupFileName(nowEpochMs: Long = System.currentTimeMillis()): String {
        val stamp = Instant.ofEpochMilli(nowEpochMs)
            .atZone(ZoneId.systemDefault())
            .format(FILE_DATE_FMT)
        return "training-hub-backup-$stamp.json.gz"
    }

    suspend fun buildEnvelope(
        includeCredentials: Boolean,
        passphrase: String?,
        nowEpochMs: Long = System.currentTimeMillis()
    ): BackupEnvelope = withContext(Dispatchers.IO) {
        val encryptedBlock = if (includeCredentials) {
            val cleanPass = passphrase.orEmpty()
            require(cleanPass.length >= MIN_BACKUP_PASSPHRASE_LENGTH) {
                "Passphrase must be at least $MIN_BACKUP_PASSPHRASE_LENGTH characters."
            }
            val payload = credentials.exportCredentialsPayload()
            BackupCodec.encryptCredentials(payload, cleanPass)
        } else {
            null
        }

        val completedWorkouts = dao.getAllWorkouts().filter { !it.isInProgress }
        val inProgressWorkoutIds = dao.getAllWorkouts().filter { it.isInProgress }.map { it.id }.toSet()
        val snapshot = BackupDatabaseSnapshot(
            workouts = completedWorkouts.map { it.toBackup() },
            workoutSets = dao.getAllSets().filter { it.workoutId !in inProgressWorkoutIds }.map { it.toBackup() },
            exerciseTemplates = dao.getAllExerciseTemplates().map { it.toBackup() },
            bodyMeasurements = dao.getAllBodyMeasurements().map { it.toBackup() },
            routineFolders = dao.getAllRoutineFolders().map { it.toBackup() },
            routines = dao.getAllRoutines().map { it.toBackup() },
            stravaRides = dao.getAllStravaRides().map { it.toBackup() },
            stravaRideStreams = dao.getAllStravaRideStreams().map { it.toBackup() },
            stravaLiftHr = dao.getAllStravaLiftHr().map { it.toBackup() },
            stravaBikes = dao.getAllStravaBikes().map { it.toBackup() },
            coachThreads = dao.getAllCoachThreads().map { it.toBackup() },
            coachMessages = dao.getAllCoachMessages().map { it.toBackup() },
            hrSessions = dao.getAllHrSessions().filter { !it.isInProgress }.map { it.toBackup() },
            hcDailyMetrics = dao.getAllHealthConnectDaily().map { it.toBackup() },
            hcExercises = dao.getAllHealthConnectExercises().map { it.toBackup() },
            hcExports = dao.getAllHealthConnectExports().map { it.toBackup() },
            localRides = dao.getAllLocalRides().filter { !it.isInProgress }.map { it.toBackup() },
            savedReports = dao.getAllSavedReports().map { it.toBackup() }
        )

        BackupEnvelope(
            formatVersion = CURRENT_BACKUP_FORMAT_VERSION,
            dbSchemaVersion = CURRENT_DB_SCHEMA_VERSION,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            exportedAtEpochMs = nowEpochMs,
            deviceLabel = buildDeviceLabel(),
            database = snapshot,
            preferences = credentials.exportPreferencesSnapshot(),
            encryptedCredentials = encryptedBlock
        )
    }

    suspend fun exportToUri(
        uri: Uri,
        includeCredentials: Boolean,
        passphrase: String?
    ): Result<BackupExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val nowMs = System.currentTimeMillis()
            val envelope = buildEnvelope(
                includeCredentials = includeCredentials,
                passphrase = passphrase,
                nowEpochMs = nowMs
            )
            val bytesWritten = context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                BackupCodec.writeGzip(envelope, out)
            } ?: throw IllegalStateException("Could not open destination file for writing.")

            val result = envelope.toExportResult(bytesWritten)
            credentials.lastBackupEpochMs = nowMs
            credentials.lastBackupSummary = result.toSummaryString()
            result
        }
    }

    suspend fun exportToShareFile(
        includeCredentials: Boolean,
        passphrase: String?
    ): Result<Pair<File, BackupExportResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val nowMs = System.currentTimeMillis()
            val envelope = buildEnvelope(
                includeCredentials = includeCredentials,
                passphrase = passphrase,
                nowEpochMs = nowMs
            )
            val dir = File(context.cacheDir, SHARE_SUBDIR).apply { mkdirs() }
            // Clean up any stale share archives so old encrypted/unencrypted snapshots don't linger
            dir.listFiles()?.forEach { runCatching { it.delete() } }

            val file = File(dir, defaultBackupFileName(nowMs))
            val bytesWritten = FileOutputStream(file).use { out ->
                BackupCodec.writeGzip(envelope, out)
            }
            val result = envelope.toExportResult(bytesWritten)
            credentials.lastBackupEpochMs = nowMs
            credentials.lastBackupSummary = result.toSummaryString()
            file to result
        }
    }

    suspend fun inspectBackupUri(uri: Uri): Result<Pair<BackupPreview, BackupEnvelope>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fileName = resolveDisplayName(uri) ?: "Training Hub Backup"
                val envelope = context.contentResolver.openInputStream(uri)?.use { input ->
                    BackupCodec.readEnvelope(input)
                } ?: throw IllegalStateException("Could not open selected backup file.")
                envelope.toPreview(fileName) to envelope
            }
        }

    suspend fun restoreFromEnvelope(
        envelope: BackupEnvelope,
        mode: RestoreMode,
        restorePreferences: Boolean = true,
        restoreCredentials: Boolean = false,
        passphrase: String? = null
    ): Result<BackupRestoreResult> = withContext(Dispatchers.IO) {
        runCatching {
            // 1. Validate & decrypt credentials FIRST before modifying any local database rows
            val decryptedCreds: BackupCredentialsPayload? =
                if (restoreCredentials && envelope.encryptedCredentials != null) {
                    BackupCodec.decryptCredentials(
                        block = envelope.encryptedCredentials,
                        passphrase = passphrase.orEmpty()
                    )
                } else {
                    null
                }

            val dbSnap = envelope.database
            var insertedCoachMessages = 0

            // 2. Atomically apply all 18 Room tables
            database.withTransaction {
                if (mode == RestoreMode.REPLACE) {
                    dao.clearAllTablesForRestore()
                }

                if (dbSnap.workouts.isNotEmpty()) {
                    dao.upsertWorkouts(dbSnap.workouts.map { it.toEntity() })
                }
                if (dbSnap.workoutSets.isNotEmpty()) {
                    dao.upsertWorkoutSets(dbSnap.workoutSets.map { it.toEntity() })
                }
                if (dbSnap.exerciseTemplates.isNotEmpty()) {
                    dao.upsertExerciseTemplates(dbSnap.exerciseTemplates.map { it.toEntity() })
                }
                if (dbSnap.bodyMeasurements.isNotEmpty()) {
                    dao.upsertBodyMeasurements(dbSnap.bodyMeasurements.map { it.toEntity() })
                }
                if (dbSnap.routineFolders.isNotEmpty()) {
                    dao.upsertRoutineFolders(dbSnap.routineFolders.map { it.toEntity() })
                }
                if (dbSnap.routines.isNotEmpty()) {
                    dao.upsertRoutines(dbSnap.routines.map { it.toEntity() })
                }
                if (dbSnap.stravaRides.isNotEmpty()) {
                    dao.upsertStravaRides(dbSnap.stravaRides.map { it.toEntity() })
                }
                if (dbSnap.stravaRideStreams.isNotEmpty()) {
                    dao.upsertStravaRideStreams(dbSnap.stravaRideStreams.map { it.toEntity() })
                }
                if (dbSnap.stravaLiftHr.isNotEmpty()) {
                    dao.upsertStravaLiftHr(dbSnap.stravaLiftHr.map { it.toEntity() })
                }
                if (dbSnap.stravaBikes.isNotEmpty()) {
                    dao.upsertStravaBikes(dbSnap.stravaBikes.map { it.toEntity() })
                }
                if (dbSnap.hrSessions.isNotEmpty()) {
                    dao.upsertHrSessions(dbSnap.hrSessions.map { it.toEntity() })
                }
                if (dbSnap.hcDailyMetrics.isNotEmpty()) {
                    dao.upsertHealthConnectDaily(dbSnap.hcDailyMetrics.map { it.toEntity() })
                }
                if (dbSnap.hcExercises.isNotEmpty()) {
                    dao.upsertHealthConnectExercises(dbSnap.hcExercises.map { it.toEntity() })
                }
                if (dbSnap.hcExports.isNotEmpty()) {
                    dao.upsertHealthConnectExports(dbSnap.hcExports.map { it.toEntity() })
                }
                if (dbSnap.localRides.isNotEmpty()) {
                    dao.upsertLocalRides(dbSnap.localRides.map { it.toEntity() })
                }
                if (dbSnap.savedReports.isNotEmpty()) {
                    dao.upsertSavedReports(dbSnap.savedReports.map { it.toEntity() })
                }

                // Coach threads & auto-increment messages
                if (mode == RestoreMode.REPLACE) {
                    if (dbSnap.coachThreads.isNotEmpty()) {
                        dao.upsertCoachThreads(dbSnap.coachThreads.map { it.toEntity() })
                    }
                    if (dbSnap.coachMessages.isNotEmpty()) {
                        val ordered = dbSnap.coachMessages
                            .sortedWith(compareBy<BackupCoachMessage> { it.createdAtMs }.thenBy { it.id })
                            .map { it.toEntity(preserveId = false) }
                        dao.upsertCoachMessages(ordered)
                        insertedCoachMessages = ordered.size
                    }
                } else {
                    if (dbSnap.coachThreads.isNotEmpty()) {
                        val mergedThreads = BackupMergePlanner.mergeCoachThreads(
                            existing = dao.getAllCoachThreads(),
                            incoming = dbSnap.coachThreads.map { it.toEntity() }
                        )
                        dao.upsertCoachThreads(mergedThreads)
                    }
                    if (dbSnap.coachMessages.isNotEmpty()) {
                        val newMessages = BackupMergePlanner.filterNewCoachMessages(
                            existing = dao.getAllCoachMessages(),
                            incoming = dbSnap.coachMessages
                        )
                        if (newMessages.isNotEmpty()) {
                            dao.upsertCoachMessages(newMessages)
                        }
                        insertedCoachMessages = newMessages.size
                    }
                }
            }

            // 3. Apply non-secret preferences & optional decrypted credentials
            if (restorePreferences) {
                credentials.applyPreferencesSnapshot(
                    snapshot = envelope.preferences,
                    mergeOnly = (mode == RestoreMode.MERGE)
                )
            }
            if (decryptedCreds != null) {
                credentials.applyCredentialsPayload(
                    payload = decryptedCreds,
                    mergeOnly = (mode == RestoreMode.MERGE)
                )
            }

            BackupRestoreResult(
                mode = mode,
                workoutCount = dbSnap.workouts.size,
                localRideCount = dbSnap.localRides.size,
                stravaRideCount = dbSnap.stravaRides.size,
                hrSessionCount = dbSnap.hrSessions.size,
                coachThreadCount = dbSnap.coachThreads.size,
                coachMessagesInserted = insertedCoachMessages,
                hcDailyCount = dbSnap.hcDailyMetrics.size,
                restoredPreferences = restorePreferences,
                restoredCredentials = decryptedCreds != null
            )
        }
    }

    private fun BackupEnvelope.toExportResult(bytesWritten: Long) = BackupExportResult(
        exportedAtEpochMs = exportedAtEpochMs,
        bytesWritten = bytesWritten,
        workoutCount = database.workouts.size,
        stravaRideCount = database.stravaRides.size,
        localRideCount = database.localRides.size,
        hrSessionCount = database.hrSessions.size,
        coachThreadCount = database.coachThreads.size,
        hcDailyCount = database.hcDailyMetrics.size,
        includedEncryptedCredentials = encryptedCredentials != null
    )

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun buildDeviceLabel(): String {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return when {
            mfg.isBlank() && model.isBlank() -> "Android Device"
            model.startsWith(mfg, ignoreCase = true) -> model
            else -> "$mfg $model".trim()
        }
    }

    companion object {
        const val SHARE_SUBDIR = "backups"
        const val MIME_GZIP = "application/gzip"
        private val FILE_DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.US)
    }
}
