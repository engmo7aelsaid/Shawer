package app.shawer.core

/** Eye scores from 0 to 1. Left and right are the person's own. */
data class Eyes(
    val shutLeft: Float, val shutRight: Float,
    val up: Float = 0f, val down: Float = 0f, val brow: Float = 0f,
    val facing: Boolean = true,
    val frown: Float = 0f,
    /** From -1, looking to the person's left, to 1, to their right. */
    val aside: Float = 0f,
    /** The head itself is not turned. Otherwise eyes that stay on the phone would seem to look aside. */
    val straight: Boolean = true,
)

/**
 * Turns a stream of eye scores into moves, and ignores ordinary blinking and closing.
 *
 * One closing lasts from the moment a lid drops until both eyes are open again. Once both eyes were shut in it,
 * it can no longer be a wink, since lids rarely drop or rise at exactly the same time. A wink is one eye held shut.
 * Shutting both eyes counts only when they are fully shut for about a second, and a blink only as firm ones in a row.
 *
 * Counted and held moves are looked for only when [used] has them. A plain wink or raise then waits until it is clear
 * that nothing more follows, and otherwise it acts at once.
 */
class EyeReader(private val used: () -> Set<Move> = { emptySet() }, private val patience: () -> Float = { 1f }) {
    /** Learns how open this person's eyes normally look, since that differs a lot. */
    private class Rest(private val cap: Float, private val slowly: Boolean = false) {
        private var value = -1f
        fun lift(v: Float, dt: Long): Float {
            if (value < 0) value = v.coerceAtMost(cap)
            val out = ((v - value) / (1f - value)).coerceIn(0f, 1f)
            if (out < 0.3f) value += (v - value) * (dt / 2500f).coerceAtMost(1f)
            // What goes on for many seconds is how the face is, not something it does.
            else if (slowly) value += (v - value) * (dt / 6000f).coerceAtMost(1f)
            value = value.coerceIn(0f, cap)
            return out
        }
    }

    /** Counts raises of the brows. A blink in the middle of a raise does not split it. */
    private class Brows {
        var on = false; private set
        /** From 0 to 1 while a held raise is on its way. */
        var progress = 0f; private set
        private var since = 0L; private var ended = 0L
        private var peak = 0f; private var valley = 0f
        private var count = 0
        private var spoiled = false; private var told = false

        /** [blocked] keeps a raise from starting, [spoils] takes one that has started out of the count. */
        fun read(t: Long, b: Float, blocked: Boolean, spoils: Boolean, used: Set<Move>, pace: Float): Move? {
            val many = Move.BROW_TWICE in used || Move.BROW_THRICE in used
            val hold = Move.BROW_HOLD in used
            progress = 0f
            if (!on) {
                valley = minOf(valley, b)
                if (b > .38f && b > valley + .18f && !blocked) { on = true; since = t; peak = b; spoiled = false; told = false }
            } else {
                peak = maxOf(peak, b)
                if (spoils && !told) spoiled = true
                if (b < peak * .6f) {
                    on = false; valley = b
                    val lasted = t - since
                    val first = count == 0
                    when {
                        told || spoiled -> count = 0
                        lasted < SHORTEST -> Unit
                        // Too slow to be one of several, or none are wanted.
                        lasted > SLOW || !many -> { count = 0; if (first && lasted >= 100) return Move.BROW_UP }
                        else -> { count++; ended = t }
                    }
                }
            }
            if (on && !spoiled && !told) {
                val held = t - since
                val need = HELD * maxOf(1f, pace)
                val move = when (count) {
                    0 -> when {
                        !many && !hold -> Move.BROW_UP.takeIf { held >= 100 * pace }
                        hold -> { progress = if (held < 300) 0f else (held / need).coerceAtMost(1f); Move.BROW_HOLD.takeIf { held >= need } }
                        else -> Move.BROW_UP.takeIf { held > SLOW }
                    }
                    1 -> Move.BROW_TWICE.takeIf { it in used && Move.BROW_THRICE !in used && held >= SHORTEST }
                    else -> Move.BROW_THRICE.takeIf { held >= SHORTEST }
                }
                if (move != null) told = true
                return move
            }
            if (!on && count > 0 && t - ended > GAP) {
                val n = count
                count = 0
                return if (n == 1) Move.BROW_UP else Move.BROW_TWICE.takeIf { it in used }
            }
            return null
        }

        private companion object { const val SHORTEST = 60L; const val SLOW = 600L; const val GAP = 500L; const val HELD = 900f }
    }

    private enum class State { OPEN, SHUT, RIGHT, LEFT, UP, DOWN, BROW, FROWN, ASIDE_RIGHT, ASIDE_LEFT }

