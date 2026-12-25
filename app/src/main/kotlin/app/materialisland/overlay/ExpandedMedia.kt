package app.materialisland.overlay

import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.materialisland.island.ExtraKind
import app.materialisland.island.Media
import app.materialisland.island.MediaExtra
import app.materialisland.island.Seek
import app.materialisland.island.kind
import kotlinx.coroutines.delay

/** The artwork's colour, or the island's own, as it can be seen on this style's buttons and tracks. */
@Composable
fun Media.accent(): Color {
    val colors = LocalIslandColors.current
    val accent = accentOr(colors.accent)
    return remember(accent, colors.raised) { accent.readableOn(colors.raised) }
}

@Composable
internal fun ExpandedMedia(media: Media) {
    val colors = LocalIslandColors.current
    val accent by animateColorAsState(media.accent(), label = "accent")
    val width = openWidth()
    Column(Modifier.width(width)) {
        CameraRow(
            width,
            lead = { Caption(media.appName) },
            trail = { Waveform(media.playing, accent, Modifier.size(20.dp, 16.dp)) },
        )
        Column(
            Modifier.padding(OpenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Crossfade(media.art, label = "art") { art ->
                    if (art != null) {
                        Picture(art, 72.dp, RoundedCornerShape(20.dp))
                    } else {
                        Badge(72.dp, colors.raised) { Icon(Icons.Rounded.MusicNote, null, tint = accent) }
                    }
                }
                TitleAndText(media.title, media.artist, textLines = 1, modifier = Modifier.weight(1f), titleLines = 2, large = true)
            }
            // Time runs left to right in every language's media controls.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                // Another song, so a finger still on it is no longer pointing at anything.
                if (media.durationMs > 0) key(media.title) { Scrubber(media, accent) }
                MediaButtons(media, accent)
            }
        }
    }
}

@Composable
private fun MediaButtons(media: Media, accent: Color) {
    val press = media.controls::extra
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // One goes at the end, and two around the rest, so play stays in the middle.
        if (media.extras.size > 1) ExtraButton(media.extras.first(), press)
        MorphButton(media.controls::previous, media.previousLabel, Modifier.weight(1f), enabled = media.canSkipPrevious) {
            Icon(if (media.jumps) Icons.Rounded.FastRewind else Icons.Rounded.SkipPrevious, null, Modifier.size(28.dp))
        }
        MorphButton(
            media.controls::playPause,
            if (media.playing) "Pause" else "Play",
            Modifier.weight(1.5f),
            container = accent,
            contentColor = accent.ink(),
            restCorner = if (media.playing) 18.dp else 28.dp,
        ) {
            Icon(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(30.dp))
        }
        MorphButton(media.controls::next, media.nextLabel, Modifier.weight(1f), enabled = media.canSkipNext) {
            Icon(if (media.jumps) Icons.Rounded.FastForward else Icons.Rounded.SkipNext, null, Modifier.size(28.dp))
        }
        media.extras.getOrNull(minOf(media.extras.size, MediaExtra.MAX) - 1)?.let { ExtraButton(it, press) }
    }
}

