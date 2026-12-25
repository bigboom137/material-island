package app.materialisland.island

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsStore private constructor(private val prefs: SharedPreferences) {
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<IslandSettings> = _settings.asStateFlow()

    fun update(change: IslandSettings.() -> IslandSettings) {
        val next = _settings.value.change()
        _settings.value = next
        write(next)
    }

    private fun read(): IslandSettings {
        val d = IslandSettings()
        // A backup can be restored to another phone, whose camera is somewhere else.
        val samePhone = prefs.getString("setupOn", null) == Build.MODEL
        return IslandSettings(
            enabled = prefs.getBoolean("enabled", d.enabled),
            setupDone = samePhone && prefs.getBoolean("setupDone", d.setupDone),
            camera = if (samePhone) CameraSpot.decode(prefs.getString("camera", null)) else null,
            extraWidth = prefs.getInt("extraWidth", d.extraWidth),
            extraHeight = prefs.getInt("extraHeight", d.extraHeight),
            style = enumOr(prefs.getString("style", null), d.style),
            lively = prefs.getBoolean("lively", d.lively),
            glow = prefs.getBoolean("glow", d.glow),
            islandGestures = decodeGestures(prefs.getString("islandGestures", null), d.islandGestures) ?: oldIslandGestures(),
            cameraGestures = decodeGestures(prefs.getString("cameraGestures", null), d.cameraGestures) ?: oldCameraGestures(),
            haptics = prefs.getBoolean("haptics", d.haptics),
            popupSeconds = prefs.getInt("popupSeconds", d.popupSeconds),
            statusSeconds = prefs.getInt("statusSeconds", d.statusSeconds),
            pausedMinutes = prefs.getInt("pausedMinutes", d.pausedMinutes),
            hidePaused = prefs.getBoolean("hidePaused", d.hidePaused),
            urgentOnly = prefs.getBoolean("urgentOnly", d.urgentOnly),
            swipeClearsMessages = prefs.getBoolean("swipeClearsMessages", d.swipeClearsMessages),
            announceTracks = prefs.getBoolean("announceTracks", d.announceTracks),
            chargedAt = prefs.getInt("chargedAt", d.chargedAt),
            batteryRing = prefs.getBoolean("batteryRing", d.batteryRing),
            // Up to 1.5 both were on by default, and saved without the ".v2" along with any other change.
            hideInLandscape = prefs.getBoolean("hideInLandscape.v2", d.hideInLandscape),
            hideInFullscreen = prefs.getBoolean("hideInFullscreen.v2", d.hideInFullscreen),
            hideForOpenApp = prefs.getBoolean("hideForOpenApp", d.hideForOpenApp),
            showOnLockScreen = prefs.getBoolean("showOnLockScreen", d.showOnLockScreen),
            media = prefs.getBoolean("media", d.media),
            messages = prefs.getBoolean("messages", d.messages),
            messagePreview = prefs.getBoolean("messagePreview", d.messagePreview),
            calls = prefs.getBoolean("calls", d.calls),
            liveUpdates = prefs.getBoolean("liveUpdates", d.liveUpdates),
            battery = prefs.getBoolean("battery", d.battery),
            sound = prefs.getBoolean("sound", d.sound),
            torch = prefs.getBoolean("torch", d.torch),
            cloudive = prefs.getBoolean("cloudive", d.cloudive),
            unlock = prefs.getBoolean("unlock", d.unlock),
            mutedApps = prefs.getStringSet("mutedApps", null)?.toSet() ?: d.mutedApps,
            hiddenInApps = prefs.getStringSet("hiddenInApps", null)?.toSet() ?: d.hiddenInApps,
            shortcuts = prefs.getString("shortcuts", null)?.split(',')?.filter { it.isNotEmpty() } ?: d.shortcuts,
            shortcutNames = prefs.getBoolean("shortcutNames", d.shortcutNames),
            panelButtons = decodeNames<PanelButton>(prefs.getString("panelButtons", null)) ?: d.panelButtons,
            panelButtonNames = prefs.getBoolean("panelButtonNames", d.panelButtonNames),
            panelButtonsBeside = prefs.getBoolean("panelButtonsBeside", d.panelButtonsBeside),
            panelSliders = decodeNames<PanelSlider>(prefs.getString("panelSliders", null))?.toSet() ?: d.panelSliders,
            panelTop = enumOr(prefs.getString("panelTop", null), d.panelTop),
            panelBattery = prefs.getBoolean("panelBattery", d.panelBattery),
            panelHeadphones = prefs.getBoolean("panelHeadphones", d.panelHeadphones),
            panelCloudive = prefs.getBoolean("panelCloudive", d.panelCloudive),
            panelPlayer = prefs.getBoolean("panelPlayer", d.panelPlayer),
            panelCloseSeconds = prefs.getInt("panelCloseSeconds", d.panelCloseSeconds),
        )
    }

    // Up to 1.3 there were only a few choices, each saved on its own.

    private fun oldIslandGestures() = ISLAND_GESTURES +
        (Gesture.TAP to enumOr(prefs.getString("tapAction", null), GestureAction.EXPAND)) +
        (Gesture.HOLD to enumOr(prefs.getString("holdAction", null), GestureAction.PANEL))

    private fun oldCameraGestures() =
        if (prefs.getBoolean("panelFromCamera", true)) CAMERA_GESTURES else CAMERA_GESTURES.mapValues { GestureAction.NOTHING }

    private fun write(s: IslandSettings) = prefs.edit {
        putBoolean("enabled", s.enabled)
        putString("setupOn", Build.MODEL)
        putBoolean("setupDone", s.setupDone)
        putString("camera", s.camera?.encode())
        putInt("extraWidth", s.extraWidth)
        putInt("extraHeight", s.extraHeight)
        putString("style", s.style.name)
        putBoolean("lively", s.lively)
        putBoolean("glow", s.glow)
        putString("islandGestures", encodeGestures(s.islandGestures))
        putString("cameraGestures", encodeGestures(s.cameraGestures))
        putBoolean("haptics", s.haptics)
        putInt("popupSeconds", s.popupSeconds)
        putInt("statusSeconds", s.statusSeconds)
        putInt("pausedMinutes", s.pausedMinutes)
        putBoolean("hidePaused", s.hidePaused)
        putBoolean("urgentOnly", s.urgentOnly)
        putBoolean("swipeClearsMessages", s.swipeClearsMessages)
        putBoolean("announceTracks", s.announceTracks)
        putInt("chargedAt", s.chargedAt)
        putBoolean("batteryRing", s.batteryRing)
        putBoolean("hideInLandscape.v2", s.hideInLandscape)
        putBoolean("hideInFullscreen.v2", s.hideInFullscreen)
        putBoolean("hideForOpenApp", s.hideForOpenApp)
        putBoolean("showOnLockScreen", s.showOnLockScreen)
        putBoolean("media", s.media)
        putBoolean("messages", s.messages)
        putBoolean("messagePreview", s.messagePreview)
        putBoolean("calls", s.calls)
        putBoolean("liveUpdates", s.liveUpdates)
        putBoolean("battery", s.battery)
        putBoolean("sound", s.sound)
        putBoolean("torch", s.torch)
        putBoolean("cloudive", s.cloudive)
        putBoolean("unlock", s.unlock)
        putStringSet("mutedApps", s.mutedApps)
        putStringSet("hiddenInApps", s.hiddenInApps)
        putString("shortcuts", s.shortcuts.joinToString(","))
        putBoolean("shortcutNames", s.shortcutNames)
        putString("panelButtons", encodeNames(s.panelButtons))
        putBoolean("panelButtonNames", s.panelButtonNames)
        putBoolean("panelButtonsBeside", s.panelButtonsBeside)
        putString("panelSliders", encodeNames(s.panelSliders))
        putString("panelTop", s.panelTop.name)
        putBoolean("panelBattery", s.panelBattery)
        putBoolean("panelHeadphones", s.panelHeadphones)
        putBoolean("panelCloudive", s.panelCloudive)
        putBoolean("panelPlayer", s.panelPlayer)
        putInt("panelCloseSeconds", s.panelCloseSeconds)
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default

    companion object {
        @Volatile
        private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore = instance ?: synchronized(this) {
            instance ?: SettingsStore(
                context.applicationContext.getSharedPreferences("island", Context.MODE_PRIVATE),
            ).also { instance = it }
        }
    }
}
