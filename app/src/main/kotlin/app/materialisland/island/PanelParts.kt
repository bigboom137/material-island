package app.materialisland.island

/** What the quick panel can have as a button. [short] fits under the button, [label] is for the settings. */
enum class PanelButton(val label: String, val short: String) {
    LIGHT("Flashlight", "Light"),
    SCREENSHOT("Screenshot", "Screenshot"),
    LOCK("Lock the screen", "Lock"),
    SETTINGS("Island settings", "Settings"),
    SOUND("Ring or vibrate", "Ring"),
    DND("Do Not Disturb", "Quiet"),
    ROTATE("Auto-rotate", "Rotate"),
    ADAPTIVE("Adaptive brightness", "Adaptive"),
    INTERNET("Wi-Fi and mobile data", "Internet"),
    BLUETOOTH("Bluetooth settings", "Bluetooth"),
    CAMERA("Camera", "Camera"),
    SHADE("Notifications", "Alerts"),
    TOGGLES("Android's quick settings", "Toggles"),
    RECENTS("Recent apps", "Recents"),
    POWER("Power menu", "Power"),
    AWAKE("Keep the screen on", "Awake"),
    TIMER("Timer", "Timer");

    /** Stays on until pressed again. The rest do something once, or say which of two things they are. */
    val isToggle get() = this == LIGHT || this == DND || this == ROTATE || this == ADAPTIVE || this == AWAKE
}

enum class PanelSlider(val label: String) {
    MEDIA("Media volume"), RING("Ring volume"), ALARM("Alarm volume"), BRIGHTNESS("Brightness")
}

/** What the panel says beside the camera. */
enum class PanelTop(val label: String) { TITLE("Title"), TIME("Time"), DATE("Date") }

/** The timers on offer, in minutes. */
val TIMER_MINUTES = listOf(1, 3, 5, 10, 15, 30)

/**
 * What the panel's player is for: what is playing, or else what was paused last. [held] is the key of what
 * it is already on, which it stays with for as long as that makes sense: otherwise two that play would take
 * turns, and with [IslandSettings.hidePaused] nothing could be played again after pausing it here.
 */
fun panelMedia(state: IslandState, settings: IslandSettings, held: String? = null): Media? {
    if (!settings.panelPlayer) return null
    val all = visibleLive(state, settings.copy(hidePaused = false)).filterIsInstance<Media>()
        .sortedByDescending { it.key == held }
    return all.firstOrNull { it.playing } ?: all.firstOrNull { !settings.hidePaused || it.key == held }
}

/** How many buttons go in each row: as few rows of up to four as possible, filled evenly. */
fun panelColumns(buttons: Int): Int {
    if (buttons == 0) return 1
    val rows = (buttons + 3) / 4
    return (buttons + rows - 1) / rows
}

/** Which button goes beside which slider: the first ones, one each from the top. The rest go below. */
fun besideSliders(sliders: Collection<PanelSlider>, buttons: List<PanelButton>): Map<PanelSlider, PanelButton> =
    sliders.sorted().zip(buttons).toMap()

/** The same list with [item] one place earlier (-1) or later (1), if there is such a place. */
fun <T> List<T>.moved(item: T, by: Int): List<T> {
    val from = indexOf(item)
    if (from < 0 || from + by !in indices) return this
    return toMutableList().apply { add(from + by, removeAt(from)) }
}

fun encodeNames(items: Collection<Enum<*>>): String = items.joinToString(",") { it.name }

/** Null when nothing was saved yet. Names this version doesn't know are skipped. */
inline fun <reified T : Enum<T>> decodeNames(saved: String?): List<T>? =
    saved?.split(',')?.mapNotNull { name -> enumValues<T>().firstOrNull { it.name == name } }?.distinct()
