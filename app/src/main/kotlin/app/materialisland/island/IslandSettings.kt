package app.materialisland.island

enum class IslandStyle(val label: String) { BLACK("Black"), TINTED("Tinted"), VIVID("Vivid") }

enum class TapAction(val label: String) { EXPAND("Expand"), OPEN_APP("Open app") }

data class IslandSettings(
    val enabled: Boolean = true,

    // Position and size, in dp, relative to the detected camera cutout.
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val extraWidth: Int = 0,
    val extraHeight: Int = 0,

    val style: IslandStyle = IslandStyle.TINTED,
    val showWhenIdle: Boolean = true,
    val lively: Boolean = true,

    val tapAction: TapAction = TapAction.EXPAND,
    val haptics: Boolean = true,
    val popupSeconds: Int = 5,
    val urgentOnly: Boolean = true,

    val hideInLandscape: Boolean = true,
    val hideInFullscreen: Boolean = true,
    val hideForOpenApp: Boolean = true,
    val showOnLockScreen: Boolean = true,

    val media: Boolean = true,
    val messages: Boolean = true,
    val calls: Boolean = true,
    val liveUpdates: Boolean = true,
    val battery: Boolean = true,
    val sound: Boolean = true,
    val torch: Boolean = true,
    val unlock: Boolean = false,

    /** Packages whose notifications never reach the island. */
    val mutedApps: Set<String> = emptySet(),
    /** Packages offered in the quick panel, in order. */
    val shortcuts: List<String> = emptyList(),
) {
    fun allows(item: IslandItem): Boolean = when (item) {
        is Media -> media && item.pkg !in mutedApps
        is Notice -> item.pkg !in mutedApps && when (item.kind) {
            NoticeKind.MESSAGE -> messages
            NoticeKind.CALL -> calls
            else -> liveUpdates
        }
        is Torch -> torch
        is SystemEvent -> when (item.kind) {
            SystemEvent.Kind.CHARGING, SystemEvent.Kind.UNPLUGGED, SystemEvent.Kind.BATTERY_LOW -> battery
            SystemEvent.Kind.UNLOCKED -> unlock
            else -> sound
        }
    }

    companion object {
        const val MAX_SHORTCUTS = 5
    }
}
