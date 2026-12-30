package app.shawer.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

/** Where the pointer is, as fractions of the screen. Tapped is true on the one frame that presses. */
data class Spot(val x: Float, val y: Float, val closing: Float = 0f, val tapped: Boolean = false)

/** The 1 euro filter: steady when still, quick when moving. With a lead it also looks that many seconds ahead, to hide the camera's delay. */
class Steady(private val rest: Float, private val rush: Float, private val lead: Float = 0f) {
    private var value = Float.NaN
    private var speed = 0f
    private var last = 0L

    fun reset() { value = Float.NaN; speed = 0f }

    fun next(t: Long, raw: Float): Float {
        if (value.isNaN()) { value = raw; last = t; return raw }
        val dt = ((t - last).coerceIn(1, 200)) / 1000f
        last = t
        speed += blend(1f, dt) * ((raw - value) / dt - speed)
        value += blend(rest + rush * abs(speed), dt) * (raw - value)
        // Slow drift is mostly noise, and guessing ahead there would make the pointer shake.
        val sure = ((abs(speed) - .15f) / .35f).coerceIn(0f, 1f)
        return value + speed * lead * sure
    }

    private fun blend(hz: Float, dt: Float): Float { val r = 2 * PI.toFloat() * hz * dt; return r / (r + 1) }
}

/** Remembers where the pointer was, since the act of pressing pushes it off the target. */
private class Past {
    private class At(val t: Long, val x: Float, val y: Float, val pinch: Float)
    private val spots = ArrayDeque<At>()
    fun clear() = spots.clear()
    fun add(t: Long, x: Float, y: Float, pinch: Float) { spots.addLast(At(t, x, y, pinch)); while (t - spots.first().t > 350) spots.removeFirst() }

    /** Where the pointer was just before the fingers began to close. */
    fun aimed(): Pair<Float, Float>? {
        val widest = spots.maxOfOrNull { it.pinch } ?: return null
        return spots.last { it.pinch >= widest * .95f }.let { it.x to it.y }
    }
}

/** How a pinch is judged: how near the tips come, in palms, and whether the other fingers must be out of the way. */
class Grip(val near: Float = .40f, val openOnly: Boolean = false)

/**
 * Decides when thumb and index really touch. The only thing in the app that presses.
 *
 * The fingers have to be seen apart first, so a hand that enters already closed does nothing. Then they
 * have to touch and stay calm. With the other fingers out, that presses at once. With them folded it could also
 * be a fist on its way, where the thumb brushes past the index. So the press waits until the fingers let go
 * again, or stay together for a while, and an index that curls on into the palm calls it off. The numbers come from the recorded hands in PinchRulesTest.
 */
class Pinch(private val grip: () -> Grip = { Grip() }) {
    private var apart = 0
    private var armed = false
    private var since = -1L
    private var calm = 0
    private var lastSeen = -10_000L
    private var from = Pt(0f, 0f)
    private var lastPinch = 0f
    private var lastOut = 0f

    /** True from the moment the fingers come close until they are apart again. */
    var closing = false
        private set
    /** 0 to 1 on the way to a press. */
    var progress = 0f
        private set

    fun reset() { apart = 0; armed = false; since = -1; calm = 0; closing = false; progress = 0f }

    /** True only on the picture that presses. */
    fun read(t: Long, hand: Hand?): Boolean {
        if (hand == null || hand.palm < Hand.MIN_PALM) {
            since = -1; calm = 0
            if (t - lastSeen > GONE) reset()
            return false
        }
        val dt = (t - lastSeen).coerceAtLeast(1)
        val known = dt <= LOST
        if (!known) reset()
        val d = hand.pinch
        // Slower phones see bigger steps between pictures.
        val step = STEP * (dt / 33f).coerceIn(1f, 2.5f)
        val still = known && abs(d - lastPinch) < step && abs(hand.indexOut - lastOut) < step &&
            (hand.center - from).length / hand.palm * 1000f / dt < RUSH
        lastSeen = t; from = hand.center; lastPinch = d; lastOut = hand.indexOut

        val g = grip(); val away = g.near + ROOM; val free = hand.othersOut
        if (d > away) { if (++apart >= 2) armed = true; closing = false }
        else { apart = 0; if (d < away - .06f) closing = true }
        if (hand.indexCurled) armed = false

        val touched = if (since < 0) 0 else t - since
        if (d < g.near && hand.gap < DEEP && (free || !g.openOnly)) { if (since < 0) since = t; calm = if (still) calm + 1 else 0 }
        else if (d > g.near + ROOM / 2) { since = -1; calm = 0 }

        progress = if (armed && closing) ((away - d) / ROOM).coerceIn(0f, 1f) else 0f
        val letGo = !free && touched >= 60 && d > g.near + ROOM / 2 && known && !hand.indexCurled
        if (!armed || !(letGo || since >= 0 && calm >= 2 && touched >= if (free) 30 else HOLD)) return false
        armed = false
        progress = 1f
        return true
    }

