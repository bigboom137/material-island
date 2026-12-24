package app.materialisland.service

import android.app.Notification
import android.app.NotificationManager
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import app.materialisland.island.Island
import app.materialisland.island.Notice
import app.materialisland.island.NoticeAction
import app.materialisland.island.NoticeKind
import app.materialisland.island.SettingsStore
import app.materialisland.sources.MediaSource
import app.materialisland.sources.NoticeParser
import app.materialisland.sources.launch

/** Feeds notifications and media sessions to the island. */
class NotificationService : NotificationListenerService() {
    private val parser by lazy { NoticeParser(this) }
    private var media: MediaSource? = null

    override fun onListenerConnected() {
        connected = this
        media?.stop()
        media = MediaSource(this, ComponentName(this, NotificationService::class.java)).also { it.start() }
        // Pick up calls, timers and downloads that started before we did.
        activeNotifications.orEmpty().forEach { sbn ->
            seen.add(sbn.key)
            media?.noticePosted(sbn)
            val notice = parser.parse(sbn, currentRanking?.of(sbn.key)) ?: return@forEach
            if (notice.kind != NoticeKind.MESSAGE) Island.show(notice, mayOpen = settings.allows(notice))
        }
    }

    override fun onListenerDisconnected() = disconnect()

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        if (connected === this) connected = null
        media?.stop()
        media = null
        Island.removeWhere { it is Notice }
        Island.clearFlash()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankings: RankingMap) {
        media?.noticePosted(sbn)
        val ranking = rankings.of(sbn.key)
        val notice = parser.parse(sbn, ranking)
        val isUpdate = !seen.add(sbn.key)
        if (notice == null || notice.kind == NoticeKind.MESSAGE) {
            // The same notification can stop being live, e.g. when a download finishes.
            Island.remove(sbn.key)
        }
        when {
            notice == null -> Unit
            notice.kind != NoticeKind.MESSAGE -> Island.show(notice, mayOpen = settings.allows(notice))
            settings.allows(notice) && shouldPopUp(sbn, ranking, isUpdate) ->
                Island.flash(notice, settings.popupSeconds * 1000L)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankings: RankingMap, reason: Int) {
        media?.noticeRemoved(sbn.key, byUser = reason in BY_USER)
        seen.remove(sbn.key)
        Island.remove(sbn.key)
        Island.clearFlash(sbn.key)
    }

    private val settings get() = SettingsStore.get(this).settings.value

    private fun RankingMap.of(key: String): Ranking? = Ranking().takeIf { getRanking(key, it) }

    private fun shouldPopUp(sbn: StatusBarNotification, ranking: Ranking?, isUpdate: Boolean): Boolean {
        if (ranking == null || sbn.notification.isSilent()) return false
        if (ranking.isSuspended || !ranking.matchesInterruptionFilter()) return false
        val needed = if (settings.urgentOnly) {
            NotificationManager.IMPORTANCE_HIGH
        } else {
            NotificationManager.IMPORTANCE_DEFAULT
        }
        if (ranking.importance < needed) return false

        // Updates to a notification that asked to alert once are silent, unless we are showing it.
        val alertsOnce = sbn.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
        val showing = Island.state.value.flash?.key == sbn.key
        if (alertsOnce && isUpdate && !showing) return false

        val device = Island.state.value.device
        return !(settings.hideForOpenApp && !device.locked && device.foregroundPkg == sbn.packageName)
    }

    /** Posted by the app with setSilent(true), whatever its channel says. */
    private fun Notification.isSilent() = flags and FLAG_SILENT != 0 ||
        (group == NotificationCompat.GROUP_KEY_SILENT && groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY)

    /** Keys currently posted, bounded so it cannot grow for the life of the process. */
    private val seen = object {
        private val keys = LinkedHashSet<String>()
        fun add(key: String): Boolean {
            val isNew = keys.add(key)
            if (keys.size > 200) keys.remove(keys.first())
            return isNew
        }

        fun remove(key: String) = keys.remove(key)
    }

    companion object {
        private var connected: NotificationService? = null

        private val BY_USER = setOf(REASON_CANCEL, REASON_CANCEL_ALL, REASON_GROUP_SUMMARY_CANCELED, REASON_SNOOZED)

        /** Notification.FLAG_SILENT, which is not public. */
        private const val FLAG_SILENT = 1 shl 17

        /** Opens what the notification points to, the way tapping it in the shade would. */
        fun open(notice: Notice) {
            val opened = notice.open?.launch() == true
            if (opened && notice.autoCancel) dismiss(notice.key)
        }

        fun dismiss(key: String) {
            connected?.cancelNotification(key)
        }

        fun run(context: Context, action: NoticeAction, replyText: String? = null) {
            val intent = action.intent ?: return
            val input = action.reply
            if (input == null || replyText == null) {
                intent.launch()
                return
            }
            val fillIn = Intent()
            RemoteInput.addResultsToIntent(
                arrayOf(input), fillIn, Bundle().apply { putCharSequence(input.resultKey, replyText) },
            )
            RemoteInput.setResultsSource(fillIn, RemoteInput.SOURCE_FREE_FORM_INPUT)
            intent.launch(context, fillIn)
        }
    }
}
