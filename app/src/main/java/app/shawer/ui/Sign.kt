package app.shawer.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.shawer.core.Eyes
import app.shawer.core.Hand
import app.shawer.core.Move
import app.shawer.core.Pt

/** Draws hands and faces the way road signs draw people: one flat color on a board. */
class Sign {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    private fun trace(points: List<Pt>, close: Boolean = false) {
        path.rewind()
        points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        if (close) path.close()
    }

    /** A hand where the camera saw it. */
    fun live(c: Canvas, hand: Hand, box: RectF, aspect: Float, mark: Int, board: Int) {
        val k = box.height()
        draw(c, Hand(hand.joints.map { Pt(box.centerX() + (it.x - aspect / 2) * k, box.top + it.y * k) }), mark, board)
    }

    /** The model hand of a move, scaled to fill the box. */
    fun hand(c: Canvas, move: Move, box: RectF, mark: Int, board: Int) {
        val hand = Hand.of(move)
        val xs = hand.joints.map { it.x }; val ys = hand.joints.map { it.y }
        val pad = hand.palm * .13f
        val k = minOf(box.width() / (xs.max() - xs.min() + pad * 2), box.height() / (ys.max() - ys.min() + pad * 2))
        val mid = Pt((xs.max() + xs.min()) / 2, (ys.max() + ys.min()) / 2)
        draw(c, Hand(hand.joints.map { Pt(box.centerX() + (it.x - mid.x) * k, box.centerY() + (it.y - mid.y) * k) }), mark, board)
    }

    private fun draw(c: Canvas, h: Hand, mark: Int, board: Int) {
        val j = h.joints; val p = h.palm
        fun limb(points: List<Pt>, wide: Float, over: Boolean) {
            trace(points)
            // A gap in the board's color keeps folded fingers readable.
            if (over) { line.color = board; line.strokeWidth = p * (wide + .11f); c.drawPath(path, line) }
            line.color = mark; line.strokeWidth = p * wide; c.drawPath(path, line)
        }
        fill.color = mark; line.color = mark; line.strokeWidth = p * .2f
        trace(listOf(j[0], j[1], j[5], j[9], j[13], j[17]), true)
        c.drawPath(path, fill); c.drawPath(path, line)
        val open = (5..17 step 4).filter { (j[it + 3] - j[it]).length > p * .5f }
        for (k in open) limb(j.subList(k, k + 4), if (k == 17) .19f else .225f, false)
        for (k in 5..17 step 4) if (k !in open) limb(j.subList(k, k + 4), .17f, true)
        val out = (j[4] - j[9]).length > p * .55f
        limb(j.subList(if (out) 1 else 2, 5), .2f, !out)
    }

    /** Both eyes and brows. The person's right eye is on the right, as in a mirror. */
    fun face(c: Canvas, eyes: Eyes, box: RectF, mark: Int) {
        val w = minOf(box.width() * .46f, box.height() * .78f)
        val y = box.centerY() + w * .14f
        val look = eyes.up - eyes.down * .5f
        eye(c, box.centerX() - w * .57f, y, w, eyes.shutLeft, look, eyes.brow, mark, eyes.aside, eyes.frown, 1)
        eye(c, box.centerX() + w * .57f, y, w, eyes.shutRight, look, eyes.brow, mark, eyes.aside, eyes.frown, -1)
    }

    private fun eye(c: Canvas, x: Float, y: Float, w: Float, shut: Float, look: Float, brow: Float, mark: Int, aside: Float, frown: Float, nose: Int) {
        val open = (1 - shut * 1.25f).coerceIn(0f, 1f) * w * .52f
        val sag = (w * .2f - open * .4f).coerceAtLeast(0f)
        line.color = mark; line.strokeWidth = w * .12f; fill.color = mark
        path.rewind()
        path.moveTo(x - w * .44f, y); path.quadTo(x, y - open + sag, x + w * .44f, y)
        path.quadTo(x, y + open + sag, x - w * .44f, y); path.close()
        c.save(); c.clipPath(path)
        c.drawCircle(x + aside * w * .2f, y - look * w * .15f, w * .16f, fill)
        c.restore()
        c.drawPath(path, line)
        val lift = y - w * (.4f + brow * .22f - frown * .04f)
        // A frown pulls the inner ends down. The nose is on the side [nose] says.
        val inner = frown * w * .2f
        path.rewind(); path.moveTo(x - w * .4f, lift + w * .06f + if (nose < 0) inner else -inner * .4f)
        path.quadTo(x, lift - w * .12f * (1 - frown), x + w * .4f, lift + w * .06f + if (nose > 0) inner else -inner * .4f)
        c.drawPath(path, line)
    }

