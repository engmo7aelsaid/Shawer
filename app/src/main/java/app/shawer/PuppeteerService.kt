package app.shawer

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import app.shawer.core.Act
import app.shawer.ui.BubbleView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Carries out the acts on whatever app is open, and shows the small floating shadow. */
class PuppeteerService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val later = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var bubble: BubbleView? = null

    override fun onServiceConnected() {
        instance = this
        Stage.puppeteerReady.value = true
        scope.launch {
            combine(Stage.scene, Prefs.settings) { scene, s -> scene to s }.collect { (scene, s) ->
                if (scene.running && s.bubble) (bubble ?: raise()).show(scene, s.watch) else lower()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        lower()
        scope.cancel()
        later.removeCallbacksAndMessages(null)
        if (instance === this) { instance = null; Stage.puppeteerReady.value = false }
        super.onDestroy()
    }

    fun perform(act: Act) {
        when (act) {
            Act.NONE -> Unit
            Act.NEXT -> drag(.5f, .74f, .5f, .24f, 160)
            Act.PREVIOUS -> drag(.5f, .28f, .5f, .78f, 160)
            // Slow enough that the page stops where the drag ends.
            Act.READ_DOWN -> drag(.5f, .7f, .5f, .35f, 700)
            Act.READ_UP -> drag(.5f, .35f, .5f, .7f, 700)
            Act.SWIPE_LEFT -> drag(.85f, .5f, .15f, .5f, 180)
            Act.SWIPE_RIGHT -> drag(.15f, .5f, .85f, .5f, 180)
            Act.PLAY_PAUSE -> playPause()
            Act.LIKE -> tap(.5f, .5f, 2)
            Act.SEEK_FORWARD -> tap(.85f, .5f, 2)
            Act.SEEK_BACK -> tap(.15f, .5f, 2)
            Act.VOLUME_UP -> volume(AudioManager.ADJUST_RAISE)
            Act.VOLUME_DOWN -> volume(AudioManager.ADJUST_LOWER)
            Act.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            Act.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    private fun volume(way: Int) = audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, way, AudioManager.FLAG_SHOW_UI)

    /** Asks the player politely first. Apps that do not listen to media keys get a tap in the middle. */
    private fun playPause() {
        val before = audio.isMusicActive
        for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
            audio.dispatchMediaKeyEvent(KeyEvent(a, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        later.postDelayed({ if (audio.isMusicActive == before) tap(.5f, .5f, 1) }, 900)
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

    private fun tap(x: Float, y: Float, times: Int) {
        val s = size()
        val path = Path().apply { moveTo(s.x * x, s.y * y) }
        val g = GestureDescription.Builder()
        repeat(times) { g.addStroke(GestureDescription.StrokeDescription(path, it * 140L, 50)) }
        dispatchGesture(g.build(), null, null)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun raise(): BubbleView {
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
        wm.addView(view, spot)
        bubble = view
        return view
    }

    private fun lower() {
        bubble?.let { getSystemService(WindowManager::class.java).removeView(it) }
        bubble = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Put it back inside the screen after a turn.
        if (bubble != null) { lower(); raise().show(Stage.scene.value, Prefs.now.watch) }
    }

    companion object {
        var instance: PuppeteerService? = null
            private set
    }
}
