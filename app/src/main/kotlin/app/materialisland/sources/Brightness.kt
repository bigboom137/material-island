package app.materialisland.sources

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The darkest the slider goes. Android takes 1, but on many phones nothing can be seen then, not even the way
 * back. 10 is the default lowest in Android's own source, which phone makers may change.
 */
const val MIN_BRIGHTNESS = 10
private const val MAX_BRIGHTNESS = 255
private const val RANGE = (MAX_BRIGHTNESS - MIN_BRIGHTNESS).toFloat()

// The curve Android's own slider has followed since version 9, here from the darkest we allow. So the two show
// nearly the same place for a bright screen, and differ for a dark one.
// It is the one of HLG video: a square root for the dark part, and a logarithm above.
private const val A = 0.17883277f
private const val B = 0.28466892f
private const val C = 0.55991073f

/** Where on the slider, 0..1, a brightness [setting] is. Darker than [MIN_BRIGHTNESS] is at 0. */
fun brightnessToSlider(setting: Int): Float {
    val light = ((setting - MIN_BRIGHTNESS) / RANGE).coerceIn(0f, 1f) * 12
    return (if (light <= 1) sqrt(light) / 2 else A * ln(light - B) + C).coerceIn(0f, 1f)
}

/** The brightness setting, [MIN_BRIGHTNESS]..255, for a place on the slider. */
fun sliderToBrightness(place: Float): Int {
    val light = if (place <= 0.5f) 4 * place * place else exp((place - C) / A) + B
    return (MIN_BRIGHTNESS + light / 12 * RANGE).roundToInt().coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
}
