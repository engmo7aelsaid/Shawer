package app.shawer

import app.shawer.core.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** The counted and held eye moves, and above all what must not set them off. */
class EyeMovesTest {
    private val open = Eyes(.1f, .1f, brow = .1f)
    private val up = open.copy(brow = .7f)
    private val right = Eyes(.2f, .85f); private val left = Eyes(.85f, .2f); private val shut = Eyes(.85f, .85f)
    private val all = Move.entries.filter { it.eye }.toSet()
    private val none = emptyList<Move>()

    private fun run(used: Set<Move>, pace: Float, vararg spans: Pair<Int, Eyes?>, step: Int = 33): List<Move> {
        val reader = EyeReader({ used }) { pace }; val out = ArrayList<Move>(); var t = 0L
        for ((ms, e) in spans) { val end = t + ms; while (t < end) { reader.read(t, e)?.let(out::add); t += step } }
        return out
    }
    private fun run(used: Set<Move>, vararg spans: Pair<Int, Eyes?>) = run(used, 1f, *spans)
    private fun times(n: Int, move: Eyes, ms: Int = 200, gap: Int = 200) =
        (listOf(1000 to open) + List(n) { listOf(ms to move, gap to open) }.flatten() + listOf(1500 to open)).toTypedArray()

    @Test fun browsAreCounted() {
        for (used in listOf(all, setOf(Move.BROW_TWICE, Move.BROW_THRICE))) {
            assertEquals(listOf(Move.BROW_UP), run(used, *times(1, up)))
            assertEquals(listOf(Move.BROW_TWICE), run(used, *times(2, up)))
            assertEquals(listOf(Move.BROW_THRICE), run(used, *times(3, up)))
        }
    }
    @Test fun browsAreCountedAtAnySpeed() {
        for (pace in listOf(.6f, 1f, 2.2f)) for (ms in listOf(133, 200, 330, 500)) for (gap in listOf(133, 250, 400)) for (step in listOf(33, 50, 66))
            assertEquals("$pace $ms $gap $step", listOf(Move.BROW_THRICE), run(setOf(Move.BROW_THRICE), pace, *times(3, up, ms, gap), step = step))
    }
    @Test fun browsNeedNotComeAllTheWayDown() {
        val half = open.copy(brow = .35f)
        assertEquals(listOf(Move.BROW_THRICE), run(all, 1000 to open, 200 to up, 130 to half, 200 to up, 130 to half, 200 to up, 1000 to open))
    }
    @Test fun twoRaisesAreNothingWhenOnlyThreeAreWanted() = assertEquals(none, run(setOf(Move.BROW_THRICE), *times(2, up)))
    @Test fun raisesFarApartAreNotARow() =
        assertEquals(List(3) { Move.BROW_UP }, run(setOf(Move.BROW_THRICE), *times(3, up, 200, 900)))
    /** People often blink while they raise their brows. */
    @Test fun aBlinkInsideARaiseDoesNotSplitIt() =
        assertEquals(listOf(Move.BROW_UP), run(setOf(Move.BROW_TWICE, Move.BROW_THRICE), 1000 to open, 130 to up, 130 to shut.copy(brow = .7f), 130 to up, 1500 to open))
    @Test fun lookingUpThreeTimesIsNotBrows() =
        assertEquals(none, run(setOf(Move.BROW_TWICE, Move.BROW_THRICE, Move.BROW_HOLD), *times(3, up.copy(up = .8f), 200, 200)))
    @Test fun oneBadReadingIsNotARaise() = assertEquals(none, run(setOf(Move.BROW_THRICE), *times(3, up, 33, 200)))
    @Test fun heldBrows() {
        assertEquals(listOf(Move.BROW_HOLD), run(all, 1000 to open, 2500 to up, 1000 to open))
        assertEquals(listOf(Move.BROW_UP), run(setOf(Move.BROW_HOLD), 1000 to open, 300 to up, 1000 to open))
        assertEquals(listOf(Move.BROW_UP), run(setOf(Move.BROW_THRICE), 1000 to open, 2500 to up, 1000 to open))
    }

    @Test fun winksAreCountedAndHeld() {
        for ((eye, one, two, long) in listOf(
            listOf(right, Move.WINK_RIGHT, Move.WINK_RIGHT_TWICE, Move.WINK_RIGHT_LONG), listOf(left, Move.WINK_LEFT, Move.WINK_LEFT_TWICE, Move.WINK_LEFT_LONG))) {
            eye as Eyes
            assertEquals(listOf(one), run(all, *times(1, eye, 330)))
            assertEquals(listOf(two), run(all, *times(2, eye, 330)))
            assertEquals(listOf(long), run(all, *times(1, eye, 1800)))
            assertEquals(listOf(one), run(setOf(two as Move), *times(1, eye, 1800)))
            assertEquals(listOf(one), run(setOf(long as Move), *times(1, eye, 500)))
        }
    }
    @Test fun oneWinkOfEachEyeIsNotTwo() =
        assertEquals(listOf(Move.WINK_RIGHT, Move.WINK_LEFT), run(all, 1000 to open, 330 to right, 200 to open, 330 to left, 1500 to open).sortedBy { it.ordinal })
    @Test fun crookedBlinksAreStillNothing() {
        for (lag in listOf(33, 66, 100, 165)) for (a in listOf(right, left)) for (b in listOf(right, left))
            assertEquals("$lag", none, run(all, 1000 to open, lag to a, 130 to shut, lag * 2 to b, 200 to open, lag to a, 130 to shut, lag * 2 to b, 1500 to open))
    }
    @Test fun aWinkThatBecomesABlinkIsDropped() = assertEquals(none, run(all, 1000 to open, 300 to right, 130 to shut, 1500 to open))

