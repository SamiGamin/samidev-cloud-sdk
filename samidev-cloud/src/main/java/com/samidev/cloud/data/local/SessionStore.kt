package com.samidev.cloud.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.samiCloudDataStore by preferencesDataStore(name = "samidev_cloud_store")

internal class SessionStore(
    private val context: Context,
    private val crypto: CryptoHelper = CryptoHelper()
) {
    private val keyCookies = stringPreferencesKey("enc_cookies")
    private val keyJwt = stringPreferencesKey("enc_jwt")
    private val keyCachedAccess = stringPreferencesKey("enc_cached_access")
    private val keyCachedPrefs = stringPreferencesKey("enc_cached_prefs")

    suspend fun saveCookiesJson(rawJson: String) = putEncrypted(keyCookies, rawJson)
    suspend fun getCookiesJson(): String? = getDecrypted(keyCookies)

    suspend fun saveJwt(jwt: String) = putEncrypted(keyJwt, jwt)
    suspend fun getJwt(): String? = getDecrypted(keyJwt)
    suspend fun clearJwt() {
        context.samiCloudDataStore.edit { it.remove(keyJwt) }
    }

    suspend fun saveCachedAccessJson(rawJson: String) = putEncrypted(keyCachedAccess, rawJson)
    suspend fun getCachedAccessJson(): String? = getDecrypted(keyCachedAccess)
    suspend fun clearCachedAccess() {
        context.samiCloudDataStore.edit { it.remove(keyCachedAccess) }
    }

    suspend fun saveCachedPreferencesJson(rawJson: String) = putEncrypted(keyCachedPrefs, rawJson)
    suspend fun getCachedPreferencesJson(): String? = getDecrypted(keyCachedPrefs)

    suspend fun clearAll() {
        context.samiCloudDataStore.edit { it.clear() }
    }

    private suspend fun putEncrypted(
        key: androidx.datastore.preferences.core.Preferences.Key<String>,
        value: String
    ) {
        val encrypted = crypto.encrypt(value)
        context.samiCloudDataStore.edit { prefs -> prefs[key] = encrypted }
    }

    private suspend fun getDecrypted(
        key: androidx.datastore.preferences.core.Preferences.Key<String>
    ): String? {
        val encrypted = context.samiCloudDataStore.data.first()[key] ?: return null
        return crypto.decrypt(encrypted)
    }
}