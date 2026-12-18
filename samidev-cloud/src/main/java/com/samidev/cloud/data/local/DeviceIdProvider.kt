package com.samidev.cloud.data.local

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import java.security.MessageDigest

class DeviceIdProvider(private val context: Context) {

    @SuppressLint("HardwareIds")
    fun getDeviceIdHash(): String {
        val rawId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ).orEmpty()
        val digest = MessageDigest.getInstance("SHA-256").digest(rawId.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun getDeviceName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model".trim()
        }
    }
}