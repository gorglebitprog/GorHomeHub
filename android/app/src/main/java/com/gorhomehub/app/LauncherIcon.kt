package com.gorhomehub.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

object LauncherIcon {
    private const val ONLINE = "com.gorhomehub.app.LauncherOnline"
    private const val OFFLINE = "com.gorhomehub.app.LauncherOffline"
    private const val PREF = "launcherOnline"

    fun setOnline(context: Context, online: Boolean) {
        val prefs = context.getSharedPreferences("ghh", Context.MODE_PRIVATE)
        if (prefs.contains(PREF) && prefs.getBoolean(PREF, true) == online) {
            return
        }
        val pm = context.packageManager
        val enable = ComponentName(context, if (online) ONLINE else OFFLINE)
        val disable = ComponentName(context, if (online) OFFLINE else ONLINE)
        pm.setComponentEnabledSetting(
            enable,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        pm.setComponentEnabledSetting(
            disable,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        prefs.edit().putBoolean(PREF, online).apply()
    }
}
