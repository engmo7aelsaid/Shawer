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
import app.shawer.Settings
import app.shawer.core.Act
import app.shawer.core.Move

/** The floating sign: shows what the camera understood. Tap for a break, drag to move. */
class BubbleView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    val wide = (72 * dp).toInt()
    val tall = (84 * dp).toInt()

    private val sign = Sign()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = resources.getFont(R.font.alexandria); textAlign = Paint.Align.CENTER; textSize = 10.5f * dp
        fontVariationSettings = "'wght' 700"
    }
    private val board = RectF(2 * dp, 2 * dp, wide - 2 * dp, tall - 2 * dp)
    private val outer = Path().apply { addRoundRect(board, 13 * dp, 13 * dp, Path.Direction.CW) }
    private val rim = Path().apply { addRoundRect(RectF(board).apply { inset(4 * dp, 4 * dp) }, 9 * dp, 9 * dp, Path.Direction.CW) }
    private val measure = PathMeasure(rim, false)
    private val part = Path()

    private var scene = Scene()
    private var settings = Settings()
    private var cue: Cue? = null
    private val calm = Runnable { cue = null; invalidate() }

    fun show(next: Scene, s: Settings) {
        if (next.cue != null && next.cue.number != scene.cue?.number && next.cue.act != Act.NONE) {
            cue = next.cue
            removeCallbacks(calm); postDelayed(calm, 600)
        }
        if (next.paused != scene.paused || contentDescription == null)
            contentDescription = if (next.paused) "شاوِر في استراحة، تكملة المتابعة" else "شاوِر شغّال، أخد استراحة"
        scene = next; settings = s
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(wide, tall)

    override fun onDraw(c: Canvas) {
        val hit = cue
        val hand = scene.hand; val eyes = scene.eyes
        val back = when { scene.paused -> Sign.GRAY; hit != null -> Sign.YELLOW; else -> Sign.BLUE }
        val mark = if (hit != null && !scene.paused) Sign.INK else Sign.WHITE
        val awake = hand != null || eyes != null || hit != null || scene.paused
        c.saveLayerAlpha(null, if (awake) 255 else 165)
        paint.style = Paint.Style.FILL; paint.color = back
        c.drawPath(outer, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * dp; paint.color = mark
        c.drawPath(rim, paint)
        c.save(); c.clipPath(rim)
        val room = RectF(board).apply { inset(11 * dp, 11 * dp); if (hit != null) bottom -= 14 * dp }
        when {
            scene.paused -> {
                paint.style = Paint.Style.FILL
                for (x in listOf(-10f, 4f)) c.drawRect(board.centerX() + x * dp, board.centerY() - 13 * dp, board.centerX() + (x + 6) * dp, board.centerY() + 13 * dp, paint)
            }
            hit != null -> { sign.move(c, hit.move, room, mark, back); text.color = mark; c.drawText(hit.act.short, board.centerX(), board.bottom - 11 * dp, text) }
            hand != null -> sign.live(c, hand, board, scene.aspect, mark, back)
            eyes != null -> sign.face(c, eyes, room, mark)
            settings.hand -> sign.hand(c, Move.PALM, room, mark, back)
            else -> sign.face(c, Sign.facesOf(Move.LOOK_UP), room, mark)
        }
        c.restore()
        if (scene.progress > 0 && hit == null && !scene.paused) {
            part.rewind(); measure.getSegment(0f, measure.length * scene.progress, part, true)
            paint.style = Paint.Style.STROKE; paint.color = Sign.YELLOW; paint.strokeWidth = 4 * dp
            c.drawPath(part, paint)
        }
        c.restore()
    }
}
