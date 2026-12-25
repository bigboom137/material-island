package app.materialisland.sources

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

// The curve Android's own slider has followed since version 9, so that both show the same place for the same
// brightness. It is the one of HLG video: a square root for the dark part, and a logarithm above.
private const val A = 0.17883277f
private const val B = 0.28466892f
private const val C = 0.55991073f

/** Where on the slider, 0..1, a brightness [setting] of 1..255 is. */
fun brightnessToSlider(setting: Int): Float {
    val light = ((setting - 1) / 254f).coerceIn(0f, 1f) * 12
    return (if (light <= 1) sqrt(light) / 2 else A * ln(light - B) + C).coerceIn(0f, 1f)
}

/** The brightness setting, 1..255, for a place on the slider. */
fun sliderToBrightness(place: Float): Int {
    val light = if (place <= 0.5f) 4 * place * place else exp((place - C) / A) + B
    return (1 + light / 12 * 254).roundToInt().coerceIn(1, 255)
}
