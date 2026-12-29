package app.shawer.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import app.shawer.Stage
import app.shawer.WatchService

class MainActivity : ComponentActivity() {
    private val camera = mutableStateOf(false)
    private var askedBefore = false

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val before = camera.value
        check()
        // The system stops showing its question after two refusals, so the way left is the app's page.
        if (!before && !camera.value && askedBefore && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) openAppPage()
        askedBefore = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            Theatre(
                cameraReady = camera.value,
                askCamera = {
                    ask.launch(buildList {
                        add(Manifest.permission.CAMERA)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }.toTypedArray())
                },
                openAccess = { open(Intent(ACTION_ACCESSIBILITY_SETTINGS)) },
                openAppPage = ::openAppPage,
                start = { WatchService.start(this) },
                stop = { WatchService.stop(this) },
            )
        }
    }

    private fun check() { camera.value = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED }
    private fun openAppPage() = open(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    private fun open(i: Intent) = try { startActivity(i) } catch (_: ActivityNotFoundException) { }

    override fun onResume() {
        super.onResume()
        check()
        Stage.rehearsal = true
        // Nobody touches the screen while practising.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onPause() {
        Stage.rehearsal = false
        super.onPause()
    }
}
