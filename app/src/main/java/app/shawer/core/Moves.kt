package app.shawer.core

/** Something the person does with a hand or an eye. */
enum class Move(val eye: Boolean = false) {
    POINT_UP, POINT_DOWN, POINT_RIGHT, POINT_LEFT,
    SWEEP_UP, SWEEP_DOWN, SWEEP_RIGHT, SWEEP_LEFT,
    PALM, FIST, VICTORY, THUMB_UP, THUMB_DOWN,
    WINK_RIGHT(true), WINK_LEFT(true), LONG_CLOSE(true), DOUBLE_BLINK(true), LOOK_UP(true), LOOK_DOWN(true),
}

/** What the phone does in return. */
enum class Act {
    NONE, NEXT, PREVIOUS, READ_DOWN, READ_UP, SWIPE_LEFT, SWIPE_RIGHT,
    PLAY_PAUSE, LIKE, SEEK_FORWARD, SEEK_BACK, VOLUME_UP, VOLUME_DOWN, BACK, HOME,
}

enum class Watch(val hand: Boolean, val eye: Boolean) { HAND(true, false), EYE(false, true), BOTH(true, true) }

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
    Move.VICTORY to Act.LIKE,
    Move.THUMB_UP to Act.VOLUME_UP,
    Move.THUMB_DOWN to Act.VOLUME_DOWN,
    Move.WINK_RIGHT to Act.NEXT,
    Move.WINK_LEFT to Act.PREVIOUS,
    Move.LONG_CLOSE to Act.PLAY_PAUSE,
    Move.DOUBLE_BLINK to Act.NONE,
    Move.LOOK_UP to Act.NEXT,
    Move.LOOK_DOWN to Act.NONE,
)
