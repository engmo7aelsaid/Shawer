package app.shawer

import app.shawer.core.Hand
import app.shawer.core.Pinch
import app.shawer.core.Pt
import app.shawer.core.Pt3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plays back what the real hand model said about photos and about drawn hands that slowly pinch (curl: other
 * fingers folded, loose: other fingers out) or slowly make a fist, from three sides. Each line is a name, the joints in the picture, and the joints in depth.
 */
class PinchRulesTest {
    private class Row(val joints: List<Pt>, val deep: List<Pt3>) {
        val hand get() = Hand(joints, deep)
        fun to(o: Row, k: Float) = Row(joints.zip(o.joints) { a, b -> a + (b - a) * k }, deep.zip(o.deep) { a, b -> Pt3(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k, a.z + (b.z - a.z) * k) })
    }
    private val rows: Map<Pair<String, String>, List<Row?>> = javaClass.getResource("/hands.txt")!!.readText().trim().lines().map { line ->
        val p = line.split("|"); val (who, what, _) = p[0].split(" ")
        fun nums(s: String) = s.split(" ").map { it.split(",").map(String::toFloat) }
        (who to what) to if (p[1] == "-") null else Row(nums(p[1]).map { Pt(it[0], it[1]) }, nums(p[2]).map { Pt3(it[0], it[1], it[2]) })
    }.groupBy({ it.first }, { it.second })

    /** Open, close over some pictures, hold, open again. Gives how long after touching each press came. */
    private fun play(all: List<Row>, slow: Int, touch: Touch): List<Int> {
        val pinch = Pinch { touch.grip }; val out = ArrayList<Int>(); var t = 1000L; var touched = 0L
        fun show(r: Row) { if (pinch.read(t, r.hand)) out += (t - touched).toInt(); t += 33 }
        fun go(l: List<Row>) = l.zipWithNext { a, b -> for (k in 1..slow) show(a.to(b, k / slow.toFloat())) }
        touched = 1000L + 33 * (7 + (all.size - 1) * slow)
        repeat(8) { show(all.first()) }; go(all); repeat(8) { show(all.last()) }; go(all.reversed()); repeat(8) { show(all.first()) }
        return out
    }
    private fun runs(what: String, slow: Int, touch: Touch) = rows.filter { it.key.second == what && it.key.first != "photo" && null !in it.value }
        .map { it.key.first to play(it.value.filterNotNull(), slow, touch) }

    @Test fun pinchesPressOnce() = check(false)
    @Test fun fistsDoNot() = check(true)

    /** The fists the model reads as fists. From the side it often takes one for a pinch, and only the strict choice is safe there. */
    private fun check(fists: Boolean) {
        for (touch in Touch.entries) for (slow in 1..2) for (what in if (fists) listOf("fist") else listOf("curl", "loose")) {
            val r = runs(what, slow, touch); val hit = r.filter { it.second.isNotEmpty() }
            val said = "$touch closing in ${slow * 264} ms, $what: ${hit.size} of ${r.size}, ${hit.map { it.second[0] }.average().toInt()} ms after touching, ${hit.map { it.first }}"
            println("TABLE $said")
            assertTrue("twice: $said", r.all { it.second.size <= 1 })
            when {
                fists && touch == Touch.FIRM -> assertEquals(said, 0, hit.size)
                fists -> assertTrue(said, hit.all { it.first.endsWith("side") })
                what == "curl" && touch == Touch.FIRM -> assertEquals(said, 0, hit.size)
                else -> assertTrue(said, hit.size >= 8)
            }
            if (what == "loose") assertTrue(said, hit.all { it.second[0] <= 70 })
        }
    }

    /** Twenty readings of a photo of a real fist, turned and stretched. Coming from an open hand, none may press. */
    @Test fun aRealFistNeverPresses() {
        val open = rows["photo" to "pointing_up"]!!.filterNotNull(); val fist = rows["photo" to "fist"]!!.filterNotNull()
        assertTrue(fist.size >= 15 && open.size >= 15)
        for (touch in Touch.entries) for ((i, f) in fist.withIndex()) {
            val pinch = Pinch { touch.grip }; var t = 1000L
            repeat(6) { round -> val h = (if (round % 2 == 0) open[i % open.size] else f).hand; repeat(20) { assertTrue("$touch $i", !pinch.read(t, h)); t += 33 } }
        }
    }
}
