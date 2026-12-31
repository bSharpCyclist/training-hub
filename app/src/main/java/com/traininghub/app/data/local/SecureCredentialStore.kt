package com.traininghub.app.data.local

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.traininghub.app.TrainingConfig
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Local credential & settings store backed by Android Keystore AES-256-GCM.
 * API keys and OAuth tokens never leave the device except when calling their respective APIs.
 */
class SecureCredentialStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val secretKey: SecretKey by lazy { getOrCreateKey() }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String?): String {
        if (encoded.isNullOrBlank()) return ""
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivLen = combined[0].toInt() and 0xFF
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    private fun putSecret(key: String, value: String) {
        if (value.isBlank()) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putString(key, encrypt(value.trim())).apply()
        }
    }

    private fun getSecret(key: String): String = decrypt(prefs.getString(key, null))

    // --- Hevy ---
    var hevyApiKey: String
        get() = getSecret(KEY_HEVY_API)
        set(value) = putSecret(KEY_HEVY_API, value)

    // --- Strava ---
    var stravaClientId: String
        get() = getSecret(KEY_STRAVA_CLIENT_ID)
        set(value) = putSecret(KEY_STRAVA_CLIENT_ID, value)

    var stravaClientSecret: String
        get() = getSecret(KEY_STRAVA_CLIENT_SECRET)
        set(value) = putSecret(KEY_STRAVA_CLIENT_SECRET, value)

    var stravaAccessToken: String
        get() = getSecret(KEY_STRAVA_ACCESS_TOKEN)
        set(value) = putSecret(KEY_STRAVA_ACCESS_TOKEN, value)

    var stravaRefreshToken: String
        get() = getSecret(KEY_STRAVA_REFRESH_TOKEN)
        set(value) = putSecret(KEY_STRAVA_REFRESH_TOKEN, value)

    var stravaTokenExpiresAtEpochSec: Long
        get() = prefs.getLong(KEY_STRAVA_EXPIRES_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_STRAVA_EXPIRES_AT, value).apply()

    var stravaAthleteName: String
        get() = prefs.getString(KEY_STRAVA_ATHLETE_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_STRAVA_ATHLETE_NAME, value).apply()

    var stravaBikeGearId: String
        get() = prefs.getString(KEY_STRAVA_BIKE_GEAR_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_STRAVA_BIKE_GEAR_ID, value).apply()

    var stravaBikeGearName: String
        get() = prefs.getString(KEY_STRAVA_BIKE_GEAR_NAME, TrainingConfig.DEFAULT_AIRBIKE_GEAR_NAME)
            ?: TrainingConfig.DEFAULT_AIRBIKE_GEAR_NAME
        set(value) = prefs.edit().putString(KEY_STRAVA_BIKE_GEAR_NAME, value).apply()

    val isStravaConnected: Boolean
        get() = stravaRefreshToken.isNotBlank() && stravaClientId.isNotBlank() && stravaClientSecret.isNotBlank()

    fun clearStravaTokens() {
        prefs.edit()
            .remove(KEY_STRAVA_ACCESS_TOKEN)
            .remove(KEY_STRAVA_REFRESH_TOKEN)
            .remove(KEY_STRAVA_EXPIRES_AT)
            .remove(KEY_STRAVA_ATHLETE_NAME)
            .apply()
    }

    // --- Gemini ---
    var geminiApiKey: String
        get() = getSecret(KEY_GEMINI_API)
        set(value) = putSecret(KEY_GEMINI_API, value)

    var geminiModel: String
        get() = prefs.getString(KEY_GEMINI_MODEL, TrainingConfig.DEFAULT_GEMINI_MODEL)
            ?.ifBlank { TrainingConfig.DEFAULT_GEMINI_MODEL }
            ?: TrainingConfig.DEFAULT_GEMINI_MODEL
        set(value) = prefs.edit().putString(KEY_GEMINI_MODEL, value.trim()).apply()

    var athleteNotes: String
        get() = prefs.getString(KEY_ATHLETE_NOTES, TrainingConfig.DEFAULT_ATHLETE_NOTES)
            ?: TrainingConfig.DEFAULT_ATHLETE_NOTES
        set(value) = prefs.edit().putString(KEY_ATHLETE_NOTES, value).apply()

    // --- BLE Heart Rate Strap ---
    var savedHrDeviceAddress: String
        get() = prefs.getString(KEY_BLE_HR_ADDRESS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_BLE_HR_ADDRESS, value.trim()).apply()

    var savedHrDeviceName: String
        get() = prefs.getString(KEY_BLE_HR_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_BLE_HR_NAME, value.trim()).apply()

    var savedHrBatteryPercent: Int
        get() = prefs.getInt(KEY_BLE_HR_BATTERY, -1)
        set(value) = prefs.edit().putInt(KEY_BLE_HR_BATTERY, value).apply()

    var userMaxHrBpm: Int
        get() = prefs.getInt(KEY_USER_MAX_HR_BPM, TrainingConfig.DEFAULT_MAX_HR_BPM)
            .coerceIn(TrainingConfig.MIN_CONFIGURABLE_MAX_HR_BPM, TrainingConfig.MAX_CONFIGURABLE_MAX_HR_BPM)
        set(value) = prefs.edit()
            .putInt(
                KEY_USER_MAX_HR_BPM,
                value.coerceIn(TrainingConfig.MIN_CONFIGURABLE_MAX_HR_BPM, TrainingConfig.MAX_CONFIGURABLE_MAX_HR_BPM)
            )
            .apply()

    var autoConnectHrStrap: Boolean
        get() = prefs.getBoolean(KEY_BLE_HR_AUTO_CONNECT, true)
        set(value) = prefs.edit().putBoolean(KEY_BLE_HR_AUTO_CONNECT, value).apply()

    val hasSavedHrDevice: Boolean
        get() = savedHrDeviceAddress.isNotBlank()

    fun clearSavedHrDevice() {
        prefs.edit()
            .remove(KEY_BLE_HR_ADDRESS)
            .remove(KEY_BLE_HR_NAME)
            .remove(KEY_BLE_HR_BATTERY)
            .apply()
    }

    // --- BLE Air Bike (FTMS 0x1826) & Interval Timer Defaults ---
    var savedBikeDeviceAddress: String
        get() = prefs.getString(KEY_BLE_BIKE_ADDRESS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_BLE_BIKE_ADDRESS, value.trim()).apply()

    var savedBikeDeviceName: String
        get() = prefs.getString(KEY_BLE_BIKE_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_BLE_BIKE_NAME, value.trim()).apply()

    var autoConnectBike: Boolean
        get() = prefs.getBoolean(KEY_BLE_BIKE_AUTO_CONNECT, true)
        set(value) = prefs.edit().putBoolean(KEY_BLE_BIKE_AUTO_CONNECT, value).apply()

    val hasSavedBikeDevice: Boolean
        get() = savedBikeDeviceAddress.isNotBlank()

    fun clearSavedBikeDevice() {
        prefs.edit()
            .remove(KEY_BLE_BIKE_ADDRESS)
            .remove(KEY_BLE_BIKE_NAME)
            .apply()
    }

    var airBikeRideMode: String
        get() = prefs.getString(KEY_AIRBIKE_MODE, "INTERVALS") ?: "INTERVALS"
        set(value) = prefs.edit().putString(KEY_AIRBIKE_MODE, value).apply()

    var airBikeIntervalsCount: Int
        get() = prefs.getInt(KEY_AIRBIKE_INTERVALS, 8).coerceIn(1, 30)
        set(value) = prefs.edit().putInt(KEY_AIRBIKE_INTERVALS, value.coerceIn(1, 30)).apply()

    var airBikeSprintSec: Int
        get() = prefs.getInt(KEY_AIRBIKE_SPRINT_SEC, 20).coerceIn(5, 180)
        set(value) = prefs.edit().putInt(KEY_AIRBIKE_SPRINT_SEC, value.coerceIn(5, 180)).apply()

    var airBikeEasySec: Int
        get() = prefs.getInt(KEY_AIRBIKE_EASY_SEC, 60).coerceIn(5, 300)
        set(value) = prefs.edit().putInt(KEY_AIRBIKE_EASY_SEC, value.coerceIn(5, 300)).apply()

    var airBikeWarmupSec: Int
        get() = prefs.getInt(KEY_AIRBIKE_WARMUP_SEC, 180).coerceIn(0, 900)
        set(value) = prefs.edit().putInt(KEY_AIRBIKE_WARMUP_SEC, value.coerceIn(0, 900)).apply()

    var airBikeCooldownSec: Int
        get() = prefs.getInt(KEY_AIRBIKE_COOLDOWN_SEC, 120).coerceIn(0, 900)
        set(value) = prefs.edit().putInt(KEY_AIRBIKE_COOLDOWN_SEC, value.coerceIn(0, 900)).apply()

    var airBikeAudioCues: Boolean
        get() = prefs.getBoolean(KEY_AIRBIKE_AUDIO_CUES, true)
        set(value) = prefs.edit().putBoolean(KEY_AIRBIKE_AUDIO_CUES, value).apply()

    // --- Health Connect ---
    var healthConnectLastSyncMs: Long
        get() = prefs.getLong(KEY_HC_LAST_SYNC_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_HC_LAST_SYNC_MS, value).apply()

    var healthConnectAutoShareBleWorkouts: Boolean
        get() = prefs.getBoolean(KEY_HC_AUTO_SHARE_BLE, false)
        set(value) = prefs.edit().putBoolean(KEY_HC_AUTO_SHARE_BLE, value).apply()

    // --- Sync Metadata ---
    var lastSyncEpochMs: Long
        get() = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC_MS, value).apply()

    var lastStravaSyncEpochSec: Long
        get() = prefs.getLong(KEY_LAST_STRAVA_SYNC_SEC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_STRAVA_SYNC_SEC, value).apply()

    var lastSyncSummary: String
        get() = prefs.getString(KEY_LAST_SYNC_SUMMARY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_SYNC_SUMMARY, value).apply()

    // --- Backup Metadata ---
    var lastBackupEpochMs: Long
        get() = prefs.getLong(KEY_LAST_BACKUP_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_BACKUP_MS, value).apply()

    var lastBackupSummary: String
        get() = prefs.getString(KEY_LAST_BACKUP_SUMMARY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_BACKUP_SUMMARY, value).apply()

    // --- Local Exercise Catalog Metadata ---
    var exerciseCatalogSeedVersion: Int
        get() = prefs.getInt(KEY_EXERCISE_CATALOG_SEED_VERSION, 0)
        set(value) = prefs.edit().putInt(KEY_EXERCISE_CATALOG_SEED_VERSION, value).apply()

    // --- Hands-Free Voice Logging (Phase 5 / Issue #4) ---
    var voiceTriggerMode: String
        get() = prefs.getString(KEY_VOICE_TRIGGER_MODE, "TAP_TO_TALK") ?: "TAP_TO_TALK"
        set(value) = prefs.edit().putString(KEY_VOICE_TRIGGER_MODE, value).apply()

    var voiceReadbackEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE_READBACK_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_READBACK_ENABLED, value).apply()

    var voiceGeminiFallbackEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE_GEMINI_FALLBACK, true)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_GEMINI_FALLBACK, value).apply()

    var voiceRequireWakeWordInContinuous: Boolean
        get() = prefs.getBoolean(KEY_VOICE_REQUIRE_WAKE_WORD, false)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_REQUIRE_WAKE_WORD, value).apply()

    // --- Dashboard Layout & Custom Main Lifts (Issue #24) ---
    var dashboardPreferencesJson: String
        get() = prefs.getString(KEY_DASHBOARD_PREFERENCES_JSON, "") ?: ""
        set(value) {
            if (value.isBlank()) {
                prefs.edit().remove(KEY_DASHBOARD_PREFERENCES_JSON).apply()
            } else {
                prefs.edit().putString(KEY_DASHBOARD_PREFERENCES_JSON, value).apply()
            }
        }

    var dashboardLayoutPreferences: com.traininghub.app.domain.model.DashboardLayoutPreferences
        get() = com.traininghub.app.domain.model.DashboardPreferencesCodec.decode(dashboardPreferencesJson)
        set(value) {
            dashboardPreferencesJson =
                com.traininghub.app.domain.model.DashboardPreferencesCodec.encode(value)
        }

    // --- Optional Tonal Equipment Pack (Issue #25) ---
    val hasExplicitTonalPackPreference: Boolean
        get() = prefs.contains(KEY_SHOW_TONAL_PACK)

    var showTonalEquipmentPack: Boolean
        get() = prefs.getBoolean(KEY_SHOW_TONAL_PACK, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_TONAL_PACK, value).apply()

    fun exportPreferencesSnapshot(): com.traininghub.app.data.backup.BackupPreferencesSnapshot =
        com.traininghub.app.data.backup.BackupPreferencesSnapshot(
            stravaAthleteName = stravaAthleteName,
            stravaBikeGearId = stravaBikeGearId,
            stravaBikeGearName = stravaBikeGearName,
            geminiModel = geminiModel,
            athleteNotes = athleteNotes,
            savedHrDeviceAddress = savedHrDeviceAddress,
            savedHrDeviceName = savedHrDeviceName,
            autoConnectHrStrap = autoConnectHrStrap,
            userMaxHrBpm = userMaxHrBpm,
            savedBikeDeviceAddress = savedBikeDeviceAddress,
            savedBikeDeviceName = savedBikeDeviceName,
            autoConnectBike = autoConnectBike,
            airBikeRideMode = airBikeRideMode,
            airBikeIntervalsCount = airBikeIntervalsCount,
            airBikeSprintSec = airBikeSprintSec,
            airBikeEasySec = airBikeEasySec,
            airBikeWarmupSec = airBikeWarmupSec,
            airBikeCooldownSec = airBikeCooldownSec,
            airBikeAudioCues = airBikeAudioCues,
            healthConnectAutoShareBleWorkouts = healthConnectAutoShareBleWorkouts,
            healthConnectLastSyncMs = healthConnectLastSyncMs,
            lastSyncEpochMs = lastSyncEpochMs,
            lastStravaSyncEpochSec = lastStravaSyncEpochSec,
            lastSyncSummary = lastSyncSummary,
            dashboardPreferencesJson = dashboardPreferencesJson,
            showTonalEquipmentPack = if (hasExplicitTonalPackPreference) showTonalEquipmentPack else null
        )

    fun applyPreferencesSnapshot(
        snapshot: com.traininghub.app.data.backup.BackupPreferencesSnapshot,
        mergeOnly: Boolean
    ) {
        if (!mergeOnly || snapshot.stravaAthleteName.isNotBlank()) {
            stravaAthleteName = snapshot.stravaAthleteName
        }
        if (!mergeOnly || snapshot.stravaBikeGearId.isNotBlank()) {
            stravaBikeGearId = snapshot.stravaBikeGearId
        }
        if (snapshot.stravaBikeGearName.isNotBlank()) {
            stravaBikeGearName = snapshot.stravaBikeGearName
        }
        if (snapshot.geminiModel.isNotBlank()) {
            geminiModel = snapshot.geminiModel
        }
        if (!mergeOnly || snapshot.athleteNotes.isNotBlank()) {
            athleteNotes = snapshot.athleteNotes
        }
        if (!mergeOnly || snapshot.savedHrDeviceAddress.isNotBlank()) {
            savedHrDeviceAddress = snapshot.savedHrDeviceAddress
            savedHrDeviceName = snapshot.savedHrDeviceName
        }
        autoConnectHrStrap = snapshot.autoConnectHrStrap
        userMaxHrBpm = snapshot.userMaxHrBpm
        if (!mergeOnly || snapshot.savedBikeDeviceAddress.isNotBlank()) {
            savedBikeDeviceAddress = snapshot.savedBikeDeviceAddress
            savedBikeDeviceName = snapshot.savedBikeDeviceName
        }
        autoConnectBike = snapshot.autoConnectBike
        airBikeRideMode = snapshot.airBikeRideMode
        airBikeIntervalsCount = snapshot.airBikeIntervalsCount
        airBikeSprintSec = snapshot.airBikeSprintSec
        airBikeEasySec = snapshot.airBikeEasySec
        airBikeWarmupSec = snapshot.airBikeWarmupSec
        airBikeCooldownSec = snapshot.airBikeCooldownSec
        airBikeAudioCues = snapshot.airBikeAudioCues
        healthConnectAutoShareBleWorkouts = snapshot.healthConnectAutoShareBleWorkouts
        if (snapshot.dashboardPreferencesJson.isNotBlank()) {
            dashboardLayoutPreferences =
                com.traininghub.app.domain.model.DashboardPreferencesCodec.decode(snapshot.dashboardPreferencesJson)
        } else if (!mergeOnly) {
            dashboardPreferencesJson = ""
        }
        if (snapshot.showTonalEquipmentPack != null) {
            showTonalEquipmentPack = snapshot.showTonalEquipmentPack
        }

        if (mergeOnly) {
            healthConnectLastSyncMs = maxOf(healthConnectLastSyncMs, snapshot.healthConnectLastSyncMs)
            lastSyncEpochMs = maxOf(lastSyncEpochMs, snapshot.lastSyncEpochMs)
            lastStravaSyncEpochSec = maxOf(lastStravaSyncEpochSec, snapshot.lastStravaSyncEpochSec)
            if (lastSyncSummary.isBlank() && snapshot.lastSyncSummary.isNotBlank()) {
                lastSyncSummary = snapshot.lastSyncSummary
            }
        } else {
            healthConnectLastSyncMs = snapshot.healthConnectLastSyncMs
            lastSyncEpochMs = snapshot.lastSyncEpochMs
            lastStravaSyncEpochSec = snapshot.lastStravaSyncEpochSec
            lastSyncSummary = snapshot.lastSyncSummary
        }
    }

    fun exportCredentialsPayload(): com.traininghub.app.data.backup.BackupCredentialsPayload =
        com.traininghub.app.data.backup.BackupCredentialsPayload(
            hevyApiKey = hevyApiKey,
            stravaClientId = stravaClientId,
            stravaClientSecret = stravaClientSecret,
            stravaAccessToken = stravaAccessToken,
            stravaRefreshToken = stravaRefreshToken,
            stravaTokenExpiresAtEpochSec = stravaTokenExpiresAtEpochSec,
            geminiApiKey = geminiApiKey
        )

    fun applyCredentialsPayload(
        payload: com.traininghub.app.data.backup.BackupCredentialsPayload,
        mergeOnly: Boolean
    ) {
        if (!mergeOnly || payload.hevyApiKey.isNotBlank()) {
            hevyApiKey = payload.hevyApiKey
        }
        if (!mergeOnly || payload.stravaClientId.isNotBlank()) {
            stravaClientId = payload.stravaClientId
        }
        if (!mergeOnly || payload.stravaClientSecret.isNotBlank()) {
            stravaClientSecret = payload.stravaClientSecret
        }
        if (!mergeOnly || payload.stravaAccessToken.isNotBlank()) {
            stravaAccessToken = payload.stravaAccessToken
        }
        if (!mergeOnly || payload.stravaRefreshToken.isNotBlank()) {
            stravaRefreshToken = payload.stravaRefreshToken
            stravaTokenExpiresAtEpochSec = payload.stravaTokenExpiresAtEpochSec
        } else if (!mergeOnly) {
            stravaTokenExpiresAtEpochSec = payload.stravaTokenExpiresAtEpochSec
        }
        if (!mergeOnly || payload.geminiApiKey.isNotBlank()) {
            geminiApiKey = payload.geminiApiKey
        }
    }

    companion object {
        private const val PREFS_NAME = "training_hub_secure_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "training_hub_master_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_HEVY_API = "sec_hevy_api"
        private const val KEY_STRAVA_CLIENT_ID = "sec_strava_client_id"
        private const val KEY_STRAVA_CLIENT_SECRET = "sec_strava_client_secret"
        private const val KEY_STRAVA_ACCESS_TOKEN = "sec_strava_access_token"
        private const val KEY_STRAVA_REFRESH_TOKEN = "sec_strava_refresh_token"
        private const val KEY_STRAVA_EXPIRES_AT = "strava_expires_at"
        private const val KEY_STRAVA_ATHLETE_NAME = "strava_athlete_name"
        private const val KEY_STRAVA_BIKE_GEAR_ID = "strava_bike_gear_id"
        private const val KEY_STRAVA_BIKE_GEAR_NAME = "strava_bike_gear_name"
        private const val KEY_GEMINI_API = "sec_gemini_api"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_ATHLETE_NOTES = "athlete_notes"
        private const val KEY_BLE_HR_ADDRESS = "ble_hr_device_address"
        private const val KEY_BLE_HR_NAME = "ble_hr_device_name"
        private const val KEY_BLE_HR_BATTERY = "ble_hr_last_battery"
        private const val KEY_BLE_HR_AUTO_CONNECT = "ble_hr_auto_connect"
        private const val KEY_USER_MAX_HR_BPM = "user_max_hr_bpm"
        private const val KEY_BLE_BIKE_ADDRESS = "ble_bike_device_address"
        private const val KEY_BLE_BIKE_NAME = "ble_bike_device_name"
        private const val KEY_BLE_BIKE_AUTO_CONNECT = "ble_bike_auto_connect"
        private const val KEY_AIRBIKE_MODE = "airbike_ride_mode"
        private const val KEY_AIRBIKE_INTERVALS = "airbike_intervals_count"
        private const val KEY_AIRBIKE_SPRINT_SEC = "airbike_sprint_sec"
        private const val KEY_AIRBIKE_EASY_SEC = "airbike_easy_sec"
        private const val KEY_AIRBIKE_WARMUP_SEC = "airbike_warmup_sec"
        private const val KEY_AIRBIKE_COOLDOWN_SEC = "airbike_cooldown_sec"
        private const val KEY_AIRBIKE_AUDIO_CUES = "airbike_audio_cues"
        private const val KEY_HC_LAST_SYNC_MS = "hc_last_sync_ms"
        private const val KEY_HC_AUTO_SHARE_BLE = "hc_auto_share_ble"
        private const val KEY_LAST_SYNC_MS = "last_sync_ms"
        private const val KEY_LAST_STRAVA_SYNC_SEC = "last_strava_sync_sec"
        private const val KEY_LAST_SYNC_SUMMARY = "last_sync_summary"
        private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
        private const val KEY_LAST_BACKUP_SUMMARY = "last_backup_summary"
        private const val KEY_EXERCISE_CATALOG_SEED_VERSION = "exercise_catalog_seed_version"
        private const val KEY_VOICE_TRIGGER_MODE = "voice_trigger_mode"
        private const val KEY_VOICE_READBACK_ENABLED = "voice_readback_enabled"
        private const val KEY_VOICE_GEMINI_FALLBACK = "voice_gemini_fallback"
        private const val KEY_VOICE_REQUIRE_WAKE_WORD = "voice_require_wake_word"
        private const val KEY_DASHBOARD_PREFERENCES_JSON = "dashboard_preferences_json"
        private const val KEY_SHOW_TONAL_PACK = "show_tonal_equipment_pack"
    }
}
