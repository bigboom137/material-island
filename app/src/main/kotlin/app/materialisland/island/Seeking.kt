package app.materialisland.island

import kotlin.math.abs

/** A jump that was asked for. Players take a moment, and until then still report where they were. */
data class Seek(val fromMs: Long, val toMs: Long, /** elapsedRealtime. */ val at: Long) {
    /** Whether [media] has yet to get there, so that [toMs] is the position to show. */
    fun isPending(media: Media, elapsedRealtime: Long): Boolean {
        val waited = elapsedRealtime - at
        val loading = media.playing && media.speed == 0f
        if (waited > if (loading) 10_000 else 3_000) return false
        val position = media.positionNow(elapsedRealtime)
        if (abs(position - toMs) < NEAR_MS) return false
        // Anywhere it could not have reached by playing on is where the jump really ended.
        val playedOn = fromMs + (waited * maxOf(media.speed, 1f)).toLong()
        return position in fromMs - NEAR_MS..playedOn + NEAR_MS
    }

    private companion object {
        const val NEAR_MS = 1_000L
    }
}
