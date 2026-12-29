package app.shawer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.util.Size
import android.view.Display
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import app.shawer.core.Act
import app.shawer.core.EyeReader
import app.shawer.core.HandReader
import app.shawer.core.Move
import app.shawer.ui.MainActivity
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors

/** Keeps the front camera open while other apps are used, and turns what it sees into cues. */
class WatchService : LifecycleService() {
    private val worker = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var screenOn = true

    // Used on the worker only.
    private val seer by lazy { Seer(this) }
    private val handReader = HandReader { Prefs.now.pace.factor }
    private val eyeReader = EyeReader { Prefs.now.pace.factor }
    private var lastFrame = 0L
    private var lastFound = 0L
    private var cues = 0

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            screenOn = i.action != Intent.ACTION_SCREEN_OFF
            refresh()
        }
    }
    private val turning = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) { analysis?.targetRotation = rotation() }
    }

    private fun rotation() = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).rotation

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        ContextCompat.registerReceiver(this, screen, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        getSystemService(DisplayManager::class.java).registerDisplayListener(turning, null)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            STOP -> { stopSelf(); return START_NOT_STICKY }
            TOGGLE -> {
                if (!Stage.scene.value.running) { stopSelf(); return START_NOT_STICKY }
                Stage.scene.update { it.copy(paused = !it.paused, hand = null, eyes = null, progress = 0f) }
                getSystemService(NotificationManager::class.java).notify(NOTE, note())
                refresh()
                return START_NOT_STICKY
            }
        }
        try {
            val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
            ServiceCompat.startForeground(this, NOTE, note(), type)
        } catch (e: Exception) {
            Log.w(TAG, "The system refused to start the camera service", e)
            Stage.scene.value = Scene(trouble = Trouble.CAMERA)
            stopSelf()
            return START_NOT_STICKY
        }
        Stage.scene.value = Scene(running = true)
        val coming = ProcessCameraProvider.getInstance(this)
        coming.addListener({
            try { provider = coming.get(); refresh() } catch (e: Exception) { fail(Trouble.CAMERA, e) }
        }, mainExecutor)
        return START_NOT_STICKY
    }

    /** Opens the camera when it is needed, and closes it when paused or when the screen is off. */
    private fun refresh() {
        val cameras = provider ?: return
        val wanted = screenOn && Stage.scene.value.running && !Stage.scene.value.paused
        if (!wanted) { cameras.unbindAll(); analysis = null; return }
        if (analysis != null) return
        val sizes = ResolutionSelector.Builder().setResolutionStrategy(
            ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
        val use = ImageAnalysis.Builder()
            .setResolutionSelector(sizes)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setOutputImageRotationEnabled(true)
            .setTargetRotation(rotation())
            .build()
        use.setAnalyzer(worker, ::look)
        try {
            cameras.unbindAll()
            cameras.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, use)
            analysis = use
            Stage.scene.update { it.copy(trouble = null) }
        } catch (e: Exception) { fail(Trouble.CAMERA, e) }
    }

    private fun fail(trouble: Trouble, e: Throwable) {
        Log.e(TAG, "Stopped: $trouble", e)
        mainExecutor.execute { Stage.scene.value = Scene(trouble = trouble); stopSelf() }
    }

    private fun look(proxy: ImageProxy) = proxy.use {
        val t = SystemClock.uptimeMillis()
        // 15 looks a second while something is in view, 6 while nothing is, to spare the battery.
        val gap = if (t - lastFound < 4000) 60 else 160
        if (t - lastFrame < gap || Stage.scene.value.paused) return@use
        lastFrame = t
        try {
            see(if (BuildConfig.DEBUG) staged ?: it.toBitmap() else it.toBitmap(), t)
        } catch (e: Throwable) { fail(Trouble.MODEL, e) }
    }

    private fun see(frame: Bitmap, t: Long) {
        val s = Prefs.now
        val hand = if (s.watch.hand) seer.hand(frame, t) else null
        val eyes = if (s.watch.eye) seer.eyes(frame, t) else null
        if (hand != null || eyes != null) lastFound = t
        val byHand = handReader.read(t, hand)
        // A raised hand often covers an eye, so the hand has the last word.
        val byEye = eyeReader.read(t, eyes.takeIf { hand == null })
        val move = byHand ?: byEye
        val cue = move?.let { Cue(it, s.acts[it] ?: Act.NONE, ++cues) }
        Stage.scene.update {
            if (!it.running || it.paused) it
            else it.copy(aspect = frame.width.toFloat() / frame.height, hand = hand, eyes = eyes, progress = maxOf(handReader.progress, eyeReader.progress), cue = cue ?: it.cue)
        }
        if (cue != null) mainExecutor.execute { play(cue) }
    }

    private fun play(cue: Cue) {
        if (BuildConfig.DEBUG) Log.i(TAG, "cue ${cue.move} -> ${cue.act} rehearsal=${Stage.rehearsal}")
        val s = Stage.scene.value
        if (!s.running || s.paused || cue.act == Act.NONE && !Stage.rehearsal) return
        if (Prefs.now.buzz) {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)?.vibrate(
                VibrationEffect.createOneShot(if (cue.move == Move.LONG_CLOSE) 90 else 35, VibrationEffect.DEFAULT_AMPLITUDE))
        }
        if (!Stage.rehearsal) PuppeteerService.instance?.perform(cue.act)
    }

    private fun note(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("watch", "التحكّم شغّال", NotificationManager.IMPORTANCE_LOW))
        fun tell(action: String) = PendingIntent.getService(
            this, action.hashCode(), Intent(this, WatchService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        val paused = Stage.scene.value.paused
        return Notification.Builder(this, "watch")
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(if (paused) "شاوِر في استراحة" else "شاوِر متابع حركتك")
            .setContentText(if (paused) "الكاميرا مقفولة" else "الصورة بتتحلّل على التليفون ومش بتتحفظ")
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, if (paused) "تكملة" else "استراحة", tell(TOGGLE)).build())
            .addAction(Notification.Action.Builder(null, "إيقاف", tell(STOP)).build())
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        provider?.unbindAll()
        unregisterReceiver(screen)
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(turning)
        worker.execute { seer.close() }
        worker.shutdown()
        Stage.scene.update { Scene(trouble = it.trouble) }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "Shawer"
        private const val NOTE = 1
        private const val STOP = "stop"
        private const val TOGGLE = "toggle"

        /** Debug builds can be shown a picture instead of the camera. */
        @Volatile var staged: Bitmap? = null

        fun start(c: Context) = ContextCompat.startForegroundService(c, Intent(c, WatchService::class.java))
        fun stop(c: Context) { c.stopService(Intent(c, WatchService::class.java)) }
        fun toggle(c: Context) { c.startService(Intent(c, WatchService::class.java).setAction(TOGGLE)) }
    }
}
