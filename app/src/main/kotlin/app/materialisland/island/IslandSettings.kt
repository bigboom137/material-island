package app.materialisland.island

enum class IslandStyle(val label: String) { BLACK("Black"), TINTED("Tinted"), VIVID("Vivid") }

enum class TapAction(val label: String) { EXPAND("Expand"), OPEN_APP("Open app") }

data class IslandSettings(
    val enabled: Boolean = true,

    /** The user has been through setup on this phone. */
    val setupDone: Boolean = false,
    /** Set by hand; null follows the cutout the phone reports. */
    val camera: CameraSpot? = null,
    // Added to the island's own size, in dp.
    val extraWidth: Int = 0,
    val extraHeight: Int = 0,

    val style: IslandStyle = IslandStyle.BLACK,
    val lively: Boolean = true,

    val tapAction: TapAction = TapAction.EXPAND,
    /** Touching the camera opens the quick panel while nothing is showing. */
    val panelFromCamera: Boolean = true,
    val haptics: Boolean = true,
    val popupSeconds: Int = 5,
    val urgentOnly: Boolean = true,

    val hideInLandscape: Boolean = true,
    val hideInFullscreen: Boolean = true,
    val hideForOpenApp: Boolean = true,
    val showOnLockScreen: Boolean = true,

    val media: Boolean = true,
    val messages: Boolean = true,
    /** Messages arrive with their text showing; otherwise as small as everything else. */
    val messagePreview: Boolean = false,
    val calls: Boolean = true,
    val liveUpdates: Boolean = true,
    val battery: Boolean = true,
    val sound: Boolean = true,
    val torch: Boolean = true,
    val unlock: Boolean = false,

    /** Packages whose notifications never reach the island. */
    val mutedApps: Set<String> = emptySet(),
    /** The island stays away while one of these packages is open. */
    val hiddenInApps: Set<String> = emptySet(),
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
