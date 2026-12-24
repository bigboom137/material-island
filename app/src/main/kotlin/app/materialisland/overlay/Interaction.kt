package app.materialisland.overlay

import android.content.Context
import app.materialisland.island.CloudiveTask
import app.materialisland.island.HoldAction
import app.materialisland.island.Island
import app.materialisland.island.IslandItem
import app.materialisland.island.IslandSettings
import app.materialisland.island.LiveItem
import app.materialisland.island.Media
import app.materialisland.island.Notice
import app.materialisland.island.Presentation
import app.materialisland.island.SystemEvent
import app.materialisland.island.TapAction
import app.materialisland.island.Torch
import app.materialisland.service.CloudiveLink
import app.materialisland.service.NotificationService
import app.materialisland.sources.TorchControl

/** What a tap on the island does, whether it comes from a finger or a screen reader. */
fun Presentation.tap(settings: IslandSettings) {
    when (this) {
        Presentation.Idle -> Island.openPanel()
        is Presentation.Compact -> when {
            // The panel has the number behind the ring.
            item is SystemEvent && item.kind == SystemEvent.Kind.HEADPHONES && item.level != null -> Island.openPanel()
            item !is LiveItem -> Island.clearFlash()
            settings.tapAction == TapAction.OPEN_APP && item.pkg != null -> openItem(item)
            else -> Island.expand(item.key)
        }
        is Presentation.Peek -> openItem(notice)
        is Presentation.Expanded -> openItem(item)
        Presentation.Panel, Presentation.Hidden -> Unit
    }
}

/** What holding the island does. Returns whether that was anything. */
fun Presentation.hold(settings: IslandSettings): Boolean {
    when (this) {
        Presentation.Idle -> Island.openPanel()
        is Presentation.Compact -> when (settings.holdAction) {
            HoldAction.PANEL -> Island.openPanel()
            HoldAction.EXPAND -> if (item is LiveItem) Island.expand(item.key) else return false
            HoldAction.NOTHING -> return false
        }
        else -> return false
    }
    return true
}

/** What pulling down on the island does. */
fun Presentation.pullDown() {
    when (this) {
        Presentation.Idle -> Island.openPanel()
        is Presentation.Compact -> if (item is LiveItem) Island.expand(item.key)
        is Presentation.Peek -> Island.expand()
        else -> Unit
    }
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
    Presentation.Hidden, Presentation.Idle -> "Island. Opens the quick panel"
    is Presentation.Compact -> item.spokenText()
    is Presentation.Peek -> notice.spokenText()
    is Presentation.Expanded -> item.spokenText()
    Presentation.Panel -> "Quick panel"
}

private fun IslandItem.spokenText(): String = when (this) {
    is Media -> "$title, $artist, ${if (playing) "playing" else "paused"}"
    is Notice -> "$appName. $title. $text"
    is Torch -> "Flashlight on"
    is CloudiveTask -> "Cloudive. $text"
    is SystemEvent -> "$label $value"
}

/** Everything else the island offers in this state, for services that cannot reach the buttons. */
fun Presentation.spokenActions(context: Context): List<Pair<String, () -> Unit>> {
    val item = when (this) {
        is Presentation.Compact -> item
        is Presentation.Peek -> notice
        is Presentation.Expanded -> item
        else -> null
    }
    return buildList {
        when (item) {
            is Media -> {
                add((if (item.playing) "Pause" else "Play") to item.controls::playPause)
                if (item.canSkipNext) add("Next" to item.controls::next)
                if (item.canSkipPrevious) add("Previous" to item.controls::previous)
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
            else -> Unit
        }
        when (this@spokenActions) {
            is Presentation.Compact -> if (item is LiveItem) add("Dismiss" to { Island.dismiss(item.key) })
            is Presentation.Peek -> add("Expand" to { Island.expand() })
            is Presentation.Expanded, Presentation.Panel -> add("Close" to { Island.collapse() })
            else -> Unit
        }
    }
}
