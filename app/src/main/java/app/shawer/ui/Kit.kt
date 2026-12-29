package app.shawer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.shawer.R

/** Road sign colors. Each means one thing: blue informs, green goes, red stops, yellow says "look, now". */
class Paints(val ground: Color, val panel: Color, val ink: Color, val soft: Color, val line: Color, val link: Color) {
    val blue = Color(0xFF0A4FA3); val green = Color(0xFF0B7A4B); val red = Color(0xFFC4161C); val yellow = Color(0xFFFFC20E)
    val gray = Color(0xFF5B6B7F); val night = Color(0xFF12233B)
}
private val Day = Paints(Color(0xFFE6EBF0), Color.White, Color(0xFF12233B), Color(0xFF465870), Color(0xFFC9D3DE), Color(0xFF0A4FA3))
private val Night = Paints(Color(0xFF0A1422), Color(0xFF16273D), Color(0xFFF0F4F8), Color(0xFFB4C2D2), Color(0xFF2C415C), Color(0xFF8FC1FF))
val LocalPaints = staticCompositionLocalOf { Day }
val paints @Composable get() = LocalPaints.current

@OptIn(ExperimentalTextApi::class)
private fun face(w: Int) = Font(R.font.alexandria, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
private val Alexandria = FontFamily(face(400), face(600), face(800))

object Type {
    private fun style(size: Int, line: Int, w: Int) = TextStyle(fontFamily = Alexandria, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(w),
        // Arabic marks sit far above and below the line, so nothing is trimmed.
        platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    val sign = style(25, 42, 800)
    val title = style(24, 46, 800)
    val head = style(17, 30, 600)
    val body = style(14, 25, 400)
}

@Composable
fun RoadTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val p = if (dark) Night else Day
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.link, background = p.ground, surface = p.panel, surfaceContainerLow = p.panel, onSurface = p.ink, onBackground = p.ink, onSurfaceVariant = p.soft)
    MaterialTheme(scheme) {
        CompositionLocalProvider(LocalPaints provides p, LocalContentColor provides p.ink, LocalTextStyle provides Type.body, content = content)
    }
}

/** The white line that runs just inside the edge of a road sign. */
fun DrawScope.keyline(color: Color, inset: Dp, radius: Dp, width: Dp) {
    val i = inset.toPx()
    drawRoundRect(color, Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i), CornerRadius(radius.toPx()), Stroke(width.toPx()))
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = Type.title)

@Composable
fun Head(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = Type.head)

@Composable
fun Note(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = paints.soft)

@Composable
fun Go(label: String, back: Color, front: Color = Color.White, modifier: Modifier = Modifier.fillMaxWidth(), act: () -> Unit) = Button(
    act, modifier.heightIn(min = 56.dp), shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(back, front),
) { Text(label, style = Type.head, textAlign = TextAlign.Center) }

@Composable
fun Link(label: String, act: () -> Unit) = TextButton(act, contentPadding = PaddingValues(0.dp)) { Text(label, style = Type.head, color = paints.link) }

@Composable
fun Toggle(label: String, on: Boolean, note: String? = null, picture: (@Composable () -> Unit)? = null, set: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set).heightIn(min = 60.dp).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    picture?.invoke()
    Column(Modifier.weight(1f)) {
        Text(label, style = Type.head)
        if (note != null) Note(note, Modifier.padding(top = 2.dp))
    }
    Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = paints.green, checkedThumbColor = Color.White,
        uncheckedTrackColor = paints.panel, uncheckedThumbColor = paints.gray, uncheckedBorderColor = paints.gray))
}

@Composable
fun <T> Choice(all: List<T>, now: T, name: (T) -> String, pick: (T) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(paints.line).padding(3.dp).selectableGroup(),
) {
    for (one in all) {
        val on = one == now
        Box(
            Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (on) paints.blue else Color.Transparent)
                .selectable(on, role = Role.RadioButton) { pick(one) }.heightIn(min = 48.dp).padding(4.dp), Alignment.Center,
        ) { Text(name(one), style = Type.head, fontSize = 15.sp, color = if (on) Color.White else paints.ink, textAlign = TextAlign.Center) }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(paints.panel).padding(horizontal = 16.dp, vertical = 8.dp), content = content)

@Composable
fun Divide() = Box(Modifier.fillMaxWidth().height(1.dp).background(paints.line))

fun Modifier.drawBehindKeyline(color: Color, inset: Dp, radius: Dp, width: Dp) = this.then(androidx.compose.ui.Modifier.drawBehind { keyline(color, inset, radius, width) })