    @Test fun blinksAreCounted() {
        assertEquals(listOf(Move.DOUBLE_BLINK), run(all, *times(2, shut, 250)))
        assertEquals(listOf(Move.TRIPLE_BLINK), run(all, *times(3, shut, 250)))
        // Without an act two blinks do nothing, so a late one is not worth telling.
        assertEquals(listOf(Move.TRIPLE_BLINK), run(setOf(Move.TRIPLE_BLINK), *times(3, shut, 250)))
        assertEquals(none, run(all, *times(1, shut, 250)))
        assertEquals(none, run(all, *times(5, shut, 110)))
    }

    @Test fun frowningAndLookingAsideNeedAHoldAndAnAct() {
        val moves = mapOf(Move.FROWN to open.copy(frown = .8f), Move.LOOK_RIGHT to open.copy(aside = .8f), Move.LOOK_LEFT to open.copy(aside = -.8f))
        for ((m, e) in moves) {
            assertEquals(listOf(m), run(all, 1000 to open, 2000 to e, 1000 to open))
            assertEquals(none, run(all, .6f, 1000 to open, 400 to e, 1000 to open))
            assertEquals(none, run(emptySet(), 1000 to open, 2000 to e, 1000 to open))
        }
        assertEquals(none, run(all, 1000 to open, 2000 to open.copy(aside = .8f, straight = false), 1000 to open))
    }
    /** The model gives a calm face in the test photo a frown of .83, and raised brows take that away for a moment. */
    @Test fun aFaceThatLooksSternIsNotFrowning() {
        val calm = Eyes(.27f, .26f, frown = .83f); val up = calm.copy(brow = .7f, frown = .05f); val blink = Eyes(.8f, .8f, frown = .6f)
        val seen = ArrayList<Pair<Int, Eyes?>>()
        repeat(5) { seen += 1000 to calm; repeat(3) { seen += 200 to up; seen += 200 to calm }; seen += 2000 to calm; seen += 130 to blink }
        assertEquals(List(5) { Move.BROW_THRICE }, run(all, *seen.toTypedArray()))
        assertEquals(listOf(Move.FROWN), run(all, 3000 to calm, 1200 to calm.copy(frown = .97f), 1500 to calm))
        // Seen first with the brows up, and then calm for a long time.
        assertEquals(true, run(all, 500 to up, 20_000 to calm).count { it == Move.FROWN } <= 1)
    }
    /** Nothing the new moves add may slow the old ones down while they have no act. */
    @Test fun plainMovesStayImmediate() {
        for ((m, e, most) in listOf(Triple(Move.BROW_UP, up, 133), Triple(Move.WINK_RIGHT, right, 265))) {
            val r = EyeReader(); for (t in 0..990 step 33) r.read(t.toLong(), open)
            val at = (1023..2000 step 33).first { r.read(it.toLong(), e) == m } - 1023
            assert(at <= most) { "$m $at" }
        }
    }
    /** Ten minutes of ordinary eyes: blinks of all kinds, glances, half raises and shaky scores. */
    @Test fun ordinaryEyesSetNothingOff() {
        val dice = java.util.Random(11)
        val reader = EyeReader({ all }); val out = ArrayList<Move>(); var t = 0L
        fun f(a: Double, b: Double) = (a + dice.nextDouble() * (b - a)).toFloat()
        fun go(ms: Int, e: Eyes) { val end = t + ms; while (t < end) {
            fun s(v: Float) = (v + dice.nextGaussian() * .03).toFloat().coerceIn(0f, 1f)
            reader.read(t, e.copy(s(e.shutLeft), s(e.shutRight), s(e.up), s(e.down), s(e.brow), frown = s(e.frown)))?.let(out::add); t += 33 } }
        while (t < 600_000) {
            go(300 + dice.nextInt(2500), open)
            when (dice.nextInt(6)) {
                0, 1, 2 -> { if (dice.nextBoolean()) go(33 + dice.nextInt(90), if (dice.nextBoolean()) right else left); go(60 + dice.nextInt(80), shut); if (dice.nextBoolean()) go(33 + dice.nextInt(90), if (dice.nextBoolean()) right else left) }
                3 -> go(100 + dice.nextInt(400), open.copy(aside = f(-.9, .9)))
                4 -> go(1000, open.copy(brow = f(.1, .35), frown = f(0.0, .35)))
                else -> go(3000, open.copy(shutLeft = .45f, shutRight = .45f, aside = f(-.35, .35)))
            }
        }
        assertEquals(none, out)
    }
    @Test fun irisesTellTheSide() {
        fun face(move: Float): (Int) -> Pt = { i -> when (i) {
            33 -> Pt(.7f, .4f); 133 -> Pt(.6f, .4f); 362 -> Pt(.5f, .4f); 263 -> Pt(.4f, .4f)
            468 -> Pt(.65f + move, .4f); 473 -> Pt(.45f + move, .4f); else -> Pt(0f, 0f) } }
        assertEquals(0f, EyeOutline.aside(face(0f)), .01f)
        assertEquals(.75f, EyeOutline.aside(face(.015f)), .02f); assertEquals(-.75f, EyeOutline.aside(face(-.015f)), .02f)
    }
}
