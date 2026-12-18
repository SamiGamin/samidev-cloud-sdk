package com.samidev.cloud

import android.content.Context
import com.samidev.cloud.config.CloudConfig
import com.samidev.cloud.data.local.DeviceIdProvider
import com.samidev.cloud.data.local.SessionStore
import com.samidev.cloud.data.remote.AuthApiService
import com.samidev.cloud.data.remote.AuthHeadersInterceptor
import com.samidev.cloud.data.remote.PersistentCookieJar
import com.samidev.cloud.data.remote.RestApiService
import com.samidev.cloud.data.remote.RestAuthInterceptor
import com.samidev.cloud.data.remote.RestJwtAuthenticator
import com.samidev.cloud.data.remote.TokenManager
import com.samidev.cloud.data.remote.dto.AccessResponseDto
import com.samidev.cloud.data.remote.dto.AccessRpcRequest
import com.samidev.cloud.data.remote.dto.CachedAccessDto
import com.samidev.cloud.data.remote.dto.CreateProfileRequest
import com.samidev.cloud.data.remote.dto.InsertPreferenceRequest
import com.samidev.cloud.data.remote.dto.SignInRequest
import com.samidev.cloud.data.remote.dto.SignUpRequest
import com.samidev.cloud.domain.model.AccessDenyReason
import com.samidev.cloud.domain.model.AccessResult
import com.samidev.cloud.domain.model.CloudUser
import com.samidev.cloud.domain.model.UserDevice
import com.samidev.cloud.domain.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.serializer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

