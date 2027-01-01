package app.shawer

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.load(this)
        Stage.away.value = Prefs.away
    }
}
