package app.shawer

import android.content.Context
import android.content.SharedPreferences
import app.shawer.core.Act
import app.shawer.core.Move
import app.shawer.core.Watch
import app.shawer.core.defaultActs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Pace(val factor: Float) { FAST(.65f), NORMAL(1f), CALM(1.6f) }

data class Settings(
    val watch: Watch = Watch.HAND,
    val acts: Map<Move, Act> = defaultActs,
    val pace: Pace = Pace.NORMAL,
    val buzz: Boolean = true,
    val bubble: Boolean = true,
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

    private inline fun <reified T : Enum<T>> pick(key: String, other: T) =
        enumValues<T>().firstOrNull { it.name == store.getString(key, null) } ?: other

    private inline fun SharedPreferences.edit(block: SharedPreferences.Editor.() -> Unit) = edit().apply(block).apply()

    fun load(context: Context) {
        store = context.getSharedPreferences("shawer", Context.MODE_PRIVATE)
        flow.value = Settings(
            watch = pick("watch", Watch.HAND),
            acts = defaultActs.mapValues { (m, a) -> pick("act.$m", a) },
            pace = pick("pace", Pace.NORMAL),
            buzz = store.getBoolean("buzz", true),
            bubble = store.getBoolean("bubble", true),
        )
    }

    fun save(s: Settings) {
        flow.value = s
        store.edit {
            putString("watch", s.watch.name); putString("pace", s.pace.name)
            putBoolean("buzz", s.buzz); putBoolean("bubble", s.bubble)
            for ((m, a) in s.acts) putString("act.$m", a.name)
        }
    }
}
