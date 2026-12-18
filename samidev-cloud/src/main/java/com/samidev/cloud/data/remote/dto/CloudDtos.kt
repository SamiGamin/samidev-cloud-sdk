package com.samidev.cloud.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
internal data class StoredCookieDto(
    val name: String,
    val value: String,
    val expiresAt: Long,
    val domain: String,
    val path: String,
    val secure: Boolean,
    val httpOnly: Boolean,
    val hostOnly: Boolean
)

@Serializable
internal data class SignUpRequest(
    val email: String,
    val password: String,
    val name: String
)

@Serializable
internal data class SignInRequest(
    val email: String,
    val password: String
)

@Serializable
internal data class AuthUserDto(
    val id: String,
    val email: String,
    val name: String? = null
)

@Serializable
internal data class AuthResponseDto(
    val user: AuthUserDto? = null,
    val token: String? = null
)

@Serializable
internal data class SessionResponseDto(
    val user: AuthUserDto? = null
)

@Serializable
internal data class TokenResponseDto(
    val token: String? = null
)

@Serializable
internal data class AccessRpcRequest(
    @SerialName("p_app_id") val appId: String,
    @SerialName("p_device_id") val deviceId: String,
    @SerialName("p_device_name") val deviceName: String? = null,
    @SerialName("p_app_version") val appVersion: String? = null
)

@Serializable
internal data class AccessResponseDto(
    @SerialName("has_access") val hasAccess: Boolean = false,
    val reason: String = "unknown",
    @SerialName("plan_code") val planCode: String? = null,
    val status: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("max_devices") val maxDevices: Int = 1,
    @SerialName("active_devices") val activeDevices: Int = 0,
    @SerialName("min_version") val minVersion: String? = null,
    val preferences: JsonElement? = null
)

@Serializable
internal data class CachedAccessDto(
    val verifiedAtEpochMs: Long,
    val response: AccessResponseDto
)

@Serializable
internal data class UserProfileDto(
    @SerialName("user_id") val userId: String,
    @SerialName("full_name") val fullName: String,
    val phone: String? = null,
    @SerialName("avatar_key") val avatarKey: String? = null,
    @SerialName("is_active") val isActive: Boolean = true
)

@Serializable
internal data class CreateProfileRequest(
    @SerialName("full_name") val fullName: String,
    val phone: String? = null,
    @SerialName("avatar_key") val avatarKey: String? = null
)

@Serializable
internal data class AppPreferenceDto(
    val config: JsonObject = JsonObject(emptyMap()),
    @SerialName("updated_at") val updatedAt: String? = null
)

@Serializable
internal data class InsertPreferenceRequest(
    @SerialName("app_id") val appId: String,
    val config: JsonElement
)

@Serializable
internal data class UserDeviceDto(
    val id: Long,
    @SerialName("app_id") val appId: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("last_seen_at") val lastSeenAt: String? = null
)