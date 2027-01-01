package app.shawer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.shawer.ui.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Waits while the accessibility service is off for an app that refuses it, and brings it back once that app is left. */
class GuardService : LifecycleService() {
    private var watch: Job? = null
    private var left = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val app = Prefs.away
        try {
            ServiceCompat.startForeground(this, NOTE, note(app.orEmpty()), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        } catch (e: Exception) { Log.w("Shawer", "The system refused to wait in the background", e); stopSelf(); return START_NOT_STICKY }
        if (app == null) { stopSelf(); return START_NOT_STICKY }
        if (intent?.action == BACK) { Access.turnOn(this); return START_STICKY }
        // Started again by the system: what happened meanwhile is in the record.
        val from = System.currentTimeMillis() - if (intent == null) 3_600_000 else 5_000
        watch?.cancel()
        left = false
        watch = lifecycleScope.launch { follow(app, from) }
        return START_STICKY
    }

    private suspend fun follow(first: String, from: Long) {
        val front = Front(this, from)
        val power = getSystemService(PowerManager::class.java)
        var outSince = 0L
        while (true) {
            delay(700)
            if (!power.isInteractive || !Access.canSeeApps(this)) { outSince = 0; continue }
            val app = front.look() ?: first
            val t = SystemClock.elapsedRealtime()
            if (app == first || app in Prefs.now.quietApps) { outSince = 0; if (left) tell(false); continue }
            if (outSince == 0L) outSince = t
            // A short visit elsewhere, such as to a message with a code, should not bring it back at once.
            if (t - outSince < STAY) continue
            if (Access.turnOn(this)) delay(4000) else if (!left) tell(true)
        }
    }

    private fun tell(out: Boolean) {
        left = out
        getSystemService(NotificationManager::class.java).notify(NOTE, note(Prefs.away.orEmpty()))
    }

    private fun note(app: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("quiet", "اللمس مقفول مؤقتًا", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel("back", "تذكير بترجيع اللمس", NotificationManager.IMPORTANCE_HIGH))
        val name = Access.nameOf(this, app)
        val own = Access.canSwitch(this)
        val back = if (own) PendingIntent.getService(this, 1, Intent(this, GuardService::class.java).setAction(BACK), PendingIntent.FLAG_IMMUTABLE)
        else PendingIntent.getActivity(this, 2, Access.page(this), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, if (left) "back" else "quiet")
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(if (left) "خرجت من $name" else "شاوِر قفل اللمس عشان $name")
            .setContentText(if (own && Access.canSeeApps(this)) "هيرجع لوحده لما تخرج منه" else "لما تخلّص، رجّعه من الزرار ده")
            .setContentIntent(if (left) back else PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, "ترجيع اللمس", back).build())
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val NOTE = 2
        private const val BACK = "back"
        private const val STAY = 3000L

        fun start(c: Context) = try { ContextCompat.startForegroundService(c, Intent(c, GuardService::class.java)); true }
        catch (e: IllegalStateException) { Log.w("Shawer", "Could not wait in the background", e); false }
        fun stop(c: Context) { c.stopService(Intent(c, GuardService::class.java)) }
    }
}
