package com.traininghub.app.data.remote

import com.traininghub.app.data.remote.gemini.GeminiApiService
import com.traininghub.app.data.remote.hevy.HevyApiService
import com.traininghub.app.data.remote.strava.StravaApiService
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

object NetworkModule {
    @OptIn(ExperimentalSerializationApi::class)
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        encodeDefaults = true
    }

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private fun buildRetrofit(baseUrl: String): Retrofit =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    fun createHevyApi(): HevyApiService =
        buildRetrofit("https://api.hevyapp.com/").create(HevyApiService::class.java)

    fun createStravaApi(): StravaApiService =
        buildRetrofit("https://www.strava.com/").create(StravaApiService::class.java)

    fun createGeminiApi(): GeminiApiService =
        buildRetrofit("https://generativelanguage.googleapis.com/").create(GeminiApiService::class.java)
}
