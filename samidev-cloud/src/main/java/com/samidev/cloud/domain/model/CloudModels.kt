package com.samidev.cloud.domain.model

data class CloudUser(
    val id: String,
    val email: String,
    val name: String?
)

data class UserProfile(
    val userId: String,
    val fullName: String,
    val phone: String?,
    val avatarKey: String?,
    val isActive: Boolean
)

data class UserDevice(
    val id: Long,
    val appId: String,
    val deviceId: String,
    val deviceName: String?,
    val appVersion: String?,
    val isActive: Boolean,
    val lastSeenAt: String?
)

enum class AccessDenyReason {
    APP_INACTIVE,
    USER_INACTIVE,
    SUBSCRIPTION_INACTIVE,
    SUBSCRIPTION_EXPIRED,
    DEVICE_REVOKED,
    DEVICE_LIMIT_REACHED,
    UNKNOWN;

    companion object {
        fun fromBackend(value: String?): AccessDenyReason = when (value) {
            "app_inactive" -> APP_INACTIVE
            "user_inactive" -> USER_INACTIVE
            "subscription_inactive" -> SUBSCRIPTION_INACTIVE
            "subscription_expired" -> SUBSCRIPTION_EXPIRED
            "device_revoked" -> DEVICE_REVOKED
            "device_limit_reached" -> DEVICE_LIMIT_REACHED
            else -> UNKNOWN
        }
    }
}

sealed interface AccessResult<out T> {
    data class Granted<T>(
        val planCode: String,
        val status: String,
        val expiresAt: String?,
        val maxDevices: Int,
        val activeDevices: Int,
        val minVersion: String?,
        val preferences: T?
    ) : AccessResult<T>

    data class OfflineGrace<T>(
        val planCode: String,
        val expiresAt: String?,
        val preferences: T?
    ) : AccessResult<T>

    data class Denied(
        val reason: AccessDenyReason,
        val status: String?,
        val maxDevices: Int,
        val activeDevices: Int
    ) : AccessResult<Nothing>

    data object Unauthenticated : AccessResult<Nothing>

    data class NetworkError(val cause: Throwable) : AccessResult<Nothing>
}