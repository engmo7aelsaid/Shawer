package app.shawer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import java.io.File

/** Holds a picture in front of the camera, for trying the app on an emulator. No file takes it away. */
class ShowReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        WatchService.staged = i.getStringExtra("file")?.let { BitmapFactory.decodeFile(File(c.filesDir, it).path) }
    }
}
