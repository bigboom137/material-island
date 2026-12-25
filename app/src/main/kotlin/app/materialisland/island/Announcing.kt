package app.materialisland.island

/** What tells one song from the next. */
data class Track(val title: String, val artist: String) {
    /** Players often name the song first and its artist a moment later. */
    fun isSameAs(other: Track?) = other != null && title == other.title &&
        (artist == other.artist || artist.isBlank() || other.artist.isBlank())
}

val Media.track get() = Track(title, artist)

/** How long the name of a song stays. */
const val ANNOUNCE_MS = 4_000L

/**
 * Whether the island should say what [media] is, now that it is in [state]. [before] is what the same app
 * played last, because players repeat themselves, and start again after a pause.
 */
fun announces(media: Media, before: Track?, state: IslandState, settings: IslandSettings): Boolean {
    if (!settings.announceTracks || !media.playing || media.track.isSameAs(before)) return false
    // The name of the song before it may still be up, and is out of date.
    if (state.open != IslandState.Open.NONE || (state.flash != null && state.flash !is Media)) return false
    val busy = state.live.any {
        it is Notice && it.kind == NoticeKind.CALL || it is CloudiveTask && it.phase != CloudiveTask.Phase.DONE
    }
    if (busy) return false
    // Not swiped away, muted, or already on the screen in its own app.
    return visibleLive(state, settings).any { it.key == media.key } && present(state, settings) is Presentation.Compact
}
