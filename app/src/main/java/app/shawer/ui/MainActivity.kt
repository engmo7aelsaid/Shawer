package app.shawer.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import app.shawer.Access
import app.shawer.PuppeteerService
import app.shawer.Stage
import app.shawer.WatchService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private val camera = mutableStateOf(false)
    private val rights = mutableStateOf(Rights())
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
        enableEdgeToEdge()
        setContent {
            Road(camera.value, rights.value, Doors(
                askCamera = {
                    ask.launch(buildList {
                        add(Manifest.permission.CAMERA)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }.toTypedArray())
                },
                openAccess = { open(Access.page(this)) },
                openUsage = { open(Access.usagePage(this)) },
                touch = { on -> if (on) Access.turnOn(this) else Access.turnOff() },
                openQuietly = ::openQuietly,
                openAppPage = ::openAppPage,
                start = { WatchService.start(this) },
                stop = { WatchService.stop(this) },
                resume = { WatchService.toggle(this) },
            ))
        }
    }

    private fun check() {
        camera.value = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        rights.value = Rights(Access.canSwitch(this), Access.canSeeApps(this))
    }

    /** The app starts only after our service is off, so its first check already passes. */
    private fun openQuietly(app: String) {
        val intent = packageManager.getLaunchIntentForPackage(app) ?: return
        lifecycleScope.launch {
            PuppeteerService.instance?.let { it.stepAside(app); withTimeoutOrNull(1500) { Stage.puppeteerReady.first { on -> !on } } }
            open(intent)
        }
    }
    private fun openAppPage() = open(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    private fun open(i: Intent) = try { startActivity(i) } catch (_: ActivityNotFoundException) { }

    override fun onResume() {
        super.onResume()
        check()
        // Whoever is here has left the other app.
        if (Stage.away.value != null) Access.turnOn(this)
        Stage.rehearsal.value = true
        // Nobody touches the screen while practising.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onPause() {
        Stage.rehearsal.value = false
        super.onPause()
    }
}
