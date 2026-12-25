package app.materialisland.island

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Keeps the settings. What each of them is saved as is in SavedSettings.kt. */
class SettingsStore private constructor(private val prefs: SharedPreferences) {
    // A backup can be restored to another phone, so what was saved says which one it is from.
    private val _settings = MutableStateFlow(settingsFrom(prefs.all, Build.MODEL))
    val settings: StateFlow<IslandSettings> = _settings.asStateFlow()

    fun update(change: IslandSettings.() -> IslandSettings) {
        val next = _settings.value.change()
        if (next == _settings.value) return
        _settings.value = next
        write(next)
    }

    private fun write(s: IslandSettings) = prefs.edit {
        s.toSaved(Build.MODEL).forEach { (name, value) ->
            when (value) {
                is Boolean -> putBoolean(name, value)
                is Int -> putInt(name, value)
                is Set<*> -> putStringSet(name, value.map { "$it" }.toSet())
                else -> putString(name, value?.toString())
            }
        }
    }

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
