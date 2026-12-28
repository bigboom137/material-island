package app.materialisland.island

/**
 * One setting: the [name] it is saved under, what is saved, and how that gets back into the settings.
 * [read] also takes the text a value has in a file, and answers null to anything it cannot use.
 */
private class Saved(
    val name: String,
    val write: (IslandSettings) -> Any?,
    val read: IslandSettings.(Any) -> IslandSettings?,
)

private fun switch(name: String, get: (IslandSettings) -> Boolean, set: IslandSettings.(Boolean) -> IslandSettings) =
    Saved(name, get) { saved -> (saved as? Boolean ?: saved.toString().toBooleanStrictOrNull())?.let { set(it) } }

private fun number(name: String, range: IntRange, get: (IslandSettings) -> Int, set: IslandSettings.(Int) -> IslandSettings) =
    Saved(name, get) { saved -> (saved as? Int ?: saved.toString().toIntOrNull())?.let { set(it.coerceIn(range)) } }

private fun text(name: String, get: (IslandSettings) -> String?, set: IslandSettings.(String) -> IslandSettings?) =
    Saved(name, get) { saved -> (saved as? String)?.let { set(it) } }

private fun apps(name: String, get: (IslandSettings) -> Set<String>, set: IslandSettings.(Set<String>) -> IslandSettings) =
    Saved(name, get) { saved -> set((saved as? Set<*>)?.filterIsInstance<String>()?.toSet() ?: saved.toString().names().toSet()) }

private fun String.names() = split(',').map { it.trim() }.filter { it.isNotEmpty() }

private inline fun <reified T : Enum<T>> named(name: String) = enumValues<T>().firstOrNull { it.name == name }

/** Every setting, in the order they have in a file. A new one only has to be added here. */
private val SAVED = listOf(
    switch("enabled", { it.enabled }) { copy(enabled = it) },
    switch("setupDone", { it.setupDone }) { copy(setupDone = it) },
    text("camera", { it.camera?.encode() }) { saved -> CameraSpot.decode(saved)?.takeIf { it.isSane() }?.let { copy(camera = it) } },
    number("extraWidth", 0..80, { it.extraWidth }) { copy(extraWidth = it) },
    number("extraHeight", -10..20, { it.extraHeight }) { copy(extraHeight = it) },
    text("style", { it.style.name }) { saved -> named<IslandStyle>(saved)?.let { copy(style = it) } },
    switch("lively", { it.lively }) { copy(lively = it) },
    switch("glow", { it.glow }) { copy(glow = it) },
    text("islandGestures", { encodeGestures(it.islandGestures) }) { saved ->
        decodeGestures(saved, ISLAND_GESTURES)?.let { copy(islandGestures = it) }
    },
    text("cameraGestures", { encodeGestures(it.cameraGestures) }) { saved ->
        decodeGestures(saved, CAMERA_GESTURES)?.let { copy(cameraGestures = it) }
    },
    switch("haptics", { it.haptics }) { copy(haptics = it) },
    number("popupSeconds", 2..15, { it.popupSeconds }) { copy(popupSeconds = it) },
    number("statusSeconds", 1..10, { it.statusSeconds }) { copy(statusSeconds = it) },
    number("pausedMinutes", 1..15, { it.pausedMinutes }) { copy(pausedMinutes = it) },
    switch("hidePaused", { it.hidePaused }) { copy(hidePaused = it) },
    switch("urgentOnly", { it.urgentOnly }) { copy(urgentOnly = it) },
    switch("swipeClearsMessages", { it.swipeClearsMessages }) { copy(swipeClearsMessages = it) },
    switch("announceTracks", { it.announceTracks }) { copy(announceTracks = it) },
    number("chargedAt", 0..100, { it.chargedAt }) { copy(chargedAt = it) },
    switch("batteryRing", { it.batteryRing }) { copy(batteryRing = it) },
    // Up to 1.5 both were on by default, and saved without the ".v2" along with any other change.
    switch("hideInLandscape.v2", { it.hideInLandscape }) { copy(hideInLandscape = it) },
    switch("hideInFullscreen.v2", { it.hideInFullscreen }) { copy(hideInFullscreen = it) },
    switch("hideForOpenApp", { it.hideForOpenApp }) { copy(hideForOpenApp = it) },
    switch("showOnLockScreen", { it.showOnLockScreen }) { copy(showOnLockScreen = it) },
    switch("lockScreenContent", { it.lockScreenContent }) { copy(lockScreenContent = it) },
    switch("media", { it.media }) { copy(media = it) },
    switch("messages", { it.messages }) { copy(messages = it) },
    switch("messagePreview", { it.messagePreview }) { copy(messagePreview = it) },
    switch("calls", { it.calls }) { copy(calls = it) },
    switch("liveUpdates", { it.liveUpdates }) { copy(liveUpdates = it) },
    switch("battery", { it.battery }) { copy(battery = it) },
    switch("sound", { it.sound }) { copy(sound = it) },
    switch("torch", { it.torch }) { copy(torch = it) },
    switch("cloudive", { it.cloudive }) { copy(cloudive = it) },
    switch("unlock", { it.unlock }) { copy(unlock = it) },
    apps("mutedApps", { it.mutedApps }) { copy(mutedApps = it) },
    apps("hiddenInApps", { it.hiddenInApps }) { copy(hiddenInApps = it) },
    text("shortcuts", { it.shortcuts.joinToString(",") }) { copy(shortcuts = it.names().distinct()) },
    switch("shortcutNames", { it.shortcutNames }) { copy(shortcutNames = it) },
    text("panelButtons", { encodeNames(it.panelButtons) }) { saved -> decodeNames<PanelButton>(saved)?.let { copy(panelButtons = it) } },
    switch("panelButtonNames", { it.panelButtonNames }) { copy(panelButtonNames = it) },
    switch("panelButtonsBeside", { it.panelButtonsBeside }) { copy(panelButtonsBeside = it) },
    text("panelSliders", { encodeNames(it.panelSliders) }) { saved -> decodeNames<PanelSlider>(saved)?.let { copy(panelSliders = it.toSet()) } },
    text("panelTop", { it.panelTop.name }) { saved -> named<PanelTop>(saved)?.let { copy(panelTop = it) } },
    switch("panelBattery", { it.panelBattery }) { copy(panelBattery = it) },
    switch("panelHeadphones", { it.panelHeadphones }) { copy(panelHeadphones = it) },
    switch("panelCloudive", { it.panelCloudive }) { copy(panelCloudive = it) },
    switch("panelPlayer", { it.panelPlayer }) { copy(panelPlayer = it) },
    number("panelCloseSeconds", 0..600, { it.panelCloseSeconds }) { copy(panelCloseSeconds = it) },
)

