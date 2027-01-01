package app.shawer

import app.shawer.core.Act
import app.shawer.core.Eyes
import app.shawer.core.Hand
import app.shawer.core.Move
import app.shawer.core.Spot
import kotlinx.coroutines.flow.MutableStateFlow

/** A gesture that was just understood. The number tells two equal ones in a row apart. */
data class Cue(val move: Move, val act: Act, val number: Int)

enum class Trouble { CAMERA, MODEL }

data class Scene(
    val running: Boolean = false,
    /** Width over height of the camera picture. */
    val aspect: Float = .75f,
    val paused: Boolean = false,
    val hand: Hand? = null,
    val eyes: Eyes? = null,
    val progress: Float = 0f,
    val cue: Cue? = null,
    val trouble: Trouble? = null,
)

/** What is happening right now, shared by the camera, the floating shadow and the app screen. */
object Stage {
    val scene = MutableStateFlow(Scene())
    val puppeteerReady = MutableStateFlow(false)

    /** The app for which we turned our accessibility service off, until it is back on. */
    val away = MutableStateFlow<String?>(null)

    val spot = MutableStateFlow<Spot?>(null)

    /** Gets the raw signs of the eyes during calibration. */
    @Volatile var gazeListener: ((FloatArray) -> Unit)? = null

    /** While our own screen is open, gestures are shown but not carried out. */
    val rehearsal = MutableStateFlow(false)
}