    private companion object {
        const val ROOM = .2f
        /** The model guesses depth roughly, so depth only rules out fingers that are clearly apart. */
        const val DEEP = .8f
        const val STEP = .09f
        /** Palms a second. Nobody aims while the hand flies. */
        const val RUSH = 5f
        /** No hand in the pictures for this long, and it may come back already closed. */
        const val GONE = 200L
        /** No pictures at all, because the phone was busy. */
        const val LOST = 450L
        /** Fists are closed well before this. */
        const val HOLD = 500L
    }
}

/** The index finger moves the pointer. Touching the thumb with it presses, and nothing else does. */
class FingerPointer(grip: () -> Grip = { Grip() }) {
    private val fx = Steady(1.1f, 9f, LEAD); private val fy = Steady(1.1f, 9f, LEAD)
    private val pinch = Pinch(grip)
    private val past = Past()
    private var x = .5f; private var y = .5f
    private var frozen = false
    private var lastSeen = 0L
    private var lastClosed = -10_000L
    private var otherSince = -1L

    /** While true the hand belongs to the pointer, and its shapes are not commands. */
    var engaged = false
        private set

    fun reset() { engaged = false; frozen = false; otherSince = -1; lastClosed = -10_000; fx.reset(); fy.reset(); pinch.reset(); past.clear() }

