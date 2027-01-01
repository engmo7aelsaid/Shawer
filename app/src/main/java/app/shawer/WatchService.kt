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
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Display
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.shawer.core.Act
import app.shawer.core.EyeReader
import app.shawer.core.FingerPointer
import app.shawer.core.GazePointer
import app.shawer.core.HandReader
import app.shawer.core.Move
import app.shawer.ui.MainActivity
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Keeps the front camera open while other apps are used, and turns what it sees into cues. */
class WatchService : LifecycleService() {
    private val worker = Executors.newSingleThreadExecutor()
    private val faceWorker = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var screenOn = true

    // Used on the worker only.
    private val seer by lazy { Seer(this) }
    private val finger = FingerPointer { Prefs.now.touch.grip }
    private val gaze = GazePointer { Prefs.now.touch.grip }
    private val handReader = HandReader { Prefs.now.pace.factor }
    private var used = emptySet<Move>()
    private val eyeReader = EyeReader({ used }) { Prefs.now.pace.factor }
    private var lastFrame = 0L
    private var lastFound = 0L
    private var lastHand = -10_000L
    private var cues = 0
    private var looks = 0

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
        // No camera either while the touch is off for another app.
        lifecycleScope.launch {
            Stage.away.collect { app ->
                if (app != null) Stage.scene.update { it.copy(hand = null, eyes = null, progress = 0f) }
                refresh()
            }
        }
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
        // Loading the models takes the longest, so it starts before the camera does.
        val s = Prefs.now
        if (s.hand) worker.execute { try { seer.readyHands() } catch (e: Throwable) { fail(Trouble.MODEL, e) } }
        if (s.face) faceWorker.execute { try { seer.readyFaces() } catch (e: Throwable) { fail(Trouble.MODEL, e) } }
        val coming = ProcessCameraProvider.getInstance(this)
        coming.addListener({
            try { provider = coming.get(); refresh() } catch (e: Exception) { fail(Trouble.CAMERA, e) }
        }, mainExecutor)
        return START_NOT_STICKY
    }

    /** The steadiest 30 pictures a second the front camera offers. In the dark it would otherwise slow down and lag. */
    private fun quickest(): Range<Int>? = try {
        val cameras = getSystemService(CameraManager::class.java)
        cameras.cameraIdList.map(cameras::getCameraCharacteristics)
            .firstOrNull { it[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_FRONT }
            ?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.filter { it.upper == 30 }?.maxByOrNull { it.lower }
    } catch (e: Exception) { Log.w(TAG, "No frame rates", e); null }

    /** Opens the camera when it is needed, and closes it when paused or when the screen is off. */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun refresh() {
        val cameras = provider ?: return
        val wanted = screenOn && Stage.scene.value.running && !Stage.scene.value.paused && Stage.away.value == null
        if (!wanted) { cameras.unbindAll(); analysis = null; Stage.spot.value = null; return }
        if (analysis != null) return
        val sizes = ResolutionSelector.Builder().setResolutionStrategy(
            ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
        val plan = ImageAnalysis.Builder()
            .setResolutionSelector(sizes)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setOutputImageRotationEnabled(true)
            .setTargetRotation(rotation())
        quickest()?.let { Camera2Interop.Extender(plan).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
        val use = plan.build()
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
        // The moment the picture was taken, not the moment it got here: speeds come out right even when the phone is busy.
        val t = maxOf(proxy.imageInfo.timestamp / 1_000_000, lastFrame + 1)
        // Every picture counts while something is in view. With nothing there, 10 looks a second spare the battery.
        val gap = if (t - lastFound < 4000) 1 else 100
        if (t - lastFrame < gap || Stage.scene.value.paused || Stage.away.value != null) return@use
        lastFrame = t
        try {
            see(if (BuildConfig.DEBUG) staged ?: it.toBitmap() else it.toBitmap(), t)
        } catch (e: Throwable) { fail(Trouble.MODEL, e) }
    }

    private fun see(frame: Bitmap, t: Long) {
        val began = SystemClock.uptimeMillis()
        val s = Prefs.now
        val learning = Stage.gazeListener
        val byFinger = s.pointer && s.aim == Aim.FINGER && learning == null
        // Calibration is done upright, so it holds only while the phone is upright.
        val model = s.gaze.takeIf { s.pointer && s.aim == Aim.EYE && learning == null && frame.height > frame.width }
        val wantFace = s.face || model != null || learning != null
        // While a hand is in view the face has no say, unless the eyes move the pointer. Skipping it frees the phone for the hand.
        val needFace = wantFace && (model != null || learning != null || t - lastHand > 300)
        val facing = if (needFace) faceWorker.submit(Callable { seer.face(frame, t) }) else null
        val hand = if (s.hand || byFinger || model != null) seer.hand(frame, t) else null
        val face = facing?.get()
        if (hand != null || face != null) lastFound = t
        if (hand != null) lastHand = t
        val aspect = frame.width.toFloat() / frame.height

        if (learning != null) {
            face?.takeIf { it.eyes.facing && maxOf(it.eyes.shutLeft, it.eyes.shutRight) < .6f }?.let { learning(it.signs) }
            Stage.scene.update { if (it.running) it.copy(aspect = aspect, hand = null, eyes = face?.eyes, progress = 0f) else it }
            return
        }

        var spot = if (byFinger) finger.read(t, hand, aspect) else { finger.reset(); null }
        val byHand = handReader.read(t, hand.takeIf { s.hand && !finger.engaged && model == null })
        // Looking around moves the pointer in eye mode, and the brows follow the eyes, so there only the lids count.
        used = s.acts.filter { (m, a) -> m.eye && a != Act.NONE && (model == null || m.byLids) }.keys
        // A raised hand often covers an eye, so the hand has the last word.
        var byEye = eyeReader.read(t, face?.eyes.takeIf { hand == null || model != null })
        if (model != null) {
            val steady = face?.eyes?.facing == true
            spot = gaze.read(t, if (steady) model.look(face.signs) else null, eyeReader.busy, hand)
            if (byEye?.byLids == false) byEye = null
        } else gaze.reset()
        if (!s.face) byEye = null

        val move = byHand ?: byEye
        val cue = move?.let { Cue(it, s.acts[it] ?: Act.NONE, ++cues) }
        Stage.scene.update {
            if (!it.running || it.paused) it
            else it.copy(aspect = aspect, hand = hand, eyes = face?.eyes, cue = cue ?: it.cue,
                progress = maxOf(handReader.progress, if (s.face) eyeReader.progress else 0f))
        }
        val at = spot
        mainExecutor.execute {
            val going = Stage.scene.value.run { running && !paused }
            Stage.spot.value = at.takeIf { going }
            if (going && at?.tapped == true) { if (BuildConfig.DEBUG) Log.i(TAG, "press ${at.x} ${at.y}"); buzz(35); PuppeteerService.instance?.press(at.x, at.y) }
            if (cue != null) play(cue)
        }
        if (BuildConfig.DEBUG && ++looks % 30 == 0) Log.d(TAG, "look took ${SystemClock.uptimeMillis() - began} ms, pinch ${hand?.pinch} gap ${hand?.gap} out ${hand?.indexOut}")
    }

    private fun buzz(ms: Long) {
        if (!Prefs.now.buzz) return
        @Suppress("DEPRECATION")
        getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun play(cue: Cue) {
        if (BuildConfig.DEBUG) Log.i(TAG, "cue ${cue.move} -> ${cue.act} rehearsal=${Stage.rehearsal.value}")
        val s = Stage.scene.value
        if (!s.running || s.paused || cue.act == Act.NONE && !Stage.rehearsal.value) return
        buzz(if (cue.move == Move.LONG_CLOSE) 90 else 35)
        if (!Stage.rehearsal.value) PuppeteerService.instance?.perform(cue.act)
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
        worker.execute { faceWorker.shutdown(); faceWorker.awaitTermination(2, TimeUnit.SECONDS); seer.close() }
        worker.shutdown()
        Stage.spot.value = null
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
