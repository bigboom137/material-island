package app.materialisland.island

enum class IslandStyle(val label: String) { BLACK("Black"), TINTED("Tinted"), VIVID("Vivid") }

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
    /** Open cards take on some of the colour of what they show. */
    val glow: Boolean = true,

    val islandGestures: Gestures = ISLAND_GESTURES,
    /** On the camera, while nothing is showing. */
    val cameraGestures: Gestures = CAMERA_GESTURES,
    val haptics: Boolean = true,
    val popupSeconds: Int = 5,
    /** How long phone events such as charging stay. */
    val statusSeconds: Int = 3,
    /** How long music stays once it is paused. */
    val pausedMinutes: Int = 2,
    /** Or it goes at once, and [pausedMinutes] does not matter. */
    val hidePaused: Boolean = false,
    val urgentOnly: Boolean = true,
    /** Swiping a message off the island also takes it out of the notification shade. */
    val swipeClearsMessages: Boolean = false,
    /** The title of a song appears for a moment when it starts. */
    val announceTracks: Boolean = false,
    /** Says so once the phone has charged to this many percent; 0 for never. */
    val chargedAt: Int = 0,
    /** Draws the phone's battery as a ring around the camera while nothing is showing. */
    val batteryRing: Boolean = false,

    val hideInLandscape: Boolean = false,
    val hideInFullscreen: Boolean = false,
    val hideForOpenApp: Boolean = true,
    val showOnLockScreen: Boolean = true,
    /** Notifications can be read there even where Android would only say that there is one. */
    val lockScreenContent: Boolean = false,

    val media: Boolean = true,
    val messages: Boolean = true,
    /** Messages arrive with their text showing; otherwise as small as everything else. */
    val messagePreview: Boolean = false,
    val calls: Boolean = true,
    val liveUpdates: Boolean = true,
    val battery: Boolean = true,
    val sound: Boolean = true,
    val torch: Boolean = true,
    /** What Cloudive is doing, and its button in the quick panel. */
    val cloudive: Boolean = true,
    val unlock: Boolean = false,

    /** Packages whose notifications never reach the island. */
    val mutedApps: Set<String> = emptySet(),
    /** The island stays away while one of these packages is open. */
    val hiddenInApps: Set<String> = emptySet(),
    /** Packages offered in the quick panel, in order. */
    val shortcuts: List<String> = emptyList(),
    val shortcutNames: Boolean = false,
    /** The quick panel's buttons, in order. */
    val panelButtons: List<PanelButton> =
        listOf(PanelButton.LIGHT, PanelButton.SCREENSHOT, PanelButton.LOCK, PanelButton.SETTINGS),
    val panelButtonNames: Boolean = true,
    /** The first buttons share a row with a slider, one each. */
    val panelButtonsBeside: Boolean = true,
    val panelSliders: Set<PanelSlider> = setOf(PanelSlider.MEDIA, PanelSlider.BRIGHTNESS),
    val panelTop: PanelTop = PanelTop.TITLE,
    val panelBattery: Boolean = false,
    val panelHeadphones: Boolean = true,
    /** The buttons for asking Cloudive something, if it is there. */
    val panelCloudive: Boolean = true,
    /** What is playing, with its buttons. */
    val panelPlayer: Boolean = true,
    /** Seconds without a touch before the quick panel closes; 0 leaves it open. */
    val panelCloseSeconds: Int = 0,
) {
    /** Otherwise touches on the bare camera are left to the status bar. */
    val cameraTakesTouches get() = cameraGestures.values.any { it != GestureAction.NOTHING }

    val panelAsksCloudive get() = cloudive && panelCloudive

    fun allows(item: IslandItem): Boolean = when (item) {
        is Media -> media && item.pkg !in mutedApps
        is Notice -> item.pkg !in mutedApps && when (item.kind) {
            NoticeKind.MESSAGE -> messages
            NoticeKind.CALL -> calls
            else -> liveUpdates
        }
        is Torch -> torch
        is CloudiveTask -> cloudive && item.pkg !in mutedApps
        is SystemEvent -> when (item.kind) {
            SystemEvent.Kind.CHARGING, SystemEvent.Kind.UNPLUGGED, SystemEvent.Kind.BATTERY_LOW -> battery
            SystemEvent.Kind.UNLOCKED -> unlock
            else -> sound
        }
    }

    companion object {
        const val MAX_SHORTCUTS = 10
    }
}
