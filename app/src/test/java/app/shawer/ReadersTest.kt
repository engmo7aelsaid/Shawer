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

    private fun eyes(vararg spans: Pair<Int, Eyes?>): List<Move> {
        val reader = EyeReader(); val out = ArrayList<Move>(); var t = 0L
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
        assertTrue((1023..2000 step 33).first { e.read(it.toLong(), Eyes(.2f, .8f)) != null } - 1023 <= 165)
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

    private fun pointer(x: Float, y: Float, pinched: Boolean = false): Hand {
        val h = Hand.of(Move.POINT_UP).joints.map { it * .35f }
        val d = Pt(x, y) - h[8]
        val at = h.map { it + d }.toMutableList()
        if (pinched) at[4] = at[8] + Pt(.01f, .01f)
        return Hand(at)
    }
    @Test fun fingerMovesAndPinchPressesOnceInPlace() {
        val p = FingerPointer(); var t = 0L; val taps = ArrayList<Spot>()
        fun go(n: Int, h: (Int) -> Hand) { repeat(n) { i -> p.read(t, h(i), .75f, false)?.let { if (it.tapped) taps += it }; t += 33 } }
        go(30) { pointer(.375f, .38f) }
        go(10) { pointer(.375f, .44f, pinched = true) }
        assertEquals(1, taps.size); assertEquals(.5f, taps[0].x, .02f); assertEquals(.5f, taps[0].y, .02f)
        go(10) { pointer(.5f, .38f) }; go(5) { pointer(.5f, .38f, pinched = true) }
        assertEquals(2, taps.size); assertTrue(taps[1].x > .7f)
    }
    @Test fun palmGivesTheHandBack() {
        val p = FingerPointer(); for (t in 0..500 step 33) p.read(t.toLong(), pointer(.4f, .4f), .75f, false)
        assertTrue(p.engaged)
        for (t in 533..900 step 33) p.read(t.toLong(), moved(.2f, .2f), .75f, false)
        assertTrue(!p.engaged)
    }
    @Test fun restingPressesOnlyWhenAsked() {
        fun taps(on: Boolean) = FingerPointer().let { p -> (0..3000 step 33).count { p.read(it.toLong(), pointer(.4f, .4f), .75f, on)?.tapped == true } }
        assertEquals(0, taps(false)); assertEquals(1, taps(true))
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
    @Test fun browPressesWhereTheEyesWere() {
        val p = GazePointer(); var t = 0L
        repeat(60) { p.read(t, .3f to .6f, false, false, false); t += 33 }
        repeat(4) { p.read(t, .3f to .2f, false, false, false); t += 33 }
        val s = p.read(t, .3f to .1f, true, true, false)!!
        assertTrue(s.tapped); assertEquals(.6f, s.y, .1f)
    }
}
