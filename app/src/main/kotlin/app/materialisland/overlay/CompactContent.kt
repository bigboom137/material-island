package app.materialisland.overlay

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.DoNotDisturbOff
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.materialisland.island.CloudiveTask
import app.materialisland.island.IslandItem
import app.materialisland.island.LiveItem
import app.materialisland.island.Media
import app.materialisland.island.Notice
import app.materialisland.island.NoticeKind
import app.materialisland.island.SystemEvent
import app.materialisland.island.Torch
import app.materialisland.sources.HEADPHONES_LOW

val Green = Color(0xFF5BD778)
val Red = Color(0xFFFF6B62)
val Amber = Color(0xFFFFC04A)
val Sky = Color(0xFF5CC4FA)

@Composable
fun IdleContent() {
    val g = LocalGeometry.current
    with(LocalDensity.current) { Spacer(Modifier.size(g.idleWidth.toDp(), g.height.toDp())) }
}

/**
 * The closed island: an icon on one side of the camera and a small picture of how things stand on
 * the other. Words wait until it is opened.
 */
@Composable
fun CompactContent(item: IslandItem) {
    val size = pictureSize()
    AroundCamera(size, lead = { ItemIcon(item, size) }, trail = { ItemStatus(item, size) })
}

/** What an item looks like when all it gets is a circle. */
@Composable
fun BubbleGlyph(item: LiveItem) {
    val size = pictureSize()
    if (item is Notice && (item.progress != null || item.indeterminate)) {
        ProgressRing(item, size + 4.dp)
        ItemIcon(item, size - 8.dp)
    } else {
        ItemIcon(item, size)
    }
}

/** A big camera makes the island taller, but should not make everything in it bigger too. */
@Composable
internal fun pictureSize(): Dp =
    minOf(with(LocalDensity.current) { LocalGeometry.current.height.toDp() } - 10.dp, 26.dp)

/** Where it comes from: the app's own icon whenever there is one. */
@Composable
private fun ItemIcon(item: IslandItem, size: Dp) {
    val accent = LocalIslandColors.current.accent
    val appIcon = when (item) {
        is Media -> item.appIcon ?: item.art
        is Notice -> item.appIcon
        is CloudiveTask -> item.icon
        else -> null
    }
    if (appIcon != null) return Picture(appIcon, size, CircleShape)
    when (item) {
        is Media -> Glyph(Icons.Rounded.MusicNote, accent)
        is Notice -> when (item.kind) {
            NoticeKind.CALL -> Glyph(Icons.Rounded.Call, Green)
            NoticeKind.TIMER -> Glyph(Icons.Rounded.Timer, Amber)
            NoticeKind.NAVIGATION -> Glyph(Icons.Rounded.Navigation, accent)
            NoticeKind.PROGRESS -> Glyph(Icons.Rounded.Download, accent)
            NoticeKind.LIVE, NoticeKind.MESSAGE -> Glyph(Icons.Rounded.Notifications, accent)
        }
        is Torch -> Glyph(Icons.Rounded.FlashlightOn, Amber)
        is CloudiveTask -> Glyph(Icons.Rounded.Cloud, Sky)
        is SystemEvent -> item.look().let { (icon, tint) -> Glyph(icon, tint) }
    }
}

