package app.materialisland.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.view.accessibility.AccessibilityManager
import app.materialisland.island.CloudiveTask
import app.materialisland.island.Island
import app.materialisland.island.SettingsStore
import app.materialisland.island.hasRoomFor
import app.materialisland.sources.appIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Where Cloudive says what it is doing. Cloudive is an app in which an AI works the phone, so it
 * needs three things of the island: to show its status in place of its own, to be gone from the
 * screenshots the AI looks at, and to let the AI's touches through to the app underneath.
 *
 * Cloudive binds to this, says HELLO with a Messenger for the answers, and stays bound. What goes
 * back is only which button was tapped. Questions that need a yes or no never come through here.
 */
class CloudiveLink : Service() {
    private val inbox = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (trusts(msg.sendingUid)) receive(msg)
        }
    }
    private var scope: CoroutineScope? = null

    override fun onBind(intent: Intent): IBinder = Messenger(inbox).binder

    override fun onUnbind(intent: Intent): Boolean {
        disconnect()
        return false
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    /** Only Cloudive, and only while the user has it turned on in Accessibility settings. */
    private fun trusts(uid: Int): Boolean {
        if (packageManager.getPackagesForUid(uid)?.contains(CloudiveTask.PKG) != true) return false
        return getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == CloudiveTask.PKG }
    }

    private fun receive(msg: Message) {
        // The message is used again for something else by the time an answer is due.
        val on = msg.arg1 == 1
        val id = msg.arg2
        val overlay = IslandService.overlay
        when (msg.what) {
            HELLO -> msg.replyTo?.let(::connect)
            STATE -> {
                val phase = CloudiveTask.Phase.entries.getOrNull(msg.arg1 - 1)
                if (phase == null) return Island.remove(CloudiveTask.KEY)
                Island.show(
                    CloudiveTask(phase, msg.data.getString(TEXT).orEmpty(), msg.data.getBoolean(SPEAKING), icon),
                )
            }
            LIFT -> {
                overlay?.setAway(on)
                if (on && overlay != null) overlay.afterDrawn { send(READY, id) } else if (on) send(READY, id)
            }
            TOUCHING -> {
                val area = msg.data.run { Rect(getInt("left"), getInt("top"), getInt("right"), getInt("bottom")) }
                val moved = overlay?.letThrough(area.takeIf { on }) == true
                if (on && moved) overlay.afterLayout { send(READY, id, 1) } else if (on) send(READY, id)
            }
        }
    }

    private val icon by lazy { appIcon(CloudiveTask.PKG, (56 * resources.displayMetrics.density).toInt()) }

    private fun connect(to: Messenger) {
        disconnect()
        peer = to
        _connected.value = true
        scope = MainScope().also { scope ->
            scope.launch {
                combine(Island.state, SettingsStore.get(this@CloudiveLink).settings, IslandService.running) { state, settings, running ->
                    running && hasRoomFor(CloudiveTask(CloudiveTask.Phase.THINKING), state, settings)
                }.distinctUntilChanged().collect { send(CAN_SHOW, if (it) 1 else 0) }
            }
        }
    }

    /** Also when Cloudive stops without saying so, and then nothing it asked for may stay that way. */
    private fun disconnect() {
        scope?.cancel()
        scope = null
        peer = null
        _connected.value = false
        Island.remove(CloudiveTask.KEY)
        IslandService.overlay?.run {
            setAway(false)
            letThrough(null)
        }
    }

    companion object {
        // From Cloudive. The numbers are the same in its IslandLink.cs.
        private const val HELLO = 1
        /** arg1: 0 for nothing, or one more than the ordinal of the phase. */
        private const val STATE = 2
        private const val LIFT = 3
        private const val TOUCHING = 4
        private const val TEXT = "text"
        private const val SPEAKING = "speaking"

        // To Cloudive.
        private const val CAN_SHOW = 1
        /** Cloudive waits for this before it takes a screenshot or touches the screen. arg2: whether anything had to move. */
        private const val READY = 2
        private const val TOUCHED = 3
        private const val STOP = 4
        private const val CARRY_ON = 5
        private const val ASK = 6
        private const val LISTEN = 7
        private const val CAUGHT = 8

        private var peer: Messenger? = null
        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        private fun send(what: Int, arg: Int = 0, other: Int = 0) {
            try {
                peer?.send(Message.obtain(null, what, arg, other))
            } catch (_: RemoteException) {
                // It has just stopped, and onUnbind follows.
            }
        }

        /** So that Cloudive does not take a finger on the island for the user taking over the phone. */
        fun touched() = send(TOUCHED)

        /** One of its own touches ended up here after all, so that it can try again. */
        fun caught() = send(CAUGHT)

        fun stop() = send(STOP)

        /** Closes the island too. Left open, it would take a tap beside it to close, and Cloudive pauses at that. */
        fun carryOn() {
            Island.collapse()
            send(CARRY_ON)
        }

        /** Opens Cloudive's panel, to type a message in. */
        fun ask() = send(ASK)
        fun listen() = send(LISTEN)

        fun isInstalled(context: Context) =
            runCatching { context.packageManager.getApplicationInfo(CloudiveTask.PKG, 0) }.isSuccess
    }
}
