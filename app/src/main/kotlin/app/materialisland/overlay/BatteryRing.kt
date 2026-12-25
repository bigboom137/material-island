package app.materialisland.overlay

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.materialisland.island.IslandState.Battery

/**
 * The phone's battery as a ring around the camera, filling clockwise from the top. Draws nothing on a
 * phone without a camera cutout, and only draws again when the battery or [visible] changes.
 */
@Composable
fun BatteryRing(battery: Battery?, visible: Boolean, modifier: Modifier = Modifier) {
    if (battery == null) return
    val geometry = LocalGeometry.current
    val color = battery.ringColor(LocalIslandColors.current.accent)
    // Out of the way before the island has grown past it, and back once that has shrunk away.
    val shown by animateFloatAsState(
        if (visible) 1f else 0f,
        if (visible) tween(400, delayMillis = 200) else tween(140),
        label = "battery ring",
    )
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val stroke = 2.5.dp.toPx()
            val line = geometry.ring(gap = 1.5.dp.toPx(), stroke = stroke) ?: return@drawWithCache onDrawBehind {}
            val fraction = battery.percent / 100f
            val whole = Path().apply { addRoundRect(RoundRect(line, CornerRadius(line.minDimension / 2))) }
            // Almost every camera is round, and an arc has smoother edges than a piece of a path.
            val piece = if (line.width == line.height) null else ringPath(line).upTo(fraction)
            onDrawBehind {
                if (shown == 0f) return@onDrawBehind
                // The dark edge is what sets it apart from a light wallpaper.
                drawPath(whole, Color.Black, 0.5f * shown, Stroke(stroke + 2.dp.toPx()))
                drawPath(whole, Color.White, 0.22f * shown, Stroke(stroke))
                val style = Stroke(stroke, cap = StrokeCap.Round)
                if (piece != null) {
                    drawPath(piece, color, shown, style)
                } else {
                    drawArc(color, -90f, 360f * fraction, false, line.topLeft, line.size, shown, style)
                }
            }
        },
    )
}

fun Battery.ringColor(normal: Color): Color = when {
    charging -> Green
    low -> Red
    else -> normal
}

private fun Path.upTo(fraction: Float) = Path().also { piece ->
    PathMeasure().let {
        it.setPath(this, false)
        it.getSegment(0f, it.length * fraction, piece, true)
    }
}

/** Clockwise from the top. Some cameras are wider than they are high, and then so is the ring. */
private fun ringPath(r: Rect) = Path().apply {
    val d = r.minDimension
    moveTo(r.center.x, r.top)
    arcTo(Rect(r.right - d, r.top, r.right, r.top + d), -90f, 90f, false)
    arcTo(Rect(r.right - d, r.bottom - d, r.right, r.bottom), 0f, 90f, false)
    arcTo(Rect(r.left, r.bottom - d, r.left + d, r.bottom), 90f, 90f, false)
    arcTo(Rect(r.left, r.top, r.left + d, r.top + d), 180f, 90f, false)
    close()
}
