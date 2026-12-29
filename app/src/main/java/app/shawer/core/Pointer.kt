package app.shawer.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

/** Where the pointer is, as fractions of the screen. Tapped is true on the one frame that presses. */
data class Spot(val x: Float, val y: Float, val closing: Float = 0f, val tapped: Boolean = false)

/** The 1 euro filter: steady when still, quick when moving. */
class Steady(private val rest: Float, private val rush: Float) {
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
        return value
    }

    private fun blend(hz: Float, dt: Float): Float { val r = 2 * PI.toFloat() * hz * dt; return r / (r + 1) }
}

/** Presses when the pointer rests in one place. It has to move away before it can press again. */
class Dwell(private val ms: Long, private val radius: Float) {
    private var x = 0f; private var y = 0f
    private var since = -1L
    private var spent = false

    fun reset() { since = -1; spent = false }

    /** 0 to 1, and 1 only on the frame that presses. */
    fun read(t: Long, nx: Float, ny: Float): Float {
        val away = hypot(nx - x, ny - y)
        if (since < 0 || away > radius) { x = nx; y = ny; since = t; spent = false; return 0f }
        if (spent) return 0f
        val p = (t - since).toFloat() / ms
        if (p >= 1f) { spent = true; return 1f }
        return p
    }
}

/** Remembers where the pointer was, since the act of pressing pushes it off the target. */
private class Past {
    private val spots = ArrayDeque<Triple<Long, Float, Float>>()
    fun clear() = spots.clear()
    fun add(t: Long, x: Float, y: Float) { spots.addLast(Triple(t, x, y)); while (t - spots.first().first > 400) spots.removeFirst() }
    fun ago(t: Long, ms: Long) = spots.lastOrNull { t - it.first >= ms } ?: spots.firstOrNull()
}

/** The index finger moves the pointer. Touching the thumb with it presses. */
class FingerPointer {
    private val fx = Steady(1.4f, 3.5f); private val fy = Steady(1.4f, 3.5f)
    private val dwell = Dwell(800, .035f)
    private val past = Past()
    private var x = .5f; private var y = .5f
    private var frozen = false
    private var armed = true
    private var lastSeen = 0L
    private var otherSince = -1L

    /** While true the hand belongs to the pointer, and its shapes are not commands. */
    var engaged = false
        private set

    fun reset() { engaged = false; frozen = false; armed = true; otherSince = -1; fx.reset(); fy.reset(); dwell.reset(); past.clear() }

    fun read(t: Long, hand: Hand?, aspect: Float, dwelling: Boolean): Spot? {
        if (hand == null || hand.palm < Hand.MIN_PALM) {
            if (engaged && t - lastSeen > 350) reset()
            return if (engaged) Spot(x, y) else null
        }
        lastSeen = t
        val shape = hand.shape()
        val pointing = shape == Move.POINT_UP || shape == Move.POINT_LEFT || shape == Move.POINT_RIGHT
        if (!engaged) { if (!pointing) return null; engaged = true }

        // An open palm or a thumb is a command again. Pinching is not, whatever the other fingers do.
        val other = !pointing && hand.pinch > .55f && shape != null && shape != Move.FIST
        if (!other) otherSince = -1 else if (otherSince < 0) otherSince = t
        if (otherSince >= 0 && t - otherSince > 120) { reset(); return null }

        val pinch = hand.pinch
        if (pinch < CLOSING) {
            if (!frozen) { frozen = true; past.ago(t, 90)?.let { x = it.second; y = it.third } }
        } else if (frozen && pinch > CLOSING * 1.15f) { frozen = false; armed = true; fx.reset(); fy.reset(); past.clear(); dwell.reset() }

        if (!frozen && !other) {
            // The middle of the picture covers the whole screen, so the arm stays relaxed.
            val tip = hand.joints[8]
            x = fx.next(t, ((tip.x / aspect - .24f) / .52f).coerceIn(0f, 1f))
            y = fy.next(t, ((tip.y - .16f) / .44f).coerceIn(0f, 1f))
            past.add(t, x, y)
        }
        if (frozen) {
            val tap = armed && pinch < TOUCH
            if (tap) armed = false
            return Spot(x, y, if (armed) ((CLOSING - pinch) / (CLOSING - TOUCH)).coerceIn(0f, 1f) else if (tap) 1f else 0f, tap)
        }
        val rest = if (dwelling) dwell.read(t, x, y) else 0f
        return Spot(x, y, rest, rest >= 1f)
    }

    private companion object { const val CLOSING = .48f; const val TOUCH = .27f }
}

/** The eyes move the pointer. Raising the brows presses. */
class GazePointer {
    private val fx = Steady(.55f, 1.1f); private val fy = Steady(.55f, 1.1f)
    private val dwell = Dwell(1100, .09f)
    private val past = Past()
    private var last = 0L
    private var x = .5f; private var y = .5f

    fun reset() { fx.reset(); fy.reset(); dwell.reset(); past.clear() }

    /** Shut eyes and raised brows disturb the look, so the pointer waits where it was. */
    fun read(t: Long, look: Pair<Float, Float>?, hold: Boolean, press: Boolean, dwelling: Boolean): Spot? {
        if (look == null) { if (t - last > 500) { reset(); return null }; return Spot(x, y) }
        last = t
        if (press) { past.ago(t, 220)?.let { x = it.second; y = it.third }; return Spot(x, y, 1f, true) }
        if (hold) return Spot(x, y)
        x = fx.next(t, look.first.coerceIn(0f, 1f)); y = fy.next(t, look.second.coerceIn(0f, 1f))
        past.add(t, x, y)
        val rest = if (dwelling) dwell.read(t, x, y) else 0f
        return Spot(x, y, rest, rest >= 1f)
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
