package app.shawer

import android.content.Context
import android.graphics.Bitmap
import app.shawer.core.EyeOutline
import app.shawer.core.Eyes
import app.shawer.core.Hand
import app.shawer.core.Pt
import app.shawer.core.Pt3
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker

/** A face: what the eyes do, and the raw signs that tell where they look. */
class FaceSeen(val eyes: Eyes, val signs: FloatArray)

/** Finds a hand and a face in upright, unmirrored front camera pictures. Runs on the phone, from bundled models. */
class Seer(private val context: Context) : AutoCloseable {
    private var hands: HandLandmarker? = null
    private var faces: FaceLandmarker? = null

    private fun base(model: String) = BaseOptions.builder().setModelAssetPath(model).build()

    // The two finders are used from two threads, each finder always from one at a time.
    fun readyHands() = hands ?: HandLandmarker.createFromOptions(
            context,
            HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base("hand_landmarker.task")).setRunningMode(RunningMode.VIDEO).setNumHands(1)
                .setMinHandDetectionConfidence(.5f).setMinHandPresenceConfidence(.5f).setMinTrackingConfidence(.5f)
                .build(),
        ).also { hands = it }

    fun hand(frame: Bitmap, t: Long): Hand? {
        val found = readyHands().detectForVideo(BitmapImageBuilder(frame).build(), t)
        val flat = found.landmarks().firstOrNull() ?: return null
        val deep = found.worldLandmarks().firstOrNull()?.map { Pt3(it.x(), it.y(), it.z()) }
        return Hand(flat.map { it.mirrored(frame) }, deep)
    }

    fun readyFaces() = faces ?: FaceLandmarker.createFromOptions(
            context,
            FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(base("face_landmarker.task")).setRunningMode(RunningMode.VIDEO).setNumFaces(1)
                .setOutputFaceBlendshapes(true).build(),
        ).also { faces = it }

    fun face(frame: Bitmap, t: Long): FaceSeen? {
        val result = readyFaces().detectForVideo(BitmapImageBuilder(frame).build(), t)
        val face = result.faceLandmarks().firstOrNull() ?: return null
        val scores = result.faceBlendshapes().orElse(null)?.firstOrNull()?.associate { it.categoryName() to it.score() } ?: return null
        fun s(name: String) = scores[name] ?: 0f
        // The nose sits near the middle of the cheeks when the face looks at the phone.
        val turn = (face[1].x() - face[234].x()) / (face[454].x() - face[234].x()).let { if (it == 0f) 1f else it }
        val at = { i: Int -> face[i].mirrored(frame) }
        val (shutLeft, shutRight) = EyeOutline.sided(
            s("eyeBlinkLeft"), s("eyeBlinkRight"),
            openLeft = EyeOutline.openness(EyeOutline.left, at), openRight = EyeOutline.openness(EyeOutline.right, at),
        )
        val eyes = Eyes(
            shutLeft = shutLeft, shutRight = shutRight,
            up = (s("eyeLookUpLeft") + s("eyeLookUpRight")) / 2,
            down = (s("eyeLookDownLeft") + s("eyeLookDownRight")) / 2,
            brow = maxOf(s("browInnerUp"), (s("browOuterUpLeft") + s("browOuterUpRight")) / 2),
            facing = turn in .22f..0.78f,
            frown = (s("browDownLeft") + s("browDownRight")) / 2,
            aside = EyeOutline.aside(at),
            straight = turn in .36f..0.64f,
        )
        return FaceSeen(eyes, signs(at, eyes, (s("eyeLookInLeft") + s("eyeLookOutRight") - s("eyeLookOutLeft") - s("eyeLookInRight")) / 2))
    }

    /** Iris places inside the eyes, then how the head is turned and where it is. */
    private fun signs(at: (Int) -> Pt, eyes: Eyes, aside: Float): FloatArray {
        val out = ArrayList<Float>(13)
        for ((eye, iris) in listOf(EyeOutline.right to 468, EyeOutline.left to 473)) {
            val a = at(eye[0]); val axis = at(eye[1]) - a
            val wide = axis.length.coerceAtLeast(1e-4f)
            val v = at(iris) - a
            out += (v.x * axis.x + v.y * axis.y) / (wide * wide)
            out += (v.y * axis.x - v.x * axis.y) / (wide * wide)
            out += EyeOutline.openness(eye, at)
        }
        val across = at(454) - at(234); val tall = at(152) - at(10)
        val nose = at(1)
        out += eyes.up - eyes.down
        out += aside
        out += (nose - at(234)).let { it.x * across.x + it.y * across.y } / (across.length * across.length).coerceAtLeast(1e-6f)
        out += (nose - at(10)).let { it.x * tall.x + it.y * tall.y } / (tall.length * tall.length).coerceAtLeast(1e-6f)
        out += nose.x; out += nose.y; out += across.length
        return out.toFloatArray()
    }

    private fun NormalizedLandmark.mirrored(frame: Bitmap) = Pt((1 - x()) * frame.width / frame.height, y())

    override fun close() {
        hands?.close(); faces?.close()
        hands = null; faces = null
    }
}
