package app.materialisland.sources

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.os.BundleCompat
import app.materialisland.island.ANNOUNCE_MS
import app.materialisland.island.Island
import app.materialisland.island.Media
import app.materialisland.island.MediaControls
import app.materialisland.island.MediaExtra
import app.materialisland.island.SettingsStore
import app.materialisland.island.Track
import app.materialisland.island.announces
import app.materialisland.island.mediaSteps
import app.materialisland.island.track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Follows every media session on the device. Needs an active notification listener. */
class MediaSource(private val context: Context, private val listener: ComponentName) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sessions = mutableMapOf<MediaSession.Token, Session>()
    /** Which session each media notification is for. Android leaves that out when it reports one as removed. */
    private val notices = mutableMapOf<String, MediaSession.Token>()
    /** What each app played last. Not kept by session, because some apps start a new one for every song. */
    private val heard = mutableMapOf<String, Track>()
    /** What already plays when we arrive has not just started. */
    private var arriving = false
    /** Delayed messages stand still while the phone sleeps, so check again when it wakes. */
    private val onWake = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = sessions.values.forEach { it.expireIfStale() }
    }
    private val onSessionsChanged =
        MediaSessionManager.OnActiveSessionsChangedListener { sync(it.orEmpty()) }

    private val pausedLingerMs get() = SettingsStore.get(context).settings.value.pausedMinutes * 60_000L

    fun start() {
        manager.addOnActiveSessionsChangedListener(onSessionsChanged, listener, handler)
        arriving = true
        sync(manager.getActiveSessions(listener))
        arriving = false
        context.registerReceiver(onWake, IntentFilter(Intent.ACTION_SCREEN_ON))
    }

    fun stop() {
        context.unregisterReceiver(onWake)
        manager.removeOnActiveSessionsChangedListener(onSessionsChanged)
        sync(emptyList())
        scope.coroutineContext.cancelChildren()
    }

    fun noticePosted(sbn: StatusBarNotification) {
        val token = BundleCompat.getParcelable(
            sbn.notification.extras, Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java,
        )
        if (token == null) {
            notices.remove(sbn.key)
        } else {
            notices[sbn.key] = token
            sessions[token]?.run {
                noticePicture(sbn.notification.getLargeIcon())
                noticeIsBack()
            }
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
        /** Most sessions never play anything, so not before it is needed. */
        private val appIcon by lazy {
            context.appIcon(controller.packageName, (32 * context.resources.displayMetrics.density).toInt())
        }
        private var track = Track("", "")
        private var trackSince = 0L

        private var art: Bitmap? = null
        private var accent: Int? = null
        /** The song [art] belongs to. The last picture stays for a moment while the next one is on its way. */
        private var artTrack: Track? = null
        /** From the notification, whose next picture then counts too: it can come after the name of the song. */
        private var artFromNotice = false
        private var artJob: Job? = null
        private var pictures = Pictures(null, emptyList())
        /** On the notification, for apps that leave the picture out of the session. */
        private var noticeIcon: Icon? = null

        private var extras = emptyList<MediaExtra>()
        private val shapes = mutableMapOf<Int, Bitmap?>()
        private var shapesJob: Job? = null

        private var durationMs = 0L
        private var playing = false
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
            val now = Track(
                title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.ifBlank { null }
                    ?: description?.title?.toString().orEmpty(),
                artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.ifBlank { null }
                    ?: description?.subtitle?.toString().orEmpty(),
            )
            if (!now.isSameAs(track)) trackSince = SystemClock.elapsedRealtime()
            track = now
            durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0
            pictures = Pictures(
                metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: description?.iconBitmap,
                ART_URIS.mapNotNull { metadata?.getString(it) }.distinct().map(Uri::parse)
                    .filter { it.scheme == ContentResolver.SCHEME_CONTENT },
            )
            loadArt()
            publish()
        }

        fun noticePicture(icon: Icon?) {
            noticeIcon = icon
            if (pictures.bitmap != null) return
            // Nothing else has a picture either, so whatever is showing is out of date.
            if (icon == null && pictures.uris.isEmpty()) artTrack = null
            // Some notifications are posted again every second.
            if (pictures.uris.isEmpty() || artFromNotice || !track.isSameAs(artTrack)) loadArt()
        }

        private fun loadArt() {
            artJob?.cancel()
            val from = pictures
            val icon = noticeIcon
            val wanted = track
            val before = art to accent
            artJob = scope.launch {
                // Metadata tends to come in steps, and a picture that comes and goes flickers. But the
                // last song's should not stay if this one has none.
                val giveUp = launch {
                    delay(trackSince + ART_GRACE_MS - SystemClock.elapsedRealtime())
                    if (art != null && !wanted.isSameAs(artTrack)) {
                        art = null
                        accent = null
                        publish()
                    }
                }
                val (found, colour, fromNotice) = withContext(Dispatchers.IO) {
                    val own = from.bitmap?.fitted() ?: from.uris.firstNotNullOfOrNull { context.pictureAt(it) }
                    val picture = own ?: icon?.pictureOrNull(context)
                    // The same one again, as with every like or change of volume.
                    val (art, accent) = if (picture != null && before.first?.sameAs(picture) == true) before
                    else picture to picture?.accentColor()
                    Triple(art, accent, own == null)
                }
                if (found == null) return@launch
                giveUp.cancel()
                art = found
                accent = colour
                artTrack = wanted
                artFromNotice = fromNotice
                publish()
            }
        }

        /** The app's own buttons. They change together, once there is a picture for each. */
        private fun refreshExtras(state: PlaybackState) {
            val wanted = state.customActions.filter { !it.name.isNullOrBlank() }.take(MediaExtra.MAX)
            val missing = wanted.map { it.icon }.filter { it !in shapes }
            if (missing.isEmpty()) {
                extras = wanted.map { MediaExtra(it.action, it.name.toString(), shapes[it.icon]) }
            } else if (shapesJob?.isActive != true) {
                shapesJob = scope.launch {
                    val px = (24 * context.resources.displayMetrics.density).toInt()
                    shapes += withContext(Dispatchers.IO) {
                        missing.associateWith { context.buttonShape(controller.packageName, it, px) }
                    }
                    shapesJob = null
                    publish()
                }
            }
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()

        override fun onSessionDestroyed() {
            sessions.remove(controller.sessionToken)
            close()
        }

        private fun publish() {
            val state = controller.playbackState
            // On its way to another song it is neither playing nor paused, so it stays what it was.
            if (state?.state !in BETWEEN) playing = state?.state in PLAYING
            handler.removeCallbacks(expirePaused)
            if (!playing && state?.state !in BETWEEN) dismissed = false
            when {
                state == null || state.state in ENDED || track.title.isBlank() -> return hide()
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
            refreshExtras(state)
            val steps = mediaSteps(state.actions, durationMs)
            val media = Media(
                key = key,
                pkg = controller.packageName,
                appName = appName,
                title = track.title,
                artist = track.artist,
                art = art,
                appIcon = appIcon,
                accent = accent,
                playing = playing,
                positionMs = state.position.coerceAtLeast(0),
                positionAt = state.lastPositionUpdateTime.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
                speed = if (state.state in MOVING) state.playbackSpeed else 0f,
                // How long it is says nothing without knowing how far along it is.
                durationMs = if (state.position == PlaybackState.PLAYBACK_POSITION_UNKNOWN) 0 else durationMs,
                canSkipPrevious = steps.back,
                canSkipNext = steps.forward,
                canSeek = state.actions and PlaybackState.ACTION_SEEK_TO != 0L,
                controls = this,
                jumps = steps.jump,
                extras = extras.ifEmpty { if (steps.jumpsToo && state.customActions.isEmpty()) JUMPS else emptyList() },
            )
            Island.show(media)
            if (playing) announce(media)
        }

        private fun announce(media: Media) {
            val before = heard.put(media.pkg, media.track)
            if (arriving) return
            val settings = SettingsStore.get(context).settings.value
            if (announces(media, before, Island.state.value, settings)) Island.flash(media, ANNOUNCE_MS)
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
            if (stale) {
                // After this long, picking the song up again is starting it.
                heard.remove(controller.packageName)
                hide()
            }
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
            artJob?.cancel()
            shapesJob?.cancel()
            hide()
        }

        override fun playPause() {
            if (playing) controller.transportControls.pause() else controller.transportControls.play()
        }

        private val jumps get() = mediaSteps(controller.playbackState?.actions ?: 0, durationMs).jump

        override fun next() =
            controller.transportControls.run { if (jumps) fastForward() else skipToNext() }

        override fun previous() =
            controller.transportControls.run { if (jumps) rewind() else skipToPrevious() }

        override fun seekTo(positionMs: Long) = controller.transportControls.seekTo(positionMs)

        override fun extra(id: String) {
            val transport = controller.transportControls
            when (id) {
                MediaExtra.REWIND -> transport.rewind()
                MediaExtra.FAST_FORWARD -> transport.fastForward()
                else -> controller.playbackState?.customActions?.firstOrNull { it.action == id }
                    ?.let { transport.sendCustomAction(it, it.extras) }
            }
        }

        override fun open() {
            controller.sessionActivity?.launch() ?: context.openApp(controller.packageName)
        }
    }

    /** Where a song's artwork can be, best first. */
    private class Pictures(val bitmap: Bitmap?, val uris: List<Uri>)

    private companion object {
        /** How long a song may keep the picture of the one before it. */
        const val ART_GRACE_MS = 1_000L
        val ART_URIS = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        )
        val JUMPS = listOf(
            MediaExtra(MediaExtra.REWIND, "Rewind"),
            MediaExtra(MediaExtra.FAST_FORWARD, "Fast forward"),
        )
        val MOVING = setOf(
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_FAST_FORWARDING,
            PlaybackState.STATE_REWINDING,
        )
        val PLAYING = MOVING + PlaybackState.STATE_BUFFERING
        val BETWEEN = setOf(
            PlaybackState.STATE_CONNECTING,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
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
