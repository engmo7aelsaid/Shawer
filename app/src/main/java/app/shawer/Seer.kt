package app.shawer

import android.content.Context
import android.graphics.Bitmap
import app.shawer.core.EyeOutline
import app.shawer.core.Eyes
import app.shawer.core.Hand
import app.shawer.core.Pt
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker

/** Finds a hand and a face in upright, unmirrored front camera pictures. Runs on the phone, from bundled models. */
class Seer(private val context: Context) : AutoCloseable {
    private var hands: HandLandmarker? = null
    private var faces: FaceLandmarker? = null

    private fun base(model: String) = BaseOptions.builder().setModelAssetPath(model).build()

    fun hand(frame: Bitmap, t: Long): Hand? {
        val finder = hands ?: HandLandmarker.createFromOptions(
            context,
            HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base("hand_landmarker.task")).setRunningMode(RunningMode.VIDEO).setNumHands(1)
                .setMinHandDetectionConfidence(.6f).setMinHandPresenceConfidence(.6f).setMinTrackingConfidence(.5f)
                .build(),
        ).also { hands = it }
        val found = finder.detectForVideo(BitmapImageBuilder(frame).build(), t).landmarks().firstOrNull() ?: return null
        return Hand(found.map { it.mirrored(frame) })
    }

    fun eyes(frame: Bitmap, t: Long): Eyes? {
        val finder = faces ?: FaceLandmarker.createFromOptions(
            context,
            FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(base("face_landmarker.task")).setRunningMode(RunningMode.VIDEO).setNumFaces(1)
                .setOutputFaceBlendshapes(true).build(),
        ).also { faces = it }
        val result = finder.detectForVideo(BitmapImageBuilder(frame).build(), t)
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
        return Eyes(
            shutLeft = shutLeft, shutRight = shutRight,
            up = (s("eyeLookUpLeft") + s("eyeLookUpRight")) / 2,
            down = (s("eyeLookDownLeft") + s("eyeLookDownRight")) / 2,
            facing = turn in .22f..0.78f,
        )
    }

    private fun NormalizedLandmark.mirrored(frame: Bitmap) = Pt((1 - x()) * frame.width / frame.height, y())

    override fun close() {
        hands?.close(); faces?.close()
        hands = null; faces = null
    }
}
