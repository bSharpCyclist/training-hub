package com.traininghub.app.data.remote.strava

import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface StravaApiService {
    @FormUrlEncoded
    @POST("oauth/token")
    suspend fun exchangeToken(
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String,
        @Field("code") code: String,
        @Field("grant_type") grantType: String = "authorization_code"
    ): StravaTokenResponse

    @FormUrlEncoded
    @POST("oauth/token")
    suspend fun refreshToken(
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String,
        @Field("refresh_token") refreshToken: String,
        @Field("grant_type") grantType: String = "refresh_token"
    ): StravaTokenResponse

    @GET("api/v3/athlete")
    suspend fun getAthlete(
        @Header("Authorization") bearer: String
    ): StravaAthleteSummaryDto

    @GET("api/v3/athlete/activities")
    suspend fun getActivities(
        @Header("Authorization") bearer: String,
        @Query("after") afterEpochSec: Long? = null,
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 100
    ): List<StravaActivitySummaryDto>

    @GET("api/v3/activities/{id}")
    suspend fun getActivityDetail(
        @Header("Authorization") bearer: String,
        @Path("id") activityId: Long
    ): StravaActivityDetailDto

    @GET("api/v3/activities/{id}/streams")
    suspend fun getActivityStreams(
        @Header("Authorization") bearer: String,
        @Path("id") activityId: Long,
        @Query("keys") keys: String = "time,watts,cadence,heartrate",
        @Query("key_by_type") keyByType: Boolean = true
    ): StravaStreamSetDto
}
