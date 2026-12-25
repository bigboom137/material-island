package app.materialisland.overlay

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** From 1, the same, to 21, black on white. */
fun contrast(a: Color, b: Color): Float {
    val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
    return (light + 0.05f) / (dark + 0.05f)
}

/** Lightened or darkened no more than it takes to stand out from [background], as far as shapes have to. */
fun Color.readableOn(background: Color, atLeast: Float = 3f): Color {
    val end = if (contrast(Color.White, background) >= contrast(Color.Black, background)) Color.White else Color.Black
    return (0..10).map { lerp(this, end, it / 10f) }.firstOrNull { contrast(it, background) >= atLeast } ?: end
}

private val Ink = Color(0xFF16161A)

/** For what is drawn on top of this colour. */
fun Color.ink(): Color = if (contrast(Ink, this) >= contrast(Color.White, this)) Ink else Color.White
