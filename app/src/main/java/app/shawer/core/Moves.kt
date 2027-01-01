package app.shawer.core

/** Something the person does with a hand or an eye. */
enum class Move(val eye: Boolean = false) {
    POINT_UP, POINT_DOWN, POINT_RIGHT, POINT_LEFT,
    SWEEP_UP, SWEEP_DOWN, SWEEP_RIGHT, SWEEP_LEFT,
    PALM, FIST, VICTORY, THUMB_UP, THUMB_DOWN,
    WINK_RIGHT(true), WINK_LEFT(true), LONG_CLOSE(true), DOUBLE_BLINK(true), LOOK_UP(true), LOOK_DOWN(true), BROW_UP(true),
    // These wait for an act before they are looked for.
    BROW_TWICE(true), BROW_THRICE(true), BROW_HOLD(true),
    WINK_RIGHT_TWICE(true), WINK_LEFT_TWICE(true), WINK_RIGHT_LONG(true), WINK_LEFT_LONG(true),
    TRIPLE_BLINK(true), FROWN(true), LOOK_RIGHT(true), LOOK_LEFT(true);

    /** How many times in a row. */
    val times get() = when (this) { DOUBLE_BLINK, BROW_TWICE, WINK_RIGHT_TWICE, WINK_LEFT_TWICE -> 2; BROW_THRICE, TRIPLE_BLINK -> 3; else -> 1 }
    /** Done with the lids alone. */
    val byLids get() = when (this) {
        WINK_RIGHT, WINK_LEFT, WINK_RIGHT_TWICE, WINK_LEFT_TWICE, WINK_RIGHT_LONG, WINK_LEFT_LONG, LONG_CLOSE, DOUBLE_BLINK, TRIPLE_BLINK -> true
        else -> false
    }
    val lasting get() = this == BROW_HOLD || this == WINK_RIGHT_LONG || this == WINK_LEFT_LONG || this == LONG_CLOSE
}

/** What the phone does in return. None of these touches a button: only a pinch presses. */
enum class Act {
    NONE, NEXT, PREVIOUS, READ_DOWN, READ_UP, SWIPE_LEFT, SWIPE_RIGHT,
    PLAY_PAUSE, VOLUME_UP, VOLUME_DOWN, BACK, HOME,
}

val defaultActs: Map<Move, Act> = mapOf(
    Move.POINT_UP to Act.NEXT,
    Move.POINT_DOWN to Act.PREVIOUS,
    Move.POINT_RIGHT to Act.SWIPE_RIGHT,
    Move.POINT_LEFT to Act.SWIPE_LEFT,
    Move.SWEEP_UP to Act.NEXT,
    Move.SWEEP_DOWN to Act.PREVIOUS,
    Move.SWEEP_RIGHT to Act.SWIPE_RIGHT,
    Move.SWEEP_LEFT to Act.SWIPE_LEFT,
    Move.PALM to Act.PLAY_PAUSE,
    Move.FIST to Act.NONE,
    Move.VICTORY to Act.NONE,
    Move.THUMB_UP to Act.VOLUME_UP,
    Move.THUMB_DOWN to Act.VOLUME_DOWN,
    Move.WINK_RIGHT to Act.NEXT,
    Move.WINK_LEFT to Act.PREVIOUS,
    Move.LONG_CLOSE to Act.PLAY_PAUSE,
    Move.DOUBLE_BLINK to Act.NONE,
    Move.LOOK_UP to Act.NEXT,
    Move.LOOK_DOWN to Act.NONE,
    Move.BROW_UP to Act.NEXT,
    Move.BROW_TWICE to Act.NONE,
    Move.BROW_THRICE to Act.NONE,
    Move.BROW_HOLD to Act.NONE,
    Move.WINK_RIGHT_TWICE to Act.NONE,
    Move.WINK_LEFT_TWICE to Act.NONE,
    Move.WINK_RIGHT_LONG to Act.NONE,
    Move.WINK_LEFT_LONG to Act.NONE,
    Move.TRIPLE_BLINK to Act.NONE,
    Move.FROWN to Act.NONE,
    Move.LOOK_RIGHT to Act.NONE,
    Move.LOOK_LEFT to Act.NONE,
)
