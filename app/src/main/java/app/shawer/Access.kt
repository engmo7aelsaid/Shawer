package app.shawer

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.provider.Settings.Secure
import android.util.Log

/** Turns our own accessibility service on and off, as far as Android allows. Off always works. On needs a permission only a cable can give. */
object Access {
    /** Both permissions in one go. They stay until the app is removed. */
    const val COMMAND = "adb shell \"pm grant ${BuildConfig.APPLICATION_ID} android.permission.WRITE_SECURE_SETTINGS; appops set ${BuildConfig.APPLICATION_ID} GET_USAGE_STATS allow\""

    private fun me(c: Context) = ComponentName(c, PuppeteerService::class.java)

    fun canSwitch(c: Context) = c.checkSelfPermission(WRITE_SECURE_SETTINGS) == PERMISSION_GRANTED

    /** Whether we may know which app is in front while the service is off. */
    fun canSeeApps(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Adds our service to the ones that are on, and leaves the others alone. */
    fun turnOn(c: Context): Boolean {
        if (!canSwitch(c)) return false
        return try {
            val all = Secure.getString(c.contentResolver, Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val others = withoutUs(all, me(c).packageName)
            // If it is listed and still not running, the system starts it only after it was taken off the list.
            if (others.joinToString(":") != all) Secure.putString(c.contentResolver, Secure.ENABLED_ACCESSIBILITY_SERVICES, others.joinToString(":"))
            Secure.putString(c.contentResolver, Secure.ENABLED_ACCESSIBILITY_SERVICES, (others + me(c).flattenToString()).joinToString(":"))
            Secure.putInt(c.contentResolver, Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (e: SecurityException) { Log.w("Shawer", "Not allowed to turn the service on", e); false }
    }

    internal fun withoutUs(list: String, us: String) = list.split(':').filter { it.isNotBlank() && it.substringBefore('/') != us }

    /** Off because the person said so, and so it stays off. */
    fun turnOff() { Prefs.away = null; Stage.away.value = null; PuppeteerService.instance?.disableSelf() }

    /** The accessibility page, with our service marked on phones that support it. */
    fun page(c: Context): Intent {
        val us = me(c).flattenToString()
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(":settings:fragment_args_key", us)
            .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", us) })
    }

    fun usagePage(c: Context) = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", c.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun nameOf(c: Context, app: String) = try { c.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }
    catch (_: android.content.pm.PackageManager.NameNotFoundException) { app }
}

/** Follows which app is in front, from the system's own record. */
class Front(private val c: Context, private var from: Long) {
    var app: String? = null
        private set

    fun look(): String? {
        val now = System.currentTimeMillis()
        val events = c.getSystemService(UsageStatsManager::class.java).queryEvents(from, now) ?: return app
        val e = UsageEvents.Event()
        while (events.getNextEvent(e)) {
            @Suppress("DEPRECATION")
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && !passing(e.packageName)) app = e.packageName
        }
        // Records can arrive a little late.
        from = now - 2000
        return app
    }

    /** The system's permission questions come up over an app that is still open. */
    private fun passing(app: String) = app.endsWith("permissioncontroller") || app.endsWith("packageinstaller")
}
