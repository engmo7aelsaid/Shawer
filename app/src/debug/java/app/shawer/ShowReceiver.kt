package app.shawer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import java.io.File
import kotlin.concurrent.thread

/** Holds pictures in front of the camera, for trying the app on an emulator. Several, with commas, play as a film. No file takes them away. */
class ShowReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val names = i.getStringExtra("file")?.split(",") ?: run { WatchService.staged = null; return }
        val ms = i.getIntExtra("ms", 66).toLong()
        thread {
            val known = names.distinct().associateWith { BitmapFactory.decodeFile(File(c.filesDir, it).path) }
            for (n in names) { WatchService.staged = known[n]; Thread.sleep(ms) }
        }
    }
}
