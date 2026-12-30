package app.shawer.core

/** Eye scores from 0 to 1. Left and right are the person's own. */
data class Eyes(
    val shutLeft: Float, val shutRight: Float,
    val up: Float = 0f, val down: Float = 0f, val brow: Float = 0f,
    val facing: Boolean = true,
)

/**
 * Turns a stream of eye scores into moves, and ignores ordinary blinking and closing.
 *
 * One closing lasts from the moment a lid drops until both eyes are open again. Once both eyes were shut in it,
 * it can no longer be a wink, since lids rarely drop or rise at exactly the same time. A wink is one eye held shut.
 * Shutting both eyes counts only when they are fully shut for about a second, and a blink only as two firm ones in a row.
 */
class EyeReader(private val patience: () -> Float = { 1f }) {
    /** Learns how open this person's eyes normally look, since that differs a lot. */
    private class Rest(private val cap: Float) {
        private var value = -1f
        fun lift(v: Float, dt: Long): Float {
            if (value < 0) value = v.coerceAtMost(cap)
            val out = ((v - value) / (1f - value)).coerceIn(0f, 1f)
            if (out < 0.3f) value += (v - value) * (dt / 2500f).coerceAtMost(1f)
            value = value.coerceIn(0f, cap)
            return out
        }
    }

    private enum class State { OPEN, SHUT, RIGHT, LEFT, UP, DOWN, BROW }

    private var restL = Rest(.45f); private var restR = Rest(.45f)
    private var restU = Rest(.45f); private var restD = Rest(.6f)
    private var restB = Rest(.6f)
    private var state = State.OPEN
    private var since = 0L
    private var spent = false
    private var last = -1L
    private var lastBlink = -10_000L
    /** Both eyes were shut during this closing. */
    private var both = false
    var progress = 0f
        private set

    /** True while the lids or brows are doing something. */
    val busy get() = state == State.SHUT || state == State.LEFT || state == State.RIGHT || state == State.BROW

    fun reset() {
        restL = Rest(.45f); restR = Rest(.45f); restU = Rest(.45f); restD = Rest(.6f); restB = Rest(.6f)
        state = State.OPEN; spent = false; both = false; last = -1; lastBlink = -10_000; progress = 0f
    }

    fun read(t: Long, eyes: Eyes?): Move? {
        if (eyes == null || !eyes.facing) {
            if (last >= 0 && t - last > 1500) reset()
            state = State.OPEN; spent = false; both = false; lastBlink = -10_000; progress = 0f
            return null
        }
        val dt = if (last < 0) 0 else (t - last).coerceAtMost(300)
        last = t
        val l = restL.lift(eyes.shutLeft, dt)
        val r = restR.lift(eyes.shutRight, dt)
        val u = restU.lift(eyes.up, dt)
        val d = restD.lift(eyes.down, dt)
        val b = restB.lift(eyes.brow, dt)

        // A wink that has begun may waver a little.
        val gapR = if (state == State.RIGHT) .2f else .3f; val gapL = if (state == State.LEFT) .2f else .3f
        if (l < .25f && r < .25f) both = false
        else if (l > .42f && r > .42f && kotlin.math.abs(l - r) < .2f) both = true
        val now = when {
            r > .45f && r - l > gapR && !both -> State.RIGHT
            l > .45f && l - r > gapL && !both -> State.LEFT
            l > .42f && r > .42f -> State.SHUT
            l > .25f || r > .25f -> State.OPEN
            // Brows also rise when the eyes look up, so the look wins.
            u > .4f -> State.UP
            b > .38f -> State.BROW
            d > .45f -> State.DOWN
            else -> State.OPEN
        }
        if (now != state) {
            val lasted = t - since
            val was = state
            state = now; since = t; progress = 0f
            val wasSpent = spent
            // One gesture per closing: the eyes open again before the next one.
            if (now == State.OPEN) spent = false
            // Lids stay down only for a moment in a natural blink. A meant one is slower.
            if (was == State.SHUT && !wasSpent) {
                if (lasted !in FIRM) lastBlink = -10_000
                else if (t - lastBlink in 1..900) { lastBlink = -10_000; return Move.DOUBLE_BLINK }
                else lastBlink = t
            }
            return null
        }
        if (state == State.OPEN || spent) { progress = 0f; return null }
        // Looking down lowers the lids too, but not all the way.
        if (state == State.SHUT && minOf(l, r) < .55f) { since = t; progress = 0f; return null }
        val (move, hold) = when (state) {
            State.SHUT -> Move.LONG_CLOSE to 1000L
            State.RIGHT -> Move.WINK_RIGHT to 230L
            State.LEFT -> Move.WINK_LEFT to 230L
            State.UP -> Move.LOOK_UP to 320L
            State.BROW -> Move.BROW_UP to 100L
            else -> Move.LOOK_DOWN to 600L
        }
        // However fast the acts are set, these never get as short as a blink.
        val least = when (state) { State.SHUT -> 800L; State.RIGHT, State.LEFT -> 190L; else -> 0L }
        val need = (hold * patience()).toLong().coerceAtLeast(least)
        progress = if (state == State.SHUT && t - since < 400) 0f else ((t - since).toFloat() / need).coerceIn(0f, 1f)
        if (t - since < need) return null
        spent = true
        return move
    }

    private companion object { val FIRM = 150L..600L }
}

/** Tells which eye is which from the outline of the eyes, by MediaPipe face point numbers. */
object EyeOutline {
    /** Corner, corner, then two upper and two lower lid points. These sit on the person's own right and left. */
    val right = intArrayOf(33, 133, 160, 158, 144, 153)
    val left = intArrayOf(362, 263, 385, 387, 380, 373)

    fun openness(eye: IntArray, at: (Int) -> Pt): Float {
        val width = (at(eye[0]) - at(eye[1])).length
        if (width == 0f) return 0f
        return ((at(eye[2]) - at(eye[4])).length + (at(eye[3]) - at(eye[5])).length) / (2 * width)
    }

    /** Gives the higher shut score to the eye whose lids are closer together. */
    fun sided(scoreA: Float, scoreB: Float, openLeft: Float, openRight: Float): Pair<Float, Float> {
        val high = maxOf(scoreA, scoreB); val low = minOf(scoreA, scoreB)
        return if (openLeft < openRight) high to low else low to high
    }
}
