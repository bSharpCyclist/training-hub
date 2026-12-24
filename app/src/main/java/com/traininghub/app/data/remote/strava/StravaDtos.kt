package com.traininghub.app.data.remote.strava

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StravaTokenResponse(
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_at") val expiresAt: Long = 0L,
    @SerialName("expires_in") val expiresIn: Long = 0L,
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("access_token") val accessToken: String = "",
    val athlete: StravaAthleteSummaryDto? = null
)

@Serializable
data class StravaAthleteSummaryDto(
    val id: Long = 0L,
    val firstname: String? = null,
    val lastname: String? = null,
    val bikes: List<StravaGearDto> = emptyList()
)

@Serializable
data class StravaGearDto(
    val id: String,
    val name: String = "",
    val primary: Boolean = false
)

@Serializable
data class StravaActivitySummaryDto(
    val id: Long,
    val name: String = "",
    val type: String = "",
    @SerialName("sport_type") val sportType: String = "",
    @SerialName("start_date") val startDate: String = "",
    @SerialName("start_date_local") val startDateLocal: String = "",
    @SerialName("moving_time") val movingTime: Int = 0,
    @SerialName("elapsed_time") val elapsedTime: Int = 0,
    val distance: Double = 0.0,
    @SerialName("gear_id") val gearId: String? = null,
    @SerialName("average_cadence") val averageCadence: Double? = null,
    @SerialName("average_watts") val averageWatts: Double? = null,
    @SerialName("weighted_average_watts") val weightedAverageWatts: Double? = null,
    @SerialName("device_watts") val deviceWatts: Boolean? = null,
    @SerialName("has_heartrate") val hasHeartrate: Boolean = false,
    @SerialName("average_heartrate") val averageHeartrate: Double? = null,
    @SerialName("max_heartrate") val maxHeartrate: Double? = null,
    @SerialName("suffer_score") val sufferScore: Double? = null
)

@Serializable
data class StravaActivityDetailDto(
    val id: Long,
    val name: String = "",
    val description: String? = null,
    @SerialName("sport_type") val sportType: String = "",
    @SerialName("start_date") val startDate: String = "",
    @SerialName("start_date_local") val startDateLocal: String = "",
    @SerialName("gear_id") val gearId: String? = null,
    @SerialName("has_heartrate") val hasHeartrate: Boolean = false,
    @SerialName("average_heartrate") val averageHeartrate: Double? = null,
    @SerialName("max_heartrate") val maxHeartrate: Double? = null,
    @SerialName("suffer_score") val sufferScore: Double? = null
)

@Serializable
data class StravaStreamSetDto(
    val time: StravaIntStreamDto? = null,
    val watts: StravaNumberStreamDto? = null,
    val cadence: StravaNumberStreamDto? = null,
    val heartrate: StravaNumberStreamDto? = null
)

@Serializable
data class StravaIntStreamDto(
    val data: List<Int> = emptyList()
)

@Serializable
data class StravaNumberStreamDto(
    val data: List<Double?> = emptyList()
)
