package app.shawer.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** A point as the person sees it in a mirror: x grows to their right, y grows down. Both in frame heights. */
data class Pt(val x: Float, val y: Float) {
    operator fun minus(o: Pt) = Pt(x - o.x, y - o.y)
    operator fun plus(o: Pt) = Pt(x + o.x, y + o.y)
    operator fun times(k: Float) = Pt(x * k, y * k)
    val length get() = hypot(x, y)
}

/** A joint in real space, in metres. */
class Pt3(val x: Float, val y: Float, val z: Float) {
    fun to(o: Pt3) = sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z))
}

/** The 21 joints of a hand, in MediaPipe order: 0 wrist, 1-4 thumb, then four per finger. Depth is there when the model gives it. */
class Hand(val joints: List<Pt>, private val deep: List<Pt3>? = null) {
    init { require(joints.size == 21 && (deep == null || deep.size == 21)) }

    /** Wrist to middle knuckle. The other sizes are measured against it. */
    val palm = (joints[9] - joints[0]).length
    val center = (joints[0] + joints[5] + joints[17]) * (1f / 3f)

    private fun straightness(a: Int, b: Int, c: Int): Float {
        val u = joints[a] - joints[b]
        val v = joints[c] - joints[b]
        val d = u.length * v.length
        if (d == 0f) return 0f
        return acos(((u.x * v.x + u.y * v.y) / d).coerceIn(-1f, 1f)) * 180f / PI.toFloat()
    }

    private fun open(knuckle: Int): Boolean {
        val tip = (joints[knuckle + 3] - joints[0]).length
        val mid = (joints[knuckle + 1] - joints[0]).length
        return tip > mid * 1.08f && straightness(knuckle, knuckle + 1, knuckle + 3) > 145f
    }

    /** Length of the palm. A palm that leans towards the camera looks short but stays wide, so the width stands in. */
    private val size = maxOf(palm, (joints[5] - joints[17]).length * 1.3f, 1e-4f)

    /** Thumb tip to index tip in the picture, in palms. Near zero when they touch. */
    val pinch = (joints[4] - joints[8]).length / size

    /** The same in real space. Tips can cover each other in the picture while one is far behind the other. */
    val gap = deep?.let { it[4].to(it[8]) / maxOf(it[0].to(it[9]), 1e-4f) } ?: pinch

    /** How far a fingertip is from the wrist, in palms: about 1.8 for a straight finger and .9 in a fist. */
    private fun stretch(tip: Int) = deep?.let { it[tip].to(it[0]) / maxOf(it[0].to(it[9]), 1e-4f) } ?: ((joints[tip] - joints[0]).length / size)
    val indexOut = stretch(8)

    /** The index is folded into the palm, or on its way there. */
    val indexCurled get() = indexOut < if (othersOut) 1f else 1.1f

    /** The middle and ring fingers are out, as in an OK sign. No fist looks like that. */
    val othersOut = (stretch(12) + stretch(16)) / 2 > 1.4f

    /** The still shape this hand makes, or null when it is none of ours. */
    fun shape(): Move? {
        if (palm < MIN_PALM) return null
        val index = open(5); val middle = open(9); val ring = open(13); val pinky = open(17)
        if (index && middle && ring && pinky) return Move.PALM
        if (index && middle && !ring && !pinky) return Move.VICTORY
        if (index && !middle && !ring && !pinky) return when (heading(joints[8] - joints[5])) {
            Heading.UP -> Move.POINT_UP
            Heading.DOWN -> Move.POINT_DOWN
            Heading.RIGHT -> Move.POINT_RIGHT
            Heading.LEFT -> Move.POINT_LEFT
            null -> null
        }
        if (index || middle || ring || pinky) return null
        val thumbOut = (joints[4] - joints[5]).length > palm * 0.5f && straightness(2, 3, 4) > 140f
        if (!thumbOut) return Move.FIST
        return when (heading(joints[4] - joints[2])) {
            Heading.UP -> Move.THUMB_UP
            Heading.DOWN -> Move.THUMB_DOWN
            else -> null
        }
    }

    companion object {
        /** Smaller hands belong to someone across the room. */
        const val MIN_PALM = 0.07f

        private fun turn(p: Pt, degrees: Float): Pt {
            val r = degrees * PI.toFloat() / 180f
            val q = p - Pt(.5f, .6f)
            return Pt(q.x * cos(r) - q.y * sin(r), q.x * sin(r) + q.y * cos(r)) + Pt(.5f, .6f)
        }

        private fun build(fingers: String, thumb: Char, degrees: Float = 0f): Hand {
            val p = ArrayList<Pt>()
            p += Pt(.52f, .97f)
            when (thumb) {
                'o' -> p += listOf(Pt(.40f, .88f), Pt(.30f, .78f), Pt(.22f, .69f), Pt(.15f, .61f))
                's' -> p += listOf(Pt(.40f, .86f), Pt(.32f, .74f), Pt(.20f, .73f), Pt(.09f, .72f))
                else -> p += listOf(Pt(.41f, .87f), Pt(.35f, .77f), Pt(.42f, .70f), Pt(.51f, .69f))
            }
            val knuckles = listOf(Pt(.38f, .57f), Pt(.49f, .54f), Pt(.595f, .57f), Pt(.69f, .63f))
            val lean = listOf(Pt(-.12f, -1f), Pt(0f, -1f), Pt(.12f, -1f), Pt(.26f, -1f))
            val long = listOf(.37f, .41f, .37f, .29f)
            for (i in 0..3) {
                val k = knuckles[i]
                p += k
                if (fingers[i] == '1') for (s in listOf(.46f, .75f, 1f)) p += k + lean[i] * (long[i] * s)
                else p += listOf(k + Pt(.005f, -.07f), k + Pt(.01f, .02f), k + Pt(.01f, .08f))
            }
            return Hand(p.map { turn(it, degrees) })
        }

        /** The model drawing of each shape, used by the pictures in the app and by the tests. */
        fun of(move: Move): Hand = when (move) {
            Move.POINT_UP -> build("1000", 'i')
            Move.POINT_DOWN -> build("1000", 'i', 180f)
            Move.POINT_RIGHT -> build("1000", 'i', 97f)
            Move.POINT_LEFT -> build("1000", 'i', -83f)
            Move.VICTORY -> build("1100", 'i')
            Move.THUMB_UP -> build("0000", 's', 90f)
            Move.THUMB_DOWN -> build("0000", 's', -90f)
            Move.FIST -> build("0000", 'i')
            else -> build("1111", 'o')
        }
    }
}

