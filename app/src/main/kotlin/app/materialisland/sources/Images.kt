package app.materialisland.sources

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.Icon
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.get
import androidx.core.graphics.scale

private const val ART_PX = 320

/** Shrinks to at most [max] px a side; notification and album art can be several megapixels. */
fun Bitmap.fitted(max: Int = ART_PX): Bitmap {
    val longest = maxOf(width, height)
    if (longest <= max) return this
    val factor = max.toFloat() / longest
    return scale((width * factor).toInt().coerceAtLeast(1), (height * factor).toInt().coerceAtLeast(1))
}

/** The picture another app offers at [uri], or null if there is none or it is not for us. Takes a while. */
fun Context.pictureAt(uri: Uri): Bitmap? = runCatching {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > ART_PX) {
            val factor = ART_PX.toFloat() / longest
            decoder.setTargetSize(
                (info.size.width * factor).toInt().coerceAtLeast(1),
                (info.size.height * factor).toInt().coerceAtLeast(1),
            )
        }
    }
}.getOrNull()

/**
 * The picture on a button of [pkg], to be filled with a colour of ours. Null when it can't be loaded, or
 * would be nothing or a plain block that way.
 */
fun Context.buttonShape(pkg: String, resId: Int, sizePx: Int): Bitmap? {
    if (resId == 0) return null
    val shape = Icon.createWithResource(pkg, resId).toBitmapOrNull(this, sizePx) ?: return null
    val solid = (0 until sizePx).sumOf { y -> (0 until sizePx).count { x -> Color.alpha(shape[x, y]) > 127 } }
    return shape.takeIf { solid > 0 && solid < sizePx * sizePx * 0.95f }
}

fun Icon.toBitmapOrNull(context: Context, sizePx: Int): Bitmap? =
    runCatching { loadDrawable(context)?.toBitmap(sizePx, sizePx) }.getOrNull()

/** In its own proportions, and no larger than artwork needs to be. */
fun Icon.pictureOrNull(context: Context): Bitmap? =
    runCatching { loadDrawable(context)?.toBitmap()?.fitted() }.getOrNull()

fun Context.appLabel(pkg: String): String = runCatching {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

fun Context.appIcon(pkg: String, sizePx: Int): Bitmap? =
    runCatching { packageManager.getApplicationIcon(pkg).toBitmap(sizePx, sizePx) }.getOrNull()

/**
 * The most prominent colourful hue in the image, lightened enough to read on a dark island.
 * Null when the image is essentially grey.
 */
fun Bitmap.accentColor(): Int? {
    val side = 24
    val small = scale(side, side).let {
        if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it
    }
    val weight = FloatArray(12)
    val hue = FloatArray(12)
    val saturation = FloatArray(12)
    val hsv = FloatArray(3)
    for (y in 0 until side) for (x in 0 until side) {
        Color.colorToHSV(small[x, y], hsv)
        val vividness = hsv[1] * hsv[2]
        if (vividness < 0.15f) continue
        val bin = (hsv[0] / 30f).toInt().coerceIn(0, 11)
        weight[bin] += vividness
        hue[bin] += hsv[0] * vividness
        saturation[bin] += hsv[1] * vividness
    }
    val best = weight.indices.maxBy { weight[it] }
    if (weight[best] < side * side * 0.02f) return null
    return Color.HSVToColor(
        floatArrayOf(hue[best] / weight[best], (saturation[best] / weight[best]).coerceIn(0.25f, 0.55f), 0.95f),
    )
}
