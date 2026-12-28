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
import app.materialisland.sources.endCall
import app.materialisland.sources.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Feeds notifications and media sessions to the island. */
class NotificationService : NotificationListenerService() {
    private val parser by lazy { NoticeParser(this) }
    private var media: MediaSource? = null

    override fun onListenerConnected() {
        connected = this
        // Whatever happened in between, we did not hear of it.
        forget()
        media?.stop()
        media = MediaSource(this, ComponentName(this, NotificationService::class.java)).also { it.start() }
        // Pick up calls, timers and downloads that started before we did.
        activeNotifications.orEmpty().forEach { sbn ->
            media?.noticePosted(sbn)
            val ranking = currentRanking?.of(sbn.key)
            inTurn(sbn.key) {
                val notice = parser.parse(sbn, ranking)
                if (notice != null && notice.kind != NoticeKind.MESSAGE) Island.show(notice, mayOpen = settings.allows(notice))
            }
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
        forget()
    }

    private fun forget() {
        turns.values.forEach { it.job.cancel() }
        turns.clear()
        Island.removeWhere { it is Notice }
        Island.state.value.flash?.let { if (it is Notice) Island.clearFlash(it.key) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankings: RankingMap) {
        media?.noticePosted(sbn)
        val ranking = rankings.of(sbn.key)
        val isUpdate = sbn.key in turns
        inTurn(sbn.key) { show(sbn, parser.parse(sbn, ranking), ranking, isUpdate) }
    }

    private fun show(sbn: StatusBarNotification, notice: Notice?, ranking: Ranking?, isUpdate: Boolean) {
        // The same notification can stop being live, e.g. when a download finishes, and the other way around.
        if (notice == null || notice.kind == NoticeKind.MESSAGE) Island.remove(sbn.key)
        when {
            notice == null -> Island.clearFlash(sbn.key)
            notice.kind != NoticeKind.MESSAGE -> {
                Island.clearFlash(sbn.key)
                Island.show(notice, mayOpen = settings.allows(notice))
            }
            settings.allows(notice) && shouldPopUp(sbn, notice, ranking, isUpdate) ->
                Island.flash(notice, settings.popupSeconds * 1000L)
            // Not worth popping up for, but what is on the island should still be true.
            else -> Island.updateFlash(notice)
        }
    }

    /** Runs [work] once what came before for the same notification is done, and not at all if that goes away first. */
    private fun inTurn(key: String, work: suspend () -> Unit) {
        val turn = turns.getOrPut(key) { Turn(SupervisorJob()) }
        scope.launch(turn.job) { turn.one.withLock { work() } }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankings: RankingMap, reason: Int) {
        media?.noticeRemoved(sbn.key, byUser = reason in BY_USER)
        turns.remove(sbn.key)?.job?.cancel()
        Island.remove(sbn.key)
        Island.clearFlash(sbn.key)
    }

    private val settings get() = SettingsStore.get(this).settings.value

    private fun RankingMap.of(key: String): Ranking? = Ranking().takeIf { getRanking(key, it) }

    private fun shouldPopUp(sbn: StatusBarNotification, notice: Notice, ranking: Ranking?, isUpdate: Boolean): Boolean {
        if (ranking == null || sbn.notification.isSilent()) return false
        if (ranking.isSuspended || !ranking.matchesInterruptionFilter()) return false
        val needed = if (settings.urgentOnly) {
            NotificationManager.IMPORTANCE_HIGH
        } else {
            NotificationManager.IMPORTANCE_DEFAULT
        }
        if (ranking.importance < needed) return false

        if (isUpdate && parser.isOwnMessage(sbn.notification)) return false
        // Updates to a notification that asked to alert once are silent, unless they add to a chat we are showing.
        val alertsOnce = sbn.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
        if (isUpdate && alertsOnce && !addsToShownChat(sbn, notice)) return false

        val device = Island.state.value.device
        return !(settings.hideForOpenApp && !device.locked && device.foregroundPkg == sbn.packageName)
    }

    private fun addsToShownChat(sbn: StatusBarNotification, notice: Notice): Boolean {
        val shown = Island.state.value.flash as? Notice ?: return false
        return shown.key == notice.key && shown.text != notice.text &&
            sbn.notification.extras.containsKey(Notification.EXTRA_MESSAGES)
    }

    /** Posted by the app with setSilent(true), whatever its channel says. */
    private fun Notification.isSilent() = flags and FLAG_SILENT != 0 ||
        (group == NotificationCompat.GROUP_KEY_SILENT && groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY)

    private val scope = CoroutineScope(Dispatchers.Main.immediate)

    /** One for each notification that is posted. */
    private val turns = mutableMapOf<String, Turn>()

    private class Turn(val job: Job) {
        /** Lets waiting ones through in the order they came. */
        val one = Mutex()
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

        /** False when the app has withdrawn the action, so nothing happened. */
        fun run(context: Context, action: NoticeAction, replyText: String? = null): Boolean {
            if (action.ends != null && context.endCall(action.ends)) return true
            val intent = action.intent ?: return true
            val input = action.reply
            if (input == null || replyText == null) return intent.launch()
            val fillIn = Intent()
            RemoteInput.addResultsToIntent(
                arrayOf(input), fillIn, Bundle().apply { putCharSequence(input.resultKey, replyText) },
            )
            RemoteInput.setResultsSource(fillIn, RemoteInput.SOURCE_FREE_FORM_INPUT)
            return intent.launch(context, fillIn)
        }
    }
}
