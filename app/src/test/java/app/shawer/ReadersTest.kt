package app.shawer

import app.shawer.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadersTest {
    private val still = Move.entries.filter { !it.eye && !it.name.startsWith("SWEEP") }

    /** Runs frames 33 ms apart, like the camera does, and collects what fires. */
    private fun hands(ms: Int, reader: HandReader = HandReader(), start: Int = 0, at: (Int) -> Hand?) =
        (start..start + ms step 33).mapNotNull { reader.read(it.toLong(), at(it)) }

    private fun moved(dx: Float, dy: Float, k: Float = .35f) =
        Hand(Hand.of(Move.PALM).joints.map { it * k + Pt(dx, dy) })

    private fun eyes(vararg spans: Pair<Int, Eyes?>, used: Set<Move> = emptySet()): List<Move> {
        val reader = EyeReader({ used }); val out = ArrayList<Move>(); var t = 0L
        for ((ms, e) in spans) { val end = t + ms; while (t < end) { reader.read(t, e)?.let(out::add); t += 33 } }
        return out
    }
    private val open = Eyes(.1f, .1f)

    @Test fun everyDrawingReadsAsItself() { for (m in still) assertEquals(m, Hand.of(m).shape()) }

    @Test fun shapesSurviveSmallTiltAndSize() {
        for (m in still) for (k in listOf(.3f, .6f)) assertEquals(m, Hand(Hand.of(m).joints.map { Pt(it.x + it.y * .15f, it.y) * k }).shape())
    }
    @Test fun farHandIsIgnored() = assertNull(Hand(Hand.of(Move.PALM).joints.map { it * .1f }).shape())

    @Test fun pointingFiresOnceThenRepeats() {
        assertEquals(listOf(Move.POINT_UP), hands(1000) { Hand.of(Move.POINT_UP) })
        assertEquals(2, hands(2200) { Hand.of(Move.POINT_UP) }.size)
    }
    @Test fun passingShapeDoesNothing() = assertEquals(emptyList<Move>(), hands(1200) { if (it < 80) Hand.of(Move.POINT_UP) else null })
    @Test fun droppedFrameDoesNotBreakHold() = assertEquals(listOf(Move.POINT_UP), hands(700) { if (it == 66) null else Hand.of(Move.POINT_UP) })
    @Test fun palmFiresOnce() = assertEquals(listOf(Move.PALM), hands(5000) { moved(.3f, .3f) })
    @Test fun raisingHandAndHoldingIsOnlyPalm() =
        assertEquals(listOf(Move.PALM), hands(2000) { moved(.3f, (.7f - it / 200f * .5f).coerceAtLeast(.2f)) })

    @Test fun sweepsInAllDirectionsWithoutTheWayBack() {
        val dirs = mapOf(Move.SWEEP_UP to Pt(0f, -1f), Move.SWEEP_DOWN to Pt(0f, 1f), Move.SWEEP_LEFT to Pt(-1f, 0f), Move.SWEEP_RIGHT to Pt(1f, 0f))
        for ((m, d) in dirs) assertEquals(listOf(m), hands(2500) {
            val s = when { it < 250 -> 0f; it < 550 -> (it - 250) / 300f; it < 800 -> 1f; it < 1100 -> 1 - (it - 800) / 300f; else -> 0f } * .4f
            moved(.4f + d.x * s, .4f + d.y * s)
        })
    }
    @Test fun aSecondSweepAfterRestCounts() {
        val r = HandReader()
        fun go(start: Int) = hands(1700, r, start) { val s = (it - start).let { x -> if (x < 250) 0f else ((x - 250) / 300f).coerceAtMost(1f) }; moved(.4f, .5f - s * .4f) }
        assertEquals(listOf(Move.SWEEP_UP), go(0)); hands(500, r, 1800) { null }; assertEquals(listOf(Move.SWEEP_UP), go(2400))
    }

    @Test fun normalBlinksAreIgnored() =
        assertEquals(emptyList<Move>(), eyes(1000 to open, 200 to Eyes(.8f, .8f), 2000 to open, 330 to Eyes(.8f, .8f), 1000 to open))
    @Test fun winks() {
        assertEquals(listOf(Move.WINK_RIGHT), eyes(1000 to open, 600 to Eyes(.25f, .8f), 500 to open))
        assertEquals(listOf(Move.WINK_LEFT), eyes(1000 to open, 600 to Eyes(.8f, .25f), 500 to open))
    }
    /** One lid drops first or rises last. That is a blink, not a wink, even when it is slow. */
    @Test fun crookedBlinksAreNotWinks() {
        val right = Eyes(.2f, .8f); val left = Eyes(.8f, .2f); val shut = Eyes(.8f, .8f)
        for (lag in listOf(33, 66, 100, 165)) for (first in listOf(right, left)) for (after in listOf(right, left))
            assertEquals("$lag", emptyList<Move>(), eyes(1000 to open, lag to first, 130 to shut, lag * 2 to after, 800 to open))
        assertEquals(emptyList<Move>(), eyes(1000 to open, 100 to right, 400 to shut, 700 to right, 800 to open))
    }
    @Test fun ordinaryClosingDoesNothing() {
        for (ms in listOf(100, 250, 400, 600, 800)) assertEquals("$ms", emptyList<Move>(), eyes(1000 to open, ms to Eyes(.85f, .8f), 1000 to open))
    }
    @Test fun naturalDoubleBlinkDoesNothing() =
        assertEquals(emptyList<Move>(), eyes(1000 to open, 120 to Eyes(.8f, .8f), 150 to open, 120 to Eyes(.8f, .8f), 800 to open))
    @Test fun lookingDownIsNotClosing() = assertEquals(emptyList<Move>(), eyes(1000 to open, 3000 to Eyes(.52f, .5f), 800 to open))
    @Test fun aWinkMaySqueezeTheOtherEye() = assertEquals(listOf(Move.WINK_LEFT), eyes(1000 to open, 500 to Eyes(.85f, .45f), 500 to open))
    @Test fun theFastestPaceStillIgnoresBlinks() {
        val r = EyeReader { .6f }; var t = 0L; val out = ArrayList<Move>()
        for ((ms, e) in listOf(1000 to open, 100 to Eyes(.2f, .8f), 300 to Eyes(.8f, .8f), 150 to Eyes(.2f, .8f), 1000 to open, 600 to Eyes(.8f, .8f), 800 to open)) { val end = t + ms; while (t < end) { r.read(t, e)?.let(out::add); t += 33 } }
        assertEquals(emptyList<Move>(), out)
    }

    @Test fun longCloseIsOneMove() = assertEquals(listOf(Move.LONG_CLOSE), eyes(1000 to open, 3000 to Eyes(.85f, .8f), 500 to open))
    @Test fun doubleBlink() =
        assertEquals(listOf(Move.DOUBLE_BLINK), eyes(1000 to open, 200 to Eyes(.8f, .8f), 200 to open, 200 to Eyes(.8f, .8f), 800 to open))
    @Test fun narrowEyesStillWork() {
        val narrow = Eyes(.42f, .4f)
        assertEquals(listOf(Move.WINK_RIGHT), eyes(3000 to narrow, 500 to Eyes(.45f, .85f), 500 to narrow))
    }
    @Test fun lookingUpNeedsAHold() {
        assertEquals(emptyList<Move>(), eyes(1000 to open, 200 to open.copy(up = .8f), 500 to open))
        assertEquals(listOf(Move.LOOK_UP), eyes(1000 to open, 1200 to open.copy(up = .8f), 500 to open))
    }
    @Test fun turnedAwayFaceDoesNothing() = assertEquals(emptyList<Move>(), eyes(500 to open, 2000 to Eyes(.9f, .9f, facing = false)))
    @Test fun theNarrowerEyeIsTheShutOne() {
        assertEquals(.8f to .1f, EyeOutline.sided(.1f, .8f, openLeft = .05f, openRight = .3f))
        assertEquals(.1f to .8f, EyeOutline.sided(.1f, .8f, openLeft = .3f, openRight = .05f))
    }
    @Test fun everyMoveHasAnAct() = assertEquals(Move.entries.toSet(), defaultActs.keys)

    /** When each move fires after it starts, so the app keeps feeling immediate. */
    @Test fun movesFireQuickly() {
        fun first(m: Move): Int { val r = HandReader(); return (0..2000 step 33).first { r.read(it.toLong(), Hand.of(m)) != null } }
        for (m in listOf(Move.POINT_UP, Move.POINT_DOWN, Move.POINT_LEFT, Move.POINT_RIGHT)) assertTrue("$m ${first(m)}", first(m) <= 132)
        for (m in listOf(Move.THUMB_UP, Move.THUMB_DOWN, Move.VICTORY)) assertTrue("$m ${first(m)}", first(m) <= 231)
        assertTrue(first(Move.PALM) <= 400)
        val e = EyeReader(); for (t in 0..990 step 33) e.read(t.toLong(), open)
        assertTrue((1023..2000 step 33).first { e.read(it.toLong(), Eyes(.2f, .8f)) != null } - 1023 <= 265)
    }
    @Test fun changingShapeIsQuickToo() {
        val r = HandReader(); for (t in 0..990 step 33) r.read(t.toLong(), Hand.of(Move.FIST))
        assertTrue((1023..2000 step 33).first { r.read(it.toLong(), Hand.of(Move.POINT_UP)) == Move.POINT_UP } - 1023 <= 200)
    }
    @Test fun aHandPassingByDoesNotPoint() =
        assertEquals(emptyList<Move>(), hands(330) { t -> Hand(Hand.of(Move.POINT_UP).joints.map { it * .35f + Pt(.1f, .1f + t / 330f * .5f) }) })

    @Test fun raisedBrow() {
        assertEquals(listOf(Move.BROW_UP), eyes(1000 to open.copy(brow = .1f), 600 to open.copy(brow = .7f), 600 to open.copy(brow = .1f)))
        assertEquals(listOf(Move.LOOK_UP), eyes(1000 to open, 600 to open.copy(brow = .7f, up = .8f), 600 to open))
    }

    /** The index fingertip at a place, with the thumb some palms away from it. */
    private fun pointer(x: Float, y: Float, apart: Float = 1f, deep: List<Pt3>? = null): Hand {
        val h = Hand.of(Move.POINT_UP).joints.map { it * .35f }
        val d = Pt(x, y) - h[8]
        val at = h.map { it + d }.toMutableList()
        at[4] = at[8] + Pt(0f, apart * Hand(at).palm)
        return Hand(at, deep)
    }
    /** Feeds hands 33 ms apart and collects the presses. */
    private class Run(val p: FingerPointer = FingerPointer()) {
        var t = 1000L; val taps = ArrayList<Spot>(); var last: Spot? = null
        fun go(n: Int, h: (Int) -> Hand?) { repeat(n) { i -> last = p.read(t, h(i), .75f); last?.let { if (it.tapped) taps += it }; t += 33 } }
    }
    @Test fun fingerMovesAndPinchPressesOnceInPlace() = Run().run {
        go(30) { pointer(.375f, .38f) }
        // The tip sinks towards the thumb as the fingers close. The press still lands where it aimed.
        go(5) { pointer(.375f, .38f + it * .015f, 1f - it * .2f) }
        go(40) { pointer(.375f, .455f, .1f) }
        assertEquals(1, taps.size); assertEquals(.5f, taps[0].x, .02f); assertEquals(.5f, taps[0].y, .03f)
        go(10) { pointer(.5f, .38f) }; go(5) { pointer(.5f, .38f, .1f) }; go(3) { pointer(.5f, .38f) }
        assertEquals(2, taps.size); assertTrue(taps[1].x > .7f)
    }
    @Test fun pinchPressesQuickly() = Run().run {
        go(20) { pointer(.4f, .4f) }; go(4) { pointer(.4f, .4f, .1f) }
        // It could still turn into a fist.
        assertEquals(0, taps.size)
        go(1) { pointer(.4f, .4f) }
        assertEquals(1, taps.size)
        // With the other fingers out nothing else it could be, so it is quicker.
        fun ok(apart: Float): Hand { val j = moved(.2f, .2f).joints.toMutableList(); j[4] = j[8] + Pt(0f, apart * Hand(j).palm); return Hand(j) }
        go(20) { pointer(.4f, .4f) }; go(3) { ok(.8f) }; go(3) { ok(.1f) }
        assertEquals(2, taps.size)
    }
    @Test fun onlyAPinchPresses() = Run().run {
        go(150) { pointer(.4f, .4f) }                                       // resting for five seconds
        go(60) { pointer(.4f, .4f, .5f) }                                   // near, not touching
        go(60) { pointer(.4f + .1f * kotlin.math.sin(it / 5f), .4f) }       // wandering
        for (m in still) { go(20) { moved(.3f, .3f).let { _ -> Hand(Hand.of(m).joints.map { j -> j * .35f + Pt(.2f, .2f) }) } }; go(15) { pointer(.4f, .4f) } }
        go(20) { null }; go(20) { pointer(.4f, .4f) }
        assertEquals(0, taps.size)
    }
    @Test fun oneBadReadingDoesNotPress() = Run().run {
        go(20) { pointer(.4f, .4f) }; go(1) { pointer(.4f, .4f, .05f) }; go(20) { pointer(.4f, .4f) }
        assertEquals(0, taps.size)
    }
    @Test fun aClosedHandComingBackDoesNotPress() = Run().run {
        go(20) { pointer(.4f, .4f) }; go(6) { pointer(.4f, .4f, .1f) }; go(3) { pointer(.4f, .4f) }; assertEquals(1, taps.size)
        go(9) { null }; go(20) { pointer(.4f, .4f, .1f) }
        assertEquals(1, taps.size)
    }
    @Test fun fingersThatOnlyCoverEachOtherDoNotPress() = Run().run {
        // Touching in the picture, while in depth the tips are a whole palm apart.
        val far = List(21) { Pt3(0f, 0f, 0f) }.toMutableList()
        far[9] = Pt3(0f, -.09f, 0f); far[5] = Pt3(.02f, -.09f, 0f); far[8] = Pt3(.02f, -.17f, 0f); far[4] = Pt3(.02f, -.17f, -.08f)
        go(20) { pointer(.4f, .4f) }; go(20) { pointer(.4f, .4f, .05f, far) }
        assertEquals(0, taps.size)
    }
    @Test fun aFlyingHandDoesNotPress() = Run().run {
        go(20) { pointer(.2f, .4f) }; go(5) { pointer(.2f + it * .06f, .4f, .1f) }
        assertEquals(0, taps.size)
    }
    @Test fun theStrictChoiceWantsTheOtherFingersOut() {
        fun taps(touch: Touch) = Run(FingerPointer { touch.grip }).run { go(20) { pointer(.4f, .4f) }; go(10) { pointer(.4f, .4f, .2f) }; go(5) { pointer(.4f, .4f) }; taps.size }
        assertEquals(1, taps(Touch.LIGHT)); assertEquals(1, taps(Touch.NORMAL)); assertEquals(0, taps(Touch.FIRM))
    }
    @Test fun palmGivesTheHandBack() {
        val r = Run(); r.go(16) { pointer(.4f, .4f) }
        assertTrue(r.p.engaged)
        r.go(10) { moved(.2f, .2f) }
        assertTrue(!r.p.engaged)
    }
    /** Opening the whole hand after a pinch must not turn into the palm command. */
    @Test fun openingTheHandAfterAPinchKeepsThePointer() = Run().run {
        go(16) { pointer(.4f, .4f) }; go(7) { pointer(.4f, .4f, .1f) }; go(12) { moved(.2f, .2f) }
        assertTrue(p.engaged)
    }

    /** The pointer against a shaky camera: it must sit still on a target and keep up with a moving finger. */
    @Test fun pointerIsSteadyAndKeepsUp() {
        val dice = java.util.Random(7); fun shake() = (dice.nextGaussian() * .0012).toFloat()
        val r = Run(); val rest = ArrayList<Float>()
        r.go(120) { i -> if (i > 40) rest += r.last!!.x; pointer(.375f + shake(), .38f + shake()) }
        val mid = rest.average(); val jitter = kotlin.math.sqrt(rest.sumOf { (it - mid) * (it - mid) } / rest.size)
        // Half the screen in half a second, then the usual distance behind the finger, in time.
        val behind = ArrayList<Float>()
        r.go(15) { i -> val f = i / 15f * .5f; if (i > 7) behind += (.5f + (i - 1) / 15f * .5f) - r.last!!.x; pointer(.375f + f * .39f + shake(), .38f) }
        val lag = behind.average() * 1000
        println("jitter $jitter of the screen, lag $lag ms")
        assertTrue("jitter $jitter", jitter < .0025); assertTrue("lag $lag", lag < 25)
    }

    @Test fun gazeIsLearnedFromPoints() {
        val dice = java.util.Random(4)
        fun signs(x: Float, y: Float) = FloatArray(13) { i -> (when (i % 4) { 0 -> x * .3f; 1 -> y * .2f + .1f; 2 -> x * .1f - y * .2f; else -> .5f } + dice.nextGaussian() * .008).toFloat() }
        val s = ArrayList<GazeModel.Sample>()
        for (x in listOf(.1f, .5f, .9f)) for (y in listOf(.1f, .5f, .9f)) repeat(15) { s += GazeModel.Sample(signs(x, y), x, y) }
        val m = GazeModel.parse(GazeModel.fit(s)!!.write())!!
        val (x, y) = m.look(signs(.3f, .7f))!!
        assertEquals(.3f, x, .06f); assertEquals(.7f, y, .06f); assertTrue(GazeModel.miss(s) < .08f)
        assertNull(GazeModel.parse("junk"))
    }
    @Test fun eyesAimAndOnlyAPinchPresses() {
        val p = GazePointer(); var t = 1000L; val taps = ArrayList<Spot>(); val look = .3f to .6f
        fun go(n: Int, look: Pair<Float, Float>, hold: Boolean, h: Hand?) { repeat(n) { p.read(t, look, hold, h)?.let { if (it.tapped) taps += it }; t += 33 } }
        go(90, look, false, null); go(10, .3f to .2f, true, null); go(30, look, false, pointer(.4f, .4f))
        assertEquals(0, taps.size)
        go(10, .3f to .2f, false, pointer(.4f, .4f, .1f)); go(1, .3f to .2f, false, pointer(.4f, .4f))
        assertEquals(1, taps.size); assertEquals(.3f, taps[0].x, .05f); assertEquals(.6f, taps[0].y, .08f)
    }
}
