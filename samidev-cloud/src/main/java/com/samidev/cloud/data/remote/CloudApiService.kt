package com.samidev.cloud.data.remote

import com.samidev.cloud.data.remote.dto.AccessResponseDto
import com.samidev.cloud.data.remote.dto.AccessRpcRequest
import com.samidev.cloud.data.remote.dto.AppPreferenceDto
import com.samidev.cloud.data.remote.dto.AuthResponseDto
import com.samidev.cloud.data.remote.dto.CreateProfileRequest
import com.samidev.cloud.data.remote.dto.InsertPreferenceRequest
import com.samidev.cloud.data.remote.dto.SessionResponseDto
import com.samidev.cloud.data.remote.dto.SignInRequest
import com.samidev.cloud.data.remote.dto.SignUpRequest
import com.samidev.cloud.data.remote.dto.UserDeviceDto
import com.samidev.cloud.data.remote.dto.UserProfileDto
import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Query

internal interface AuthApiService {
    @POST("auth/sign-up/email")
    suspend fun signUp(@Body body: SignUpRequest): Response<AuthResponseDto>

    @POST("auth/sign-in/email")
    suspend fun signIn(@Body body: SignInRequest): Response<AuthResponseDto>

    @GET("auth/get-session")
    suspend fun getSession(): Response<SessionResponseDto>

    @Headers("Content-Type: application/json")
    @POST("auth/sign-out")
    suspend fun signOut(@Body body: JsonObject = JsonObject(emptyMap())): Response<ResponseBody>
}

internal interface RestApiService {
    @POST("rest/rpc/get_app_access")
    suspend fun getAppAccess(@Body body: AccessRpcRequest): Response<AccessResponseDto>

    @GET("rest/user_profiles")
    suspend fun getProfiles(): Response<List<UserProfileDto>>

    @Headers("Prefer: return=representation")
    @POST("rest/user_profiles")
    suspend fun createProfile(@Body body: CreateProfileRequest): Response<List<UserProfileDto>>

    @Headers("Prefer: return=representation")
    @PATCH("rest/user_profiles")
    suspend fun updateProfile(
        @Query("user_id") userIdFilter: String,
        @Body body: JsonObject
    ): Response<List<UserProfileDto>>

    @GET("rest/app_preferences")
    suspend fun getPreferences(
        @Query("app_id") appIdFilter: String,
        @Query("select") select: String = "config,updated_at"
    ): Response<List<AppPreferenceDto>>

    @Headers("Prefer: return=representation")
    @PATCH("rest/app_preferences")
    suspend fun patchPreferences(
        @Query("app_id") appIdFilter: String,
        @Body body: JsonObject
    ): Response<List<AppPreferenceDto>>

    @Headers("Prefer: return=representation")
    @POST("rest/app_preferences")
    suspend fun insertPreferences(
        @Body body: InsertPreferenceRequest
    ): Response<List<AppPreferenceDto>>

    @GET("rest/user_devices")
    suspend fun getDevices(
        @Query("app_id") appIdFilter: String
    ): Response<List<UserDeviceDto>>
}