    /** The picture of any move, with an arrow when the hand travels. */
    fun move(c: Canvas, move: Move, box: RectF, mark: Int, board: Int) {
        if (move.eye) { eyes(c, move, box, mark); return }
        val way = when (move) {
            Move.SWEEP_UP -> Pt(0f, -1f); Move.SWEEP_DOWN -> Pt(0f, 1f)
            Move.SWEEP_LEFT -> Pt(-1f, 0f); Move.SWEEP_RIGHT -> Pt(1f, 0f)
            else -> null
        }
        if (way == null) { hand(c, move, box, mark, board); return }
        val s = minOf(box.width(), box.height()); val cx = box.centerX(); val cy = box.centerY()
        val hx = cx - way.x * s * .17f; val hy = cy - way.y * s * .15f; val r = s * .33f
        hand(c, Move.PALM, RectF(hx - r, hy - r, hx + r, hy + r), mark, board)
        arrow(c, cx + way.x * s * .27f, cy + way.y * s * .25f, way, s * .22f, mark)
    }

    /** A face, with a dot for each time, or a bar for a long hold. */
    private fun eyes(c: Canvas, move: Move, box: RectF, mark: Int) {
        if (move.times == 1 && !move.lasting) { face(c, facesOf(move), box, mark); return }
        val s = minOf(box.width(), box.height())
        face(c, facesOf(move), RectF(box.left, box.top, box.right, box.bottom - s * .2f), mark)
        val y = box.bottom - s * .08f
        fill.color = mark
        if (move.lasting) { line.color = mark; line.strokeWidth = s * .11f; c.drawLine(box.centerX() - s * .24f, y, box.centerX() + s * .24f, y, line) }
        else for (i in 0 until move.times) c.drawCircle(box.centerX() + (i - (move.times - 1) / 2f) * s * .25f, y, s * .075f, fill)
    }

    private fun arrow(c: Canvas, x: Float, y: Float, d: Pt, s: Float, mark: Int) {
        val tip = Pt(x + d.x * s, y + d.y * s); val side = Pt(-d.y, d.x)
        line.color = mark; line.strokeWidth = s * .36f
        trace(listOf(tip - d * (s * .7f) + side * (s * .7f), tip, tip - d * (s * .7f) - side * (s * .7f))); c.drawPath(path, line)
    }

    companion object {
        fun facesOf(move: Move) = when (move) {
            Move.WINK_RIGHT, Move.WINK_RIGHT_TWICE, Move.WINK_RIGHT_LONG -> Eyes(0f, 1f)
            Move.WINK_LEFT, Move.WINK_LEFT_TWICE, Move.WINK_LEFT_LONG -> Eyes(1f, 0f)
            Move.LONG_CLOSE, Move.DOUBLE_BLINK, Move.TRIPLE_BLINK -> Eyes(1f, 1f)
            Move.LOOK_UP -> Eyes(0f, 0f, up = 1f)
            Move.LOOK_DOWN -> Eyes(0f, 0f, down = 2f)
            Move.BROW_UP, Move.BROW_TWICE, Move.BROW_THRICE, Move.BROW_HOLD -> Eyes(0f, 0f, brow = 1.2f)
            Move.FROWN -> Eyes(.25f, .25f, frown = 1f)
            Move.LOOK_RIGHT -> Eyes(0f, 0f, aside = 1f)
            Move.LOOK_LEFT -> Eyes(0f, 0f, aside = -1f)
            else -> Eyes(0f, 0f)
        }
        const val BLUE = 0xFF0A4FA3.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val INK = 0xFF12233B.toInt()
        const val YELLOW = 0xFFFFC20E.toInt()
        const val GRAY = 0xFF5B6B7F.toInt()
    }
}
