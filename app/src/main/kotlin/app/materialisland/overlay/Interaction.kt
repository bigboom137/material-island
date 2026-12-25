package app.materialisland.overlay

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import app.materialisland.island.CloudiveTask
import app.materialisland.island.Gesture
import app.materialisland.island.GestureAction
import app.materialisland.island.Island
import app.materialisland.island.IslandItem
import app.materialisland.island.IslandSettings
import app.materialisland.island.LiveItem
import app.materialisland.island.Media
import app.materialisland.island.Notice
import app.materialisland.island.NoticeKind
import app.materialisland.island.PanelButton
import app.materialisland.island.Presentation
import app.materialisland.island.SystemEvent
import app.materialisland.island.Torch
import app.materialisland.island.neighbour
import app.materialisland.service.CloudiveLink
import app.materialisland.service.NotificationService
import app.materialisland.sources.PanelActions
import app.materialisland.sources.TorchControl

/**
 * What [gesture] does here. The user decides for the closed island and the bare camera. Whatever has text
 * to read always works the same, so that there is a way out of it.
 */
fun Presentation.actionFor(gesture: Gesture, settings: IslandSettings): GestureAction = when (this) {
    Presentation.Hidden -> null
    Presentation.Idle -> settings.cameraGestures[gesture]
    is Presentation.Compact -> settings.islandGestures[gesture]
    is Presentation.Peek -> when (gesture) {
        Gesture.TAP -> GestureAction.OPEN_APP
        Gesture.SWIPE_DOWN -> GestureAction.EXPAND
        Gesture.SWIPE_UP, Gesture.SWIPE_LEFT, Gesture.SWIPE_RIGHT -> GestureAction.CLEAR
        else -> null
    }
    is Presentation.Expanded -> when (gesture) {
        Gesture.TAP -> GestureAction.OPEN_APP
        Gesture.SWIPE_UP -> GestureAction.CLEAR
        Gesture.SWIPE_LEFT, Gesture.SWIPE_RIGHT -> GestureAction.SWITCH
        else -> null
    }
    Presentation.Panel -> GestureAction.CLEAR.takeIf { gesture == Gesture.SWIPE_UP }
} ?: GestureAction.NOTHING

/** Does what [gesture] is for, whether it comes from a finger or a screen reader. Returns whether that was anything. */
fun Presentation.perform(gesture: Gesture, context: Context, settings: IslandSettings): Boolean {
    val action = actionFor(gesture, settings)
    if (action != GestureAction.SWITCH) return perform(action, context, settings)
    val passing = Island.state.value.flash
    if (passing is Notice) {
        dismiss(passing, settings)
        return true
    }
    // With nothing passing through, the swipe itself already slid to the next one.
    val clears = passing != null
    Island.cycle(if (gesture == Gesture.SWIPE_RIGHT) -1 else 1, settings)
    return clears
}

private fun Presentation.perform(action: GestureAction, context: Context, settings: IslandSettings): Boolean {
    val item = item
    when (action) {
        GestureAction.NOTHING, GestureAction.SWITCH -> return false
        GestureAction.PANEL -> {
            if (Island.state.value.device.locked) return false
            Island.openPanel()
        }
        GestureAction.EXPAND -> expand(item ?: return false)
        GestureAction.OPEN_APP -> when {
            item == null -> return false
            this is Presentation.Compact && item.pkg == null -> expand(item)
            else -> openItem(item)
        }
        GestureAction.CLEAR -> when (this) {
            is Presentation.Compact -> if (item is LiveItem) dismiss(item, settings) else Island.clearFlash()
            is Presentation.Peek -> dismiss(notice, settings)
            is Presentation.Expanded, Presentation.Panel -> Island.collapse()
            else -> return false
        }
        GestureAction.PLAY_PAUSE, GestureAction.NEXT, GestureAction.PREVIOUS -> control(action, item as? Media, context)
        else -> return press(action.button ?: return false, context)
    }
    return true
}

/** Takes [item] off the island and, if the user wants that of messages, out of the notification shade. */
private fun dismiss(item: LiveItem, settings: IslandSettings) {
    Island.dismiss(item.key)
    if (settings.swipeClearsMessages && item is Notice && item.kind == NoticeKind.MESSAGE && item.clearable) {
        NotificationService.dismiss(item.key)
    }
}

private val Presentation.item: IslandItem?
    get() = when (this) {
        is Presentation.Compact -> item
        is Presentation.Peek -> notice
        is Presentation.Expanded -> item
        else -> null
    }

private fun Presentation.expand(item: IslandItem) = when {
    this is Presentation.Peek -> Island.expand()
    item is LiveItem -> Island.expand(item.key)
    // The panel has the number behind the ring.
    item is SystemEvent && item.kind == SystemEvent.Kind.HEADPHONES && item.level != null -> Island.openPanel()
    // Nothing more to see.
    else -> Island.clearFlash()
}

