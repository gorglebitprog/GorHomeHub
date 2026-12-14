package com.gorhomehub.app

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper

object LauncherIcon : Application.ActivityLifecycleCallbacks {
    private const val ONLINE = "com.gorhomehub.app.LauncherOnline"
    private const val OFFLINE = "com.gorhomehub.app.LauncherOffline"
    private const val PREF = "launcherOnline"

    private val main = Handler(Looper.getMainLooper())
    private var foreground = 0
    private var pending: Boolean? = null
    private var app: Context? = null

    fun install(application: Application) {
        application.registerActivityLifecycleCallbacks(this)
    }

    fun setOnline(context: Context, online: Boolean) {
        synchronized(this) {
            app = context.applicationContext
            pending = online
        }
        main.post { flush() }
    }

    override fun onActivityStarted(activity: Activity) {
        synchronized(this) { foreground++ }
    }

    override fun onActivityStopped(activity: Activity) {
        synchronized(this) { foreground = (foreground - 1).coerceAtLeast(0) }
        main.post { flush() }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

    override fun onActivityResumed(activity: Activity) {}

    override fun onActivityPaused(activity: Activity) {}

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

    override fun onActivityDestroyed(activity: Activity) {}

    private fun flush() {
        val context: Context
        val online: Boolean
        synchronized(this) {
            val want = pending ?: return
            val ctx = app ?: return
            context = ctx
            online = want
            if (foreground > 0 && !matches(ctx, want)) return
        }
        if (apply(context, online)) {
            synchronized(this) {
                if (pending == online) pending = null
            }
        }
    }

    private fun matches(context: Context, online: Boolean): Boolean {
        val pm = context.packageManager
        val on = ComponentName(context, ONLINE)
        val off = ComponentName(context, OFFLINE)
        return isEnabled(pm, on, true) == online && isEnabled(pm, off, false) != online
    }

    private fun apply(context: Context, online: Boolean): Boolean {
        val prefs = context.getSharedPreferences("ghh", Context.MODE_PRIVATE)
        if (matches(context, online)) {
            prefs.edit().putBoolean(PREF, online).apply()
            return true
        }
        // Disabling the alias that just launched this activity finishes it.
        if (foreground > 0) return false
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
        return true
    }

    private fun isEnabled(pm: PackageManager, name: ComponentName, manifestDefault: Boolean): Boolean {
        return when (pm.getComponentEnabledSetting(name)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED,
            -> false
            else -> manifestDefault
        }
    }
}
