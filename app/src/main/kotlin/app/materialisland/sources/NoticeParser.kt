package app.materialisland.sources

import android.app.Notification
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.provider.Settings
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.StatusBarNotification
import androidx.core.os.BundleCompat
import app.materialisland.island.Chronometer
import app.materialisland.island.LockScreen
import app.materialisland.island.Notice
import app.materialisland.island.NoticeAction
import app.materialisland.island.NoticeKind

/** The parts of a notification that decide how the island treats it. */
data class NoticeFacts(
    val category: String? = null,
    val template: String? = null,
    val ongoing: Boolean = false,
    val groupSummary: Boolean = false,
    val hasMediaSession: Boolean = false,
    val hasProgress: Boolean = false,
    val hasChronometer: Boolean = false,
    val promoted: Boolean = false,
    /** A timer or stopwatch in a layout of its own, which clocks do not always mark as ongoing. */
    val customCount: Boolean = false,
)

/** Null means the island ignores it. */
fun classify(facts: NoticeFacts): NoticeKind? = when {
    facts.hasMediaSession || facts.groupSummary -> null
    facts.template?.endsWith("\$CallStyle") == true -> NoticeKind.CALL
    facts.category == Notification.CATEGORY_CALL && facts.ongoing -> NoticeKind.CALL
    facts.category == Notification.CATEGORY_NAVIGATION && facts.ongoing -> NoticeKind.NAVIGATION
    facts.hasProgress && facts.ongoing -> NoticeKind.PROGRESS
    facts.customCount || facts.hasChronometer && facts.ongoing -> NoticeKind.TIMER
    facts.promoted -> NoticeKind.LIVE
    // Persistent "service is running" notifications are noise.
    facts.ongoing || facts.category == Notification.CATEGORY_SERVICE -> null
    else -> NoticeKind.MESSAGE
}

class NoticeParser(private val context: Context) {
    private val iconPx = (32 * context.resources.displayMetrics.density).toInt()
    private val largeIconPx = (56 * context.resources.displayMetrics.density).toInt()
    private val customCounts = CustomCounts(context)
    private val apps = mutableMapOf<String, Pair<String, Bitmap?>>()

    fun parse(sbn: StatusBarNotification, ranking: Ranking?): Notice? {
        val n = sbn.notification
        val x = n.extras
        val progressMax = x.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indeterminate = x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val showsWhen = n.`when` > 0
        val hasChronometer = showsWhen && x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val content = content(x)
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
                promoted = Build.VERSION.SDK_INT >= 36 &&
                    n.flags and Notification.FLAG_PROMOTED_ONGOING != 0,
                customCount = custom != null,
            ),
        ) ?: return null

        val (appName, appIcon) = apps.getOrPut(sbn.packageName) {
            context.appLabel(sbn.packageName) to context.appIcon(sbn.packageName, iconPx)
        }
        if (kind == NoticeKind.MESSAGE && content.title.isBlank() && content.text.isBlank()) return null
        val incoming = kind == NoticeKind.CALL && isIncoming(n)

        return Notice(
            key = sbn.key,
            pkg = sbn.packageName,
            kind = kind,
            appName = appName,
            appIcon = appIcon ?: n.smallIcon?.toBitmapOrNull(context, iconPx),
            title = content.title.ifBlank { custom?.let { it.text ?: ranking?.channel?.name?.toString() } ?: appName },
            text = content.text,
            largeIcon = (content.icon ?: n.getLargeIcon())?.toBitmapOrNull(context, largeIconPx),
            color = n.color.takeIf { it != Notification.COLOR_DEFAULT },
            incomingCall = incoming,
            progress = if (progressMax > 0 && !indeterminate) {
                (x.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / progressMax).coerceIn(0f, 1f)
            } else {
                null
            },
            indeterminate = indeterminate,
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
            actions = actions(n, incoming),
            open = n.contentIntent,
            autoCancel = n.flags and Notification.FLAG_AUTO_CANCEL != 0,
            // Calls already take over the lock screen, so hiding the caller here protects nothing.
            onLockScreen = if (kind == NoticeKind.CALL) LockScreen.SHOW else onLockScreen(n, ranking),
        )
    }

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

    private class Content(val title: String, val text: String, val icon: Icon?)

    private fun content(x: Bundle): Content {
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = x.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        // Conversations carry the sender and their picture in the last message.
        val last = BundleCompat.getParcelableArray(x, Notification.EXTRA_MESSAGES, Parcelable::class.java)
            ?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }
            ?.lastOrNull()
        if (last != null) {
            val sender = last.senderPerson?.name?.toString().orEmpty()
            val group = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            val body = last.text?.toString().orEmpty()
            return Content(
                title = group ?: sender.ifBlank { title },
                text = if (group != null && sender.isNotBlank()) "$sender: $body" else body,
                icon = last.senderPerson?.icon,
            )
        }

        val caller = BundleCompat.getParcelable(x, Notification.EXTRA_CALL_PERSON, Person::class.java)
        val body = text.ifBlank { x.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty() }
        return Content(title.ifBlank { caller?.name?.toString().orEmpty() }, body, caller?.icon)
    }

    private fun isIncoming(n: Notification): Boolean {
        val type = n.extras.getInt(Notification.EXTRA_CALL_TYPE, -1)
        if (type != -1) return type == CALL_TYPE_INCOMING || type == CALL_TYPE_SCREENING
        // Dialers without CallStyle: a ringing call is the one that can take over the screen.
        return n.fullScreenIntent != null
    }

    private fun actions(n: Notification, incoming: Boolean): List<NoticeAction> {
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
                NoticeAction("Decline", reject, style = NoticeAction.Style.DECLINE),
                NoticeAction("Answer", answer, style = NoticeAction.Style.ACCEPT),
            )
        }
        if (hangUp != null) {
            return listOf(NoticeAction("Hang up", hangUp, style = NoticeAction.Style.DECLINE))
        }
        return n.actions.orEmpty()
            .filter { it.actionIntent != null && !it.title.isNullOrBlank() }
            .take(3)
            .map { action ->
                NoticeAction(
                    title = action.title.toString(),
                    intent = action.actionIntent,
                    reply = action.remoteInputs?.firstOrNull { it.allowFreeFormInput },
                    needsUnlock = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && action.isAuthenticationRequired,
                )
            }
    }

    private companion object {
        // Notification.CallStyle.CALL_TYPE_*, which are not public.
        const val CALL_TYPE_INCOMING = 1
        const val CALL_TYPE_SCREENING = 3
    }
}
