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
            tapAction = enumOr(prefs.getString("tapAction", null), d.tapAction),
            panelFromCamera = prefs.getBoolean("panelFromCamera", d.panelFromCamera),
            haptics = prefs.getBoolean("haptics", d.haptics),
            popupSeconds = prefs.getInt("popupSeconds", d.popupSeconds),
            urgentOnly = prefs.getBoolean("urgentOnly", d.urgentOnly),
            hideInLandscape = prefs.getBoolean("hideInLandscape", d.hideInLandscape),
            hideInFullscreen = prefs.getBoolean("hideInFullscreen", d.hideInFullscreen),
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
            unlock = prefs.getBoolean("unlock", d.unlock),
            mutedApps = prefs.getStringSet("mutedApps", null)?.toSet() ?: d.mutedApps,
            hiddenInApps = prefs.getStringSet("hiddenInApps", null)?.toSet() ?: d.hiddenInApps,
            shortcuts = prefs.getString("shortcuts", null)?.split(',')?.filter { it.isNotEmpty() } ?: d.shortcuts,
        )
    }

    private fun write(s: IslandSettings) = prefs.edit {
        putBoolean("enabled", s.enabled)
        putString("setupOn", Build.MODEL)
        putBoolean("setupDone", s.setupDone)
        putString("camera", s.camera?.encode())
        putInt("extraWidth", s.extraWidth)
        putInt("extraHeight", s.extraHeight)
        putString("style", s.style.name)
        putBoolean("lively", s.lively)
        putString("tapAction", s.tapAction.name)
        putBoolean("panelFromCamera", s.panelFromCamera)
        putBoolean("haptics", s.haptics)
        putInt("popupSeconds", s.popupSeconds)
        putBoolean("urgentOnly", s.urgentOnly)
        putBoolean("hideInLandscape", s.hideInLandscape)
        putBoolean("hideInFullscreen", s.hideInFullscreen)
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
        putBoolean("unlock", s.unlock)
        putStringSet("mutedApps", s.mutedApps)
        putStringSet("hiddenInApps", s.hiddenInApps)
        putString("shortcuts", s.shortcuts.joinToString(","))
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
