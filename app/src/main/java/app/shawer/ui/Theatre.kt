package app.shawer.ui

import android.graphics.RectF
import android.provider.Settings.Global
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.shawer.*
import app.shawer.R
import app.shawer.core.*
import kotlinx.coroutines.delay

private val Cloth = Color(0xFFFFB52E)
private val Lamp = Color(0xFFFFEDC2)
private val Ink = Color(0xFF2B0F3A)
private val Velvet = Color(0xFF43205A)
private val Madder = Color(0xFFC9243F)

private val Poster = FontFamily(Font(R.font.lalezar))
private val Plain = FontFamily(Font(R.font.almarai), Font(R.font.almarai_bold, FontWeight.Bold))

private val big = TextStyle(fontFamily = Poster, fontSize = 26.sp, lineHeight = 36.sp)
private val head = TextStyle(fontFamily = Poster, fontSize = 21.sp, lineHeight = 30.sp)
private val body = TextStyle(fontFamily = Plain, fontSize = 15.sp, lineHeight = 24.sp)

@Composable
fun Theatre(
    cameraReady: Boolean, askCamera: () -> Unit, openAccess: () -> Unit, openAppPage: () -> Unit,
    start: () -> Unit, stop: () -> Unit,
) {
    val scene by Stage.scene.collectAsState()
    val settings by Prefs.settings.collectAsState()
    val ready by Stage.puppeteerReady.collectAsState()
    var choosing by remember { mutableStateOf<Move?>(null) }

    val colors = darkColorScheme(
        primary = Cloth, onPrimary = Ink, surface = Ink, onSurface = Lamp, surfaceContainerLow = Velvet,
        onSurfaceVariant = Lamp, background = Ink, onBackground = Lamp, outline = Lamp)
    MaterialTheme(colors) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalContentColor provides Lamp, LocalTextStyle provides body) {
            val floor: @Composable (Modifier) -> Unit = { m ->
                Column(m.background(Ink).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 20.dp)) {
                    Floor(scene, settings, cameraReady, ready, askCamera, openAccess, openAppPage, start, stop) { choosing = it }
                    Spacer(Modifier.navigationBarsPadding().height(28.dp))
                }
            }
            val wide = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
            if (wide) Row(Modifier.fillMaxSize().background(Ink)) {
                Screen(scene, settings.watch, Modifier.weight(1f).fillMaxHeight())
                floor(Modifier.weight(1.2f).fillMaxHeight().statusBarsPadding())
            } else Column(Modifier.fillMaxSize().background(Ink)) {
                Screen(scene, settings.watch, Modifier.fillMaxWidth().weight(.42f))
                floor(Modifier.fillMaxWidth().weight(.58f))
            }
            choosing?.let { move -> ActSheet(move, settings) { choosing = null } }
        }
    }
}

