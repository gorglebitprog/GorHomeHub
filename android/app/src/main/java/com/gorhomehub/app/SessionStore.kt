package com.gorhomehub.app

import android.content.Context

class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("ghh", Context.MODE_PRIVATE)

    var homeUrl: String
        get() = normalize(
            prefs.getString("homeUrl", null)
                ?: prefs.getString("baseUrl", DEFAULT_HOME_URL)
                ?: DEFAULT_HOME_URL,
        )
        set(value) {
            prefs.edit().putString("homeUrl", normalize(value)).apply()
        }

    var remoteUrl: String
        get() = normalize(prefs.getString("remoteUrl", "") ?: "")
        set(value) {
            prefs.edit().putString("remoteUrl", normalize(value)).apply()
        }

    var lastBaseUrl: String
        get() = normalize(prefs.getString("lastBaseUrl", "") ?: "")
        set(value) {
            prefs.edit().putString("lastBaseUrl", normalize(value)).apply()
        }

    var token: String?
        get() = prefs.getString("token", null)
        set(value) {
            prefs.edit().putString("token", value).apply()
        }

    var displayName: String
        get() = prefs.getString("displayName", "").orEmpty()
        set(value) {
            prefs.edit().putString("displayName", value).apply()
        }

    var userId: Int
        get() = prefs.getInt("userId", 0)
        set(value) {
            prefs.edit().putInt("userId", value).apply()
        }

    var role: String
        get() = prefs.getString("role", "").orEmpty()
        set(value) {
            prefs.edit().putString("role", value).apply()
        }

    val canSeeFamily: Boolean
        get() = role == "admin" || role == "parent"

    var lastArrivalId: Int
        get() = prefs.getInt("lastArrivalId", 0)
        set(value) {
            prefs.edit().putInt("lastArrivalId", value).apply()
        }

    val isLoggedIn: Boolean
        get() = !token.isNullOrBlank()

    fun candidateUrls(): List<String> {
        val ordered = listOf(lastBaseUrl, homeUrl, remoteUrl)
        return ordered.map(::normalize).filter { it.isNotBlank() }.distinct()
    }

    fun routeLabel(baseUrl: String = lastBaseUrl): String {
        val url = normalize(baseUrl)
        return when {
            url.isBlank() -> ""
            url == homeUrl -> "дом"
            url == remoteUrl -> "Tailscale"
            else -> url
        }
    }

    fun clearSession() {
        prefs.edit()
            .remove("token")
            .remove("displayName")
            .remove("userId")
            .remove("role")
            .remove("lastArrivalId")
            .apply()
    }

    companion object {
        const val DEFAULT_HOME_URL = "http://192.168.100.189:8000"

        fun normalize(value: String): String = value.trim().trimEnd('/')
    }
}
