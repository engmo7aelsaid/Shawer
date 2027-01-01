package app.shawer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.shawer.core.EyeOutline
import app.shawer.core.Eyes
import app.shawer.core.Move
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the real models on real photos. */
@RunWith(AndroidJUnit4::class)
class SeerTest {
    private val inst = InstrumentationRegistry.getInstrumentation()

    private fun photo(name: String, flip: Boolean = false, turn: Float = 0f): Bitmap {
        val b = inst.context.assets.open("$name.jpg").use(BitmapFactory::decodeStream)
        val m = Matrix().apply { postRotate(turn); if (flip) postScale(-1f, 1f) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).copy(Bitmap.Config.ARGB_8888, true)
    }
    private fun shape(b: Bitmap) = Seer(inst.targetContext).use { it.hand(b, 1) }?.shape()

    @Test fun pointingUp() = assertEquals(Move.POINT_UP, shape(photo("pointing_up")))
    @Test fun victory() = assertEquals(Move.VICTORY, shape(photo("victory")))
    @Test fun thumbUp() = assertEquals(Move.THUMB_UP, shape(photo("thumb_up")))
    @Test fun thumbDown() = assertEquals(Move.THUMB_DOWN, shape(photo("thumb_up", turn = 180f)))
    @Test fun fist() = assertEquals(Move.FIST, shape(photo("fist")))
    @Test fun pointingDown() = assertEquals(Move.POINT_DOWN, shape(photo("pointing_up", turn = 180f)))

    /** The camera picture is not mirrored: a finger to the picture's left points to the person's right. */
    @Test fun sidesAreThePersonsOwn() {
        assertEquals(Move.POINT_LEFT, shape(photo("pointing_up", turn = 90f)))
        assertEquals(Move.POINT_RIGHT, shape(photo("pointing_up", turn = -90f)))
    }

    @Test fun faceIsReadAndOpen() {
        val e = eyes(photo("portrait"))
        assertNotNull(e); assertTrue("$e", e!!.facing && e.shutLeft < .5f && e.shutRight < .5f)
    }
    /** A calm face sets off none of the newer moves, and mirroring it swaps the side it looks to. */
    @Test fun calmFaceLooksAhead() {
        val e = eyes(photo("portrait"))!!; val m = eyes(photo("portrait", flip = true))!!
        android.util.Log.i("ShawerTest", "calm $e mirrored $m")
        assertTrue("$e", kotlin.math.abs(e.aside) < .4f && e.brow < .4f)
        assertEquals(e.aside, -m.aside, .2f)
        // Three seconds of that face.
        val all = Move.entries.filter { it.eye }.toSet(); val reader = app.shawer.core.EyeReader({ all })
        assertEquals(emptyList<Move>(), (0L..3000L step 33).mapNotNull { reader.read(it, e) })
    }
    /** Someone facing the camera has their right eye on the left of the unmirrored picture. */
    @Test fun rightEyePointsAreThePersonsRight() {
        val o = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build()).build()
        FaceLandmarker.createFromOptions(inst.targetContext, o).use { finder ->
            val face = finder.detect(BitmapImageBuilder(photo("portrait")).build()).faceLandmarks().first()
            assertTrue(EyeOutline.right.maxOf { face[it].x() } < EyeOutline.left.minOf { face[it].x() })
        }
    }
    @Test fun emptyPictureHasNothing() {
        val blank = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawColor(0xFF808080.toInt()) }
        assertNull(shape(blank)); assertNull(eyes(blank))
    }

    private fun eyes(b: Bitmap): Eyes? = Seer(inst.targetContext).use { it.face(b, 1)?.eyes }
}
