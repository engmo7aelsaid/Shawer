package app.shawer.ui

import android.graphics.RectF
import android.provider.Settings.Global
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.shawer.*
import app.shawer.R
import app.shawer.core.*
import kotlinx.coroutines.delay

/** What the screens ask the activity to do. */
class Doors(
    val askCamera: () -> Unit, val openAccess: () -> Unit, val openUsage: () -> Unit,
    /** Turns our accessibility service on or off. */
    val touch: (Boolean) -> Unit,
    /** Opens an app after turning the service off. */
    val openQuietly: (String) -> Unit,
    val openAppPage: () -> Unit, val start: () -> Unit, val stop: () -> Unit, val resume: () -> Unit,
)

/** The two permissions behind turning the service back on by itself. */
data class Rights(val switch: Boolean = false, val seeApps: Boolean = false)

private enum class Page(val label: String, val icon: Int) {
    CONTROL("التحكّم", R.drawable.ic_control), MOVES("الحركات", R.drawable.ic_moves), OPTIONS("الإعدادات", R.drawable.ic_options)
}

@Composable
fun Road(cameraReady: Boolean, rights: Rights, doors: Doors) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    RoadTheme {
        val scene by Stage.scene.collectAsState()
        val s by Prefs.settings.collectAsState()
        val ready by Stage.puppeteerReady.collectAsState()
        var page by rememberSaveable { mutableStateOf(Page.CONTROL) }
        var learning by rememberSaveable { mutableStateOf(false) }
        var choosing by rememberSaveable { mutableStateOf(false) }
        BackHandler(page != Page.CONTROL && !learning && !choosing) { page = Page.CONTROL }

        if (learning) Calibration(scene, doors) { learning = false }
        else if (choosing) QuietApps(s, rights, doors) { choosing = false }
        else Column(Modifier.fillMaxSize().background(paints.ground)) {
            Box(Modifier.weight(1f).statusBarsPadding()) {
                when (page) {
                    Page.CONTROL -> ControlPage(scene, s, cameraReady, ready, rights, doors) { learning = true }
                    Page.MOVES -> MovesPage(s)
                    Page.OPTIONS -> OptionsPage(s, cameraReady, ready, rights, doors, { choosing = true }) { learning = true }
                }
            }
            Row(Modifier.fillMaxWidth().background(paints.panel).navigationBarsPadding().selectableGroup()) {
                for (p in Page.entries) {
                    val on = p == page
                    Column(
                        Modifier.weight(1f).selectable(on, role = Role.Tab) { page = p }.heightIn(min = 64.dp).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) paints.blue else Color.Transparent).padding(horizontal = 18.dp, vertical = 3.dp)) {
                            Icon(painterResource(p.icon), null, Modifier.size(24.dp), tint = if (on) Color.White else paints.soft)
                        }
                        Text(p.label, Modifier.padding(top = 2.dp), style = Type.head, fontSize = 13.sp, lineHeight = 23.sp, color = if (on) paints.ink else paints.soft)
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlPage(scene: Scene, s: Settings, cameraReady: Boolean, ready: Boolean, rights: Rights, doors: Doors, learn: () -> Unit) {
    val wide = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Board(scene, s, Modifier.weight(1f).fillMaxHeight().padding(vertical = 12.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) { Controls(scene, s, cameraReady, ready, rights, doors, learn) }
    } else BoxWithConstraints {
        val room = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Title("شاوِر", Modifier.padding(vertical = 10.dp))
            Board(scene, s, Modifier.fillMaxWidth().height((room * .46f).coerceAtLeast(250.dp)))
            Spacer(Modifier.height(14.dp))
            Controls(scene, s, cameraReady, ready, rights, doors, learn)
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The big sign. It mirrors the hand or the face, and turns yellow when a move is understood. */
@Composable
private fun Board(scene: Scene, s: Settings, modifier: Modifier) {
    val on = scene.running && !scene.paused
    val sign = remember { Sign() }
    var hit by remember { mutableStateOf<Cue?>(null) }
    val first = remember { scene.cue?.number }
    LaunchedEffect(scene.cue?.number) {
        if (scene.cue != null && scene.cue.number != first) { hit = scene.cue; delay(1100); hit = null }
    }
    // Before the start, the sign shows some of the moves.
    val context = LocalContext.current
    val moving = remember { Global.getFloat(context.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    val samples = remember(s.hand, s.face) {
        buildList {
            if (s.hand || !s.face) { add(Move.POINT_UP); add(Move.PALM); add(Move.SWEEP_UP) }
            if (s.face) { add(Move.WINK_RIGHT); add(Move.BROW_UP) }
            if (s.hand) add(Move.THUMB_UP)
        }
    }
    var turn by remember(samples) { mutableIntStateOf(0) }
    LaunchedEffect(on, samples) { while (!on && moving) { delay(2000); turn++ } }
    val sample = samples[turn % samples.size]

    val cue = hit
    val seen = scene.hand != null || scene.eyes != null
    val back = when { cue != null -> paints.yellow; scene.paused -> paints.gray; else -> paints.blue }
    val mark = if (cue != null) paints.night else Color.White
    val top = when {
        cue != null -> cue.act.label
        scene.paused -> "استراحة"
        !scene.running -> sample.label
        seen -> "بروفة"
        s.hand && s.face -> "الإيد أو الوش قدّام الكاميرا"
        s.face -> "الوش قدّام الكاميرا"
        else -> "الإيد قدّام الكاميرا"
    }
    val under = when {
        cue != null -> cue.move.label
        scene.paused -> "الكاميرا مقفولة"
        !scene.running -> (s.acts[sample] ?: Act.NONE).label
        else -> "الأوامر بتتنفّذ في التطبيقات التانية"
    }
    Column(modifier.clip(RoundedCornerShape(26.dp)).background(back).drawKeyline(mark).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth().clearAndSetSemantics { }) {
            val all = RectF(0f, 0f, size.width, size.height)
            val room = RectF(all).apply { inset(size.width * .16f, size.height * .06f) }
            val m = mark.toArgb(); val b = back.toArgb()
            drawIntoCanvas {
                val n = it.nativeCanvas
                val hand = scene.hand; val eyes = scene.eyes
                n.save(); n.clipRect(all)
                when {
                    cue != null -> sign.move(n, cue.move, room, m, b)
                    on && hand != null -> sign.live(n, hand, all, scene.aspect, m, b)
                    on && eyes != null -> sign.face(n, eyes, room, m)
                    else -> {
                        n.saveLayerAlpha(all, if (on) 95 else 255)
                        sign.move(n, if (!on) sample else if (s.hand) Move.PALM else Move.LOOK_UP, room, m, b)
                        n.restore()
                    }
                }
                n.restore()
            }
        }
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { if (on) liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(top, style = Type.sign, color = mark, textAlign = TextAlign.Center)
            Text(under, style = Type.body, color = mark, textAlign = TextAlign.Center)
        }
    }
}

private fun Modifier.drawKeyline(color: Color, inset: Dp = 8.dp, radius: Dp = 19.dp, width: Dp = 3.dp) = drawBehindKeyline(color, inset, radius, width)

@Composable
private fun Controls(scene: Scene, s: Settings, cameraReady: Boolean, ready: Boolean, rights: Rights, doors: Doors, learn: () -> Unit) {
    scene.trouble?.let {
        Text(
            if (it == Trouble.CAMERA) "تعذّر فتح الكاميرا الأمامية. ممكن يكون تطبيق تاني بيستخدمها: اقفله وابدأ من جديد."
            else "تعذّر تشغيل التعرّف على الحركة. ابدأ من جديد، ولو اتكرر أعد تشغيل التليفون.",
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(paints.yellow).padding(14.dp), color = paints.night)
        Spacer(Modifier.height(12.dp))
    }
    if (!cameraReady) {
        Panel {
            Head("إذن الكاميرا", Modifier.padding(top = 4.dp))
            Note("الكاميرا الأمامية بتشوف حركتك. الصورة بتتحلّل على التليفون ومش بتتحفظ، والتطبيق مالوش إذن إنترنت.", Modifier.padding(bottom = 12.dp))
            Go("السماح بالكاميرا", paints.green, act = doors.askCamera)
            Spacer(Modifier.height(8.dp))
        }
        return
    }
    val nothing = !s.hand && !s.face && !s.pointer
    if (scene.running) {
        if (scene.paused) { Go("تكملة", paints.green, act = doors.resume); Spacer(Modifier.height(10.dp)) }
        Go("إيقاف", paints.red, act = doors.stop)
    }
    else Go(if (nothing) "اختيار الإيد أو الوش الأول" else "تشغيل", if (nothing) paints.gray else paints.green) { if (!nothing) doors.start() }
    Spacer(Modifier.height(12.dp))
    if (!ready) {
        Panel {
            val away by Stage.away.collectAsState()
            val context = LocalContext.current
            away?.let { Note("الخدمة مقفولة دلوقتي عشان ${Access.nameOf(context, it)}.", Modifier.padding(top = 4.dp)) }
            Head("إذن اللمس بدالك", Modifier.padding(top = 4.dp))
            Note("عشان الحركة تتنفّذ في يوتيوب وغيره، شاوِر محتاج خدمة إمكانية الوصول (Accessibility). الخدمة بتسحب وتلمس بس، ومش بتقرا اللي على الشاشة.", Modifier.padding(bottom = 12.dp))
            if (rights.switch) { Go("تشغيل الخدمة", paints.blue) { doors.touch(true) }; Spacer(Modifier.height(8.dp)) }
            else {
                Go("فتح إعدادات إمكانية الوصول", paints.blue, act = doors.openAccess)
                Note("لو ظهرت رسالة «إعداد مقيّد»: من صفحة التطبيق، قائمة النقط التلاتة، «السماح بالإعدادات المقيّدة».", Modifier.padding(top = 10.dp))
                Link("فتح صفحة التطبيق", doors.openAppPage)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    Panel {
        Toggle("الإيد", s.hand, picture = { Mini(Move.POINT_UP) }) { Prefs.save(s.copy(hand = it)) }
        Divide()
        Toggle("العين والحاجب", s.face, picture = { Mini(Move.BROW_UP) }) { Prefs.save(s.copy(face = it)) }
        Divide()
        Toggle("المؤشر", s.pointer, "حركة على الشاشة، والضغط بضم الصباعين", { Mini(null) }) { Prefs.save(s.copy(pointer = it)) }
        if (s.pointer) PointerOptions(s, learn)
    }
}

@Composable
private fun PointerOptions(s: Settings, learn: () -> Unit) = Column(Modifier.padding(bottom = 8.dp)) {
    Choice(Aim.entries, s.aim, { if (it == Aim.FINGER) "بالصباع" else "بالعين" }) { Prefs.save(s.copy(aim = it)) }
    Note(
        if (s.aim == Aim.FINGER) "الصباع المرفوع بيحرّك المؤشر، والضغط بضم الإبهام والسبابة بس. الكف المفتوح بيرجّع حركات الإيد."
        else "النظر بيحرّك المؤشر، والضغط بضم الإبهام والسبابة قدّام الكاميرا بس. مناسب للأزرار الكبيرة والتليفون بالطول.",
        Modifier.padding(top = 8.dp))
    if (s.aim == Aim.EYE) {
        if (s.gaze == null) { Spacer(Modifier.height(10.dp)); Go("ضبط العين على الشاشة", paints.blue, act = learn) }
        else { Note(quality(s.gazeMiss), Modifier.padding(top = 4.dp)); Link("ضبط العين من جديد", learn) }
    }
}

private fun quality(miss: Float) = when {
    miss < .12f -> "دقة الضبط: كويسة"
    miss < .22f -> "دقة الضبط: متوسطة. الإضاءة الأحسن وثبات الراس بيفرقوا."
    else -> "دقة الضبط: ضعيفة. الأفضل إعادة الضبط في نور أحسن والراس ثابت."
}

/** A small sign. Without a move it shows the pointer. */
@Composable
fun Mini(move: Move?, size: Dp = 48.dp, off: Boolean = false) {
    val sign = remember { Sign() }
    val back = if (off) paints.gray else paints.blue
    Canvas(Modifier.size(size).clip(RoundedCornerShape(size * .2f)).background(back)) {
        val pad = this.size.width * .17f
        if (size > 60.dp) keyline(Color.White, size * .055f, size * .15f, 2.dp)
        if (move != null) drawIntoCanvas {
            sign.move(it.nativeCanvas, move, RectF(pad, pad, this.size.width - pad, this.size.height - pad), Sign.WHITE, back.toArgb())
        } else {
            drawCircle(Color.White, this.size.width * .25f, style = androidx.compose.ui.graphics.drawscope.Stroke(this.size.width * .08f))
            drawCircle(Color.White, this.size.width * .07f)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MovesPage(s: Settings) {
    var eye by rememberSaveable { mutableStateOf(s.face && !s.hand) }
    var chosen by rememberSaveable { mutableStateOf<Move?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Title("الحركات", Modifier.padding(vertical = 10.dp))
        Choice(listOf(false, true), eye, { if (it) "العين والحاجب" else "الإيد" }) { eye = it }
        if (if (eye) !s.face else !s.hand) Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(paints.yellow).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("المجموعة دي مقفولة", Modifier.weight(1f), color = paints.night)
            TextButton({ Prefs.save(if (eye) s.copy(face = true) else s.copy(hand = true)) }) { Text("تشغيلها", style = Type.head, color = paints.night) }
        }
        LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (eye) item(span = { GridItemSpan(maxLineSpan) }) {
                Note("الحركة الرمادي مقفولة لحد ما تختار لها أمر. ولو اخترت أمر لحركة متكررة أو طويلة، الغمزة أو رفعة الحاجب الواحدة بتستنى لحظة عشان تتأكد إنها واحدة بس.")
            }
            items(Move.entries.filter { it.eye == eye }, key = { it.name }) { move ->
                val act = s.acts[move] ?: Act.NONE
                Column(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(paints.panel).clickable(onClickLabel = "تغيير الأمر", role = Role.Button) { chosen = move }.padding(12.dp),
                ) {
                    Mini(move, 92.dp, off = act == Act.NONE)
                    Note(move.label, Modifier.padding(top = 10.dp))
                    Text(act.label, style = Type.head, fontSize = 16.sp, lineHeight = 27.sp, minLines = 2, color = if (act == Act.NONE) paints.soft else paints.ink)
                }
            }
        }
    }
    chosen?.let { move ->
        ModalBottomSheet({ chosen = null }, containerColor = paints.panel, contentColor = paints.ink) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp).selectableGroup()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Mini(move, 64.dp); Head("أمر «${move.label}»")
                }
                for ((group, acts) in actGroups) {
                    Note(group, Modifier.padding(top = 16.dp, bottom = 2.dp).semantics { heading() })
                    for (act in acts) {
                        val on = s.acts[move] == act
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) paints.blue else Color.Transparent)
                            .selectable(on, role = Role.RadioButton) { Prefs.save(s.copy(acts = s.acts + (move to act))); chosen = null }
                            .heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        ) { Text(act.label, style = Type.head, fontSize = 16.sp, color = if (on) Color.White else paints.ink) }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionsPage(s: Settings, cameraReady: Boolean, ready: Boolean, rights: Rights, doors: Doors, choose: () -> Unit, learn: () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Title("الإعدادات", Modifier.padding(top = 10.dp))
    Panel {
        Head("سرعة التنفيذ", Modifier.padding(vertical = 4.dp))
        Choice(Pace.entries, s.pace, { when (it) { Pace.FAST -> "أسرع حاجة"; Pace.NORMAL -> "سريعة"; Pace.CALM -> "هادية" } }) { Prefs.save(s.copy(pace = it)) }
        Note(when (s.pace) {
            Pace.FAST -> "الأمر بيتنفّذ أول ما الحركة تبان. ممكن أوامر بالغلط تزيد."
            Pace.NORMAL -> "الأمر بيتنفّذ في لحظتها مع تأكيد قصير للحركة."
            Pace.CALM -> "الحركة لازم تثبت شوية، فالأوامر اللي بالغلط بتقل."
        }, Modifier.padding(vertical = 8.dp))
    }
    Panel {
        Head("الضغط بضم الصباعين", Modifier.padding(vertical = 4.dp))
        Choice(Touch.entries, s.touch, { when (it) { Touch.LIGHT -> "خفيف"; Touch.NORMAL -> "عادي"; Touch.FIRM -> "دقيق" } }) { Prefs.save(s.copy(touch = it)) }
        Note(when (s.touch) {
            Touch.LIGHT -> "الضغط بيتنفّذ لما الإبهام والسبابة يقرّبوا من بعض، حتى من غير لمس كامل."
            Touch.NORMAL -> "الضغط بيتنفّذ لما الإبهام والسبابة يلمسوا بعض. ولو باقي الصوابع مقفولة، بيتنفّذ مع فكّهم."
            Touch.FIRM -> "الضغط محتاج الصباعين مضمومين وباقي الصوابع مفرودة، زي علامة أوكيه. مناسب لو فيه ضغط بالغلط."
        } + " مفيش أي حركة تانية بتضغط.", Modifier.padding(vertical = 8.dp))
        if (cameraReady) { Divide(); Link(if (s.gaze == null) "ضبط العين على الشاشة" else "ضبط العين من جديد", learn) }
    }
    Panel {
        Head("إمكانية الوصول", Modifier.padding(vertical = 4.dp))
        Toggle("اللمس والسحب بدالك", ready, if (ready || rights.switch) null else "التشغيل من صفحة إعدادات أندرويد") { if (it && !rights.switch) doors.openAccess() else doors.touch(it) }
        Divide()
        Note("القفل بيحصل من هنا على طول. " + if (rights.switch) "والتشغيل كمان، لأن إذن الكابل موجود."
            else "والتشغيل أندرويد بيخلّيه في إيدك إنت، إلا لو إدّيت شاوِر الإذن مرة واحدة بالكابل.", Modifier.padding(top = 8.dp))
        Link("تطبيقات بتقفل اللمس لوحده: ${s.quietApps.size}", choose)
    }
    Panel {
        Toggle("هزّة مع كل أمر", s.buzz) { Prefs.save(s.copy(buzz = it)) }
        Divide()
        Toggle("اللافتة العايمة", s.bubble, "بتبيّن الكاميرا شايفة إيه فوق أي تطبيق") { Prefs.save(s.copy(bubble = it)) }
    }
    Note("الصورة بتتحلّل على التليفون ومش بتتحفظ. التطبيق مالوش إذن إنترنت.", Modifier.padding(horizontal = 4.dp))
    if (s.acts != defaultActs) Link("استرجاع الأوامر الأصلية") { Prefs.save(s.copy(acts = defaultActs)) }
    Spacer(Modifier.height(16.dp))
}
