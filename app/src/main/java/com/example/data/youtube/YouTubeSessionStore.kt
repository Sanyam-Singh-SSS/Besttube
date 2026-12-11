package com.example.data.youtube

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

class YouTubeSessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "pulsetube_yt_session",
        Context.MODE_PRIVATE
    )

    private val _connected = MutableStateFlow(!getCookies().isNullOrBlank() && extractSapisid(getCookies()) != null)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    fun getCookies(): String? = prefs.getString(KEY_COOKIES, null)

    fun saveCookies(rawCookies: String): Boolean {
        val trimmed = rawCookies.trim()
        val hasSapisid = extractSapisid(trimmed) != null
        prefs.edit().putString(KEY_COOKIES, trimmed).apply()
        _connected.value = hasSapisid
        return hasSapisid
    }

    fun clearSession() {
        prefs.edit().remove(KEY_COOKIES).apply()
        _connected.value = false
    }

    fun buildAuthHeaders(origin: String = "https://www.youtube.com"): Map<String, String> {
        val cookies = getCookies() ?: return emptyMap()
        val sapisid = extractSapisid(cookies) ?: return emptyMap()
        val timestamp = System.currentTimeMillis() / 1000L
        val hash = sha1Hex("$timestamp $sapisid $origin")
        val authValue = "SAPISIDHASH ${timestamp}_$hash SAPISID1PHASH ${timestamp}_$hash SAPISID3PHASH ${timestamp}_$hash"
        return mapOf(
            "Cookie" to cookies,
            "Authorization" to authValue,
            "X-Origin" to origin,
            "Origin" to origin
        )
    }

    private fun extractSapisid(cookieHeader: String?): String? {
        if (cookieHeader.isNullOrBlank()) return null
        val pairs = cookieHeader.split(";").map { it.trim() }
        val map = pairs.mapNotNull { entry ->
            val idx = entry.indexOf('=')
            if (idx > 0) entry.substring(0, idx).trim() to entry.substring(idx + 1).trim() else null
        }.toMap()
        return map["SAPISID"] ?: map["__Secure-3PAPISID"] ?: map["__Secure-1PAPISID"]
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val KEY_COOKIES = "yt_web_cookies"
    }
}
