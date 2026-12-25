package app.materialisland.island

import android.graphics.Bitmap
import android.media.session.PlaybackState

/** One of the playing app's own buttons, such as like or shuffle. */
data class MediaExtra(
    /** What the app calls it, or [REWIND] or [FAST_FORWARD]. */
    val id: String,
    val label: String,
    /** A shape to be filled with the island's own colours; null when the app's could not be loaded. */
    val icon: Bitmap? = null,
) {
    companion object {
        const val REWIND = "island:rewind"
        const val FAST_FORWARD = "island:fast_forward"
        const val MAX = 2
    }
}

/** What can be done with the buttons on either side of play. */
data class MediaSteps(
    val back: Boolean,
    val forward: Boolean,
    /** They move within what is playing, because the app has nothing to skip to. */
    val jump: Boolean = false,
    /** There is room for buttons that jump next to those that skip, and enough to jump through. */
    val jumpsToo: Boolean = false,
)

/** [actions] is a set of PlaybackState.ACTION_*. */
fun mediaSteps(actions: Long, durationMs: Long): MediaSteps {
    fun can(action: Long) = actions and action != 0L
    val previous = can(PlaybackState.ACTION_SKIP_TO_PREVIOUS)
    val next = can(PlaybackState.ACTION_SKIP_TO_NEXT)
    val rewind = can(PlaybackState.ACTION_REWIND)
    val forward = can(PlaybackState.ACTION_FAST_FORWARD)
    // With only one of the two missing it is the end of a list, where a button should not turn into another.
    if (!previous && !next && (rewind || forward)) return MediaSteps(rewind, forward, jump = true)
    // Many players say they can jump, but it is no use in a song.
    return MediaSteps(previous, next, jumpsToo = rewind && forward && durationMs >= LONG_MS)
}

/** Podcasts, films and audiobooks rather than songs. */
private const val LONG_MS = 15 * 60_000L

/** What a button without a picture of its own is probably for. */
enum class ExtraKind { LIKE, LIKED, DISLIKE, SHUFFLE, REPEAT, BACK, FORWARD, ADD, SPEED, CLOSE }

/** Goes by the words in its name, or else in its id, which is in English whatever the app is in. */
fun MediaExtra.kind(): ExtraKind? = kindOf(label) ?: kindOf(id)

private fun kindOf(name: String): ExtraKind? {
    // "ACTION_TOGGLE_LIKE", "toggleLike" and "Toggle like" are the same words.
    val words = name.replace(Regex("(?<=[a-z])(?=[A-Z])"), " ").lowercase().split(Regex("[^a-z]+")).toSet()
    fun any(vararg of: String) = of.any { it in words }
    return when {
        any("dislike", "dislikes") || any("down") && any("thumbs", "thumb") -> ExtraKind.DISLIKE
        any("unlike", "liked", "unfavorite", "unfavourite", "unheart") || any("remove") && any("like", "favorites", "favourites") ->
            ExtraKind.LIKED
        any("like", "love", "heart", "favorite", "favourite", "favorites", "favourites", "thumbs", "thumb") -> ExtraKind.LIKE
        any("shuffle") -> ExtraKind.SHUFFLE
        any("repeat", "loop") -> ExtraKind.REPEAT
        any("rewind", "replay", "back", "backward", "backwards") -> ExtraKind.BACK
        any("forward", "forwards") -> ExtraKind.FORWARD
        any("speed") -> ExtraKind.SPEED
        any("add", "save", "library") -> ExtraKind.ADD
        any("close", "stop", "exit", "quit") -> ExtraKind.CLOSE
        else -> null
    }
}