/** Without a surface of its own, because it matters less than the ones that are always there. */
@Composable
private fun RowScope.ExtraButton(extra: MediaExtra, press: (String) -> Unit) = MorphButton(
    { press(extra.id) }, extra.label, Modifier.weight(1f), container = Color.Transparent,
) {
    val icon = extra.kind()?.icon()
    when {
        extra.icon != null -> Icon(remember(extra.icon) { extra.icon.asImageBitmap() }, null, Modifier.size(24.dp))
        icon != null -> Icon(icon, null, Modifier.size(24.dp))
        else -> Text(
            extra.label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun ExtraKind.icon(): ImageVector = when (this) {
    ExtraKind.LIKE -> Icons.Rounded.FavoriteBorder
    ExtraKind.LIKED -> Icons.Rounded.Favorite
    ExtraKind.DISLIKE -> Icons.Rounded.ThumbDown
    ExtraKind.SHUFFLE -> Icons.Rounded.Shuffle
    ExtraKind.REPEAT -> Icons.Rounded.Repeat
    ExtraKind.BACK -> Icons.Rounded.FastRewind
    ExtraKind.FORWARD -> Icons.Rounded.FastForward
    ExtraKind.ADD -> Icons.AutoMirrored.Rounded.PlaylistAdd
    ExtraKind.SPEED -> Icons.Rounded.Speed
    ExtraKind.CLOSE -> Icons.Rounded.Close
}

@Composable
private fun Scrubber(media: Media, accent: Color) {
    val colors = LocalIslandColors.current
    val latest by rememberUpdatedState(media)
    // Where the finger is, while it is down. Negative means not scrubbing.
    var scrub by remember { mutableFloatStateOf(-1f) }
    var asked by remember { mutableStateOf<Seek?>(null) }
    val position = asked?.toMs ?: mediaPosition(media)
    val shownMs = if (scrub >= 0) (scrub * media.durationMs).toLong() else position
    val seek = { to: Float ->
        val now = SystemClock.elapsedRealtime()
        val target = (to.coerceIn(0f, 1f) * latest.durationMs).toLong()
        asked = Seek(latest.positionNow(now), target, now)
        latest.controls.seekTo(target)
    }
    LaunchedEffect(asked) {
        while (asked?.isPending(latest, SystemClock.elapsedRealtime()) == true) delay(100)
        asked = null
    }

    Column(
        Modifier
            .semantics {
                contentDescription = "Position"
                progressBarRangeInfo = ProgressBarRangeInfo(position.toFloat() / media.durationMs, 0f..1f)
                if (media.canSeek) setProgress { seek(it); true }
            }
            // The times below take touches too: a miss would open the app.
            .then(
                if (!media.canSeek) {
                    Modifier
                } else {
                    Modifier
                        .pointerInput(Unit) { detectTapGestures { seek(it.x / size.width) } }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragEnd = { seek(scrub); scrub = -1f },
                                onDragCancel = { scrub = -1f },
                            ) { change, _ ->
                                change.consume()
                                scrub = (change.position.x / size.width).coerceIn(0f, 1f)
                            }
                        }
                },
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
            LinearWavyProgressIndicator(
                progress = { (shownMs.toFloat() / media.durationMs).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = accent,
                trackColor = colors.raised,
                // Flat whenever it stands still, which includes waiting for more to play.
                amplitude = { if (media.playing && media.speed != 0f && scrub < 0) 1f else 0f },
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption(formatSeconds(shownMs / 1000))
            Caption(formatSeconds(media.durationMs / 1000))
        }
    }
}

/**
 * The closed island while a song says its name. With a centered camera the title goes on one side and
 * the artist on the other; with a corner camera both go on its open side.
 */
@Composable
internal fun TitledMedia(media: Media) {
    val g = LocalGeometry.current
    val size = pictureSize()
    val muted = LocalIslandColors.current.muted
    Layout(content = {
        Box(contentAlignment = Alignment.Center) {
            Crossfade(media.art ?: media.appIcon, label = "art") { picture ->
                if (picture != null) {
                    Picture(picture, size, if (picture === media.art) RoundedCornerShape(7.dp) else CircleShape)
                } else {
                    Icon(Icons.Rounded.MusicNote, null, Modifier.size(20.dp), media.accent())
                }
            }
        }
        Box(contentAlignment = Alignment.Center) { ItemStatus(media, size) }
        Box { Label(media.title, maxWidth = 200.dp) }
        Box { if (media.artist.isNotBlank()) Label(media.artist, muted, maxWidth = 200.dp) }
    }) { (pictureNode, statusNode, titleNode, artistNode), _ ->
        val side = size.roundToPx()
        val square = Constraints.fixed(side, side)
        val picture = pictureNode.measure(square)
        val status = statusNode.measure(square)
        val y = (g.height - side) / 2
        val edge = minOf(y, 8.dp.roundToPx())
        val gap = 8.dp.roundToPx()
        fun text(max: Int) = Constraints(maxWidth = max.coerceAtLeast(0), maxHeight = g.height)

        if (g.anchor == Anchor.CENTER) {
            // Equally wide on both sides, or it would no longer be around the camera.
            val most = minOf(g.holeCenter - g.margin, g.windowWidth - g.margin - g.holeCenter)
            val taken = edge + side + 2 * gap + g.holeWidth / 2 + g.extraWidth / 2
            val title = titleNode.measure(text(most - taken))
            val artist = artistNode.measure(text(most - taken))
            val width = 2 * (taken + maxOf(title.width, artist.width))
            layout(width, g.height) {
                picture.place(edge, y)
                title.place(edge + side + gap, (g.height - title.height) / 2)
                artist.place(width - edge - side - gap - artist.width, (g.height - artist.height) / 2)
                status.place(width - edge - side, y)
            }
        } else {
            val camera = (g.idleWidth + g.holeWidth) / 2 + 4.dp.roundToPx()
            val taken = camera + 2 * side + 2 * gap + edge + g.extraWidth / 2
            val room = minOf(g.windowWidth - 2 * g.margin - taken, 300.dp.roundToPx())
            // The title comes first, but leaves something for the artist.
            val wanted = artistNode.maxIntrinsicWidth(g.height)
            val between = if (wanted > 0) gap else 0
            val title = titleNode.measure(text(room - between - minOf(wanted, room / 3)))
            val artist = artistNode.measure(text(room - between - title.width))
            val width = taken + title.width + between + artist.width
            layout(width, g.height) {
                val first = if (g.anchor == Anchor.START) camera else edge
                val words = first + side + gap
                picture.place(first, y)
                title.place(words, (g.height - title.height) / 2)
                artist.place(words + title.width + between, (g.height - artist.height) / 2)
                status.place(words + title.width + between + artist.width + gap, y)
            }
        }
    }
}
