package app.shawer.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.view.View
import app.shawer.Cue
import app.shawer.R
import app.shawer.Scene
import app.shawer.core.Act
import app.shawer.core.Watch

/** The floating shadow: a tiny lit cloth that shows what the camera understood. Tap for a break, drag to move. */
class BubbleView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    val wide = (72 * dp).toInt()
    val tall = (92 * dp).toInt()

    private val puppet = Puppet()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = resources.getFont(R.font.lalezar); textAlign = Paint.Align.CENTER; textSize = 15 * dp
    }
    private val cloth = RectF(3 * dp, 3 * dp, wide - 3 * dp, tall - 3 * dp)
    private val rim = Path().apply { addRoundRect(cloth, 14 * dp, 14 * dp, Path.Direction.CW) }
    private val measure = PathMeasure(rim, false)
    private val part = Path()

    private var scene = Scene()
    private var watch = Watch.HAND
    private var cue: Cue? = null
    private val calm = Runnable { cue = null; invalidate() }

    fun show(next: Scene, w: Watch) {
        if (next.cue != null && next.cue.number != scene.cue?.number && next.cue.act != Act.NONE) {
            cue = next.cue
            removeCallbacks(calm); postDelayed(calm, 700)
        }
        if (next.paused != scene.paused || contentDescription == null)
            contentDescription = if (next.paused) "شاوِر في استراحة، تكملة المتابعة" else "شاوِر شغّال، أخد استراحة"
        scene = next; watch = w
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(wide, tall)

    override fun onDraw(c: Canvas) {
        val hit = cue
        val seen = scene.hand != null || scene.eyes != null
        val back = when { scene.paused -> INK; hit != null -> MADDER; else -> CLOTH }
        val front = if (scene.paused || hit != null) LAMP else INK
        paint.style = Paint.Style.FILL; paint.color = back
        paint.alpha = if (seen || hit != null) 245 else 190
        c.drawPath(rim, paint)

        c.save(); c.clipPath(rim)
        val box = RectF(cloth.left + 6 * dp, cloth.top + 6 * dp, cloth.right - 6 * dp, cloth.bottom - if (hit != null) 24 * dp else 6 * dp)
        val hand = scene.hand; val eyes = scene.eyes
        when {
            scene.paused -> {
                paint.color = LAMP
                val y = cloth.centerY(); val x = cloth.centerX()
                c.drawRoundRect(x - 11 * dp, y - 13 * dp, x - 4 * dp, y + 13 * dp, 2 * dp, 2 * dp, paint)
                c.drawRoundRect(x + 4 * dp, y - 13 * dp, x + 11 * dp, y + 13 * dp, 2 * dp, 2 * dp, paint)
            }
            hit != null && hit.move.eye -> puppet.eyes(c, Puppet.eyesOf(hit.move), box, front, back)
            hit != null -> puppet.fitted(c, app.shawer.core.Hand.of(hit.move), box, front, back, false)
            hand != null -> puppet.live(c, hand, cloth, scene.aspect, front, back)
            eyes != null -> puppet.eyes(c, eyes, box, front, back)
            else -> {
                c.saveLayerAlpha(cloth, 90)
                if (watch == Watch.EYE) puppet.eyes(c, Puppet.eyesOf(app.shawer.core.Move.LOOK_UP), box, front, back)
                else puppet.fitted(c, app.shawer.core.Hand.of(app.shawer.core.Move.PALM), box, front, back, false)
                c.restore()
            }
        }
        if (hit != null) { text.color = LAMP; c.drawText(hit.act.short, cloth.centerX(), cloth.bottom - 8 * dp, text) }
        c.restore()

        paint.style = Paint.Style.STROKE; paint.strokeWidth = 3 * dp; paint.color = INK
        c.drawPath(rim, paint)
        if (scene.progress > 0 && hit == null && !scene.paused) {
            part.rewind()
            measure.getSegment(0f, measure.length * scene.progress, part, true)
            paint.color = MADDER; paint.strokeWidth = 4 * dp
            c.drawPath(part, paint)
        }
    }

    private companion object {
        const val CLOTH = 0xFFFFB52E.toInt()
        const val INK = 0xFF2B0F3A.toInt()
        const val MADDER = 0xFFC9243F.toInt()
        const val LAMP = 0xFFFFEDC2.toInt()
    }
}
