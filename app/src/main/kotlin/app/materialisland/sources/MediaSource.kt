package app.materialisland.sources

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.os.BundleCompat
import app.materialisland.island.Island
import app.materialisland.island.Media
import app.materialisland.island.MediaControls
import app.materialisland.island.SettingsStore

/** Follows every media session on the device. Needs an active notification listener. */
class MediaSource(private val context: Context, private val listener: ComponentName) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val sessions = mutableMapOf<MediaSession.Token, Session>()
    /** Which session each media notification is for. Android leaves that out when it reports one as removed. */
    private val notices = mutableMapOf<String, MediaSession.Token>()
    /** Delayed messages stand still while the phone sleeps, so check again when it wakes. */
    private val onWake = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = sessions.values.forEach { it.expireIfStale() }
    }
    private val onSessionsChanged =
        MediaSessionManager.OnActiveSessionsChangedListener { sync(it.orEmpty()) }

    private val pausedLingerMs get() = SettingsStore.get(context).settings.value.pausedMinutes * 60_000L

    fun start() {
        manager.addOnActiveSessionsChangedListener(onSessionsChanged, listener, handler)
        sync(manager.getActiveSessions(listener))
        context.registerReceiver(onWake, IntentFilter(Intent.ACTION_SCREEN_ON))
    }

    fun stop() {
        context.unregisterReceiver(onWake)
        manager.removeOnActiveSessionsChangedListener(onSessionsChanged)
        sync(emptyList())
    }

    fun noticePosted(sbn: StatusBarNotification) {
        val token = BundleCompat.getParcelable(
            sbn.notification.extras, Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java,
        )
        if (token == null) {
            notices.remove(sbn.key)
        } else {
            notices[sbn.key] = token
            sessions[token]?.noticeIsBack()
        }
    }

    /** [byUser] when they swiped it away, and not the app itself. */
    fun noticeRemoved(key: String, byUser: Boolean) {
        val token = notices.remove(key) ?: return
        // Some apps take it down only to put up another.
        handler.postDelayed({ if (token !in notices.values) sessions[token]?.noticeIsGone(byUser) }, 500)
    }

    private fun sync(controllers: List<MediaController>) {
        val active = controllers.map { it.sessionToken }.toSet()
        (sessions.keys - active).forEach { sessions.remove(it)?.close() }
        controllers.forEach { sessions.getOrPut(it.sessionToken) { Session(it) } }
    }

    private inner class Session(private val controller: MediaController) :
        MediaController.Callback(), MediaControls {

        private val key = "media:${controller.packageName}:${controller.sessionToken.hashCode()}"
        private val appName = context.appLabel(controller.packageName)
        private val appIcon =
            context.appIcon(controller.packageName, (32 * context.resources.displayMetrics.density).toInt())
        private var title = ""
        private var artist = ""
        private var art: android.graphics.Bitmap? = null
        private var accent: Int? = null
        private var durationMs = 0L
        private var shown = false
        private var pausedAt = 0L
        /** Its notification went away. What is paused then has nothing left to come back to. */
        private var noticeGone = false
        /** The user swiped the notification away, even if it plays on. */
        private var dismissed = false
        // Not hide(): the user may have chosen a longer time since.
        private val expirePaused = Runnable { publish() }

        init {
            controller.registerCallback(this, handler)
            onMetadataChanged(controller.metadata)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            val description = metadata?.description
            title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: description?.title?.toString().orEmpty()
            artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: description?.subtitle?.toString().orEmpty()
            durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0
            art = (
                metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: description?.iconBitmap
                )?.fitted()
            accent = art?.accentColor()
            publish()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()

        override fun onSessionDestroyed() {
            sessions.remove(controller.sessionToken)
            close()
        }

        private fun publish() {
            val state = controller.playbackState
            val playing = state?.state in PLAYING
            handler.removeCallbacks(expirePaused)
            if (!playing) dismissed = false
            when {
                state == null || state.state in ENDED || title.isEmpty() -> return hide()
                dismissed || noticeGone && !playing -> return hide()
                // Sessions linger for days after use. Only pick one up once it plays.
                !playing && !shown -> return
                playing -> pausedAt = 0
                else -> {
                    if (pausedAt == 0L) pausedAt = SystemClock.elapsedRealtime()
                    if (expireIfStale()) return
                    handler.postDelayed(expirePaused, pausedLingerMs - (SystemClock.elapsedRealtime() - pausedAt))
                }
            }
            shown = true
            val can = { action: Long -> state.actions and action != 0L }
            Island.show(
                Media(
                    key = key,
                    pkg = controller.packageName,
                    appName = appName,
                    title = title,
                    artist = artist,
                    art = art,
                    appIcon = appIcon,
                    accent = accent,
                    playing = playing,
                    positionMs = state.position.coerceAtLeast(0),
                    positionAt = state.lastPositionUpdateTime.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
                    speed = if (state.state == PlaybackState.STATE_BUFFERING) 0f else state.playbackSpeed,
                    durationMs = durationMs,
                    canSkipPrevious = can(PlaybackState.ACTION_SKIP_TO_PREVIOUS),
                    canSkipNext = can(PlaybackState.ACTION_SKIP_TO_NEXT),
                    canSeek = can(PlaybackState.ACTION_SEEK_TO),
                    controls = this,
                ),
            )
        }

        fun noticeIsGone(byUser: Boolean) {
            noticeGone = true
            dismissed = byUser
            publish()
        }

        fun noticeIsBack() {
            if (!noticeGone) return
            noticeGone = false
            dismissed = false
            publish()
        }

        fun expireIfStale(): Boolean {
            val stale = pausedAt != 0L && SystemClock.elapsedRealtime() - pausedAt >= pausedLingerMs
            if (stale) hide()
            return stale
        }

        private fun hide() {
            pausedAt = 0
            if (shown) Island.remove(key)
            shown = false
        }

        fun close() {
            handler.removeCallbacks(expirePaused)
            controller.unregisterCallback(this)
            hide()
        }

        override fun playPause() {
            if (controller.playbackState?.state in PLAYING) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
        }

        override fun next() = controller.transportControls.skipToNext()
        override fun previous() = controller.transportControls.skipToPrevious()
        override fun seekTo(positionMs: Long) = controller.transportControls.seekTo(positionMs)

        override fun open() {
            controller.sessionActivity?.launch() ?: context.openApp(controller.packageName)
        }
    }

    private companion object {
        val PLAYING = setOf(
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_FAST_FORWARDING,
            PlaybackState.STATE_REWINDING,
        )
        val ENDED = setOf(PlaybackState.STATE_NONE, PlaybackState.STATE_STOPPED, PlaybackState.STATE_ERROR)
    }
}

/** Sends the intent, passing on our right to open an activity from the background. */
fun PendingIntent.launch(context: Context? = null, fillIn: Intent? = null): Boolean = try {
    val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        @Suppress("DEPRECATION") // The replacement constant needs API 36.
        ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            .toBundle()
    } else {
        null
    }
    send(context, 0, fillIn, null, null, null, options)
    true
} catch (e: PendingIntent.CanceledException) {
    Log.w("Island", "Intent was already cancelled", e)
    false
}

fun Context.openApp(pkg: String) {
    val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
