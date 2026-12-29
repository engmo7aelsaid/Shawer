package app.shawer.ui

import app.shawer.core.Act
import app.shawer.core.Move

val Move.label get() = when (this) {
    Move.POINT_UP -> "الصباع لفوق"
    Move.POINT_DOWN -> "الصباع لتحت"
    Move.POINT_RIGHT -> "الصباع لليمين"
    Move.POINT_LEFT -> "الصباع للشمال"
    Move.SWEEP_UP -> "تحريك الكف لفوق"
    Move.SWEEP_DOWN -> "تحريك الكف لتحت"
    Move.SWEEP_RIGHT -> "تحريك الكف لليمين"
    Move.SWEEP_LEFT -> "تحريك الكف للشمال"
    Move.PALM -> "رفع الكف وتثبيته"
    Move.FIST -> "قبضة"
    Move.VICTORY -> "علامة النصر"
    Move.THUMB_UP -> "الإبهام لفوق"
    Move.THUMB_DOWN -> "الإبهام لتحت"
    Move.WINK_RIGHT -> "غمزة بالعين اليمين"
    Move.WINK_LEFT -> "غمزة بالعين الشمال"
    Move.LONG_CLOSE -> "قفل العينين لحظة"
    Move.DOUBLE_BLINK -> "رمشتين ورا بعض"
    Move.LOOK_UP -> "نظرة لفوق"
    Move.LOOK_DOWN -> "نظرة لتحت"
    Move.BROW_UP -> "رفع الحاجب"
}

val Act.label get() = when (this) {
    Act.NONE -> "من غير أمر"
    Act.NEXT -> "الفيديو اللي بعده"
    Act.PREVIOUS -> "الفيديو اللي قبله"
    Act.READ_DOWN -> "نزول هادي في الصفحة"
    Act.READ_UP -> "طلوع هادي في الصفحة"
    Act.SWIPE_LEFT -> "سحب للشمال"
    Act.SWIPE_RIGHT -> "سحب لليمين"
    Act.PLAY_PAUSE -> "وقف أو تشغيل"
    Act.LIKE -> "لايك (لمستين في النص)"
    Act.SEEK_FORWARD -> "تقديم (لمستين يمين)"
    Act.SEEK_BACK -> "ترجيع (لمستين شمال)"
    Act.VOLUME_UP -> "تعلية الصوت"
    Act.VOLUME_DOWN -> "توطية الصوت"
    Act.BACK -> "رجوع"
    Act.HOME -> "الشاشة الرئيسية"
}

/** Fits on the floating shadow. */
val Act.short get() = when (this) {
    Act.NONE -> ""
    Act.NEXT -> "اللي بعده"
    Act.PREVIOUS -> "اللي قبله"
    Act.READ_DOWN -> "نزول"
    Act.READ_UP -> "طلوع"
    Act.SWIPE_LEFT -> "شمال"
    Act.SWIPE_RIGHT -> "يمين"
    Act.PLAY_PAUSE -> "وقف/تشغيل"
    Act.LIKE -> "لايك"
    Act.SEEK_FORWARD -> "تقديم"
    Act.SEEK_BACK -> "ترجيع"
    Act.VOLUME_UP -> "أعلى"
    Act.VOLUME_DOWN -> "أوطى"
    Act.BACK -> "رجوع"
    Act.HOME -> "الرئيسية"
}


/** The acts as the list shows them. */
val actGroups = listOf(
    "الفيديو والسكرول" to listOf(Act.NEXT, Act.PREVIOUS, Act.PLAY_PAUSE, Act.LIKE, Act.SEEK_FORWARD, Act.SEEK_BACK, Act.READ_DOWN, Act.READ_UP, Act.SWIPE_RIGHT, Act.SWIPE_LEFT),
    "الصوت" to listOf(Act.VOLUME_UP, Act.VOLUME_DOWN),
    "التليفون" to listOf(Act.BACK, Act.HOME),
    "إيقاف الحركة" to listOf(Act.NONE),
)
