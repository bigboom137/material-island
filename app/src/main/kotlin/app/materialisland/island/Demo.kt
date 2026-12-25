package app.materialisland.island

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Stand-in events, so the island can be tried without waiting for a real call. */
enum class Demo(val label: String) {
    MUSIC("Music"), CALL("Call"), TIMER("Timer"), DOWNLOAD("Download"), MESSAGE("Message"), CHARGING("Charging"),
    HEADPHONES("Headphones");

    fun play() {
        jobs[this]?.cancel()
        jobs[this] = scope.launch {
            when (this@Demo) {
                MUSIC -> {
                    Island.show(DemoPlayer().media())
                    delay(30_000)
                    Island.remove("demo:MUSIC")
                }
                CALL -> {
                    Island.show(
                        notice(NoticeKind.CALL, "Ada Lovelace", "Mobile").copy(
                            incomingCall = true,
                            actions = listOf(
                                NoticeAction("Decline", null, style = NoticeAction.Style.DECLINE),
                                NoticeAction("Answer", null, style = NoticeAction.Style.ACCEPT),
                            ),
                        ),
                    )
                    delay(15_000)
                    Island.remove("demo:CALL")
                }
                TIMER -> {
                    val end = System.currentTimeMillis() + 30_000
                    Island.show(notice(NoticeKind.TIMER, "Tea", "Timer").copy(chronometer = Chronometer(end, countsDown = true, totalMs = 30_000)))
                    delay(30_000)
                    Island.remove("demo:TIMER")
                }
                DOWNLOAD -> {
                    for (step in 0..100) {
                        Island.show(notice(NoticeKind.PROGRESS, "holiday-photos.zip", "Downloading").copy(progress = step / 100f))
                        delay(150)
                    }
                    Island.remove("demo:DOWNLOAD")
                }
                MESSAGE -> Island.flash(
                    notice(NoticeKind.MESSAGE, "Grace Hopper", "Found it. There was an actual moth in the relay."), 5_000,
                )
                HEADPHONES -> Island.flash(SystemEvent(SystemEvent.Kind.HEADPHONES, "Headphones", "64%", 0.64f), 3_000)
                CHARGING -> Island.flash(SystemEvent(SystemEvent.Kind.CHARGING, "Charging", "82%", 0.82f), 3_000)
            }
        }
    }

    private fun notice(kind: NoticeKind, title: String, text: String) = Notice(
        key = "demo:$name", pkg = "demo", kind = kind, appName = "Demo", appIcon = null, title = title, text = text,
    )

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val jobs = mutableMapOf<Demo, Job>()
    }
}

/** Examples for previews inside the app. */
fun sampleItems(): List<IslandItem> = listOf(
    DemoPlayer().media(),
    SystemEvent(SystemEvent.Kind.CHARGING, "Charging", "82%", 0.82f),
    SystemEvent(SystemEvent.Kind.HEADPHONES, "Headphones", "64%", 0.64f),
)

private class DemoPlayer : MediaControls {
    private var playing = true
    private var position = 48_000L
    private var since = SystemClock.elapsedRealtime()
    private var liked = false
    private var shuffled = false
    private val songs = listOf("Clair de Lune" to 302_000L, "Arabesque No. 1" to 254_000L)
    private var song = 0
    private val art = gradient()

    fun media() = Media(
        key = "demo:MUSIC", pkg = "demo", appName = "Demo", title = songs[song].first, artist = "Claude Debussy",
        art = art, appIcon = null, accent = Color.rgb(255, 176, 138), playing = playing, positionMs = position, positionAt = since,
        speed = 1f, durationMs = songs[song].second, canSkipPrevious = true, canSkipNext = true, canSeek = true, controls = this,
        extras = listOf(
            MediaExtra("shuffle", if (shuffled) "Turn shuffle off" else "Shuffle"),
            MediaExtra("like", if (liked) "Unlike" else "Like"),
        ),
    )

    private fun update(position: Long, playing: Boolean = this.playing) {
        this.position = position
        this.playing = playing
        since = SystemClock.elapsedRealtime()
        Island.show(media())
    }

    override fun playPause() = update(media().positionNow(SystemClock.elapsedRealtime()), !playing)
    override fun next() = skip()
    override fun previous() = skip()
    override fun seekTo(positionMs: Long) = update(positionMs)

    /** There are only two, so both ways lead to the other one. */
    private fun skip() {
        song = 1 - song
        update(0)
    }

    override fun extra(id: String) {
        if (id == "like") liked = !liked else shuffled = !shuffled
        update(media().positionNow(SystemClock.elapsedRealtime()))
    }

    override fun open() = Unit

    private fun gradient(): Bitmap {
        val side = 192
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val s = side.toFloat()
        paint.shader = LinearGradient(0f, 0f, s, s, Color.rgb(255, 140, 97), Color.rgb(84, 46, 140), Shader.TileMode.CLAMP)
        val canvas = Canvas(bitmap)
        canvas.drawRect(0f, 0f, s, s, paint)
        paint.shader = null
        paint.color = Color.rgb(255, 232, 204)
        canvas.drawCircle(s * 0.66f, s * 0.36f, s * 0.17f, paint)
        return bitmap
    }
}