enum class Heading { UP, DOWN, LEFT, RIGHT }

/** Which way a vector points, or null when it is close to a diagonal. */
fun heading(v: Pt, slack: Float = 1.3f): Heading? = when {
    v.length == 0f -> null
    abs(v.y) > abs(v.x) * slack -> if (v.y < 0) Heading.UP else Heading.DOWN
    abs(v.x) > abs(v.y) * slack -> if (v.x < 0) Heading.LEFT else Heading.RIGHT
    else -> null
}

/** Turns a stream of hands into moves, so one gesture gives one action. */
class HandReader(private val patience: () -> Float = { 1f }) {
    private class Seen(val t: Long, val at: Pt)

    private var shape: Move? = null
    private var since = 0L
    private var lastSeen = 0L
    private var origin = Pt(0f, 0f)
    private var firedAt = -1L
    private var arrived = -1L
    private var quietUntil = 0L
    private var palmSpent = false
    private var settled = false
    private val trail = ArrayDeque<Seen>()

    /** How far the current hold has come, 0 to 1. */
    var progress = 0f
        private set

    fun reset() {
        shape = null; firedAt = -1; arrived = -1; palmSpent = false; settled = false; progress = 0f; trail.clear()
    }

    fun read(t: Long, hand: Hand?): Move? {
        // A blurred frame or two in the middle of a gesture does not end it.
        if (hand == null || hand.palm < Hand.MIN_PALM) {
            if (t - lastSeen > GRACE) reset()
            return null
        }
        if (arrived < 0) arrived = t
        val now = hand.shape()

        if (now == Move.PALM) sweep(t, hand)?.let { return it } else if (now != null) trail.clear()

        if (now == null || now != shape) {
            // A real change of shape shows at once. An unreadable frame gets more patience.
            if (shape != null && t - lastSeen <= if (now == null) GRACE else 45L) return null
            shape = now; since = t; lastSeen = t; origin = hand.center; firedAt = -1; progress = 0f
            if (now != Move.PALM) palmSpent = false
            return null
        }
        lastSeen = t
        if (now == Move.PALM && palmSpent) { progress = 0f; return null }
        // A hand on its way somewhere passes through shapes it does not mean.
        if (firedAt < 0 && (hand.center - origin).length > hand.palm * 0.4f) { origin = hand.center; since = t }
        if (t < quietUntil) { since = t; return null }

        val need = (hold(now) * patience()).toLong()
        val repeat = repeat(now)
        if (firedAt < 0) {
            progress = ((t - since).toFloat() / need).coerceIn(0f, 1f)
            if (t - since < need) return null
        } else {
            if (repeat == 0L) return null
            progress = ((t - firedAt).toFloat() / repeat).coerceIn(0f, 1f)
            if (t - firedAt < repeat) return null
        }
        firedAt = t
        if (now == Move.PALM) palmSpent = true
        return now
    }

    private fun sweep(t: Long, hand: Hand): Move? {
        trail.addLast(Seen(t, hand.center))
        while (t - trail.first().t > 400) trail.removeFirst()
        if (t < quietUntil) return null
        // Raising a hand into view is not a sweep. It has to come to rest for a moment first.
        if (!settled) {
            val before = trail.lastOrNull { t - it.t >= 90 } ?: return null
            if ((hand.center - before.at).length > hand.palm * 0.2f) return null
            settled = true
            trail.clear(); trail.addLast(Seen(t, hand.center))
        }
        val path = hand.center - trail.first().at
        if (path.length < hand.palm * 0.9f) return null
        val move = when (heading(path, 1.7f)) {
            Heading.UP -> Move.SWEEP_UP
            Heading.DOWN -> Move.SWEEP_DOWN
            Heading.LEFT -> Move.SWEEP_LEFT
            Heading.RIGHT -> Move.SWEEP_RIGHT
            null -> return null
        }
        // The hand has to travel back, and that must not count as the opposite sweep.
        quietUntil = t + 800
        palmSpent = true
        settled = false
        trail.clear()
        shape = Move.PALM; lastSeen = t; progress = 0f
        return move
    }

    private fun hold(m: Move) = when (m) {
        Move.PALM -> 380L
        Move.FIST -> 350L
        Move.VICTORY -> 200L
        Move.THUMB_UP, Move.THUMB_DOWN -> 200L
        else -> 110L
    }

    private fun repeat(m: Move) = when (m) {
        Move.POINT_UP, Move.POINT_DOWN, Move.POINT_LEFT, Move.POINT_RIGHT -> 1200L
        Move.THUMB_UP, Move.THUMB_DOWN -> 350L
        else -> 0L
    }

    private companion object { const val GRACE = 160L }
}
