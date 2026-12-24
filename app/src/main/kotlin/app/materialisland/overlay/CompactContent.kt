package app.materialisland.overlay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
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
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.materialisland.island.IslandItem
import app.materialisland.island.LiveItem
import app.materialisland.island.Media
import app.materialisland.island.Notice
import app.materialisland.island.NoticeKind
import app.materialisland.island.SystemEvent
import app.materialisland.island.Torch

val Green = Color(0xFF5BD778)
val Red = Color(0xFFFF6B62)
val Amber = Color(0xFFFFC04A)

@Composable
fun IdleContent() {
    val g = LocalGeometry.current
    with(LocalDensity.current) { Spacer(Modifier.size(g.idleWidth.toDp(), g.height.toDp())) }
}

/** Two pieces of content either side of the camera, sharing one height with the closed island. */
@Composable
fun CompactContent(item: IslandItem) {
    val h = with(LocalDensity.current) { LocalGeometry.current.height.toDp() }
    when (item) {
        is Media -> AroundCamera(
            lead = { MediaArt(item, h - 8.dp) },
            trail = { Waveform(item.playing, item.accentOr(LocalIslandColors.current.accent), Modifier.size(20.dp, 16.dp)) },
        )
        is Notice -> AroundCamera(lead = { NoticeGlyph(item, h - 12.dp) }, trail = { NoticeStatus(item) })
        is Torch -> AroundCamera(
            lead = { Glyph(Icons.Rounded.FlashlightOn, Amber) },
            trail = { Label(if (item.maxLevel > 1) "${item.level * 100 / item.maxLevel}%" else "On", Amber) },
        )
        is SystemEvent -> {
            val (icon, tint) = item.look()
            if (item.value.isEmpty()) {
                AroundCamera(lead = { Glyph(icon, tint) }, trail = { Label(item.label) })
            } else {
                AroundCamera(
                    lead = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Glyph(icon, tint)
                            Label(item.label)
                        }
                    },
                    trail = { Label(item.value, tint) },
                )
            }
        }
    }
}

/** What an item looks like when all it gets is a circle. */
@Composable
fun BubbleGlyph(item: LiveItem) {
    val h = with(LocalDensity.current) { LocalGeometry.current.height.toDp() }
    when (item) {
        is Media -> MediaArt(item, h - 8.dp)
        is Notice -> if (item.progress != null || item.indeterminate) {
            ProgressRing(item, h - 8.dp)
        } else {
            NoticeGlyph(item, h - 12.dp)
        }
        is Torch -> Glyph(Icons.Rounded.FlashlightOn, Amber)
    }
}

@Composable
private fun MediaArt(media: Media, size: Dp) {
    if (media.art != null) {
        Picture(media.art, size, MaterialShapes.Cookie9Sided.toShape())
    } else {
        Glyph(Icons.Rounded.MusicNote, LocalIslandColors.current.accent)
    }
}

@Composable
private fun NoticeGlyph(notice: Notice, size: Dp) {
    when {
        notice.kind == NoticeKind.CALL -> Glyph(Icons.Rounded.Call, Green)
        notice.kind == NoticeKind.TIMER -> Glyph(Icons.Rounded.Timer, Amber)
        notice.kind == NoticeKind.NAVIGATION && notice.largeIcon != null ->
            Picture(notice.largeIcon, size, RoundedCornerShape(5.dp))
        notice.kind == NoticeKind.NAVIGATION -> Glyph(Icons.Rounded.Navigation, LocalIslandColors.current.accent)
        notice.appIcon != null -> Picture(notice.appIcon, size, CircleShape)
        notice.kind == NoticeKind.PROGRESS -> Glyph(Icons.Rounded.Download, LocalIslandColors.current.accent)
        else -> Glyph(Icons.Rounded.Notifications, LocalIslandColors.current.accent)
    }
}

@Composable
private fun NoticeStatus(notice: Notice) {
    val accent = LocalIslandColors.current.accent
    when {
        notice.incomingCall -> Label("Incoming", Green)
        notice.shortText != null -> Label(notice.shortText, accent)
        notice.chronometer != null ->
            Label(chronometerText(notice.chronometer), if (notice.kind == NoticeKind.CALL) Green else Amber)
        notice.progress != null || notice.indeterminate -> ProgressRing(notice, 20.dp)
        else -> Label(notice.title)
    }
}

@Composable
fun ProgressRing(notice: Notice, size: Dp) {
    val colors = LocalIslandColors.current
    val stroke = with(LocalDensity.current) { Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round) }
    val color = notice.accentOr(colors.accent)
    if (notice.progress != null) {
        CircularWavyProgressIndicator(
            progress = { notice.progress },
            modifier = Modifier.size(size),
            color = color,
            trackColor = colors.raised,
            stroke = stroke,
            trackStroke = stroke,
            gapSize = 2.dp,
            wavelength = 9.dp,
        )
    } else {
        CircularWavyProgressIndicator(
            modifier = Modifier.size(size),
            color = color,
            trackColor = colors.raised,
            stroke = stroke,
            trackStroke = stroke,
            gapSize = 2.dp,
            wavelength = 9.dp,
        )
    }
}

@Composable
private fun Glyph(icon: ImageVector, tint: Color) = Icon(icon, null, Modifier.size(20.dp), tint)

@Composable
fun Label(text: String, color: Color = LocalIslandColors.current.content) = Text(
    text,
    color = color,
    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.widthIn(max = 116.dp),
)

fun Media.accentOr(fallback: Color) = accent?.let { Color(it) } ?: fallback

