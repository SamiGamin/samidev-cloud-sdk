package com.samidev.cloud.data.remote

import android.util.Base64
import kotlinx.coroutines.CancellationException
import com.samidev.cloud.config.CloudConfig
import com.samidev.cloud.data.local.SessionStore
import com.samidev.cloud.data.remote.dto.TokenResponseDto
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

internal class TokenManager(
    private val config: CloudConfig,
    private val sessionStore: SessionStore,
    private val authClient: OkHttpClient,
    private val json: Json
) {
    private val lock = Any()
    @Volatile
    private var cachedJwt: String? = null

    fun getValidToken(forceRefresh: Boolean = false): String? {
        synchronized(lock) {
            if (!forceRefresh) {
                val current = cachedJwt ?: runBlocking { sessionStore.getJwt() }?.also {
                    cachedJwt = it
                }
                if (!current.isNullOrBlank() && isJwtValid(current, marginSeconds = 60L)) {
                    return current
                }
            }

            val request = Request.Builder()
                .url("${config.normalizedBaseUrl}/auth/token")
                .get()
                .build()

            return runCatching {
                authClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (response.code == 401 || response.code == 403) {
                            clearLocalJwtLocked()
                        }
                        return@use null
                    }
                    val body = response.body?.string().orEmpty()
                    val token = json.decodeFromString<TokenResponseDto>(body).token
                    if (!token.isNullOrBlank()) {
                        cachedJwt = token
                        runBlocking { sessionStore.saveJwt(token) }
                        token
                    } else {
                        null
                    }
                }
            }.getOrNull()
        }
    }

    fun getCurrentUserId(): String? {
        val token = getValidToken(forceRefresh = false) ?: return null
        return decodePayload(token)?.get("sub")?.jsonPrimitive?.content
    }

    fun clearLocalJwt() {
        synchronized(lock) { clearLocalJwtLocked() }
    }

    private fun clearLocalJwtLocked() {
        cachedJwt = null
        runBlocking { sessionStore.clearJwt() }
    }

    private fun isJwtValid(jwt: String, marginSeconds: Long): Boolean {
        val exp = decodePayload(jwt)?.get("exp")?.jsonPrimitive?.longOrNull ?: return false
        val nowSeconds = System.currentTimeMillis() / 1000L
        return nowSeconds < (exp - marginSeconds)
    }

    private fun decodePayload(jwt: String) = runCatching {
        val parts = jwt.split(".")
        if (parts.size < 2) {
            null
        } else {
            val decoded = Base64.decode(
                parts[1],
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            json.parseToJsonElement(String(decoded, Charsets.UTF_8)).jsonObject
        }
    }.getOrNull()
}

internal class AuthHeadersInterceptor(
    private val config: CloudConfig
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request().newBuilder()
            .header("apikey", config.publishableKey)
            .header("Origin", config.normalizedBaseUrl)
            .build()
        return chain.proceed(req)
    }
}

internal class RestAuthInterceptor(
    private val config: CloudConfig,
    private val tokenManager: TokenManager
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val builder = chain.request().newBuilder()
            .header("apikey", config.publishableKey)

        val token = tokenManager.getValidToken(forceRefresh = false)
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        return chain.proceed(builder.build())
    }
}

internal class RestJwtAuthenticator(
    private val tokenManager: TokenManager
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.request.header(RETRY_HEADER) != null) return null
        val refreshed = tokenManager.getValidToken(forceRefresh = true) ?: return null
        return response.request.newBuilder()
            .header("Authorization", "Bearer $refreshed")
            .header(RETRY_HEADER, "1")
            .build()
    }

    companion object {
        private const val RETRY_HEADER = "X-Sami-Jwt-Retry"
    }
}