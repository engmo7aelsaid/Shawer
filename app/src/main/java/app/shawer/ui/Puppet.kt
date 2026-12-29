package app.shawer.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.shawer.core.Eyes
import app.shawer.core.Hand
import app.shawer.core.Move
import app.shawer.core.Pt

/** Draws hands and eyes as shadow theatre puppets: dark leather, pin holes that let the lamp through, and a stick. */
class Puppet {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val limb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    private fun trace(points: List<Pt>, close: Boolean) {
        path.rewind()
        points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        if (close) path.close()
    }

    /** A hand where the camera saw it. */
    fun live(c: Canvas, hand: Hand, box: RectF, aspect: Float, ink: Int, light: Int) {
        val k = box.height()
        draw(c, Hand(hand.joints.map { Pt(box.centerX() + (it.x - aspect / 2) * k, box.top + it.y * k) }), box.bottom, ink, light)
    }

    /** A hand scaled to fill the box, for pictures. */
    fun fitted(c: Canvas, hand: Hand, box: RectF, ink: Int, light: Int, stick: Boolean) {
        val xs = hand.joints.map { it.x }; val ys = hand.joints.map { it.y }
        val pad = hand.palm * .16f
        val w = xs.max() - xs.min() + pad * 2; val h = ys.max() - ys.min() + pad * 2
        val k = minOf(box.width() / w, box.height() / h, box.height() / 1.05f)
        val mid = Pt((xs.max() + xs.min()) / 2, (ys.max() + ys.min()) / 2)
        draw(c, Hand(hand.joints.map { Pt(box.centerX() + (it.x - mid.x) * k, box.centerY() + (it.y - mid.y) * k) }), if (stick) box.bottom * 2 else null, ink, light)
    }

    private fun draw(c: Canvas, h: Hand, stickTo: Float?, ink: Int, light: Int) {
        val j = h.joints
        val p = h.palm
        limb.color = ink; fill.color = ink
        if (stickTo != null) {
            limb.strokeWidth = p * .07f
            val from = h.center
            if (from.y < stickTo) c.drawLine(from.x, from.y, from.x, stickTo, limb)
        }
        limb.strokeWidth = p * .22f
        trace(listOf(j[0], j[1], j[5], j[9], j[13], j[17]), true)
        c.drawPath(path, fill); c.drawPath(path, limb)
        limb.strokeWidth = p * .25f
        trace(listOf(j[1], j[2], j[3], j[4]), false); c.drawPath(path, limb)
        for (k in 5..17 step 4) {
            limb.strokeWidth = p * if (k == 17) .19f else .225f
            trace(j.subList(k, k + 4), false); c.drawPath(path, limb)
        }
        fill.color = light
        for (k in 5..17 step 4) {
            c.drawCircle(j[k].x, j[k].y, p * .05f, fill)
            if ((j[k + 3] - j[k]).length > p * .45f) c.drawCircle(j[k + 1].x, j[k + 1].y, p * .035f, fill)
        }
        c.drawCircle(h.center.x, h.center.y, p * .085f, fill)
        fill.color = ink
        c.drawCircle(h.center.x, h.center.y, p * .04f, fill)
    }

    /** Two eyes drawn with kohl. The lids follow the real ones. The person's right eye is on the right, as in a mirror. */
    fun eyes(c: Canvas, eyes: Eyes, box: RectF, ink: Int, light: Int) {
        val w = minOf(box.width() * .42f, box.height() * .9f)
        val gap = w * .12f
        eye(c, box.centerX() - gap / 2 - w / 2, box.centerY(), w, eyes.shutLeft, eyes.up - eyes.down * .5f, -1f, ink, light)
        eye(c, box.centerX() + gap / 2 + w / 2, box.centerY(), w, eyes.shutRight, eyes.up - eyes.down * .5f, 1f, ink, light)
    }

    private fun eye(c: Canvas, x: Float, y: Float, w: Float, shut: Float, look: Float, out: Float, ink: Int, light: Int) {
        val open = ((1 - shut * 1.25f).coerceIn(0f, 1f)) * w * .42f
        val sag = w * .10f
        limb.color = ink; limb.strokeWidth = w * .085f
        path.rewind()
        path.moveTo(x - w / 2, y); path.quadTo(x, y - open + sag, x + w / 2, y)
        path.quadTo(x, y + open * .7f + sag, x - w / 2, y); path.close()
        fill.color = light; c.drawPath(path, fill)
        c.save(); c.clipPath(path)
        fill.color = ink; c.drawCircle(x, y - look * w * .16f, w * .17f, fill)
        fill.color = light; c.drawCircle(x + w * .05f, y - look * w * .16f - w * .05f, w * .04f, fill)
        c.restore()
        c.drawPath(path, limb)
        // The kohl tail, and a brow.
        c.drawLine(x + out * w / 2, y, x + out * w * .66f, y + w * .10f, limb)
        path.rewind(); path.moveTo(x - w * .48f, y - w * .30f); path.quadTo(x, y - w * .56f, x + w * .48f, y - w * .30f)
        c.drawPath(path, limb)
    }

    companion object {
        /** The eye picture of each eye move. */
        fun eyesOf(move: Move) = when (move) {
            Move.WINK_RIGHT -> Eyes(0f, 1f)
            Move.WINK_LEFT -> Eyes(1f, 0f)
            Move.LONG_CLOSE, Move.DOUBLE_BLINK -> Eyes(1f, 1f)
            Move.LOOK_UP -> Eyes(0f, 0f, up = 1f)
            Move.LOOK_DOWN -> Eyes(.2f, .2f, down = 1.6f)
            else -> Eyes(0f, 0f)
        }
    }
}
