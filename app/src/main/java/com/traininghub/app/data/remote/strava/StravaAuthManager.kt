package com.traininghub.app.data.remote.strava

import android.net.Uri
import com.traininghub.app.TrainingConfig
import com.traininghub.app.data.local.SecureCredentialStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class StravaAuthManager(
    private val stravaApi: StravaApiService,
    private val credentials: SecureCredentialStore
) {
    private val refreshMutex = Mutex()

    fun buildAuthorizeUrl(clientId: String): Uri =
        Uri.Builder()
            .scheme("https")
            .authority("www.strava.com")
            .appendPath("oauth")
            .appendPath("mobile")
            .appendPath("authorize")
            .appendQueryParameter("client_id", clientId.trim())
            .appendQueryParameter("redirect_uri", TrainingConfig.STRAVA_REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("approval_prompt", "auto")
            .appendQueryParameter("scope", "read,activity:read_all,profile:read_all")
            .build()

    suspend fun handleAuthCallback(code: String): StravaTokenResponse {
        val clientId = credentials.stravaClientId
        val clientSecret = credentials.stravaClientSecret
        require(clientId.isNotBlank() && clientSecret.isNotBlank()) {
            "Enter your Strava Client ID and Client Secret first."
        }
        val response = stravaApi.exchangeToken(
            clientId = clientId,
            clientSecret = clientSecret,
            code = code
        )
        persistTokens(response)
        return response
    }

    suspend fun getValidBearerToken(): String = refreshMutex.withLock {
        val nowSec = System.currentTimeMillis() / 1000L
        val currentAccess = credentials.stravaAccessToken
        if (currentAccess.isNotBlank() && credentials.stravaTokenExpiresAtEpochSec > nowSec + 120) {
            return@withLock "Bearer $currentAccess"
        }
        val refresh = credentials.stravaRefreshToken
        val clientId = credentials.stravaClientId
        val clientSecret = credentials.stravaClientSecret
        require(refresh.isNotBlank() && clientId.isNotBlank() && clientSecret.isNotBlank()) {
            "Strava is not connected. Connect Strava in Settings."
        }
        val refreshed = stravaApi.refreshToken(
            clientId = clientId,
            clientSecret = clientSecret,
            refreshToken = refresh
        )
        persistTokens(refreshed)
        return@withLock "Bearer ${refreshed.accessToken}"
    }

    private fun persistTokens(response: StravaTokenResponse) {
        credentials.stravaAccessToken = response.accessToken
        credentials.stravaRefreshToken = response.refreshToken
        credentials.stravaTokenExpiresAtEpochSec = response.expiresAt
        val name = listOfNotNull(response.athlete?.firstname, response.athlete?.lastname)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (name.isNotBlank()) {
            credentials.stravaAthleteName = name
        }
    }
}
