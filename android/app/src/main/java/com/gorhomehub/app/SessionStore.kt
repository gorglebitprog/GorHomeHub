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

    var adminUser: Boolean
        get() = if (prefs.contains("adminUser")) {
            prefs.getBoolean("adminUser", false)
        } else {
            role == "admin"
        }
        set(value) {
            prefs.edit().putBoolean("adminUser", value).apply()
        }

    var presenceEnabled: Boolean
        get() = prefs.getBoolean("presenceEnabled", true)
        set(value) {
            prefs.edit().putBoolean("presenceEnabled", value).apply()
        }

    var familyAllowed: Boolean
        get() = if (prefs.contains("familyAllowed")) {
            prefs.getBoolean("familyAllowed", false)
        } else {
            role == "admin" || role == "parent"
        }
        set(value) {
            prefs.edit().putBoolean("familyAllowed", value).apply()
        }

    val canSeeFamily: Boolean
        get() = familyAllowed

    fun tasksSeeded(): Boolean = prefs.getBoolean(seedKey(), false)

    fun seenTaskIds(): Set<Int> {
        return prefs.getStringSet(seenKey(), emptySet())
            .orEmpty()
            .mapNotNull { it.toIntOrNull() }
            .toSet()
    }

    fun rememberTasks(ids: Collection<Int>) {
        if (userId == 0) return
        val merged = seenTaskIds().map { it.toString() }.toMutableSet()
        ids.forEach { merged.add(it.toString()) }
        prefs.edit()
            .putStringSet(seenKey(), merged)
            .putBoolean(seedKey(), true)
            .commit()
    }

    private fun seenKey() = "seenTaskIds:$userId"

    private fun seedKey() = "tasksSeeded:$userId"

    var lastArrivalId: Int
        get() = prefs.getInt("lastArrivalId", 0)
        set(value) {
            prefs.edit().putInt("lastArrivalId", value).apply()
        }

    var lastReminderId: Int
        get() = prefs.getInt("lastReminderId:$userId", 0)
        set(value) {
            prefs.edit().putInt("lastReminderId:$userId", value).apply()
        }

    var lastNoticeId: Int
        get() = prefs.getInt("lastNoticeId:$userId", 0)
        set(value) {
            prefs.edit().putInt("lastNoticeId:$userId", value).apply()
        }

    var darkTheme: Boolean
        get() = prefs.getBoolean("darkTheme", false)
        set(value) {
            prefs.edit().putBoolean("darkTheme", value).apply()
        }

    var lastNotifiedVersionCode: Int
        get() = prefs.getInt("lastNotifiedVersionCode", 0)
        set(value) {
            prefs.edit().putInt("lastNotifiedVersionCode", value).apply()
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
            .remove("adminUser")
            .remove("familyAllowed")
            .remove("lastArrivalId")
            .apply()
    }

    companion object {
        const val DEFAULT_HOME_URL = "http://192.168.100.189:8000"

        fun normalize(value: String): String = value.trim().trimEnd('/')
    }
}
