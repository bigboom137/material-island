package app.materialisland.overlay

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import app.materialisland.island.IslandSettings
import kotlin.math.roundToInt

enum class Anchor { START, CENTER, END }

/** Where the island sits around the camera. All values are window pixels. */
@Immutable
data class IslandGeometry(
    val windowWidth: Int,
    val anchor: Anchor,
    /** Horizontal extent of the camera; empty when the phone has no cutout. */
    val holeLeft: Int,
    val holeRight: Int,
    val top: Int,
    /** Height of the closed island, and of the row beside the camera when open. */
    val height: Int,
    val margin: Int,
    /** Breathing room between the camera and content next to it. */
    val clearance: Int,
    val extraWidth: Int,
    /** The camera itself; null when the phone has no cutout. */
    val camera: IntRect? = null,
) {
    val holeWidth get() = holeRight - holeLeft
    val holeCenter get() = (holeLeft + holeRight) / 2

    /** Width of the closed island with nothing in it, which is all that takes touches when idle. */
    val idleWidth get() = maxOf(height, holeWidth + 2 * clearance) + extraWidth

    /** Left edge of an island this wide. */
    fun left(width: Int): Int {
        val wanted = when (anchor) {
            Anchor.CENTER -> holeCenter - width / 2
            // Keep the camera concentric with the island's round end.
            Anchor.START -> holeCenter - idleWidth / 2
            Anchor.END -> holeCenter + idleWidth / 2 - width
        }
        return wanted.coerceIn(margin, maxOf(margin, windowWidth - margin - width))
    }

    /** The middle of a line of this width drawn around the camera. Null where there is no room for one, as around a notch. */
    fun ring(gap: Float, stroke: Float): Rect? {
        val c = camera ?: return null
        // Closer rather than cut off where the camera nearly touches the edge, so it stays concentric.
        val room = minOf(c.top, c.left, windowWidth - c.right) - stroke
        if (room < 0) return null
        val out = minOf(gap, room) + stroke / 2
        return Rect(c.left - out, c.top - out, c.right + out, c.bottom + out)
    }

    companion object {
        fun of(windowWidth: Int, cutout: Cutout, settings: IslandSettings, density: Float): IslandGeometry {
            fun dp(value: Int) = (value * density).roundToInt()
            val left = cutout.rect.left.coerceIn(0, windowWidth)
            val right = cutout.rect.right.coerceIn(left, windowWidth)
            val center = (left + right) / 2f / windowWidth.coerceAtLeast(1)
            // Never so low that the camera pokes out of it.
            val height = (maxOf(dp(34), cutout.lens + dp(8)) + dp(settings.extraHeight))
                .coerceAtLeast(maxOf(dp(24), cutout.lens + dp(2)))
            return IslandGeometry(
                windowWidth = windowWidth,
                anchor = when {
                    center < 0.3f -> Anchor.START
                    center > 0.7f -> Anchor.END
                    else -> Anchor.CENTER
                },
                holeLeft = left,
                holeRight = right,
                top = (cutout.centerY - height / 2).coerceAtLeast(0),
                height = height,
                margin = dp(8),
                clearance = dp(if (cutout.isReal) 8 else 4),
                extraWidth = dp(settings.extraWidth),
                camera = cutout.camera,
            )
        }
    }
}
