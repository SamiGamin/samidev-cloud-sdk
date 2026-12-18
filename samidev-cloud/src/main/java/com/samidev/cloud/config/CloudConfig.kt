package com.samidev.cloud.config

data class CloudConfig(
    val baseUrl: String,
    val publishableKey: String,
    val appId: String,
    val appVersion: String,
    val offlineGraceHours: Long = 24L
) {
    val normalizedBaseUrl: String
        get() = baseUrl.trimEnd('/')
}