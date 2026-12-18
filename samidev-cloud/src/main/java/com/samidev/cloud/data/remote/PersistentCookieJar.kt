package com.samidev.cloud.data.remote

import com.samidev.cloud.data.local.SessionStore
import com.samidev.cloud.data.remote.dto.StoredCookieDto
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

internal class PersistentCookieJar(
    private val sessionStore: SessionStore,
    private val json: Json
) : CookieJar {

    private val lock = Any()
    private val cache = LinkedHashMap<String, Cookie>()
    @Volatile
    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val raw = runBlocking { sessionStore.getCookiesJson() }
            if (!raw.isNullOrBlank()) {
                val now = System.currentTimeMillis()
                runCatching { json.decodeFromString<List<StoredCookieDto>>(raw) }
                    .getOrDefault(emptyList())
                    .filter { it.expiresAt > now }
                    .forEach { dto ->
                        val cookie = dto.toOkHttpCookie()
                        if (cookie != null) cache[cookieKey(cookie)] = cookie
                    }
            }
            loaded = true
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        ensureLoaded()
        synchronized(lock) {
            val now = System.currentTimeMillis()
            for (cookie in cookies) {
                val key = cookieKey(cookie)
                if (cookie.expiresAt <= now) {
                    cache.remove(key)
                } else {
                    cache[key] = cookie
                }
            }
            persistLocked()
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        ensureLoaded()
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val expiredKeys = cache.filterValues { it.expiresAt <= now }.keys.toList()
            if (expiredKeys.isNotEmpty()) {
                expiredKeys.forEach { cache.remove(it) }
                persistLocked()
            }
            return cache.values.filter { it.matches(url) }
        }
    }

    fun hasCookiesFor(url: HttpUrl): Boolean = loadForRequest(url).isNotEmpty()

    fun clear() {
        synchronized(lock) {
            cache.clear()
            loaded = true
            runBlocking { sessionStore.saveCookiesJson("[]") }
        }
    }

    private fun persistLocked() {
        val dtos = cache.values.map { it.toDto() }
        val encoded = json.encodeToString(dtos)
        runBlocking { sessionStore.saveCookiesJson(encoded) }
    }

    private fun cookieKey(cookie: Cookie): String =
        "${cookie.domain}|${cookie.path}|${cookie.name}"

    private fun Cookie.toDto() = StoredCookieDto(
        name = name,
        value = value,
        expiresAt = expiresAt,
        domain = domain,
        path = path,
        secure = secure,
        httpOnly = httpOnly,
        hostOnly = hostOnly
    )

    private fun StoredCookieDto.toOkHttpCookie(): Cookie? = runCatching {
        Cookie.Builder()
            .name(name)
            .value(value)
            .expiresAt(expiresAt)
            .path(path)
            .apply {
                if (hostOnly) hostOnlyDomain(domain) else domain(domain)
                if (secure) secure()
                if (httpOnly) httpOnly()
            }
            .build()
    }.getOrNull()
}