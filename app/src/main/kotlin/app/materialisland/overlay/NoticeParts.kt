package app.materialisland.overlay

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.materialisland.island.Photo
import app.materialisland.island.ProgressTrack
import app.materialisland.sources.load
import app.materialisland.sources.pieces
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** How much of a message an open card can show. */
data class NoticeRoom(val textLines: Int, /** 0 when a picture would be too small to be any use. */ val photoDp: Int)

/** Fits text and picture in [heightDp] of screen, given how tall a line of text is with the user's font size. */
fun noticeRoom(heightDp: Int, lineDp: Float, hasPhoto: Boolean, hasBar: Boolean): NoticeRoom {
    // The camera row, the buttons and the space around everything; then the app's name and two lines of title.
    val room = heightDp - 160 - lineDp * 2.9f - if (hasBar) 40 else 0
    val photo = if (hasPhoto) (room - 16 - 3 * lineDp).toInt().coerceAtMost(200).takeIf { it >= 72 } ?: 0 else 0
    val left = if (photo > 0) room - 16 - photo else room
    return NoticeRoom((left / lineDp).toInt().coerceIn(3, 12), photo)
}

@Composable
fun rememberNoticeRoom(hasPhoto: Boolean, hasBar: Boolean): NoticeRoom {
    // The overlay is no taller than this, and shorter where the screen is.
    val screen = minOf(480, LocalConfiguration.current.screenHeightDp)
    val g = LocalGeometry.current
    // A camera that is big or sits low pushes everything down.
    val height = screen - with(LocalDensity.current) { ((g.top + g.height).toDp().value - 50).toInt().coerceAtLeast(0) }
    // Lines grow along with their letters, and Android enlarges small letters more than big ones.
    val line = with(LocalDensity.current) { 14.sp.toDp().value * 20 / 14 }
    return remember(height, line, hasPhoto, hasBar) { noticeRoom(height, line, hasPhoto, hasBar) }
}

/** The loaded picture; null until then, and for good if the app does not let us read it. */
@Composable
fun rememberPhoto(photo: Photo?): Bitmap? {
    val context = LocalContext.current
    val maxPx = with(LocalDensity.current) { 420.dp.roundToPx() }
    val loaded by produceState<Bitmap?>(null, photo) { value = photo?.load(context, maxPx) }
    return loaded
}

@Composable
fun PhotoView(bitmap: Bitmap, description: String?, maxHeight: Dp) = Image(
    remember(bitmap) { bitmap.asImageBitmap() },
    description,
    // As a whole, except for banners and long screenshots.
    Modifier
        .heightIn(max = maxHeight)
        .aspectRatio((bitmap.width.toFloat() / bitmap.height).coerceIn(0.6f, 3f))
        .clip(RoundedCornerShape(18.dp)),
    contentScale = ContentScale.Crop,
)

/** A progress bar in the parts and colours the app gave it. */
@Composable
fun TrackBar(track: ProgressTrack, progress: Float, color: Color, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(progress, label = "track")
    val colors = LocalIslandColors.current
    val tracker = remember(track.tracker) { track.tracker?.asImageBitmap() }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(if (tracker != null) 28.dp else 16.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
    ) {
        // Android mirrors the bar, and what is on it, where people read from right to left.
        scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
            drawPieces(track, shown, color)
            val dot = 5.dp.toPx()
            track.points.forEach { point ->
                val at = Offset((point.at * size.width).coerceIn(dot, size.width - dot), size.height / 2)
                drawCircle(colors.surface, dot + 2.dp.toPx(), at)
                drawCircle(point.color?.let(::lifted) ?: color, dot, at)
            }
            if (tracker != null) {
                val fit = minOf(40.dp.toPx() / tracker.width, size.height / tracker.height)
                val box = IntSize((tracker.width * fit).roundToInt(), (tracker.height * fit).roundToInt())
                val left = (shown * size.width - box.width / 2f).coerceIn(0f, (size.width - box.width).coerceAtLeast(0f))
                drawImage(tracker, dstOffset = IntOffset(left.roundToInt(), ((size.height - box.height) / 2).roundToInt()), dstSize = box)
            } else if (!track.dimsAhead) {
                // Nothing else would tell how far along it is.
                val width = 4.dp.toPx()
                val left = (shown * size.width - width / 2).coerceIn(0f, size.width - width)
                drawRoundRect(colors.content, Offset(left, 0f), Size(width, size.height), CornerRadius(width / 2))
            }
        }
    }
}

private fun DrawScope.drawPieces(track: ProgressTrack, progress: Float, color: Color) {
    val bar = 8.dp.toPx()
    val gap = 3.dp.toPx()
    track.pieces(progress).forEach { piece ->
        val from = piece.from * size.width + if (piece.from > 0f) gap / 2 else 0f
        val to = piece.to * size.width - if (piece.to < 1f) gap / 2 else 0f
        if (to <= from) return@forEach
        val own = piece.color?.let(::lifted) ?: color
        drawRoundRect(
            if (piece.ahead) own.copy(alpha = 0.32f) else own,
            Offset(from, (size.height - bar) / 2), Size(to - from, bar), CornerRadius(bar / 2),
        )
    }
}

/** App colours are picked for light backgrounds, like the one in [accentOr]. */
private fun lifted(color: Int) = lerp(Color(color).copy(alpha = 1f), Color.White, 0.35f)

/** How long ago a message was sent, kept up to date while it is open. */
@Composable
fun Age(sentAt: Long) {
    val text by produceState(ago(sinceNow(sentAt)), sentAt) {
        while (true) {
            value = ago(sinceNow(sentAt))
            delay(10_000)
        }
    }
    Caption(text)
}

private fun sinceNow(at: Long) = if (at > 0) System.currentTimeMillis() - at else 0

fun ago(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "$minutes min"
        minutes < 24 * 60 -> "${minutes / 60} h"
        else -> "${minutes / (24 * 60)} d"
    }
}
