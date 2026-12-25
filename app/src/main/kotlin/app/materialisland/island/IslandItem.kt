package app.materialisland.island

import android.app.PendingIntent
import android.app.RemoteInput
import android.graphics.Bitmap

/** Something the island can show. */
sealed interface IslandItem {
    /** Stable identity, so updates replace the previous version in place. */
    val key: String

    /** Package the item came from; null for system events. */
    val pkg: String?
}

/** An item that stays for as long as its source keeps it alive, and can be expanded. */
sealed interface LiveItem : IslandItem {
    val priority: Int
}

data class Media(
    override val key: String,
    override val pkg: String,
    val appName: String,
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val appIcon: Bitmap?,
    /** Dominant colour of the artwork, if it has one. */
    val accent: Int?,
    val playing: Boolean,
    val positionMs: Long,
    /** elapsedRealtime at which [positionMs] was true. */
    val positionAt: Long,
    val speed: Float,
    /** 0 when unknown, as with live streams. */
    val durationMs: Long,
    /** Whether [MediaControls.previous] does anything. */
    val canSkipPrevious: Boolean,
    val canSkipNext: Boolean,
    val canSeek: Boolean,
    val controls: MediaControls,
    /** Previous and next move a few seconds back and forward instead, as in a podcast without a list. */
    val jumps: Boolean = false,
    /** Up to [MediaExtra.MAX] more buttons. */
    val extras: List<MediaExtra> = emptyList(),
) : LiveItem {
    val previousLabel get() = if (jumps) "Rewind" else "Previous"
    val nextLabel get() = if (jumps) "Fast forward" else "Next"


    override val priority get() = if (playing) 40 else 10

    fun positionNow(elapsedRealtime: Long): Long {
        // The clock on the screen only ticks now and then, and can be behind a position that just came in.
        val since = (elapsedRealtime - positionAt).coerceAtLeast(0)
        val moved = if (playing) (since * speed).toLong() else 0L
        val now = (positionMs + moved).coerceAtLeast(0)
        return if (durationMs > 0) now.coerceAtMost(durationMs) else now
    }
}

interface MediaControls {
    fun playPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    /** Presses the [MediaExtra] with this id. */
    fun extra(id: String) = Unit
    fun open()
}

enum class NoticeKind { CALL, TIMER, NAVIGATION, PROGRESS, LIVE, MESSAGE }

/** Anything that came in as a notification. [NoticeKind.MESSAGE] pops up briefly; the rest stay. */
data class Notice(
    override val key: String,
    override val pkg: String,
    val kind: NoticeKind,
    val appName: String,
    val appIcon: Bitmap?,
    val title: String,
    val text: String,
    val largeIcon: Bitmap? = null,
    /** Colour the posting app asked for; null when it left the default. */
    val color: Int? = null,
    val incomingCall: Boolean = false,
    /** 0..1, or null when there is no known progress. */
    val progress: Float? = null,
    val indeterminate: Boolean = false,
    val chronometer: Chronometer? = null,
    /** A few characters the app wants shown in tight spaces, such as an ETA. */
    val shortText: String? = null,
    val actions: List<NoticeAction> = emptyList(),
    val open: PendingIntent? = null,
    val autoCancel: Boolean = false,
    val onLockScreen: LockScreen = LockScreen.SHOW,
) : LiveItem {
    override val priority
        get() = when (kind) {
            NoticeKind.CALL -> if (incomingCall) 100 else 90
            NoticeKind.TIMER -> 70
            NoticeKind.NAVIGATION -> 60
            NoticeKind.LIVE -> 50
            NoticeKind.PROGRESS -> 30
            NoticeKind.MESSAGE -> 0
        }

    /** The version that is safe to show while locked, or null if there is none. */
    fun whileLocked(): Notice? = when (onLockScreen) {
        LockScreen.HIDE -> null
        LockScreen.SHOW -> copy(actions = actions.filterNot { it.needsUnlock || it.reply != null })
        LockScreen.REDACT -> copy(
            title = appName,
            text = "Unlock to view",
            largeIcon = null,
            shortText = null,
            actions = emptyList(),
        )
    }
}

/** How much of a notification may be seen while the device is locked. */
enum class LockScreen { SHOW, REDACT, HIDE }

data class Chronometer(
    /** Wall-clock time the count runs from, or down to. */
    val baseMs: Long,
    val countsDown: Boolean,
    /** For a count down, how much time there was when it was first seen. */
    val totalMs: Long = 0,
    /** Wall-clock time at which it was paused; null while it runs. */
    val stoppedAt: Long? = null,
)

data class NoticeAction(
    val title: String,
    val intent: PendingIntent?,
    /** Set when the action takes a typed reply. */
    val reply: RemoteInput? = null,
    val style: Style = Style.NORMAL,
    /** The app wants the user authenticated before this runs. */
    val needsUnlock: Boolean = false,
) {
    enum class Style { NORMAL, ACCEPT, DECLINE }
}

data class Torch(val level: Int, val maxLevel: Int) : LiveItem {
    override val key get() = KEY
    override val pkg get() = null
    override val priority get() = 20

    companion object {
        const val KEY = "torch"
    }
}

/** What Cloudive, the app in which an AI works the phone, is doing right now. */
data class CloudiveTask(
    val phase: Phase,
    val text: String = "",
    /** Whether it hears someone, while [Phase.LISTENING]. */
    val speaking: Boolean = false,
    val icon: Bitmap? = null,
) : LiveItem {
    override val key get() = KEY
    override val pkg get() = PKG

    /** Only calls come before it: a way to stop it should never be far. */
    override val priority get() = 80

    /** The user took over the phone, and it goes on when they say so. */
    val canCarryOn get() = phase == Phase.PAUSED

    enum class Phase { THINKING, ACTING, PAUSED, YOUR_TURN, LISTENING, DONE }

    companion object {
        const val KEY = "cloudive"
        const val PKG = "app.cloudive.android"
    }
}

/** A short confirmation that something about the phone changed. */
data class SystemEvent(
    val kind: Kind,
    val label: String,
    val value: String = "",
    /** 0..1 for events that carry a level. */
    val level: Float? = null,
) : IslandItem {
    override val key get() = "system:$kind"
    override val pkg get() = null

    enum class Kind {
        CHARGING, UNPLUGGED, BATTERY_LOW,
        RING, VIBRATE, SILENT,
        HEADPHONES, SPEAKER,
        UNLOCKED,
        DND_ON, DND_OFF,
        AWAKE_ON, AWAKE_OFF,
    }
}