    private var restL = Rest(.45f); private var restR = Rest(.45f)
    private var restU = Rest(.45f); private var restD = Rest(.6f)
    private var restB = Rest(.6f); private var restF = Rest(.9f, slowly = true)
    private var restAR = Rest(.45f); private var restAL = Rest(.45f)
    private var brows = Brows()
    private var state = State.OPEN
    private var since = 0L
    private var spent = false
    private var last = -1L
    /** When the last firm blink ended, and how many there were in a row. */
    private var lastBlink = 0L
    private var blinks = 0
    /** Both eyes were shut during this closing. */
    private var both = false
    /** A wink that was held long enough, in this closing, and one from the closing before that waits for a second. */
    private var ready: Move? = null
    private var waiting: Move? = null
    private var waitingSince = 0L
    var progress = 0f
        private set

    /** True while the lids or brows are doing something. */
    val busy get() = state == State.SHUT || state == State.LEFT || state == State.RIGHT || state == State.BROW || brows.on

    private fun forget() {
        state = State.OPEN; spent = false; both = false; blinks = 0; ready = null; waiting = null; brows = Brows(); progress = 0f
    }

    fun reset() {
        restL = Rest(.45f); restR = Rest(.45f); restU = Rest(.45f); restD = Rest(.6f); restB = Rest(.6f); restF = Rest(.9f, slowly = true)
        restAR = Rest(.45f); restAL = Rest(.45f)
        forget(); last = -1
    }

    fun read(t: Long, eyes: Eyes?): Move? {
        if (eyes == null || !eyes.facing) {
            if (last >= 0 && t - last > 1500) reset()
            forget()
            return null
        }
        val dt = if (last < 0) 0 else (t - last).coerceAtMost(300)
        last = t
        val used = used()
        val l = restL.lift(eyes.shutLeft, dt)
        val r = restR.lift(eyes.shutRight, dt)
        val u = restU.lift(eyes.up, dt)
        val d = restD.lift(eyes.down, dt)
        val b = restB.lift(eyes.brow, dt)
        // Some calm faces already read as a deep frown. Raised brows and shut lids change that for a moment, so nothing is learned then.
        val calm = b < .2f && l < .25f && r < .25f
        val f = restF.lift(eyes.frown, if (calm) dt else 0)
        val toRight = restAR.lift(eyes.aside.coerceAtLeast(0f), dt)
        val toLeft = restAL.lift((-eyes.aside).coerceAtLeast(0f), dt)

        var done: Move? = null
        // A wink that has begun may waver a little.
        val gapR = if (state == State.RIGHT) .2f else .3f; val gapL = if (state == State.LEFT) .2f else .3f
        if (l < .25f && r < .25f) {
            // The closing is over, so a wink that was held for a while is now known to be no longer one.
            ready?.takeIf { !both }?.let { if (it.twice in used) { done = waiting; waiting = it; waitingSince = t } else done = it }
            ready = null; both = false
        } else if (l > .42f && r > .42f && kotlin.math.abs(l - r) < .2f) both = true
        val now = when {
            r > .45f && r - l > gapR && !both -> State.RIGHT
            l > .45f && l - r > gapL && !both -> State.LEFT
            l > .42f && r > .42f -> State.SHUT
            l > .25f || r > .25f -> State.OPEN
            // Brows also rise when the eyes look up, so the look wins.
            u > .4f -> State.UP
            b > .38f -> State.BROW
            f > .45f && Move.FROWN in used -> State.FROWN
            toRight > .5f && eyes.straight && Move.LOOK_RIGHT in used -> State.ASIDE_RIGHT
            toLeft > .5f && eyes.straight && Move.LOOK_LEFT in used -> State.ASIDE_LEFT
            d > .45f -> State.DOWN
            else -> State.OPEN
        }
        val winking = now == State.RIGHT || now == State.LEFT
        val raised = brows.read(t, b, blocked = maxOf(l, r) > .42f || now == State.UP || spent, spoils = winking || now == State.UP, used, patience())
        progress = brows.progress

        if (now != state) {
            val lasted = t - since
            val was = state
            state = now; since = t
            val wasSpent = spent
            // One gesture per closing: the eyes open again before the next one.
            if (now == State.OPEN) spent = false
            // Lids stay down only for a moment in a natural blink. A meant one is slower.
            if (was == State.SHUT && !wasSpent) blinked(t, lasted, used)?.let { done = it }
        } else if (state != State.OPEN && state != State.BROW && !spent) held(t, minOf(l, r), used)?.let { done = it }

        if (raised != null) { spent = spent || now == State.BROW; done = done ?: raised }
        if (done != null) return done
        // What was waiting for more, and got none.
        if (blinks == 2 && t - lastBlink > ROW) { blinks = 0; return Move.DOUBLE_BLINK }
        val alone = waiting ?: return null
        if (t - waitingSince <= AGAIN || (if (alone == Move.WINK_RIGHT) State.RIGHT else State.LEFT) == state) return null
        waiting = null
        return alone
    }

