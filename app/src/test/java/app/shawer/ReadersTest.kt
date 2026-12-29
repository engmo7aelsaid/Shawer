package app.shawer

import app.shawer.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadersTest {
    private val still = Move.entries.filter { !it.eye && !it.name.startsWith("SWEEP") }

    /** Runs frames 66 ms apart, like the camera does, and collects what fires. */
    private fun hands(ms: Int, reader: HandReader = HandReader(), start: Int = 0, at: (Int) -> Hand?) =
        (start..start + ms step 66).mapNotNull { reader.read(it.toLong(), at(it)) }

    private fun moved(dx: Float, dy: Float, k: Float = .35f) =
        Hand(Hand.of(Move.PALM).joints.map { it * k + Pt(dx, dy) })

    private fun eyes(vararg spans: Pair<Int, Eyes?>): List<Move> {
        val reader = EyeReader(); val out = ArrayList<Move>(); var t = 0L
        for ((ms, e) in spans) { val end = t + ms; while (t < end) { reader.read(t, e)?.let(out::add); t += 66 } }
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
    @Test fun passingShapeDoesNothing() = assertEquals(emptyList<Move>(), hands(1200) { if (it < 200) Hand.of(Move.POINT_UP) else null })
    @Test fun droppedFrameDoesNotBreakHold() = assertEquals(listOf(Move.POINT_UP), hands(700) { if (it == 198) null else Hand.of(Move.POINT_UP) })
    @Test fun palmFiresOnce() = assertEquals(listOf(Move.PALM), hands(5000) { moved(.3f, .3f) })
    @Test fun raisingHandAndHoldingIsOnlyPalm() =
        assertEquals(listOf(Move.PALM), hands(2000) { moved(.3f, (.7f - it / 200f * .5f).coerceAtLeast(.2f)) })

    @Test fun sweepsInAllDirectionsWithoutTheWayBack() {
        val dirs = mapOf(Move.SWEEP_UP to Pt(0f, -1f), Move.SWEEP_DOWN to Pt(0f, 1f), Move.SWEEP_LEFT to Pt(-1f, 0f), Move.SWEEP_RIGHT to Pt(1f, 0f))
        for ((m, d) in dirs) assertEquals(listOf(m), hands(2500) {
            val s = when { it < 460 -> 0f; it < 760 -> (it - 460) / 300f; it < 1100 -> 1f; it < 1400 -> 1 - (it - 1100) / 300f; else -> 0f } * .4f
            moved(.4f + d.x * s, .4f + d.y * s)
        })
    }
    @Test fun aSecondSweepAfterRestCounts() {
        val r = HandReader()
        fun go(start: Int) = hands(1700, r, start) { val s = (it - start).let { x -> if (x < 460) 0f else ((x - 460) / 300f).coerceAtMost(1f) }; moved(.4f, .5f - s * .4f) }
        assertEquals(listOf(Move.SWEEP_UP), go(0)); hands(500, r, 1800) { null }; assertEquals(listOf(Move.SWEEP_UP), go(2400))
    }

    @Test fun normalBlinksAreIgnored() =
        assertEquals(emptyList<Move>(), eyes(1000 to open, 200 to Eyes(.8f, .8f), 2000 to open, 200 to Eyes(.8f, .8f), 1000 to open))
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
        assertEquals(emptyList<Move>(), eyes(1000 to open, 400 to open.copy(up = .8f), 500 to open))
        assertEquals(listOf(Move.LOOK_UP), eyes(1000 to open, 1200 to open.copy(up = .8f), 500 to open))
    }
    @Test fun turnedAwayFaceDoesNothing() = assertEquals(emptyList<Move>(), eyes(500 to open, 2000 to Eyes(.9f, .9f, facing = false)))
    @Test fun theNarrowerEyeIsTheShutOne() {
        assertEquals(.8f to .1f, EyeOutline.sided(.1f, .8f, openLeft = .05f, openRight = .3f))
        assertEquals(.1f to .8f, EyeOutline.sided(.1f, .8f, openLeft = .3f, openRight = .05f))
    }
    @Test fun everyMoveHasAnAct() = assertEquals(Move.entries.toSet(), defaultActs.keys)
}
