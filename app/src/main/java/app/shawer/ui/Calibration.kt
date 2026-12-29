package app.shawer.ui

import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.shawer.Prefs
import app.shawer.Scene
import app.shawer.Stage
import app.shawer.core.GazeModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentLinkedQueue

private val points = listOf(.5f to .5f, .1f to .08f, .9f to .08f, .9f to .5f, .1f to .5f, .1f to .92f, .5f to .92f, .9f to .92f, .5f to .08f)

/** Shows nine dots and learns how the eyes look at each. */
@Composable
fun Calibration(scene: Scene, doors: Doors, close: () -> Unit) {
    var step by remember { mutableIntStateOf(-1) }
    var filled by remember { mutableFloatStateOf(0f) }
    var stuck by remember { mutableStateOf(false) }
    val activity = LocalActivity.current
    val wasRunning = remember { Stage.scene.value.running }

    // Before the first frame, so a picture already being read does not move anything.
    val seen = remember { ConcurrentLinkedQueue<FloatArray>() }
    DisposableEffect(Unit) {
        val before = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        Stage.gazeListener = { seen += it }
        if (!wasRunning) doors.start()
        onDispose {
            Stage.gazeListener = null
            activity?.requestedOrientation = before
            if (!wasRunning) doors.stop()
        }
    }
    BackHandler(onBack = close)

    LaunchedEffect(step) {
        if (step !in points.indices) return@LaunchedEffect
        val (x, y) = points[step]
        filled = 0f; stuck = false
        // The eyes need a moment to arrive.
        delay(550)
        seen.clear()
        var waited = 0
        while (seen.size < NEED) { delay(40); waited += 40; filled = seen.size.toFloat() / NEED; if (waited > 5000) stuck = true }
        samples += seen.take(NEED).map { GazeModel.Sample(it, x, y) }
        if (step < points.lastIndex) { step++; return@LaunchedEffect }
        val (model, miss) = withContext(Dispatchers.Default) { GazeModel.fit(samples) to GazeModel.miss(samples) }
        if (model != null) Prefs.save(Prefs.now.copy(gaze = model, gazeMiss = miss, aim = app.shawer.Aim.EYE, pointer = true))
        samples.clear()
        close()
    }

    Box(Modifier.fillMaxSize().background(paints.blue)) {
        if (step < 0) Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("ضبط العين على الشاشة", style = Type.sign, color = Color.White, textAlign = TextAlign.Center)
            Text("هتظهر 9 نقط ورا بعض. المطلوب النظر لكل نقطة لحد ما الدايرة تكمل، والراس ثابت والتليفون في وضع الاستخدام العادي.",
                Modifier.padding(vertical = 16.dp), color = Color.White, textAlign = TextAlign.Center)
            Text(when {
                scene.trouble != null -> "تعذّر فتح الكاميرا. اقفل أي تطبيق بيستخدمها وارجع هنا."
                scene.eyes == null -> "الوش لسه مش ظاهر للكاميرا"
                else -> "الوش ظاهر، كله جاهز"
            }, Modifier.padding(bottom = 16.dp), style = Type.head, color = if (scene.eyes == null) paints.yellow else Color.White, textAlign = TextAlign.Center)
            Go("بدء الضبط", if (scene.eyes == null) paints.gray else paints.green) { if (scene.eyes != null) { samples.clear(); step = 0 } }
            Spacer(Modifier.height(10.dp))
            Go("إلغاء", Color.White, paints.night, act = close)
        } else {
            val (x, y) = points[step]
            val yellow = paints.yellow
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "نقطة ${step + 1} من ${points.size}" }) {
                val at = Offset(size.width * x, size.height * y); val r = 22.dp.toPx()
                drawCircle(Color.White.copy(alpha = .35f), r, at, style = Stroke(5.dp.toPx()))
                drawArc(yellow, -90f, 360f * filled, false, at - Offset(r, r), androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke(5.dp.toPx()))
                drawCircle(Color.White, 6.dp.toPx(), at)
            }
            if (stuck) Text("الوش مش ظاهر كفاية. قرّب التليفون أو زوّد النور.", Modifier.align(Alignment.Center).padding(24.dp).padding(top = 120.dp), style = Type.head, color = yellow, textAlign = TextAlign.Center)
        }
    }
}

private const val NEED = 18
private val samples = ArrayList<GazeModel.Sample>()
