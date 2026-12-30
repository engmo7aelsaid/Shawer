package app.shawer.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import app.shawer.core.Spot
import kotlin.math.abs
import kotlin.math.exp

/** The pointer: a ring that closes in as a press comes near, and flashes when it lands. */
class PointerView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private var goal: Spot? = null
    private var x = 0f; private var y = 0f; private var close = 0f
    private var fresh = true
    private var drawn = 0L
    private var tapAt = 0L; private var tapX = 0f; private var tapY = 0f

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun show(spot: Spot) {
        goal = spot
        if (spot.tapped) { tapAt = SystemClock.uptimeMillis(); tapX = spot.x; tapY = spot.y }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val g = goal ?: return
        // Pictures come 30 times a second. Gliding between them hides the steps, by the clock so that fast screens do not differ.
        val now = SystemClock.uptimeMillis()
        val k = 1 - exp(-(now - drawn).coerceIn(4, 50) / 13f)
        drawn = now
        val gx = g.x * width; val gy = g.y * height
        if (fresh) { x = gx; y = gy; fresh = false }
        x += (gx - x) * k; y += (gy - y) * k; close += (g.closing - close) * k

        val since = SystemClock.uptimeMillis() - tapAt
        if (since < 280) {
            val f = since / 280f
            ring(c, tapX * width, tapY * height, (16 + 30 * f) * dp, 5 * dp, Sign.YELLOW, (255 * (1 - f)).toInt())
        }
        val r = (21 - 11 * close) * dp
        ring(c, x, y, r, 8 * dp, Sign.WHITE, 255)
        ring(c, x, y, r, 4.5f * dp, if (close > .05f) Sign.YELLOW else Sign.BLUE, 255)
        paint.style = Paint.Style.FILL
        paint.color = Sign.WHITE; c.drawCircle(x, y, 5 * dp, paint)
        paint.color = Sign.INK; c.drawCircle(x, y, 3 * dp, paint)
        paint.style = Paint.Style.STROKE
        if (abs(gx - x) + abs(gy - y) > 1 || abs(g.closing - close) > .02f || since < 280) postInvalidateOnAnimation()
    }

    private fun ring(c: Canvas, x: Float, y: Float, r: Float, w: Float, color: Int, alpha: Int) {
        paint.color = color; paint.alpha = alpha; paint.strokeWidth = w
        c.drawCircle(x, y, r, paint)
    }
}
