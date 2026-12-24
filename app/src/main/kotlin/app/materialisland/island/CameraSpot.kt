package app.materialisland.island

import kotlin.math.abs

/**
 * Where the user says the front camera is. Everything is a fraction of the screen's width, so it
 * survives changes to the resolution and display size.
 */
data class CameraSpot(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    /** Width over height of the screen this was set on. */
    val aspect: Float,
) {
    /** False once rotated or unfolded, when the camera is somewhere else. */
    fun fits(screenWidth: Int, screenHeight: Int) =
        screenHeight > 0 && abs(screenWidth.toFloat() / screenHeight - aspect) < 0.02f

    fun encode() = listOf(centerX, centerY, width, height, aspect).joinToString(",")

    companion object {
        fun decode(text: String?): CameraSpot? {
            val parts = text?.split(',')?.mapNotNull { it.toFloatOrNull() } ?: return null
            if (parts.size != 5 || parts.any { !it.isFinite() }) return null
            return CameraSpot(parts[0], parts[1], parts[2], parts[3], parts[4])
        }
    }
}