/** App colours are picked for light backgrounds; lift dark ones so they read on the island. */
fun Notice.accentOr(fallback: Color): Color {
    val c = color?.let { Color(it).copy(alpha = 1f) } ?: return fallback
    return androidx.compose.ui.graphics.lerp(c, Color.White, 0.35f)
}

fun SystemEvent.look(): Pair<ImageVector, Color> = when (kind) {
    SystemEvent.Kind.CHARGING -> Icons.Rounded.Bolt to Green
    SystemEvent.Kind.UNPLUGGED -> Icons.Rounded.BatteryStd to Color.White
    SystemEvent.Kind.BATTERY_LOW -> Icons.Rounded.BatteryAlert to Red
    SystemEvent.Kind.RING -> Icons.Rounded.NotificationsActive to Color.White
    SystemEvent.Kind.VIBRATE -> Icons.Rounded.Vibration to Color.White
    SystemEvent.Kind.SILENT -> Icons.Rounded.NotificationsOff to Red
    SystemEvent.Kind.HEADPHONES -> Icons.Rounded.Headphones to Color.White
    SystemEvent.Kind.SPEAKER -> Icons.Rounded.Speaker to Color.White
    SystemEvent.Kind.UNLOCKED -> Icons.Rounded.LockOpen to Color.White
    SystemEvent.Kind.DND_ON -> Icons.Rounded.DoNotDisturbOn to Amber
    SystemEvent.Kind.DND_OFF -> Icons.Rounded.DoNotDisturbOff to Color.White
}

/**
 * Lays [lead] and [trail] out so neither ends up under the camera. With a centered camera both
 * sides get equal width; with a corner camera both go on its open side.
 */
@Composable
private fun AroundCamera(lead: @Composable () -> Unit, trail: @Composable () -> Unit) {
    val g = LocalGeometry.current
    Layout(content = {
        Box(contentAlignment = Alignment.Center) { lead() }
        Box(contentAlignment = Alignment.Center) { trail() }
    }) { (leadNode, trailNode), constraints ->
        val hole = g.holeWidth + 2 * g.clearance + g.extraWidth
        // Leave room for the bubble, which hangs off the end.
        val bubble = g.height + 6.dp.roundToPx()
        val sides = constraints.maxWidth - hole - if (g.anchor == Anchor.CENTER) 2 * bubble else bubble
        val free = Constraints(maxWidth = (sides / 2 - 12.dp.roundToPx()).coerceAtLeast(0), maxHeight = g.height)
        val l = leadNode.measure(free)
        val t = trailNode.measure(free)
        // Round content nestles into the round end; text needs a little more room.
        fun edge(width: Int, height: Int) = if (width <= height + 2) (g.height - height) / 2 else 12.dp.roundToPx()
        val lead0 = minOf(edge(l.width, l.height), 9.dp.roundToPx())
        val trail0 = minOf(edge(t.width, t.height), 12.dp.roundToPx()).coerceAtLeast(8.dp.roundToPx())
        fun y(h: Int) = (g.height - h) / 2

        if (g.anchor == Anchor.CENTER) {
            val side = maxOf(lead0 + l.width, trail0 + t.width)
            val width = 2 * side + hole
            layout(width, g.height) {
                l.place(lead0, y(l.height))
                t.place(width - trail0 - t.width, y(t.height))
            }
        } else {
            val between = 10.dp.roundToPx()
            val width = g.idleWidth + l.width + between + t.width + trail0
            layout(width, g.height) {
                if (g.anchor == Anchor.START) {
                    l.place(g.idleWidth, y(l.height))
                    t.place(width - trail0 - t.width, y(t.height))
                } else {
                    l.place(trail0, y(l.height))
                    t.place(trail0 + l.width + between, y(t.height))
                }
            }
        }
    }
}

/** The camera row of an open island: [lead] and [trail] fill whatever the camera leaves free. */
@Composable
fun CameraRow(width: Dp, lead: @Composable () -> Unit, trail: @Composable () -> Unit) {
    val g = LocalGeometry.current
    Layout(content = {
        Box { lead() }
        Box { trail() }
    }) { (leadNode, trailNode), _ ->
        val w = width.roundToPx()
        val inset = 18.dp.roundToPx()
        val left = g.left(w)
        val holeStart = g.holeLeft - g.clearance - left
        val holeEnd = g.holeRight + g.clearance - left
        val height = g.height
        // The span each side may use, in island coordinates.
        val (leadFrom, leadTo) = when (g.anchor) {
            Anchor.START -> maxOf(inset, holeEnd) to w - inset
            Anchor.CENTER -> inset to maxOf(inset, holeStart)
            Anchor.END -> inset to minOf(w - inset, holeStart)
        }
        val trailTo = if (g.anchor == Anchor.END) minOf(w - inset, holeStart) else w - inset
        val trailFrom = if (g.anchor == Anchor.CENTER) minOf(holeEnd, trailTo) else leadFrom
        val t = trailNode.measure(Constraints(maxWidth = (trailTo - trailFrom).coerceAtLeast(0), maxHeight = height))
        val leadMax = if (g.anchor == Anchor.CENTER) leadTo - leadFrom else leadTo - leadFrom - t.width
        val l = leadNode.measure(Constraints(maxWidth = leadMax.coerceAtLeast(0), maxHeight = height))
        layout(w, height) {
            l.place(leadFrom, (height - l.height) / 2)
            t.place(trailTo - t.width, (height - t.height) / 2)
        }
    }
}
