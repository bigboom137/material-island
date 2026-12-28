package app.materialisland.sources

import android.app.Notification
import android.app.Person
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.BundleCompat
import app.materialisland.island.Chronometer
import app.materialisland.island.LockScreen
import app.materialisland.island.Notice
import app.materialisland.island.NoticeAction
import app.materialisland.island.NoticeAction.Ends
import app.materialisland.island.NoticeKind
import app.materialisland.island.ProgressTrack
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The parts of a notification that decide how the island treats it. */
data class NoticeFacts(
    val category: String? = null,
    val template: String? = null,
    val ongoing: Boolean = false,
    val groupSummary: Boolean = false,
    val hasMediaSession: Boolean = false,
    val hasProgress: Boolean = false,
    val hasChronometer: Boolean = false,
    /** Wants the whole screen, as only something ringing does. */
    val fullScreen: Boolean = false,
    val promoted: Boolean = false,
    /** A timer or stopwatch in a layout of its own, which clocks do not always mark as ongoing. */
    val customCount: Boolean = false,
)

/** Null means the island ignores it. */
fun classify(facts: NoticeFacts): NoticeKind? = when {
    facts.hasMediaSession || facts.groupSummary -> null
    facts.template?.endsWith("\$CallStyle") == true -> NoticeKind.CALL
    facts.category == Notification.CATEGORY_CALL && (facts.ongoing || facts.fullScreen) -> NoticeKind.CALL
    facts.category == Notification.CATEGORY_NAVIGATION && facts.ongoing -> NoticeKind.NAVIGATION
    facts.hasProgress && facts.ongoing -> NoticeKind.PROGRESS
    facts.customCount || facts.hasChronometer && facts.ongoing -> NoticeKind.TIMER
    facts.promoted -> NoticeKind.LIVE
    // Persistent "service is running" notifications are noise.
    facts.ongoing || facts.category == Notification.CATEGORY_SERVICE -> null
    else -> NoticeKind.MESSAGE
}

/** Names the sender where that is not the title already. Some apps give a chat with one person a title, too. */
fun messageLine(sender: String, group: String?, body: String) = when {
    group == null || sender.isBlank() || sender == group -> body
    body.isBlank() -> sender
    else -> "$sender: $body"
}

/** The time the app shows, if it does, unless that is still to come, as with an appointment. */
fun sentAt(shownTime: Long, showsTime: Boolean, postedAt: Long) =
    if (showsTime && shownTime in 1..postedAt) shownTime else postedAt

class NoticeParser(private val context: Context) {
    private val iconPx = (32 * context.resources.displayMetrics.density).toInt()
    private val largeIconPx = (56 * context.resources.displayMetrics.density).toInt()
    private val trackerPx = (24 * context.resources.displayMetrics.density).toInt()
    private val customCounts = CustomCounts(context)
    /** By package and user, because the same app can be in the work profile too. */
    private val apps = ConcurrentHashMap<Pair<String, UserHandle>, App>()

    private class App(val name: String, val icon: Bitmap?, val cameWithPhone: Boolean = false)