/** Controls what is showing, or else what is playing, or else whatever played last. */
private fun control(action: GestureAction, shown: Media?, context: Context) {
    val all = Island.state.value.live.filterIsInstance<Media>()
    val controls = (shown ?: all.lastOrNull { it.playing } ?: all.lastOrNull())?.controls
    if (controls != null) {
        when (action) {
            GestureAction.NEXT -> controls.next()
            GestureAction.PREVIOUS -> controls.previous()
            else -> controls.playPause()
        }
        return
    }
    val key = when (action) {
        GestureAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
        GestureAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
    }
    val audio = context.getSystemService(AudioManager::class.java)
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
}

private fun press(button: PanelButton, context: Context): Boolean {
    val actions = PanelActions(context)
    if (actions.missing(button) != null) return false
    val on = if (button == PanelButton.LIGHT) Island.state.value.live.any { it is Torch } else actions.isOn(button)
    actions.press(button, on)
    return true
}

private fun openItem(item: IslandItem) {
    when (item) {
        is Media -> item.controls.open()
        is Notice -> NotificationService.open(item)
        is CloudiveTask -> CloudiveLink.ask()
        else -> Unit
    }
    Island.collapse()
    Island.clearFlash(item.key)
}

fun Presentation.spokenText(): String = when (this) {
    Presentation.Hidden, Presentation.Idle -> "Island"
    is Presentation.Compact -> listOfNotNull(item.spokenText(), second?.let { "Also, ${it.spokenName}" }).joinToString(". ")
    is Presentation.Peek -> notice.spokenText()
    is Presentation.Expanded -> item.spokenText(open = true)
    Presentation.Panel -> "Quick panel"
}

/** An [open] card shows more of a long text. */
private fun IslandItem.spokenText(open: Boolean = false): String = when (this) {
    is Media -> spoken(", ", title, artist, if (playing) "playing" else "paused")
    is Notice -> spoken(
        ". ", if (incomingCall) "Incoming call" else "", appName, title, longText?.takeIf { open } ?: text,
        photo?.description?.takeIf { open }.orEmpty(), progress?.let { "${(it * 100).toInt()}%" }.orEmpty(),
    )
    is Torch -> "Flashlight on"
    is CloudiveTask -> "Cloudive. $text"
    is SystemEvent -> "$label $value"
}

private fun spoken(separator: String, vararg parts: String) = parts.filter { it.isNotBlank() }.distinct().joinToString(separator)

private val LiveItem.spokenName: String
    get() = when (this) {
        is Media -> title
        is Notice -> appName
        is Torch -> "Flashlight"
        is CloudiveTask -> "Cloudive"
    }

/** Everything else the island offers in this state, for services that cannot reach the buttons. */
fun Presentation.spokenActions(context: Context, settings: IslandSettings): List<Pair<String, () -> Unit>> {
    return buildList {
        when (val item = item) {
            is Media -> {
                add((if (item.playing) "Pause" else "Play") to item.controls::playPause)
                if (item.canSkipNext) add(item.nextLabel to item.controls::next)
                if (item.canSkipPrevious) add(item.previousLabel to item.controls::previous)
                item.extras.forEach { extra -> add(extra.label to { item.controls.extra(extra.id) }) }
            }
            is Notice -> item.actions.filter { it.reply == null }.forEach { action ->
                add(action.title to { NotificationService.run(context, action) })
            }
            is CloudiveTask -> {
                if (item.phase != CloudiveTask.Phase.DONE) add("Stop" to { CloudiveLink.stop() })
                if (item.canCarryOn) add("Carry on" to { CloudiveLink.carryOn() })
                add("Send a message" to { CloudiveLink.ask() })
            }
            is Torch -> add("Turn off" to { TorchControl(context).set(false) })
            else -> if (this@spokenActions == Presentation.Panel) addAll(context.spokenPanel(settings))
        }
        when (this@spokenActions) {
            is Presentation.Compact -> {
                if (item is LiveItem) add("Dismiss" to { dismiss(item, settings) })
                second?.let { add("Show ${it.spokenName}" to { Island.expand(it.key) }) }
            }
            is Presentation.Peek -> {
                add("Expand" to { Island.expand() })
                add("Dismiss" to { dismiss(notice, settings) })
            }
            is Presentation.Expanded -> {
                val more = Island.state.value.run { flash == null && neighbour(1, settings) != null }
                if (more) add("Show the next activity" to { Island.cycle(1, settings) })
                add("Close" to { Island.collapse() })
            }
            Presentation.Panel -> add("Close" to { Island.collapse() })
            else -> Unit
        }
        // What the user put on the other gestures. A plain tap is offered anyway.
        if (this@spokenActions is Presentation.Compact || this@spokenActions == Presentation.Idle) {
            val offered = setOf(
                GestureAction.NOTHING, GestureAction.SWITCH, GestureAction.CLEAR, actionFor(Gesture.TAP, settings),
            )
            Gesture.entries.map { actionFor(it, settings) }.distinct()
                .filterNot { it in offered || (it.isMusic && item is Media) }
                .forEach { action -> add(action.label to { perform(action, context, settings) }) }
        }
    }
}
