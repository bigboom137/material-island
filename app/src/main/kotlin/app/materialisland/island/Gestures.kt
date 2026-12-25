package app.materialisland.island

enum class Gesture(val label: String) {
    TAP("Tap"),
    DOUBLE_TAP("Double tap"),
    HOLD("Hold"),
    SWIPE_DOWN("Swipe down"),
    SWIPE_UP("Swipe up"),
    SWIPE_LEFT("Swipe left"),
    SWIPE_RIGHT("Swipe right"),
}

/** What a gesture can do. The ones with a [button] do what that button of the quick panel does. */
enum class GestureAction(val label: String, val button: PanelButton? = null) {
    NOTHING("Nothing"),
    PANEL("Open the quick panel"),
    EXPAND("Expand"),
    OPEN_APP("Open the app"),
    SWITCH("Switch between activities"),
    CLEAR("Clear it"),
    PLAY_PAUSE("Play or pause"),
    NEXT("Next track"),
    PREVIOUS("Previous track"),
    LIGHT(PanelButton.LIGHT),
    SCREENSHOT(PanelButton.SCREENSHOT),
    LOCK(PanelButton.LOCK),
    CAMERA(PanelButton.CAMERA),
    SOUND(PanelButton.SOUND),
    DND(PanelButton.DND),
    ROTATE(PanelButton.ROTATE),
    ADAPTIVE(PanelButton.ADAPTIVE),
    INTERNET(PanelButton.INTERNET),
    BLUETOOTH(PanelButton.BLUETOOTH),
    SHADE(PanelButton.SHADE),
    TOGGLES(PanelButton.TOGGLES),
    RECENTS(PanelButton.RECENTS),
    POWER(PanelButton.POWER),
    AWAKE(PanelButton.AWAKE),
    TIMER(PanelButton.TIMER),
    SETTINGS(PanelButton.SETTINGS);

    constructor(button: PanelButton) : this(button.label, button)

    val isMusic get() = this == PLAY_PAUSE || this == NEXT || this == PREVIOUS

    /** Only makes sense with something on the island. */
    val needsItem get() = this == EXPAND || this == OPEN_APP || this == SWITCH || this == CLEAR
}

typealias Gestures = Map<Gesture, GestureAction>

/** On the closed island. */
val ISLAND_GESTURES: Gestures = mapOf(
    Gesture.TAP to GestureAction.EXPAND,
    Gesture.DOUBLE_TAP to GestureAction.NOTHING,
    Gesture.HOLD to GestureAction.PANEL,
    Gesture.SWIPE_DOWN to GestureAction.EXPAND,
    Gesture.SWIPE_UP to GestureAction.CLEAR,
    Gesture.SWIPE_LEFT to GestureAction.SWITCH,
    Gesture.SWIPE_RIGHT to GestureAction.SWITCH,
)

/** On the bare camera. There is hardly any screen above it to swipe up into. */
val CAMERA_GESTURES: Gestures = mapOf(
    Gesture.TAP to GestureAction.PANEL,
    Gesture.DOUBLE_TAP to GestureAction.NOTHING,
    Gesture.HOLD to GestureAction.PANEL,
    Gesture.SWIPE_DOWN to GestureAction.PANEL,
    Gesture.SWIPE_LEFT to GestureAction.NOTHING,
    Gesture.SWIPE_RIGHT to GestureAction.NOTHING,
)

/** What [gesture] can be set to. Switching follows the finger, so it only goes with sideways swipes. */
fun gestureChoices(gesture: Gesture, onCamera: Boolean): List<GestureAction> = GestureAction.entries.filter {
    when {
        it == GestureAction.SWITCH -> !onCamera && (gesture == Gesture.SWIPE_LEFT || gesture == Gesture.SWIPE_RIGHT)
        else -> !onCamera || !it.needsItem
    }
}

fun encodeGestures(gestures: Gestures): String = gestures.entries.joinToString(",") { "${it.key.name}:${it.value.name}" }

/** Null when nothing was saved yet. Whatever is missing or unknown to this version is as in [defaults]. */
fun decodeGestures(saved: String?, defaults: Gestures): Gestures? = saved?.split(',')?.fold(defaults) { gestures, entry ->
    val gesture = defaults.keys.firstOrNull { it.name == entry.substringBefore(':') }
    val action = GestureAction.entries.firstOrNull { it.name == entry.substringAfter(':') }
    if (gesture == null || action == null) gestures else gestures + (gesture to action)
}
