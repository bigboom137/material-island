package app.materialisland.island

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The one place island state lives. Sources push into it, the overlay reads from it.
 * Both services share the app's process, so a singleton is all the wiring they need.
 */
object Island {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(IslandState())
    val state: StateFlow<IslandState> = _state.asStateFlow()

    private var flashTimeout: Job? = null
    private var flashMs = 0L

    fun show(item: LiveItem, mayOpen: Boolean = true) = _state.update { it.withLive(item, mayOpen) }

    fun remove(key: String) = _state.update { it.withoutLive(key) }

    fun removeWhere(match: (LiveItem) -> Boolean) =
        _state.value.live.filter(match).forEach { remove(it.key) }

    fun flash(item: IslandItem, durationMs: Long) {
        _state.update { it.withFlash(item) }
        if (_state.value.flash !== item) return
        flashMs = durationMs
        // Something the user opened stays until they close it.
        if (_state.value.open == IslandState.Open.NONE) startFlashTimeout()
    }

    /** Puts a newer version in place of [item] if that is showing, for no longer than it would have been. */
    fun updateFlash(item: IslandItem) = _state.update { if (it.flash?.key == item.key) it.copy(flash = item) else it }

    fun clearFlash(key: String? = null) {
        if (key != null && _state.value.flash?.key != key) return
        flashTimeout?.cancel()
        _state.update { it.withoutFlash() }
    }

    fun expand(key: String? = null) {
        flashTimeout?.cancel()
        _state.update {
            it.copy(
                open = IslandState.Open.ITEM,
                selected = key ?: it.selected,
                // System events have no expanded form: opening goes to what is underneath.
                flash = it.flash as? Notice,
            )
        }
    }

    fun openPanel() {
        if (_state.value.device.locked) return
        flashTimeout?.cancel()
        _state.update { it.copy(open = IslandState.Open.PANEL, flash = null) }
    }

    fun collapse() {
        flashTimeout?.cancel()
        _state.update { it.collapsed() }
        if (_state.value.flash != null) startFlashTimeout()
    }

    fun dismiss(key: String) =
        if (_state.value.flash?.key == key) clearFlash() else _state.update { it.dismissing(key) }

    /** Something that is only passing through covers the rest, so swiping clears that first. */
    fun cycle(step: Int, settings: IslandSettings) =
        if (_state.value.flash != null) clearFlash() else _state.update { it.cycled(step, settings) }

    fun updateDevice(change: IslandState.Device.() -> IslandState.Device) =
        _state.update { it.copy(device = it.device.change()) }

    private fun startFlashTimeout() {
        flashTimeout?.cancel()
        flashTimeout = scope.launch {
            delay(flashMs)
            _state.update { it.withoutFlash() }
        }
    }
}
