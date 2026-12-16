package com.gorhomehub.app

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object LauncherIcon : Application.ActivityLifecycleCallbacks {
    private const val PREF_ONLINE = "launcherOnline"
    private const val PREF_COUNT = "launcherTaskCount"

    private val main = Handler(Looper.getMainLooper())
    private var foreground = 0
    private var pending: Want? = null
    private var app: Context? = null

    private data class Want(val online: Boolean, val count: Int)

    fun install(application: Application) {
        application.registerActivityLifecycleCallbacks(this)
    }

    fun setOnline(context: Context, online: Boolean) {
        remember(context) { current -> current.copy(online = online) }
    }

    fun setTaskCount(context: Context, count: Int) {
        remember(context) { current -> current.copy(count = count.coerceAtLeast(0)) }
    }

    private fun remember(context: Context, update: (Want) -> Want) {
        synchronized(this) {
            val appContext = context.applicationContext
            app = appContext
            pending = update(pending ?: stored(appContext))
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            flush()
            return
        }
        // The background ping must finish the icon swap before the process is allowed to die.
        val done = CountDownLatch(1)
        main.post {
            try {
                flush()
            } finally {
                done.countDown()
            }
        }
        done.await(30, TimeUnit.SECONDS)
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
        val want: Want
        synchronized(this) {
            want = pending ?: return
            context = app ?: return
            if (foreground > 0 && !matches(context, want)) return
        }
        if (apply(context, want)) {
            synchronized(this) {
                if (pending == want) pending = null
            }
        }
    }

    private fun stored(context: Context): Want {
        val prefs = context.getSharedPreferences("ghh", Context.MODE_PRIVATE)
        return Want(
            online = prefs.getBoolean(PREF_ONLINE, true),
            count = prefs.getInt(PREF_COUNT, 0),
        )
    }

    private fun matches(context: Context, want: Want): Boolean {
        val pm = context.packageManager
        val target = alias(want)
        return aliases().all { name ->
            val enabled = isEnabled(pm, ComponentName(context, name), name == ONLINE)
            enabled == (name == target)
        }
    }

    private fun apply(context: Context, want: Want): Boolean {
        val prefs = context.getSharedPreferences("ghh", Context.MODE_PRIVATE)
        if (matches(context, want)) {
            prefs.edit().putBoolean(PREF_ONLINE, want.online).putInt(PREF_COUNT, want.count).apply()
            return true
        }
        // Disabling the alias that just launched this activity finishes it.
        if (foreground > 0) return false
        val pm = context.packageManager
        val target = alias(want)
        aliases().forEach { name ->
            val enable = name == target
            val component = ComponentName(context, name)
            if (isEnabled(pm, component, name == ONLINE) == enable) return@forEach
            val state = if (enable) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        }
        prefs.edit().putBoolean(PREF_ONLINE, want.online).putInt(PREF_COUNT, want.count).apply()
        return true
    }

    private fun alias(want: Want): String {
        val side = if (want.online) "Online" else "Offline"
        val suffix = when {
            want.count <= 0 -> ""
            want.count >= 100 -> "99Plus"
            else -> want.count.toString()
        }
        return "com.gorhomehub.app.Launcher$side$suffix"
    }

    private fun aliases(): List<String> {
        val names = ArrayList<String>(202)
        names += ONLINE
        names += OFFLINE
        for (side in listOf("Online", "Offline")) {
            for (n in 1..99) names += "com.gorhomehub.app.Launcher$side$n"
            names += "com.gorhomehub.app.Launcher${side}99Plus"
        }
        return names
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

    private const val ONLINE = "com.gorhomehub.app.LauncherOnline"
    private const val OFFLINE = "com.gorhomehub.app.LauncherOffline"
}
