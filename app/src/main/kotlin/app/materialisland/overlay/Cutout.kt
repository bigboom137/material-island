package app.materialisland.overlay

import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import app.materialisland.island.CameraSpot
import kotlin.math.roundToInt

/** Where the front camera is, in screen pixels. The rect is empty when there is none. */
@Immutable
data class Cutout(val rect: IntRect, val isReal: Boolean, val screen: IntSize) {
    /** Some phones report a cutout that starts at the screen edge; the lens is at its lower end. */
    val lens get() = minOf(rect.width, rect.height)
    val centerY get() = if (isReal && rect.top <= 0) rect.bottom - lens / 2 else rect.center.y

    /** The camera without the part that only connects it to the edge. Null when there is none. */
    val camera: IntRect?
        get() = when {
            !isReal || rect.isEmpty -> null
            rect.top <= 0 -> IntRect(rect.left, rect.bottom - lens, rect.right, rect.bottom)
            else -> rect
        }

    /** What the user set by hand wins over what the phone reports. */
    fun corrected(spot: CameraSpot?): Cutout {
        if (spot == null || !spot.fits(screen.width, screen.height)) return this
        val w = screen.width
        val left = ((spot.centerX - spot.width / 2) * w).roundToInt()
        val top = ((spot.centerY - spot.height / 2) * w).roundToInt()
        val size = IntSize((spot.width * w).roundToInt(), (spot.height * w).roundToInt())
        return Cutout(IntRect(left, top, left + size.width, top + size.height), isReal = true, screen)
    }

    /** A starting point for placing the camera by hand. [lensIfNone] is used when none was reported. */
    fun toSpot(lensIfNone: Int): CameraSpot {
        val w = screen.width.toFloat()
        val height = if (isReal) lens else lensIfNone
        val width = if (isReal) rect.width else lensIfNone
        return CameraSpot(
            (rect.left + rect.right) / 2f / w, centerY / w, width / w, height / w, w / screen.height,
        )
    }
}

/** The camera as the phone reports it, or the middle of the status bar when it reports none. */
fun WindowManager.detectCutout(insets: WindowInsets): Cutout {
    val bounds = maximumWindowMetrics.bounds
    val screen = IntSize(bounds.width(), bounds.height())
    val hole = insets.displayCutout?.let { cutout ->
        val exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            cutout.cutoutPath?.let { path ->
                RectF().also { path.computeBounds(it, true) }.let { Rect().apply { it.round(this) } }
            }
        } else {
            null
        }
        // The path covers every cutout; only trust it when it describes the top one.
        exact?.takeIf { !it.isEmpty && Rect.intersects(it, cutout.boundingRectTop) && it.height() < screen.height / 4 }
            ?: cutout.boundingRectTop.takeIf { !it.isEmpty }
    }
    if (hole != null) return Cutout(IntRect(hole.left, hole.top, hole.right, hole.bottom), isReal = true, screen)
    val bar = maximumWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
    val x = screen.width / 2
    return Cutout(IntRect(x, bar / 2, x, bar / 2), isReal = false, screen)
}