    fun read(t: Long, hand: Hand?, aspect: Float): Spot? {
        if (hand == null || hand.palm < Hand.MIN_PALM) {
            pinch.read(t, null)
            if (engaged && t - lastSeen > 350) reset()
            return if (engaged) Spot(x, y) else null
        }
        lastSeen = t
        val shape = hand.shape()
        val pointing = shape == Move.POINT_UP || shape == Move.POINT_LEFT || shape == Move.POINT_RIGHT
        if (!engaged) { if (!pointing) return null; engaged = true }

        val pressed = pinch.read(t, hand)
        if (pinch.closing) lastClosed = t
        // An open palm or a thumb is a command again. Many people open all fingers after a pinch, so that gets more time.
        val other = !pointing && !pinch.closing && shape != null && shape != Move.FIST
        if (!other) otherSince = -1 else if (otherSince < 0) otherSince = t
        if (otherSince >= 0 && t - otherSince > if (t - lastClosed < 1500) 700 else 150) { reset(); return null }

        // Fingers that let go fast are apart already on the picture that presses.
        if (pinch.closing || pressed) {
            if (!frozen) { frozen = true; past.aimed()?.let { x = it.first; y = it.second } }
            return Spot(x, y, pinch.progress, pressed)
        }
        if (frozen) { frozen = false; fx.reset(); fy.reset(); past.clear() }
        // The middle of the picture covers the whole screen, so the arm stays relaxed.
        val tip = hand.joints[8]
        x = fx.next(t, ((tip.x / aspect - .24f) / .52f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
        y = fy.next(t, ((tip.y - .16f) / .44f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
        past.add(t, x, y, hand.pinch)
        return Spot(x, y)
    }

    private companion object { const val LEAD = .035f }
}

/** The eyes move the pointer. The same pinch presses. */
class GazePointer(grip: () -> Grip = { Grip() }) {
    private val fx = Steady(.55f, 1.1f); private val fy = Steady(.55f, 1.1f)
    private val pinch = Pinch(grip)
    private var last = 0L
    private var x = .5f; private var y = .5f

    fun reset() { fx.reset(); fy.reset(); pinch.reset() }

    /** Shut eyes and raised brows disturb the look, so the pointer waits where it was. It also waits for a pinch to finish. */
    fun read(t: Long, look: Pair<Float, Float>?, hold: Boolean, hand: Hand?): Spot? {
        val pressed = pinch.read(t, hand)
        if (look == null) { if (t - last > 500) { reset(); return null } }
        else {
            last = t
            if (!hold && !pinch.closing && !pressed) { x = fx.next(t, look.first.coerceIn(0f, 1f)); y = fy.next(t, look.second.coerceIn(0f, 1f)) }
        }
        return Spot(x, y, pinch.progress, pressed)
    }
}

/** Learns how one person's eyes and head sit when they look at known points, by ridge regression. */
class GazeModel private constructor(private val mean: DoubleArray, private val scale: DoubleArray, private val wx: DoubleArray, private val wy: DoubleArray) {
    class Sample(val signs: FloatArray, val x: Float, val y: Float)

    fun look(signs: FloatArray): Pair<Float, Float>? {
        if (signs.size != mean.size) return null
        var x = wx.last(); var y = wy.last()
        for (i in signs.indices) { val z = ((signs[i] - mean[i]) / scale[i]).coerceIn(-4.0, 4.0); x += wx[i] * z; y += wy[i] * z }
        return x.toFloat() to y.toFloat()
    }

    fun write() = listOf(mean, scale, wx, wy).joinToString(";") { it.joinToString(",") }

    companion object {
        fun parse(text: String?): GazeModel? = try {
            val p = text!!.split(";").map { r -> r.split(",").map(String::toDouble).toDoubleArray() }
            val n = p[0].size
            if (p.size == 4 && p[1].size == n && p[2].size == n + 1 && p[3].size == n + 1) GazeModel(p[0], p[1], p[2], p[3]) else null
        } catch (_: Exception) { null }

        fun fit(samples: List<Sample>, ridge: Double = .02): GazeModel? {
            if (samples.size < 20) return null
            val n = samples[0].signs.size
            val mean = DoubleArray(n) { i -> samples.sumOf { it.signs[i].toDouble() } / samples.size }
            val scale = DoubleArray(n) { i -> kotlin.math.sqrt(samples.sumOf { val d = it.signs[i] - mean[i]; d * d } / samples.size).coerceAtLeast(1e-4) }
            val a = Array(n + 1) { DoubleArray(n + 3) }
            for (s in samples) {
                val z = DoubleArray(n + 1) { if (it == n) 1.0 else (s.signs[it] - mean[it]) / scale[it] }
                for (r in 0..n) { for (c in 0..n) a[r][c] += z[r] * z[c]; a[r][n + 1] += z[r] * s.x; a[r][n + 2] += z[r] * s.y }
            }
            for (i in 0 until n) a[i][i] += ridge * samples.size
            for (p in 0..n) {
                val best = (p..n).maxBy { abs(a[it][p]) }
                val t = a[p]; a[p] = a[best]; a[best] = t
                if (abs(a[p][p]) < 1e-9) return null
                for (r in 0..n) if (r != p) { val k = a[r][p] / a[p][p]; for (c in p until n + 3) a[r][c] -= k * a[p][c] }
            }
            return GazeModel(mean, scale, DoubleArray(n + 1) { a[it][n + 1] / a[it][it] }, DoubleArray(n + 1) { a[it][n + 2] / a[it][it] })
        }

        /** The usual miss, as a fraction of the screen, on points the model was not shown. */
        fun miss(samples: List<Sample>): Float {
            val points = samples.groupBy { it.x to it.y }
            val misses = points.map { (at, own) ->
                val m = fit(samples.filter { it.x to it.y != at }) ?: return 1f
                val looks = own.mapNotNull { m.look(it.signs) }
                hypot(looks.map { it.first }.average() - at.first, looks.map { it.second }.average() - at.second)
            }
            return misses.average().toFloat()
        }
    }
}
