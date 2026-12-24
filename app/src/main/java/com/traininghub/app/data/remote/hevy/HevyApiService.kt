package com.traininghub.app.data.remote.hevy

import kotlinx.serialization.json.JsonElement
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface HevyApiService {
    @GET("v1/user/info")
    suspend fun getUserInfo(
        @Header("api-key") apiKey: String
    ): Response<HevyUserInfoResponse>

    @GET("v1/workouts")
    suspend fun getWorkouts(
        @Header("api-key") apiKey: String,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 10
    ): HevyWorkoutsResponse

    @GET("v1/exercise_templates")
    suspend fun getExerciseTemplates(
        @Header("api-key") apiKey: String,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 100
    ): HevyExerciseTemplatesResponse

    @GET("v1/body_measurements")
    suspend fun getBodyMeasurements(
        @Header("api-key") apiKey: String,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 10
    ): HevyBodyMeasurementsResponse

    @GET("v1/routine_folders")
    suspend fun getRoutineFolders(
        @Header("api-key") apiKey: String,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 10
    ): HevyRoutineFoldersResponse

    @POST("v1/routine_folders")
    suspend fun createRoutineFolder(
        @Header("api-key") apiKey: String,
        @Body body: HevyPostRoutineFolderRequest
    ): HevyRoutineFolderResponse

    @GET("v1/routines")
    suspend fun getRoutines(
        @Header("api-key") apiKey: String,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 10
    ): HevyRoutinesResponse

    @POST("v1/routines")
    suspend fun createRoutine(
        @Header("api-key") apiKey: String,
        @Body body: HevyPostRoutineRequest
    ): Response<JsonElement>

    @PUT("v1/routines/{routineId}")
    suspend fun updateRoutine(
        @Header("api-key") apiKey: String,
        @Path("routineId") routineId: String,
        @Body body: HevyPutRoutineRequest
    ): Response<JsonElement>

    @POST("v1/exercise_templates")
    suspend fun createCustomExercise(
        @Header("api-key") apiKey: String,
        @Body body: HevyCreateCustomExerciseRequest
    ): Response<HevyCreateCustomExerciseResponse>
}
