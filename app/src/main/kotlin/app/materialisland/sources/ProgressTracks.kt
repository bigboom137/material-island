package app.materialisland.sources

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import app.materialisland.island.ProgressTrack

/** What an app said with Android 16's Notification.ProgressStyle. Null for a plain bar. */
fun progressTrack(context: Context, n: Notification, loadIcon: (Icon) -> Bitmap?): ProgressTrack? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
    if (n.extras.getString(Notification.EXTRA_TEMPLATE)?.endsWith("\$ProgressStyle") != true) return null
    // The names of the extras are not public, but Android reads them back for us.
    val style = runCatching { Notification.Builder.recoverBuilder(context, n).style }.getOrNull() as? Notification.ProgressStyle
        ?: return null
    return trackOf(
        segments = style.progressSegments.map { TrackPart(it.length, it.color.ownColor()) },
        points = style.progressPoints.map { TrackPart(it.position, it.color.ownColor()) },
        tracker = style.progressTrackerIcon?.let(loadIcon),
        dimsAhead = style.isStyledByProgress,
    )
}

private fun Int.ownColor() = takeIf { it != Notification.COLOR_DEFAULT }

/** The length of a segment or the position of a point, in the app's own units. */
data class TrackPart(val value: Int, val color: Int?)

fun trackOf(segments: List<TrackPart>, points: List<TrackPart>, tracker: Bitmap? = null, dimsAhead: Boolean = true): ProgressTrack? {
    val parts = segments.filter { it.value > 0 }
    // With no segments Android counts to 100.
    val total = parts.sumOf { it.value.toLong() }.takeIf { it > 0 } ?: 100L
    val marks = points.filter { it.value in 0..total }.take(MAX_POINTS)
        .map { ProgressTrack.Point((it.value.toDouble() / total).toFloat(), it.color) }
    if (parts.isEmpty() && marks.isEmpty() && tracker == null) return null

    if (parts.size !in 1..MAX_SEGMENTS) {
        // Android merges them as well, or there would be more gaps than bar.
        val color = parts.map { it.color }.distinct().singleOrNull()
        return ProgressTrack(listOf(ProgressTrack.Segment(0f, 1f, color)), marks, tracker, dimsAhead)
    }
    var done = 0L
    return ProgressTrack(
        parts.map {
            val from = done
            done += it.value
            ProgressTrack.Segment((from.toDouble() / total).toFloat(), (done.toDouble() / total).toFloat(), it.color)
        },
        marks, tracker, dimsAhead,
    )
}

/** A stretch of the bar in one look. */
data class TrackPiece(val from: Float, val to: Float, val color: Int?, val ahead: Boolean)

/** The segments, cut in two where [progress] is unless both sides look the same. */
fun ProgressTrack.pieces(progress: Float): List<TrackPiece> = segments.flatMap { (from, to, color) ->
    when {
        !dimsAhead || to <= progress -> listOf(TrackPiece(from, to, color, ahead = false))
        from >= progress -> listOf(TrackPiece(from, to, color, ahead = true))
        else -> listOf(TrackPiece(from, progress, color, ahead = false), TrackPiece(progress, to, color, ahead = true))
    }
}

private const val MAX_SEGMENTS = 10
private const val MAX_POINTS = 4