/** The phone's model. The camera of any other is somewhere else. */
private const val SETUP_ON = "setupOn"

/** Everything to save on [phone]: a Boolean, Int, String, set of strings or nothing under each name. */
fun IslandSettings.toSaved(phone: String): Map<String, Any?> =
    mapOf(SETUP_ON to phone) + SAVED.associate { it.name to it.write(this) }

/** What was [saved] on this [phone] or on another. Whatever is missing or makes no sense is as at first. */
fun settingsFrom(saved: Map<String, Any?>, phone: String): IslandSettings {
    val all = SAVED.fold(oldGestures(saved)) { settings, one -> saved[one.name]?.let { one.read(settings, it) } ?: settings }
    return if (saved[SETUP_ON] == phone) all else all.copy(setupDone = false, camera = null)
}

/** Up to 1.3 there were only a few choices of gesture, each saved on its own. */
private fun oldGestures(saved: Map<String, Any?>): IslandSettings {
    fun action(name: String) = (saved[name] as? String)?.let { named<GestureAction>(it) }
    val tap = action("tapAction") ?: GestureAction.EXPAND
    val hold = action("holdAction") ?: GestureAction.PANEL
    return IslandSettings(
        islandGestures = ISLAND_GESTURES + (Gesture.TAP to tap) + (Gesture.HOLD to hold),
        cameraGestures = if (saved["panelFromCamera"] != false) CAMERA_GESTURES else CAMERA_GESTURES.mapValues { GestureAction.NOTHING },
    )
}

/** A file can say anything, and the island is sized after this. */
private fun CameraSpot.isSane() =
    centerX in 0f..1f && centerY in 0f..5f && width > 0f && width <= 2f && height > 0f && height <= 1f && aspect > 0f

// The settings as a file: one "name = value" on each line, under a line that says what it is.

private const val FILE_TITLE = "# Material Island settings"

fun IslandSettings.toFile(phone: String): String = buildString {
    appendLine(FILE_TITLE)
    // Setup is about this installation: its permissions do not come along in a file.
    (toSaved(phone) - "setupDone").forEach { (name, value) ->
        if (value != null) appendLine("$name = ${if (value is Set<*>) value.map { "$it" }.sorted().joinToString(",") else value}".trimEnd())
    }
}

/** [settings] came out of a file. Their camera only counts when they are from the [samePhone]. */
class LoadedSettings(val settings: IslandSettings, val samePhone: Boolean)

/** Null when [text] is something else. What this [phone] knows about itself comes from its settings so far, [now]. */
fun settingsFromFile(text: String, phone: String, now: IslandSettings): LoadedSettings? {
    val lines = text.removePrefix("\uFEFF").lines().map { it.trim() }.dropWhile { it.isEmpty() }
    if (lines.firstOrNull() != FILE_TITLE) return null
    val saved = lines.filter { '=' in it && !it.startsWith("#") }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    if (SAVED.none { it.name in saved }) return null
    val loaded = settingsFrom(saved, phone)
    val samePhone = saved[SETUP_ON] == phone
    return LoadedSettings(
        loaded.copy(setupDone = now.setupDone, camera = if (samePhone) loaded.camera else now.camera),
        samePhone,
    )
}
