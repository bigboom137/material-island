package app.materialisland.sources

import android.app.Notification
import android.content.Context
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import app.materialisland.island.Chronometer

/** A timer or stopwatch, and what its app says about it. */
class CustomCount(val chronometer: Chronometer, val text: String?)

/**
 * Finds the count in notifications that draw their own layout instead of saying what is in them.
 * Google's Clock does so for its timers and its stopwatch.
 */
class CustomCounts(private val context: Context) {
    /** Which notifications have counted, and whether down. Once paused, nothing but their text is left of it. */
    private val countsDown = LinkedHashMap<String, Boolean>()

    fun find(sbn: StatusBarNotification): CustomCount? {
        val views = sbn.notification.layout() ?: return null
        // Another app's layout can fail in any way it likes.
        val shown = runCatching { views.apply(context, FrameLayout(context)).texts() }.getOrNull() ?: return null
        val now = System.currentTimeMillis()

        val running = shown.firstNotNullOfOrNull { it as? android.widget.Chronometer }
        if (running != null) {
            countsDown.remove(sbn.key)
            countsDown[sbn.key] = running.isCountDown
            if (countsDown.size > 50) countsDown.remove(countsDown.keys.first())
            val base = running.base - SystemClock.elapsedRealtime() + now
            return CustomCount(
                Chronometer(base, running.isCountDown, totalMs = if (running.isCountDown) (base - now).coerceAtLeast(0) else 0),
                shown.firstNotNullOfOrNull { view -> view.line().takeIf { view !== running } },
            )
        }

        val down = countsDown[sbn.key] ?: return null
        val lines = shown.mapNotNull { it.line() }
        val left = lines.firstNotNullOfOrNull(::parseCount) ?: return null
        return CustomCount(
            Chronometer(
                baseMs = if (down) now + left else now - left,
                countsDown = down,
                totalMs = if (down) left.coerceAtLeast(0) else 0,
                stoppedAt = now,
            ),
            lines.firstOrNull { parseCount(it) == null },
        )
    }

    @Suppress("DEPRECATION") // Only building these is discouraged.
    private fun Notification.layout() = contentView ?: bigContentView

    private fun View.texts(): List<TextView> = when {
        visibility != View.VISIBLE -> emptyList()
        this is TextView -> listOf(this)
        this is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }
        else -> emptyList()
    }

    private fun TextView.line() = text?.toString()?.trim()?.ifEmpty { null }
}

private val COUNT = Regex("""([-\u2212]?)(?:(\p{Nd}+):)?(\p{Nd}{1,2}):(\p{Nd}{2})""")

/** The milliseconds in a count such as "1:02:03" or "−0:05". Null for any other text. */
fun parseCount(text: String): Long? {
    val (sign, hours, minutes, seconds) = COUNT.matchEntire(text.trim())?.destructured ?: return null
    val total = ((hours.ifEmpty { "0" }.toLongOrNull() ?: return null) * 60 + minutes.toLong()) * 60 + seconds.toLong()
    return if (sign.isEmpty()) total * 1000 else -total * 1000
}
