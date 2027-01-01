package app.shawer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import app.shawer.Access
import app.shawer.Prefs
import app.shawer.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Installed(val id: String, val name: String, val icon: ImageBitmap)

private fun installed(c: Context): List<Installed> {
    val pm = c.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .filter { it.activityInfo.packageName != c.packageName }.distinctBy { it.activityInfo.packageName }
        .map { Installed(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm).toBitmap(96, 96, Bitmap.Config.ARGB_8888).asImageBitmap()) }
}

/** The apps in which our accessibility service turns itself off. */
@Composable
internal fun QuietApps(s: Settings, rights: Rights, doors: Doors, close: () -> Unit) {
    BackHandler(onBack = close)
    val context = LocalContext.current
    // The chosen ones come first, and nothing moves while choosing.
    val apps by produceState<List<Installed>?>(null) {
        value = withContext(Dispatchers.IO) { installed(context) }.sortedWith(compareBy({ it.id !in s.quietApps }, { it.name.lowercase() }))
    }
    LazyColumn(Modifier.fillMaxSize().background(paints.ground).systemBarsPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Title("تطبيقات بتقفل اللمس", Modifier.padding(top = 10.dp))
            Note("تطبيقات الفلوس بترفض تشتغل وفيه خدمة إمكانية وصول شغّالة. لما تفتح تطبيق من اللي مختارهم هنا، شاوِر بيقفل الخدمة والكاميرا، وبيرجّعهم بعد ما تخرج منه بـ3 ثواني.")
            Note("لو التطبيق لحق شاف الخدمة قبل ما تتقفل، افتحه من زرار «فتح» هنا: بيقفلها الأول وبعدين يفتحه.", Modifier.padding(top = 8.dp))
        }
        if (!rights.switch || !rights.seeApps) item { Return(rights, doors) }
        val all = apps
        if (all == null) item { Note("بنجهّز قايمة التطبيقات…") }
        else items(all, key = { it.id }) { app ->
            val on = app.id in s.quietApps
            Panel {
                Toggle(app.name, on, picture = { Image(app.icon, null, Modifier.size(40.dp)) }) {
                    Prefs.save(s.copy(quietApps = if (it) s.quietApps + app.id else s.quietApps - app.id))
                }
                if (on) Link("فتح ${app.name}") { doors.openQuietly(app.id) }
            }
        }
        item { Go("تم", paints.blue, act = close); Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun Return(rights: Rights, doors: Doors) = Panel {
    val context = LocalContext.current
    Head("الرجوع لوحده", Modifier.padding(top = 4.dp))
    Note("القفل شغّال من غير أي إعداد. عشان الخدمة ترجع لوحدها كمان، وصّل التليفون بالكمبيوتر وشغّل الأمر ده مرة واحدة:")
    SelectionContainer(Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(10.dp)).background(paints.ground).padding(12.dp)) {
        Text(Access.COMMAND, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 20.sp, style = Type.body.copy(textDirection = TextDirection.Ltr))
    }
    Link("نسخ الأمر") { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", Access.COMMAND)) }
    Note("من غيره، هيظهرلك إشعار فيه زرار «ترجيع اللمس».")
    if (!rights.seeApps) Link("السماح بمعرفة التطبيق المفتوح", doors.openUsage)
    Spacer(Modifier.height(4.dp))
}