    /** Suspends to load pictures on another thread. Everything else happens on the caller's. */
    suspend fun parse(sbn: StatusBarNotification, ranking: Ranking?): Notice? {
        val n = sbn.notification
        val x = n.extras
        val progressMax = x.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indeterminate = x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val showsWhen = n.`when` > 0
        val hasChronometer = showsWhen && x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val last = lastMessage(x)
        val content = content(x, last)
        // Looking inside a layout takes a while, so only where there is nothing else to go by.
        val custom = if (content.title.isBlank() && content.text.isBlank() && !hasChronometer) customCounts.find(sbn) else null
        val kind = classify(
            NoticeFacts(
                category = n.category,
                template = x.getString(Notification.EXTRA_TEMPLATE),
                ongoing = sbn.isOngoing,
                groupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                hasMediaSession = x.containsKey(Notification.EXTRA_MEDIA_SESSION),
                hasProgress = progressMax > 0 || indeterminate,
                hasChronometer = hasChronometer,
                fullScreen = n.fullScreenIntent != null,
                promoted = Build.VERSION.SDK_INT >= 36 &&
                    n.flags and Notification.FLAG_PROMOTED_ONGOING != 0,
                customCount = custom != null,
            ),
        ) ?: return null

        val photo = photoIn(x, last)
        if (kind == NoticeKind.MESSAGE && content.title.isBlank() && content.text.isBlank() && photo == null) return null
        val incoming = kind == NoticeKind.CALL && isIncoming(n, hasChronometer)
        val pictures = withContext(Dispatchers.IO) {
            val app = apps.getOrPut(sbn.packageName to sbn.user) { app(sbn) }
            Pictures(
                app,
                appIcon = app.icon ?: n.smallIcon?.toBitmapOrNull(context, iconPx),
                largeIcon = content.icon?.toCoverOrNull(context, largeIconPx) ?: n.getLargeIcon()?.toCoverOrNull(context, largeIconPx),
                track = progressTrack(context, n) { it.toCoverOrNull(context, trackerPx) },
            )
        }

        return Notice(
            key = sbn.key,
            pkg = sbn.packageName,
            kind = kind,
            appName = pictures.app.name,
            appIcon = pictures.appIcon,
            title = content.title.ifBlank { custom?.let { it.text ?: ranking?.channel?.name?.toString() } ?: pictures.app.name },
            text = content.text,
            longText = content.longText,
            sentAt = sentAt(n.`when`, x.getBoolean(Notification.EXTRA_SHOW_WHEN, false), sbn.postTime),
            photo = photo,
            largeIcon = pictures.largeIcon,
            color = n.color.takeIf { it != Notification.COLOR_DEFAULT },
            incomingCall = incoming,
            progress = if (progressMax > 0 && !indeterminate) {
                (x.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / progressMax).coerceIn(0f, 1f)
            } else {
                null
            },
            indeterminate = indeterminate,
            track = pictures.track,
            chronometer = if (hasChronometer && !incoming) {
                Chronometer(
                    baseMs = n.`when`,
                    countsDown = x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false),
                    totalMs = (n.`when` - System.currentTimeMillis()).coerceAtLeast(0),
                )
            } else {
                custom?.chronometer
            },
            shortText = if (Build.VERSION.SDK_INT >= 36) n.shortCriticalText else null,
            actions = actions(n, kind, incoming, isPhone = kind == NoticeKind.CALL && isPhone(sbn.packageName, pictures.app)),
            open = n.contentIntent,
            autoCancel = n.flags and Notification.FLAG_AUTO_CANCEL != 0,
            clearable = sbn.isClearable,
            // Calls already take over the lock screen, so hiding the caller here protects nothing.
            onLockScreen = if (kind == NoticeKind.CALL) LockScreen.SHOW else onLockScreen(n, ranking),
        )
    }

    private class Pictures(val app: App, val appIcon: Bitmap?, val largeIcon: Bitmap?, val track: ProgressTrack?)

    private fun app(sbn: StatusBarNotification): App {
        val pm = context.packageManager
        val isOurs = sbn.user == Process.myUserHandle()
        val own = if (isOurs) runCatching { pm.getApplicationInfo(sbn.packageName, 0) }.getOrNull() else null
        // Android puts this in every notification. It also covers apps we cannot see, such as those of a work profile.
        val info = own ?: BundleCompat.getParcelable(sbn.notification.extras, APP_INFO, ApplicationInfo::class.java)
            ?.takeIf { it.packageName == sbn.packageName }
            ?: return App(context.appLabel(sbn.packageName), context.appIcon(sbn.packageName, iconPx))
        val icon = runCatching { pm.getUserBadgedIcon(pm.getApplicationIcon(info), sbn.user).toBitmap(iconPx, iconPx) }.getOrNull()
        return App(pm.getApplicationLabel(info).toString(), icon, cameWithPhone = info.flags and ApplicationInfo.FLAG_SYSTEM != 0)
    }

    /** Shows the calls of the phone itself. On some phones that is not the app for dialing, but another that came with it. */
    private fun isPhone(pkg: String, app: App) =
        app.cameWithPhone || context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage == pkg

    private fun onLockScreen(n: Notification, ranking: Ranking?): LockScreen {
        // Set when the user chose something else for this app or channel.
        val override = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ranking?.lockscreenVisibilityOverride else null
        return when {
            override == Notification.VISIBILITY_SECRET || n.visibility == Notification.VISIBILITY_SECRET -> LockScreen.HIDE
            !lockScreenAllows("lock_screen_show_notifications", default = 1) -> LockScreen.HIDE
            override == Notification.VISIBILITY_PRIVATE -> LockScreen.REDACT
            n.visibility == Notification.VISIBILITY_PUBLIC -> LockScreen.SHOW
            lockScreenAllows("lock_screen_allow_private_notifications", default = 0) -> LockScreen.SHOW
            else -> LockScreen.REDACT
        }
    }

    /** The user's own lock screen choices. The names are not public API, so a failure means the default. */
    private fun lockScreenAllows(name: String, default: Int) =
        runCatching { Settings.Secure.getInt(context.contentResolver, name, default) }.getOrDefault(default) == 1

    private class Content(val title: String, val text: String, val icon: Icon?, val longText: String? = null)

    private fun lastMessage(x: Bundle) = BundleCompat.getParcelableArray(x, Notification.EXTRA_MESSAGES, Parcelable::class.java)
        ?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }
        ?.lastOrNull()

    /** The app has added what the user wrote themselves to the conversation, such as a reply from the island. */
    fun isOwnMessage(n: Notification): Boolean {
        val last = lastMessage(n.extras) ?: return false
        val sender = last.senderPerson ?: return true
        val user = BundleCompat.getParcelable(n.extras, Notification.EXTRA_MESSAGING_PERSON, Person::class.java)
        return sender.key != null && sender.key == user?.key
    }

    private fun content(x: Bundle, last: Notification.MessagingStyle.Message?): Content {
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = x.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        // Conversations carry the sender and their picture in the last message.
        if (last != null) {
            val sender = last.senderPerson?.name?.toString().orEmpty()
            val group = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.ifBlank { null }
            val isPicture = last.dataUri != null && last.dataMimeType?.startsWith("image/") == true
            val body = last.text?.toString().orEmpty().ifBlank { if (isPicture) "Photo" else text }
            return Content(
                title = group ?: sender.ifBlank { title },
                text = messageLine(sender, group, body),
                icon = last.senderPerson?.icon,
            )
        }

        val caller = BundleCompat.getParcelable(x, Notification.EXTRA_CALL_PERSON, Person::class.java)
        val long = x.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.ifBlank { null }
            ?: x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.filterNot { it.isNullOrBlank() }?.joinToString("\n")?.ifBlank { null }
        return Content(
            title.ifBlank { caller?.name?.toString().orEmpty() },
            text.ifBlank { long.orEmpty() },
            caller?.icon,
            longText = long?.takeIf { it != text },
        )
    }

    private fun isIncoming(n: Notification, counting: Boolean): Boolean {
        val type = n.extras.getInt(Notification.EXTRA_CALL_TYPE, -1)
        if (type != -1) return type == CALL_TYPE_INCOMING || type == CALL_TYPE_SCREENING
        // Dialers without CallStyle: a ringing call is the one that can take over the screen. Some leave
        // that in once it is answered, but then the time runs.
        return n.fullScreenIntent != null && !counting
    }

    private fun actions(n: Notification, kind: NoticeKind, incoming: Boolean, isPhone: Boolean): List<NoticeAction> {
        val answer = BundleCompat.getParcelable(
            n.extras, Notification.EXTRA_ANSWER_INTENT, android.app.PendingIntent::class.java,
        )
        val decline = BundleCompat.getParcelable(
            n.extras, Notification.EXTRA_DECLINE_INTENT, android.app.PendingIntent::class.java,
        )
        val hangUp = BundleCompat.getParcelable(
            n.extras, Notification.EXTRA_HANG_UP_INTENT, android.app.PendingIntent::class.java,
        )
        // A call being screened has no decline, only hang up.
        val reject = decline ?: hangUp
        if (incoming && answer != null && reject != null) {
            return listOf(
                NoticeAction("Decline", reject, style = NoticeAction.Style.DECLINE, ends = Ends.RINGING.takeIf { isPhone }),
                NoticeAction("Answer", answer, style = NoticeAction.Style.ACCEPT),
            )
        }
        val ongoing = Ends.ONGOING.takeIf { isPhone }
        val end = hangUp?.let { NoticeAction("Hang up", it, style = NoticeAction.Style.DECLINE, ends = ongoing) }
        // Android adds the button to hang up to the app's own, such as mute and speaker.
        return listOfNotNull(end) + n.actions.orEmpty()
            .filter { it.actionIntent != null && it.actionIntent != hangUp && !it.title.isNullOrBlank() }
            .take(if (end != null) 2 else 3)
            .map { action ->
                val hangsUp = kind == NoticeKind.CALL && !incoming && end == null && saysHangUp(action.title.toString())
                NoticeAction(
                    title = action.title.toString(),
                    intent = action.actionIntent,
                    reply = action.remoteInputs?.firstOrNull { it.allowFreeFormInput },
                    needsUnlock = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && action.isAuthenticationRequired,
                    style = if (hangsUp) NoticeAction.Style.DECLINE else NoticeAction.Style.NORMAL,
                    ends = ongoing.takeIf { hangsUp },
                )
            }
    }

    private companion object {
        // Notification.CallStyle.CALL_TYPE_*, which are not public.
        const val CALL_TYPE_INCOMING = 1
        const val CALL_TYPE_SCREENING = 3

        /** Notification.EXTRA_BUILDER_APPLICATION_INFO, which is not public either. */
        const val APP_INFO = "android.appInfo"
    }
}