/** The lit cloth. The lamp behind it is on only while the camera is. */
@Composable
private fun Screen(scene: Scene, watch: Watch, modifier: Modifier) {
    val lit = scene.running && !scene.paused
    val middle by animateColorAsState(if (lit) Color(0xFFFFE08A) else Color(0xFFE59A2C), tween(500), label = "lamp")
    val edge by animateColorAsState(if (lit) Color(0xFFFFA915) else Color(0xFFC87A1E), tween(500), label = "edge")
    val puppet = remember { Puppet() }

    var shown by remember { mutableStateOf<Cue?>(null) }
    val first = remember { scene.cue?.number }
    LaunchedEffect(scene.cue?.number) {
        if (scene.cue != null && scene.cue.number != first) { shown = scene.cue; delay(1600); shown = null }
    }

    // Before the start, a puppet shows some of the moves.
    val context = LocalContext.current
    val moving = remember { Global.getFloat(context.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    val samples = remember(watch) {
        val h = listOf(Move.POINT_UP, Move.PALM, Move.POINT_DOWN, Move.VICTORY, Move.THUMB_UP)
        val e = listOf(Move.WINK_RIGHT, Move.LOOK_UP, Move.WINK_LEFT)
        when (watch) { Watch.HAND -> h; Watch.EYE -> e; Watch.BOTH -> listOf(h[0], e[0], h[1], e[1]) }
    }
    var turn by remember(samples) { mutableIntStateOf(0) }
    LaunchedEffect(lit, samples) { while (!lit && moving) { delay(1800); turn++ } }
    val sample = samples[turn % samples.size]

    val words = when {
        shown != null -> shown!!.move.label
        scene.paused -> "استراحة"
        !scene.running -> sample.label
        scene.hand == null && scene.eyes == null -> when (watch) {
            Watch.HAND -> "الإيد قدّام الكاميرا"
            Watch.EYE -> "الوش قدّام الكاميرا"
            Watch.BOTH -> "الإيد أو الوش قدّام الكاميرا"
        }
        else -> ""
    }
    val under = when {
        shown != null -> shown!!.act.label
        scene.running && !scene.paused -> "بروفة: الحركات بتتنفّذ لما تفتح تطبيق تاني"
        scene.paused -> "لمسة على الظل العايم للتكملة"
        else -> ""
    }

    Box(modifier.background(Brush.radialGradient(listOf(middle, edge)))) {
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            val box = RectF(0f, 0f, size.width, size.height)
            val room = RectF(size.width * .2f, 74.dp.toPx(), size.width * .8f, size.height - 78.dp.toPx())
            val ink = Ink.toArgb(); val light = middle.toArgb()
            drawIntoCanvas { c ->
                val n = c.nativeCanvas
                val hand = scene.hand; val eyes = scene.eyes
                when {
                    hand != null -> puppet.live(n, hand, box, scene.aspect, ink, light)
                    eyes != null -> puppet.eyes(n, eyes, room, ink, light)
                    else -> {
                        val still = if (lit) if (watch == Watch.EYE) Move.LOOK_UP else Move.PALM else sample
                        n.saveLayerAlpha(box, if (lit) 70 else 255)
                        if (still.eye) puppet.eyes(n, Puppet.eyesOf(still), room, ink, light)
                        else puppet.fitted(n, Hand.of(still), room, ink, light, true)
                        n.restore()
                    }
                }
            }
            if (scene.progress > 0f && lit) drawRect(Madder, topLeft = androidx.compose.ui.geometry.Offset(size.width * (1 - scene.progress), size.height - 6.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(size.width * scene.progress, 6.dp.toPx()))
        }
        Text("شاوِر", Modifier.statusBarsPadding().padding(horizontal = 20.dp).semantics { heading() },
            color = Ink, fontFamily = Poster, fontSize = 40.sp, lineHeight = 56.sp)
        if (words.isNotEmpty() || under.isNotEmpty()) Column(
            Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(10.dp)).background(Ink)
                .padding(horizontal = 16.dp, vertical = 6.dp).semantics(mergeDescendants = true) { if (lit) liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (words.isNotEmpty()) Text(words, style = head, color = Cloth, textAlign = TextAlign.Center)
            if (under.isNotEmpty()) Text(under, fontSize = 13.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Floor(
    scene: Scene, s: Settings, cameraReady: Boolean, ready: Boolean,
    askCamera: () -> Unit, openAccess: () -> Unit, openAppPage: () -> Unit,
    start: () -> Unit, stop: () -> Unit, choose: (Move) -> Unit,
) {
    scene.trouble?.let {
        Text(
            if (it == Trouble.CAMERA) "تعذّر فتح الكاميرا الأمامية. ممكن يكون تطبيق تاني بيستخدمها: اقفله وابدأ من جديد."
            else "تعذّر تشغيل التعرّف على الحركة. ابدأ من جديد، ولو اتكرر أعد تشغيل التليفون.",
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Madder).padding(14.dp), color = Color.White)
        Spacer(Modifier.height(16.dp))
    }
    if (!cameraReady) Step(
        "إذن الكاميرا",
        "الكاميرا الأمامية بتشوف حركتك. الصورة بتتحلّل على التليفون ومش بتتحفظ، والتطبيق مالوش إذن إنترنت.",
        "السماح بالكاميرا", askCamera)
    else {
        Big(if (scene.running) "إيقاف" else "تشغيل التحكّم", if (scene.running) Velvet else Madder, Color.White) { if (scene.running) stop() else start() }
        if (!ready) {
            Spacer(Modifier.height(20.dp))
            Step(
                "إذن اللمس بدالك",
                "عشان الحركة تتنفّذ في يوتيوب وغيره، شاوِر محتاج خدمة إمكانية الوصول (Accessibility). الخدمة بتسحب وتلمس بس، ومش بتقرا اللي على الشاشة. اختار شاوِر من القائمة وشغّله.",
                "فتح إعدادات إمكانية الوصول", openAccess)
            Text(
                "لو ظهرت رسالة «إعداد مقيّد»: افتح صفحة التطبيق، ومن قائمة النقط التلاتة اختار «السماح بالإعدادات المقيّدة»، وارجع للخطوة دي.",
                Modifier.padding(top = 12.dp), fontSize = 14.sp)
            TextButton(openAppPage, contentPadding = PaddingValues(0.dp)) { Text("فتح صفحة التطبيق", style = head, fontSize = 17.sp) }
        }
    }
    Spacer(Modifier.height(24.dp))
    Choice("المتابعة بإيه", Watch.entries, s.watch, { it.label }) { Prefs.save(s.copy(watch = it)) }

    if (s.watch.hand) Moves("حركات الإيد", s, false, choose)
    if (s.watch.eye) {
        Moves("حركات العين", s, true, choose)
        Text("العين محتاجة نور كويس والوش قدّام الشاشة. الرمش العادي مش بيتحسب.", fontSize = 14.sp)
    }

    Spacer(Modifier.height(24.dp))
    Choice("سرعة الاستجابة", Pace.entries, s.pace, { when (it) { Pace.FAST -> "سريعة"; Pace.NORMAL -> "عادية"; Pace.CALM -> "هادية" } }) {
        Prefs.save(s.copy(pace = it))
    }
    Text("الهادية بتستنى الحركة تثبت أكتر، فالأوامر اللي بالغلط بتقل.", Modifier.padding(top = 8.dp), fontSize = 14.sp)
    Spacer(Modifier.height(12.dp))
    Toggle("هزّة مع كل أمر", s.buzz) { Prefs.save(s.copy(buzz = it)) }
    Toggle("الظل العايم فوق التطبيقات", s.bubble) { Prefs.save(s.copy(bubble = it)) }
    if (s.acts != defaultActs) TextButton({ Prefs.save(s.copy(acts = defaultActs)) }, contentPadding = PaddingValues(0.dp)) {
        Text("استرجاع الأوامر الأصلية", style = head, fontSize = 17.sp)
    }
}

@Composable
private fun Step(title: String, why: String, button: String, act: () -> Unit) {
    Text(title, Modifier.semantics { heading() }, style = big, color = Cloth)
    Text(why, Modifier.padding(bottom = 14.dp))
    Big(button, Cloth, Ink, act)
}

@Composable
private fun Big(label: String, back: Color, front: Color, act: () -> Unit) = Button(
    act, Modifier.fillMaxWidth().heightIn(min = 60.dp), shape = RoundedCornerShape(14.dp),
    colors = ButtonDefaults.buttonColors(back, front),
) { Text(label, style = head, textAlign = TextAlign.Center) }

@Composable
private fun <T> Choice(title: String, all: List<T>, now: T, name: (T) -> String, pick: (T) -> Unit) {
    Text(title, Modifier.semantics { heading() }, style = head, color = Cloth)
    Row(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Velvet).padding(4.dp).selectableGroup()) {
        for (one in all) {
            val on = one == now
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) Cloth else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { pick(one) }.heightIn(min = 48.dp).padding(6.dp),
                Alignment.Center,
            ) { Text(name(one), color = if (on) Ink else Lamp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun Moves(title: String, s: Settings, eye: Boolean, choose: (Move) -> Unit) {
    Text(title, Modifier.padding(top = 26.dp, bottom = 4.dp).semantics { heading() }, style = head, color = Cloth)
    val puppet = remember { Puppet() }
    for (move in Move.entries.filter { it.eye == eye }) {
        val act = s.acts[move] ?: Act.NONE
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "تغيير الأمر", role = Role.Button) { choose(move) }
                .padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)).background(if (act == Act.NONE) Color(0xFF8A5A86) else Cloth)) {
                val pad = 6.dp.toPx()
                val box = RectF(pad, pad, size.width - pad, size.height - pad)
                val light = (if (act == Act.NONE) Color(0xFF8A5A86) else Cloth).toArgb()
                drawIntoCanvas {
                    if (move.eye) puppet.eyes(it.nativeCanvas, Puppet.eyesOf(move), box, Ink.toArgb(), light)
                    else puppet.fitted(it.nativeCanvas, Hand.of(move), box, Ink.toArgb(), light, false)
                }
                sweepMark(move)?.let { d ->
                    // Two speed lines trail behind a palm that travels.
                    val c = center
                    for (side in listOf(-1, 1)) {
                        val a = c + androidx.compose.ui.geometry.Offset(-d.x * size.width * .46f + d.y * side * size.width * .2f, -d.y * size.height * .46f + d.x * side * size.height * .2f)
                        drawLine(Madder, a, a + androidx.compose.ui.geometry.Offset(d.x, d.y) * (size.width * .22f), 3.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
            }
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(move.label, fontWeight = FontWeight.Bold)
                Text(act.label, color = if (act == Act.NONE) Lamp.copy(alpha = .75f) else Cloth, fontSize = 14.sp)
            }
        }
    }
}

private fun sweepMark(m: Move) = when (m) {
    Move.SWEEP_UP -> Pt(0f, -1f); Move.SWEEP_DOWN -> Pt(0f, 1f)
    Move.SWEEP_LEFT -> Pt(-1f, 0f); Move.SWEEP_RIGHT -> Pt(1f, 0f)
    else -> null
}

@Composable
private fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set).heightIn(min = 54.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), fontWeight = FontWeight.Bold)
    Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = Cloth, checkedThumbColor = Ink, uncheckedTrackColor = Velvet, uncheckedThumbColor = Lamp, uncheckedBorderColor = Lamp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActSheet(move: Move, s: Settings, close: () -> Unit) {
    ModalBottomSheet(close, containerColor = Velvet, contentColor = Lamp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).selectableGroup()) {
            Text("أمر «${move.label}»", Modifier.padding(bottom = 6.dp).semantics { heading() }, style = head, color = Cloth)
            for (act in Act.entries) {
                val on = s.acts[move] == act
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) Cloth else Color.Transparent)
                        .selectable(on, role = Role.RadioButton) { Prefs.save(s.copy(acts = s.acts + (move to act))); close() }
                        .heightIn(min = 50.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text(act.label, color = if (on) Ink else Lamp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal) }
            }
        }
    }
}