/** How it is going. */
@Composable
internal fun ItemStatus(item: IslandItem, size: Dp) {
    val accent = LocalIslandColors.current.accent
    val ring = size - 2.dp
    when (item) {
        is Media -> {
            val color = item.accent()
            if (item.durationMs > 0) {
                val position = mediaPosition(item)
                Ring(position.toFloat() / item.durationMs, color, ring)
                if (!item.playing) Icon(Icons.Rounded.Pause, null, Modifier.size(12.dp), color)
            } else {
                Waveform(item.playing, color, Modifier.size(18.dp, 14.dp))
            }
        }
        is Notice -> when {
            item.incomingCall -> Glyph(Icons.Rounded.RingVolume, Green)
            // The next turn matters more than how far along the route is.
            item.kind == NoticeKind.NAVIGATION && item.largeIcon != null ->
                Picture(item.largeIcon, size, RoundedCornerShape(5.dp))
            item.progress != null || item.indeterminate -> ProgressRing(item, ring)
            item.kind == NoticeKind.CALL -> Waveform(true, Green, Modifier.size(18.dp, 14.dp))
            item.chronometer != null -> {
                val left = chronometerFraction(item.chronometer)
                if (item.chronometer.countsDown && left == 0f) {
                    Glyph(Icons.Rounded.Alarm, Amber)
                } else {
                    Ring(left, Amber, ring)
                    if (item.chronometer.stoppedAt != null) Icon(Icons.Rounded.Pause, null, Modifier.size(12.dp), Amber)
                }
            }
            item.largeIcon != null -> Picture(item.largeIcon, size, CircleShape)
            item.kind == NoticeKind.NAVIGATION -> Glyph(Icons.Rounded.Navigation, item.accentOr(accent))
            else -> Glyph(Icons.Rounded.Notifications, item.accentOr(accent))
        }
        is CloudiveTask -> when (item.phase) {
            CloudiveTask.Phase.THINKING, CloudiveTask.Phase.ACTING -> Ring(null, Sky, ring)
            CloudiveTask.Phase.PAUSED -> Glyph(Icons.Rounded.Pause, Amber)
            CloudiveTask.Phase.YOUR_TURN -> Glyph(Icons.Rounded.TouchApp, Amber)
            CloudiveTask.Phase.LISTENING -> Waveform(item.speaking, Sky, Modifier.size(18.dp, 14.dp))
            CloudiveTask.Phase.DONE -> Glyph(Icons.Rounded.Check, Green)
        }
        is Torch -> Ring(item.level.toFloat() / item.maxLevel, Amber, ring)
        is SystemEvent -> {
            val tint = item.look().second
            if (item.level != null) Ring(item.level, tint, ring) else Glyph(Icons.Rounded.Check, tint)
        }
    }
}

@Composable
private fun ProgressRing(notice: Notice, size: Dp) =
    Ring(notice.progress, notice.accentOr(LocalIslandColors.current.accent), size)

/** Spins when [progress] is null. */
@Composable
private fun Ring(progress: Float?, color: Color, size: Dp) {
    val track = LocalIslandColors.current.raised
    if (progress != null) {
        val shown by animateFloatAsState(progress, label = "ring")
        CircularProgressIndicator({ shown }, Modifier.size(size), color, 3.dp, track, gapSize = 1.dp)
    } else {
        CircularProgressIndicator(Modifier.size(size), color, 3.dp, track, gapSize = 1.dp)
    }
}

@Composable
private fun Glyph(icon: ImageVector, tint: Color) = Icon(icon, null, Modifier.size(20.dp), tint)

@Composable
fun Label(text: String, color: Color = LocalIslandColors.current.content, maxWidth: Dp = 116.dp) {
    val style = MaterialTheme.typography.labelLarge
    // The island cannot grow with the font size, so large text stops before it touches the edge.
    val room = with(LocalDensity.current) { (LocalGeometry.current.height * 0.44f).toSp() }
    val size = if (style.fontSize.value > room.value) room else style.fontSize
    Text(
        text,
        color = color,
        style = style.copy(
            fontSize = size,
            lineHeight = size * 1.3f,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = maxWidth),
    )
}

fun Media.accentOr(fallback: Color) = accent?.let { Color(it) } ?: fallback

/** App colours are picked for light backgrounds; lift dark ones so they read on the island. */
fun Notice.accentOr(fallback: Color): Color {
    val c = color?.let { Color(it).copy(alpha = 1f) } ?: return fallback
    return androidx.compose.ui.graphics.lerp(c, Color.White, 0.35f)
}

fun SystemEvent.look(): Pair<ImageVector, Color> = when (kind) {
    SystemEvent.Kind.CHARGING -> (if (reached) Icons.Rounded.BatteryFull else Icons.Rounded.Bolt) to Green
    SystemEvent.Kind.UNPLUGGED -> Icons.Rounded.BatteryStd to Color.White
    SystemEvent.Kind.BATTERY_LOW -> Icons.Rounded.BatteryAlert to Red
    SystemEvent.Kind.RING -> Icons.Rounded.NotificationsActive to Color.White
    SystemEvent.Kind.VIBRATE -> Icons.Rounded.Vibration to Color.White
    SystemEvent.Kind.SILENT -> Icons.Rounded.NotificationsOff to Red
    SystemEvent.Kind.HEADPHONES ->
        Icons.Rounded.Headphones to if (level != null && level * 100 <= HEADPHONES_LOW) Red else Color.White
    SystemEvent.Kind.SPEAKER -> Icons.Rounded.Speaker to Color.White
    SystemEvent.Kind.UNLOCKED -> Icons.Rounded.LockOpen to Color.White
    SystemEvent.Kind.DND_ON -> Icons.Rounded.DoNotDisturbOn to Amber
    SystemEvent.Kind.DND_OFF -> Icons.Rounded.DoNotDisturbOff to Color.White
    SystemEvent.Kind.AWAKE_ON -> Icons.Rounded.Coffee to Amber
    SystemEvent.Kind.AWAKE_OFF -> Icons.Rounded.Bedtime to Color.White
}

