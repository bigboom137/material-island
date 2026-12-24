package app.materialisland.island

import android.content.Context
import android.content.SharedPreferences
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
        return IslandSettings(
            enabled = prefs.getBoolean("enabled", d.enabled),
            offsetX = prefs.getInt("offsetX", d.offsetX),
            offsetY = prefs.getInt("offsetY", d.offsetY),
            extraWidth = prefs.getInt("extraWidth", d.extraWidth),
            extraHeight = prefs.getInt("extraHeight", d.extraHeight),
            style = enumOr(prefs.getString("style", null), d.style),
            showWhenIdle = prefs.getBoolean("showWhenIdle", d.showWhenIdle),
            lively = prefs.getBoolean("lively", d.lively),
            tapAction = enumOr(prefs.getString("tapAction", null), d.tapAction),
            haptics = prefs.getBoolean("haptics", d.haptics),
            popupSeconds = prefs.getInt("popupSeconds", d.popupSeconds),
            urgentOnly = prefs.getBoolean("urgentOnly", d.urgentOnly),
            hideInLandscape = prefs.getBoolean("hideInLandscape", d.hideInLandscape),
            hideInFullscreen = prefs.getBoolean("hideInFullscreen", d.hideInFullscreen),
            hideForOpenApp = prefs.getBoolean("hideForOpenApp", d.hideForOpenApp),
            showOnLockScreen = prefs.getBoolean("showOnLockScreen", d.showOnLockScreen),
            media = prefs.getBoolean("media", d.media),
            messages = prefs.getBoolean("messages", d.messages),
            calls = prefs.getBoolean("calls", d.calls),
            liveUpdates = prefs.getBoolean("liveUpdates", d.liveUpdates),
            battery = prefs.getBoolean("battery", d.battery),
            sound = prefs.getBoolean("sound", d.sound),
            torch = prefs.getBoolean("torch", d.torch),
            unlock = prefs.getBoolean("unlock", d.unlock),
            mutedApps = prefs.getStringSet("mutedApps", null)?.toSet() ?: d.mutedApps,
            shortcuts = prefs.getString("shortcuts", null)?.split(',')?.filter { it.isNotEmpty() } ?: d.shortcuts,
        )
    }

    private fun write(s: IslandSettings) = prefs.edit {
        putBoolean("enabled", s.enabled)
        putInt("offsetX", s.offsetX)
        putInt("offsetY", s.offsetY)
        putInt("extraWidth", s.extraWidth)
        putInt("extraHeight", s.extraHeight)
        putString("style", s.style.name)
        putBoolean("showWhenIdle", s.showWhenIdle)
        putBoolean("lively", s.lively)
        putString("tapAction", s.tapAction.name)
        putBoolean("haptics", s.haptics)
        putInt("popupSeconds", s.popupSeconds)
        putBoolean("urgentOnly", s.urgentOnly)
        putBoolean("hideInLandscape", s.hideInLandscape)
        putBoolean("hideInFullscreen", s.hideInFullscreen)
        putBoolean("hideForOpenApp", s.hideForOpenApp)
        putBoolean("showOnLockScreen", s.showOnLockScreen)
        putBoolean("media", s.media)
        putBoolean("messages", s.messages)
        putBoolean("calls", s.calls)
        putBoolean("liveUpdates", s.liveUpdates)
        putBoolean("battery", s.battery)
        putBoolean("sound", s.sound)
        putBoolean("torch", s.torch)
        putBoolean("unlock", s.unlock)
        putStringSet("mutedApps", s.mutedApps)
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
