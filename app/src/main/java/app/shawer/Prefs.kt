package app.shawer

import android.content.Context
import android.content.SharedPreferences
import app.shawer.core.Act
import app.shawer.core.GazeModel
import app.shawer.core.Grip
import app.shawer.core.Move
import app.shawer.core.defaultActs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Pace(val factor: Float) { FAST(.6f), NORMAL(1f), CALM(2.2f) }

enum class Aim { FINGER, EYE }

/** What counts as thumb and index touching. */
enum class Touch(val grip: Grip) { LIGHT(Grip(.47f)), NORMAL(Grip(.40f)), FIRM(Grip(.36f, openOnly = true)) }

/** InstaPay, WE Pay and Ana Vodafone refuse to work while any accessibility service is on. */
val defaultQuietApps = setOf("com.egyptianbanks.instapay", "com.TE.WEWallet", "com.emeint.android.myservices")

data class Settings(
    val hand: Boolean = true,
    val face: Boolean = false,
    /** The pointer on the screen, and what moves it. */
    val pointer: Boolean = false,
    val aim: Aim = Aim.FINGER,
    val touch: Touch = Touch.NORMAL,
    val gaze: GazeModel? = null,
    /** How far off the pointer usually was at calibration, as a fraction of the screen. */
    val gazeMiss: Float = 1f,
    val acts: Map<Move, Act> = defaultActs,
    val pace: Pace = Pace.NORMAL,
    val buzz: Boolean = true,
    val bubble: Boolean = true,
    /** While one of these is open, our accessibility service is off. */
    val quietApps: Set<String> = defaultQuietApps,
)

object Prefs {
    private lateinit var store: SharedPreferences
    private val flow = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = flow
    val now get() = flow.value

    var bubbleX: Int
        get() = store.getInt("x", 24)
        set(v) = store.edit { putInt("x", v) }
    var bubbleY: Int
        get() = store.getInt("y", 240)
        set(v) = store.edit { putInt("y", v) }

    /** Outlives the app, so that the service is not forgotten when the system ends the app. */
    var away: String?
        get() = store.getString("away", null)
        set(v) = store.edit { putString("away", v) }

    private inline fun <reified T : Enum<T>> pick(key: String, other: T) =
        enumValues<T>().firstOrNull { it.name == store.getString(key, null) } ?: other

    private inline fun SharedPreferences.edit(block: SharedPreferences.Editor.() -> Unit) = edit().apply(block).apply()

    fun load(context: Context) {
        store = context.getSharedPreferences("shawer", Context.MODE_PRIVATE)
        flow.value = Settings(
            // Version 1.0 kept one choice called watch.
            hand = store.getBoolean("hand", store.getString("watch", "HAND") != "EYE"),
            face = store.getBoolean("face", store.getString("watch", "HAND") != "HAND"),
            pointer = store.getBoolean("pointer", false),
            aim = pick("aim", Aim.FINGER),
            touch = pick("touch", Touch.NORMAL),
            gaze = GazeModel.parse(store.getString("gaze", null)),
            gazeMiss = store.getFloat("gazeMiss", 1f),
            acts = defaultActs.mapValues { (m, a) -> pick("act.$m", a) },
            pace = pick("pace", Pace.NORMAL),
            buzz = store.getBoolean("buzz", true),
            bubble = store.getBoolean("bubble", true),
            quietApps = store.getStringSet("quietApps", null)?.toSet() ?: defaultQuietApps,
        )
    }

    fun save(s: Settings) {
        flow.value = s
        store.edit {
            putBoolean("hand", s.hand); putBoolean("face", s.face); putString("pace", s.pace.name)
            putBoolean("pointer", s.pointer); putString("aim", s.aim.name); putString("touch", s.touch.name)
            putString("gaze", s.gaze?.write()); putFloat("gazeMiss", s.gazeMiss)
            putBoolean("buzz", s.buzz); putBoolean("bubble", s.bubble)
            putStringSet("quietApps", s.quietApps)
            for ((m, a) in s.acts) putString("act.$m", a.name)
        }
    }
}
