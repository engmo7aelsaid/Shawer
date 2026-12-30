package app.shawer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.shawer.core.Pinch
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinchTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun photo(name: String): Bitmap = inst.context.assets.open("$name.jpg").use(BitmapFactory::decodeStream).copy(Bitmap.Config.ARGB_8888, true)

    /** Drawn hands, through the real model and then the rule: a pinch presses once and a fist never does. */
    private fun presses(what: String, touch: Touch): Int = Seer(inst.targetContext).use { seer ->
        val pinch = Pinch { touch.grip }; var t = 1L; var n = 0
        fun show(name: String) { if (pinch.read(t, seer.hand(photo("pinch/$name"), t))) n++; t += 33 }
        // An open hand first, since that is how the finder gets hold of one.
        repeat(4) { show("V_loose_${what.substringAfter('_')}_0") }
        for (i in (0..8) + List(6) { 8 } + (8 downTo 0) + listOf(0, 0)) show("V_${what}_$i")
        n
    }
    @Test fun aPinchPressesOnce() {
        for (what in listOf("loose_tilt", "loose_front", "curl_front")) assertEquals(what, 1, presses(what, Touch.NORMAL))
        assertEquals(1, presses("loose_front", Touch.FIRM))
    }
    @Test fun aFistDoesNotPress() { for (touch in Touch.entries) assertEquals("$touch", 0, presses("fist_front", touch)) }
}