    private fun blinked(t: Long, lasted: Long, used: Set<Move>): Move? {
        val three = Move.TRIPLE_BLINK in used
        if (lasted !in FIRM) {
            val before = blinks
            blinks = 0
            return Move.DOUBLE_BLINK.takeIf { before == 2 && it in used }
        }
        blinks = if (blinks > 0 && t - lastBlink <= ROW) blinks + 1 else 1
        lastBlink = t
        if (blinks == 2 && !three) { blinks = 0; return Move.DOUBLE_BLINK }
        // With only the triple wanted, two are not a command.
        if (blinks >= 3) { blinks = 0; return Move.TRIPLE_BLINK }
        return null
    }

    /** What a state turns into once it lasts. */
    private fun held(t: Long, lids: Float, used: Set<Move>): Move? {
        // Looking down lowers the lids too, but not all the way.
        if (state == State.SHUT && lids < .55f) { since = t; return null }
        val lasted = t - since
        if (state == State.RIGHT || state == State.LEFT) return winked(lasted, used)
        val (move, hold) = when (state) {
            State.SHUT -> Move.LONG_CLOSE to 1000L
            State.UP -> Move.LOOK_UP to 320L
            State.FROWN -> Move.FROWN to 600L
            State.ASIDE_RIGHT -> Move.LOOK_RIGHT to 600L
            State.ASIDE_LEFT -> Move.LOOK_LEFT to 600L
            else -> Move.LOOK_DOWN to 600L
        }
        // However fast the acts are set, these never get as short as what eyes do by themselves.
        val least = when (state) { State.SHUT -> 800L; State.FROWN, State.ASIDE_RIGHT, State.ASIDE_LEFT -> 500L; else -> 0L }
        val need = (hold * patience()).toLong().coerceAtLeast(least)
        progress = if (state == State.SHUT && lasted < 400) 0f else (lasted.toFloat() / need).coerceIn(0f, 1f)
        if (lasted < need) return null
        spent = true
        return move
    }

    private fun winked(lasted: Long, used: Set<Move>): Move? {
        val move = if (state == State.RIGHT) Move.WINK_RIGHT else Move.WINK_LEFT
        val need = (230 * patience()).toLong().coerceAtLeast(190L)
        val long = move.long.takeIf { it in used }
        val whole = if (long == null) need else (1000 * maxOf(1f, patience())).toLong()
        progress = (lasted.toFloat() / whole).coerceIn(0f, 1f)
        if (lasted < need) return null
        val out = when {
            waiting == move && since - waitingSince <= AGAIN -> move.twice
            long == null && move.twice !in used -> move
            long != null -> long.takeIf { lasted >= whole }
            // Too long to be the first of two.
            else -> move.takeIf { lasted > 600 }
        }
        if (out == null) { ready = move; return null }
        ready = null; if (waiting == move) waiting = null
        spent = true
        return out
    }

    private companion object {
        val FIRM = 150L..600L
        /** The longest time from one firm blink to the end of the next, and from one wink to the start of the next. */
        const val ROW = 900L; const val AGAIN = 600L
        val Move.twice get() = if (this == Move.WINK_RIGHT) Move.WINK_RIGHT_TWICE else Move.WINK_LEFT_TWICE
        val Move.long get() = if (this == Move.WINK_RIGHT) Move.WINK_RIGHT_LONG else Move.WINK_LEFT_LONG
    }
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

    /** How far the irises sit to one side, from about -1 to 1, in a mirrored picture where the person's right is on the right. */
    fun aside(at: (Int) -> Pt): Float {
        fun one(rightCorner: Int, leftCorner: Int, iris: Int): Float {
            val a = at(leftCorner); val axis = at(rightCorner) - a; val v = at(iris) - a
            val wide = axis.x * axis.x + axis.y * axis.y
            return if (wide == 0f) 0f else (v.x * axis.x + v.y * axis.y) / wide - .5f
        }
        // An iris moves about a fifth of the eye's width when it goes all the way.
        return ((one(33, 133, 468) + one(362, 263, 473)) * 2.5f).coerceIn(-1f, 1f)
    }

    /** Gives the higher shut score to the eye whose lids are closer together. */
    fun sided(scoreA: Float, scoreB: Float, openLeft: Float, openRight: Float): Pair<Float, Float> {
        val high = maxOf(scoreA, scoreB); val low = minOf(scoreA, scoreB)
        return if (openLeft < openRight) high to low else low to high
    }
}