/**
 * Puts two squares of [size] beside the camera, no wider than that takes. With a centered camera
 * there is one on each side; with a corner camera both go on its open side.
 */
@Composable
private fun AroundCamera(size: Dp, lead: @Composable () -> Unit, trail: @Composable () -> Unit) {
    val g = LocalGeometry.current
    Layout(content = {
        Box(contentAlignment = Alignment.Center) { lead() }
        Box(contentAlignment = Alignment.Center) { trail() }
    }) { (leadNode, trailNode), _ ->
        val side = size.roundToPx()
        val square = Constraints.fixed(side, side)
        val l = leadNode.measure(square)
        val t = trailNode.measure(square)
        val y = (g.height - side) / 2
        // The same all round, so the squares sit concentric with the round ends.
        val edge = minOf(y, 8.dp.roundToPx())
        val gap = 4.dp.roundToPx()
        if (g.anchor == Anchor.CENTER) {
            val width = 2 * (edge + side + gap) + g.holeWidth + g.extraWidth
            layout(width, g.height) {
                l.place(edge, y)
                t.place(width - edge - side, y)
            }
        } else {
            // From the island's end to just past the camera.
            val camera = (g.idleWidth + g.holeWidth) / 2 + gap
            val width = camera + 2 * side + gap + edge + g.extraWidth / 2
            layout(width, g.height) {
                val first = if (g.anchor == Anchor.START) camera else edge
                l.place(first, y)
                t.place(first + side + gap, y)
            }
        }
    }
}

/**
 * The camera row of an open island: [lead] and [trail] fill whatever the camera leaves free, [lead] on
 * the side that reading starts from. They hang a little lower than the camera, which is too close to the
 * top edge to center text on.
 */
@Composable
fun CameraRow(width: Dp, lead: @Composable () -> Unit, trail: @Composable () -> Unit) {
    val g = LocalGeometry.current
    Layout(content = {
        Box { lead() }
        Box { trail() }
    }) { (leadNode, trailNode), _ ->
        val w = width.roundToPx()
        val inset = OPEN_EDGE.roundToPx()
        val edge = g.left(w)
        val holeStart = g.holeLeft - g.clearance - edge
        val holeEnd = g.holeRight + g.clearance - edge
        val height = g.height
        val rtl = layoutDirection == LayoutDirection.Rtl
        val split = g.anchor == Anchor.CENTER
        // What the camera leaves free, in island coordinates: a span on each side of it, or one for both.
        val from = if (g.anchor == Anchor.START) maxOf(inset, holeEnd) else inset
        val to = if (g.anchor == Anchor.END) minOf(w - inset, holeStart) else w - inset
        val left = from to if (split) maxOf(from, holeStart) else to
        val right = (if (split) minOf(holeEnd, to) else from) to to
        val (leadFrom, leadTo) = if (rtl) right else left
        val (trailFrom, trailTo) = if (rtl) left else right
        val t = trailNode.measure(Constraints(maxWidth = (trailTo - trailFrom).coerceAtLeast(0), maxHeight = height))
        val taken = if (split || t.width == 0) 0 else t.width + 8.dp.roundToPx()
        val leadMax = leadTo - leadFrom - taken
        val l = leadNode.measure(Constraints(maxWidth = leadMax.coerceAtLeast(0), maxHeight = height))
        val content = maxOf(l.height, t.height)
        val top = maxOf(18.dp.roundToPx(), (height - content) / 2)
        layout(w, maxOf(height, top + content)) {
            l.place(if (rtl) leadTo - l.width else leadFrom, top + (content - l.height) / 2)
            t.place(if (rtl) trailFrom else trailTo - t.width, top + (content - t.height) / 2)
        }
    }
}