class SamiCloud private constructor(
    val config: CloudConfig,
    val deviceIdProvider: DeviceIdProvider,
    @PublishedApi internal val json: Json,
    private val sessionStore: SessionStore,
    private val cookieJar: PersistentCookieJar,
    private val tokenManager: TokenManager,
    private val authClient: OkHttpClient,
    private val authApi: AuthApiService,
    private val restApi: RestApiService
) {
    suspend fun pingHealth(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("${config.normalizedBaseUrl}/health")
                .get()
                .build()
            authClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) error("HTTP ${response.code}: $body")
                body
            }
        }
    }

    fun hasLocalSession(): Boolean =
        cookieJar.hasCookiesFor(config.normalizedBaseUrl.toHttpUrl())

    suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
        phone: String? = null
    ): Result<CloudUser> = withContext(Dispatchers.IO) {
        runCatching {
            val response = authApi.signUp(
                SignUpRequest(email = email.trim(), password = password, name = fullName.trim())
            )
            if (!response.isSuccessful) {
                error("SignUp HTTP ${response.code()}: ${response.errorBody()?.string().orEmpty()}")
            }
            val userDto = response.body()?.user ?: error("Respuesta de registro sin usuario")

            // Fuerza la emisión del primer JWT y crea el perfil inicial en user_profiles
            tokenManager.getValidToken(forceRefresh = true)
                ?: error("No se pudo obtener el token JWT tras el registro")

            try {
                restApi.createProfile(
                    CreateProfileRequest(fullName = fullName.trim(), phone = phone?.trim())
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // El perfil se puede completar después si falla esta llamada
            }

            CloudUser(id = userDto.id, email = userDto.email, name = userDto.name)
        }
    }

    suspend fun signIn(
        email: String,
        password: String
    ): Result<CloudUser> = withContext(Dispatchers.IO) {
        runCatching {
            val response = authApi.signIn(
                SignInRequest(email = email.trim(), password = password)
            )
            if (!response.isSuccessful) {
                error("SignIn HTTP ${response.code()}: ${response.errorBody()?.string().orEmpty()}")
            }
            val userDto = response.body()?.user ?: error("Respuesta de login sin usuario")
            tokenManager.getValidToken(forceRefresh = true)
                ?: error("No se pudo obtener el token JWT tras el login")

            CloudUser(id = userDto.id, email = userDto.email, name = userDto.name)
        }
    }

    suspend fun signOut(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            try {
                authApi.signOut()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Se limpia la sesión local aunque el servidor no responda
            }
            clearLocalSession()
        }
    }

    suspend fun getProfile(): Result<UserProfile?> = withContext(Dispatchers.IO) {
        runCatching {
            val response = restApi.getProfiles()
            if (!response.isSuccessful) {
                error("Profile HTTP ${response.code()}: ${response.errorBody()?.string().orEmpty()}")
            }
            response.body()?.firstOrNull()?.let {
                UserProfile(
                    userId = it.userId,
                    fullName = it.fullName,
                    phone = it.phone,
                    avatarKey = it.avatarKey,
                    isActive = it.isActive
                )
            }
        }
    }

    suspend fun updateProfile(
        fullName: String? = null,
        phone: String? = null,
        avatarKey: String? = null
    ): Result<UserProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val userId = tokenManager.getCurrentUserId()
                ?: error("Sesión no autenticada")
            val patchBody = buildJsonObject {
                fullName?.let { put("full_name", it.trim()) }
                phone?.let { put("phone", it.trim()) }
                avatarKey?.let { put("avatar_key", it.trim()) }
                put("updated_at", Instant.now().toString())
            }
            val response = restApi.updateProfile("eq.$userId", patchBody)
            if (!response.isSuccessful) {
                error(
                    "UpdateProfile HTTP ${response.code()}: ${
                        response.errorBody()?.string().orEmpty()
                    }"
                )
            }
            val updated = response.body()?.firstOrNull()
                ?: error("No se encontró perfil para actualizar")
            UserProfile(
                userId = updated.userId,
                fullName = updated.fullName,
                phone = updated.phone,
                avatarKey = updated.avatarKey,
                isActive = updated.isActive
            )
        }
    }

    suspend fun getMyDevices(): Result<List<UserDevice>> = withContext(Dispatchers.IO) {
        runCatching {
            val response = restApi.getDevices("eq.${config.appId}")
            if (!response.isSuccessful) {
                error("Devices HTTP ${response.code()}: ${response.errorBody()?.string().orEmpty()}")
            }
            response.body().orEmpty().map {
                UserDevice(
                    id = it.id,
                    appId = it.appId,
                    deviceId = it.deviceId,
                    deviceName = it.deviceName,
                    appVersion = it.appVersion,
                    isActive = it.isActive,
                    lastSeenAt = it.lastSeenAt
                )
            }
        }
    }

    suspend inline fun <reified T> checkAccess(): AccessResult<T> =
        checkAccess(json.serializersModule.serializer<T>())

    suspend fun <T> checkAccess(serializer: KSerializer<T>): AccessResult<T> =
        withContext(Dispatchers.IO) {
            if (!hasLocalSession()) {
                return@withContext AccessResult.Unauthenticated
            }

            try {
                val response = restApi.getAppAccess(
                    AccessRpcRequest(
                        appId = config.appId,
                        deviceId = deviceIdProvider.getDeviceIdHash(),
                        deviceName = deviceIdProvider.getDeviceName(),
                        appVersion = config.appVersion
                    )
                )

                if (response.code() == 401) {
                    clearLocalSession()
                    return@withContext AccessResult.Unauthenticated
                }

                if (!response.isSuccessful) {
                    return@withContext tryOfflineGrace(
                        serializer = serializer,
                        fallbackError = IllegalStateException(
                            "Access HTTP ${response.code()}: ${
                                response.errorBody()?.string().orEmpty()
                            }"
                        )
                    )
                }

                val dto = response.body()
                    ?: return@withContext AccessResult.NetworkError(IllegalStateException("Respuesta vacía"))

                if (dto.hasAccess) {
                    persistGrantedCache(dto)
                    AccessResult.Granted(
                        planCode = dto.planCode ?: "free",
                        status = dto.status ?: "active",
                        expiresAt = dto.expiresAt,
                        maxDevices = dto.maxDevices,
                        activeDevices = dto.activeDevices,
                        minVersion = dto.minVersion,
                        preferences = decodePreferences(dto.preferences, serializer)
                    )
                } else {
                    // Si el servidor deniega acceso (vencido o revocado), invalida la gracia offline
                    sessionStore.clearCachedAccess()
                    AccessResult.Denied(
                        reason = AccessDenyReason.fromBackend(dto.reason),
                        status = dto.status,
                        maxDevices = dto.maxDevices,
                        activeDevices = dto.activeDevices
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (io: IOException) {
                tryOfflineGrace(serializer, io)
            } catch (t: Throwable) {
                AccessResult.NetworkError(t)
            }
        }

    suspend inline fun <reified T> savePreferences(preferences: T): Result<T> =
        savePreferences(preferences, json.serializersModule.serializer<T>())

    suspend fun <T> savePreferences(
        preferences: T,
        serializer: KSerializer<T>
    ): Result<T> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedElement = json.encodeToJsonElement(serializer, preferences)

            // Guardado local inmediato (Local-First)
            sessionStore.saveCachedPreferencesJson(encodedElement.toString())

            val patchBody = buildJsonObject {
                put("config", encodedElement)
                put("updated_at", Instant.now().toString())
            }
            val patchResponse = restApi.patchPreferences("eq.${config.appId}", patchBody)
            if (!patchResponse.isSuccessful) {
                error(
                    "PatchPrefs HTTP ${patchResponse.code()}: ${
                        patchResponse.errorBody()?.string().orEmpty()
                    }"
                )
            }

            if (patchResponse.body().isNullOrEmpty()) {
                val insertResponse = restApi.insertPreferences(
                    InsertPreferenceRequest(appId = config.appId, config = encodedElement)
                )
                if (!insertResponse.isSuccessful) {
                    error(
                        "InsertPrefs HTTP ${insertResponse.code()}: ${
                            insertResponse.errorBody()?.string().orEmpty()
                        }"
                    )
                }
            }
            preferences
        }
    }

    suspend inline fun <reified T> getCachedPreferences(): T? =
        getCachedPreferences(json.serializersModule.serializer<T>())

    suspend fun <T> getCachedPreferences(serializer: KSerializer<T>): T? =
        withContext(Dispatchers.IO) {
            val raw = sessionStore.getCachedPreferencesJson() ?: return@withContext null
            runCatching { json.decodeFromString(serializer, raw) }.getOrNull()
        }

    private suspend fun persistGrantedCache(dto: AccessResponseDto) {
        val cached = CachedAccessDto(
            verifiedAtEpochMs = System.currentTimeMillis(),
            response = dto
        )
        sessionStore.saveCachedAccessJson(json.encodeToString(cached))
        dto.preferences?.let { prefs ->
            if (prefs is JsonObject && prefs.isNotEmpty()) {
                sessionStore.saveCachedPreferencesJson(prefs.toString())
            }
        }
    }

    private suspend fun <T> tryOfflineGrace(
        serializer: KSerializer<T>,
        fallbackError: Throwable
    ): AccessResult<T> {
        val raw = sessionStore.getCachedAccessJson() ?: return AccessResult.NetworkError(fallbackError)
        val cached = runCatching { json.decodeFromString<CachedAccessDto>(raw) }.getOrNull()
            ?: return AccessResult.NetworkError(fallbackError)

        val now = System.currentTimeMillis()
        val graceMs = TimeUnit.HOURS.toMillis(config.offlineGraceHours)
        val withinGrace = (now - cached.verifiedAtEpochMs) <= graceMs
        val notExpired = cached.response.expiresAt.isNullOrBlank() || runCatching {
            Instant.parse(cached.response.expiresAt).toEpochMilli() > now
        }.getOrDefault(false)

        if (!withinGrace || !notExpired) {
            return AccessResult.NetworkError(fallbackError)
        }

        val cachedPrefs = getCachedPreferences(serializer)
            ?: decodePreferences(cached.response.preferences, serializer)

        return AccessResult.OfflineGrace(
            planCode = cached.response.planCode ?: "free",
            expiresAt = cached.response.expiresAt,
            preferences = cachedPrefs
        )
    }

    private fun <T> decodePreferences(
        element: JsonElement?,
        serializer: KSerializer<T>
    ): T? {
        if (element == null) return null
        return runCatching { json.decodeFromJsonElement(serializer, element) }.getOrNull()
    }

    private suspend fun clearLocalSession() {
        tokenManager.clearLocalJwt()
        cookieJar.clear()
        sessionStore.clearAll()
    }

    companion object {
        fun create(context: Context, config: CloudConfig): SamiCloud {
            val appContext = context.applicationContext
            val json = Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                coerceInputValues = true
            }
            val sessionStore = SessionStore(appContext)
            val cookieJar = PersistentCookieJar(sessionStore, json)

            val authClient = OkHttpClient.Builder()
                .cookieJar(cookieJar)
                .addInterceptor(AuthHeadersInterceptor(config))
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()

            val tokenManager = TokenManager(
                config = config,
                sessionStore = sessionStore,
                authClient = authClient,
                json = json
            )

            val restClient = OkHttpClient.Builder()
                .addInterceptor(RestAuthInterceptor(config, tokenManager))
                .authenticator(RestJwtAuthenticator(tokenManager))
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()

            val contentType = "application/json".toMediaType()
            val baseUrlWithSlash = "${config.normalizedBaseUrl}/"

            val authRetrofit = Retrofit.Builder()
                .baseUrl(baseUrlWithSlash)
                .client(authClient)
                .addConverterFactory(json.asConverterFactory(contentType))
                .build()

            val restRetrofit = Retrofit.Builder()
                .baseUrl(baseUrlWithSlash)
                .client(restClient)
                .addConverterFactory(json.asConverterFactory(contentType))
                .build()

            return SamiCloud(
                config = config,
                deviceIdProvider = DeviceIdProvider(appContext),
                json = json,
                sessionStore = sessionStore,
                cookieJar = cookieJar,
                tokenManager = tokenManager,
                authClient = authClient,
                authApi = authRetrofit.create(AuthApiService::class.java),
                restApi = restRetrofit.create(RestApiService::class.java)
            )
        }
    }
}