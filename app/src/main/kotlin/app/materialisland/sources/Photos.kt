package app.materialisland.sources

import android.app.Notification
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.BundleCompat
import app.materialisland.island.Photo
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The picture a notification is about, if it has one. */
fun photoIn(extras: Bundle, lastMessage: Notification.MessagingStyle.Message?): Photo? {
    val sent = lastMessage?.dataUri
    if (sent != null && lastMessage.dataMimeType?.startsWith("image/") == true) return sent.photo(null)

    val description = extras.getCharSequence(Notification.EXTRA_PICTURE_CONTENT_DESCRIPTION)?.toString()
    BundleCompat.getParcelable(extras, Notification.EXTRA_PICTURE, Bitmap::class.java)
        ?.let { return Photo(bitmap = it, description = description) }
    val icon = BundleCompat.getParcelable(extras, Notification.EXTRA_PICTURE_ICON, Icon::class.java) ?: return null
    // Read as a file, it can be scaled down on the way in.
    return if (icon.type == Icon.TYPE_URI) icon.uri.photo(description) else Photo(icon = icon, description = description)
}

/** Only what another app shares. Anything else would be read with our own rights. */
private fun Uri.photo(description: String?) =
    takeIf { scheme == ContentResolver.SCHEME_CONTENT }?.let { Photo(uri = it, description = description) }

/** Null when it cannot be read: the app decides who may, and can take it back along with the notification. */
suspend fun Photo.load(context: Context, maxPx: Int): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        bitmap?.fitted(maxPx)
            ?: icon?.loadDrawable(context)?.toBitmap()?.fitted(maxPx)
            ?: uri?.let { decode(context, it, maxPx) }
    }.onFailure { Log.w("Island", "Could not load a picture", it) }.getOrNull()
}

private fun decode(context: Context, uri: Uri, maxPx: Int): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val factor = maxPx.toFloat() / maxOf(info.size.width, info.size.height)
        if (factor < 1f) {
            decoder.setTargetSize(
                (info.size.width * factor).roundToInt().coerceAtLeast(1),
                (info.size.height * factor).roundToInt().coerceAtLeast(1),
            )
        }
    }

/** Covers a square of [sidePx] in its own proportions, to be cropped to it. */
fun Icon.toCoverOrNull(context: Context, sidePx: Int): Bitmap? = runCatching {
    val drawable = loadDrawable(context) ?: return null
    val (width, height) = coverSize(drawable.intrinsicWidth, drawable.intrinsicHeight, sidePx)
    drawable.toBitmap(width, height)
}.getOrNull()

/** The size at which [width] by [height] just covers a square of [side]. Without a size of its own, that square. */
fun coverSize(width: Int, height: Int, side: Int): Pair<Int, Int> {
    if (width <= 0 || height <= 0) return side to side
    val factor = side.toFloat() / minOf(width, height)
    // A banner would take a lot of memory for the little of it that shows.
    fun scaled(length: Int) = (length * factor).roundToInt().coerceIn(side, side * 4)
    return scaled(width) to scaled(height)
}
