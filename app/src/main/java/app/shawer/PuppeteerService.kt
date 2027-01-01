package app.shawer

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import app.shawer.core.Act
import app.shawer.ui.BubbleView
import app.shawer.ui.PointerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Carries out the acts on whatever app is open, and shows the small floating shadow. */
class PuppeteerService : AccessibilityService() {
    private var scope: CoroutineScope? = null
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var bubble: BubbleView? = null
    private var pointer: PointerView? = null

    override fun onServiceConnected() {
        // The system may connect again without a new service.
        leave()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        instance = this
        Stage.puppeteerReady.value = true
        stepping = false
        Prefs.away = null; Stage.away.value = null
        GuardService.stop(this)
        scope.launch {
            // The system tells us only when one of these apps opens, and nothing about any other.
            Prefs.settings.map { it.quietApps }.distinctUntilChanged().collect { apps ->
                serviceInfo = serviceInfo?.apply {
                    eventTypes = if (apps.isEmpty()) 0 else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    packageNames = apps.ifEmpty { setOf(packageName) }.toTypedArray()
                    notificationTimeout = 0
                }
            }
        }
        scope.launch {
            combine(Stage.scene, Prefs.settings, Stage.rehearsal) { scene, s, ours -> Triple(scene, s, ours) }.collect { (scene, s, ours) ->
                // Our own screen has the big sign.
                if (scene.running && s.bubble && !ours) (bubble ?: raise())?.show(scene, s) else lower()
            }
        }
        scope.launch {
            Stage.spot.collect { spot ->
                if (spot != null) (pointer ?: raisePointer())?.show(spot) else lowerPointer()
            }
        }
    }

    private var stepping = false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val app = event?.packageName?.toString() ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && app in Prefs.now.quietApps) stepAside(app)
    }

    /** Turns this service off for an app that refuses it. The guard waits for that app to be left. */
    fun stepAside(app: String) {
        if (stepping) return
        stepping = true
        Prefs.away = app; Stage.away.value = app
        // This comes first: the system lets us start it only while we are still connected.
        GuardService.start(this)
        disableSelf()
    }

    override fun onInterrupt() = Unit

    /** From here on the system refuses our windows, and it comes before onDestroy. */
    override fun onUnbind(intent: Intent?): Boolean {
        leave()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        leave()
        super.onDestroy()
    }

    private fun leave() {
        scope?.cancel(); scope = null
        lower()
        lowerPointer()
        if (instance === this) { instance = null; Stage.puppeteerReady.value = false }
    }

    /** The system can cut the service off at any moment, and then a window is refused. That must not end the app. */
    private fun add(view: View, params: WindowManager.LayoutParams) = try {
        getSystemService(WindowManager::class.java).addView(view, params); true
    } catch (e: WindowManager.BadTokenException) { Log.w("Shawer", "Not connected, so nothing is drawn", e); false }

    private fun remove(view: View) = try {
        getSystemService(WindowManager::class.java).removeViewImmediate(view)
    } catch (e: IllegalArgumentException) { Log.w("Shawer", "Already gone", e); Unit }

    fun perform(act: Act) {
        when (act) {
            Act.NONE -> Unit
            Act.NEXT -> drag(.5f, .74f, .5f, .24f, 90)
            Act.PREVIOUS -> drag(.5f, .28f, .5f, .78f, 90)
            // Slow enough that the page stops where the drag ends.
            Act.READ_DOWN -> drag(.5f, .7f, .5f, .35f, 450)
            Act.READ_UP -> drag(.5f, .35f, .5f, .7f, 450)
            Act.SWIPE_LEFT -> drag(.85f, .5f, .15f, .5f, 110)
            Act.SWIPE_RIGHT -> drag(.15f, .5f, .85f, .5f, 110)
            Act.PLAY_PAUSE -> playPause()
            Act.VOLUME_UP -> volume(AudioManager.ADJUST_RAISE)
            Act.VOLUME_DOWN -> volume(AudioManager.ADJUST_LOWER)
            Act.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            Act.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    /** Presses the place the pointer is on. This is the only touch the app makes besides dragging, and only a pinch leads here. */
    fun press(x: Float, y: Float) {
        val s = size()
        val path = Path().apply { moveTo(s.x * x.coerceIn(.002f, .998f), s.y * y.coerceIn(.002f, .998f)) }
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 50)).build(), null, null)
    }

    private fun volume(way: Int) = audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, way, AudioManager.FLAG_SHOW_UI)

    /** Works in players that listen to media keys. The others need a pinch on the video. */
    private fun playPause() {
        for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
            audio.dispatchMediaKeyEvent(KeyEvent(a, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
    }

    private fun size(): Point = Point().also {
        @Suppress("DEPRECATION")
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(it)
    }

    private fun drag(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long) {
        val s = size()
        val path = Path().apply { moveTo(s.x * x1, s.y * y1); lineTo(s.x * x2, s.y * y2) }
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build(), null, null)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun raise(): BubbleView? {
        val wm = getSystemService(WindowManager::class.java)
        val view = BubbleView(this)
        val spot = WindowManager.LayoutParams(
            view.wide, view.tall, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.LEFT }
        fun place(x: Int, y: Int) {
            val s = size()
            spot.x = x.coerceIn(0, (s.x - view.wide).coerceAtLeast(0))
            spot.y = y.coerceIn(0, (s.y - view.tall).coerceAtLeast(0))
        }
        place(Prefs.bubbleX, Prefs.bubbleY)
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var fromX = 0; var fromY = 0; var moving = false
        view.setOnClickListener { WatchService.toggle(this) }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; fromX = spot.x; fromY = spot.y; moving = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moving = true
                    if (moving) { place(fromX + dx.toInt(), fromY + dy.toInt()); wm.updateViewLayout(v, spot) }
                }
                MotionEvent.ACTION_UP -> if (moving) { Prefs.bubbleX = spot.x; Prefs.bubbleY = spot.y } else v.performClick()
            }
            true
        }
        if (!add(view, spot)) return null
        bubble = view
        return view
    }

    /** Covers the whole screen but lets every touch through. */
    private fun raisePointer(): PointerView? {
        val view = PointerView(this)
        val all = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            layoutInDisplayCutoutMode = if (android.os.Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (android.os.Build.VERSION.SDK_INT >= 30) { fitInsetsTypes = 0 }
        }
        if (!add(view, all)) return null
        pointer = view
        return view
    }

    private fun lowerPointer() {
        pointer?.let(::remove)
        pointer = null
    }

    private fun lower() {
        bubble?.let(::remove)
        bubble = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Put it back inside the screen after a turn.
        if (bubble != null) { lower(); raise()?.show(Stage.scene.value, Prefs.now) }
    }

    companion object {
        var instance: PuppeteerService? = null
            private set
    }
}
