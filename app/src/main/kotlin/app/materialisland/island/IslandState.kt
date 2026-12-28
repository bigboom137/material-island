package app.materialisland.island

/** Everything that decides what the island looks like, apart from the user's settings. */
data class IslandState(
    /** Ongoing items, oldest first. */
    val live: List<LiveItem> = emptyList(),
    /** Shown over the live items until it times out. One of them, when it is a song saying its name. */
    val flash: IslandItem? = null,
    /** Live item the user switched to; null follows priority. */
    val selected: String? = null,
    /** Live items the user swiped away. They return once their source ends and starts again. */
    val dismissed: Set<String> = emptySet(),
    val open: Open = Open.NONE,
    val device: Device = Device(),
) {
    enum class Open { NONE, ITEM, PANEL }

    data class Device(
        val screenOn: Boolean = true,
        val locked: Boolean = false,
        val landscape: Boolean = false,
        val fullscreen: Boolean = false,
        val foregroundPkg: String? = null,
        /** The user is lining the island up with the camera, and must see what is under it. */
        val placing: Boolean = false,
        /** Connected Bluetooth headphones, if they say how full they are. */
        val headphones: Headphones? = null,
        /** Only known while something shows it. */
        val battery: Battery? = null,
    )

    data class Headphones(val name: String, val battery: Int)

    data class Battery(val percent: Int, val charging: Boolean) {
        val low get() = percent <= 15
    }
}

/** What the overlay should draw. */
sealed interface Presentation {
    data object Hidden : Presentation

    /** Nothing going on, so nothing is drawn. The camera still takes gestures. */
    data object Idle : Presentation

    /** [titled] when it is a song that just started, which says its name. */
    data class Compact(val item: IslandItem, val second: LiveItem?, val titled: Boolean = false) : Presentation

    /** A message that just arrived. */
    data class Peek(val notice: Notice) : Presentation

    data class Expanded(val item: LiveItem) : Presentation

    data object Panel : Presentation
}

/** Live items the user can currently see, most important first. */
fun visibleLive(state: IslandState, settings: IslandSettings): List<LiveItem> {
    val device = state.device
    return state.live
        .filter { settings.allows(it) && it.key !in state.dismissed }
        // It says what someone asked for, and works on nothing while the phone is locked.
        .filterNot { device.locked && it is CloudiveTask }
        .filterNot { item ->
            // On an open card the button that paused it can also play it again, so that stays until it is closed.
            val open = state.open == IslandState.Open.ITEM && (state.selected == null || state.selected == item.key)
            settings.hidePaused && item is Media && !item.playing && !open
        }
        .filterNot { item ->
            // The open app already shows its own media and progress. A ringing call still matters.
            settings.hideForOpenApp && !device.locked && item.pkg != null &&
                item.pkg == device.foregroundPkg && !(item is Notice && item.incomingCall) && item !is CloudiveTask
        }
        .byImportance()
        .mapNotNull { if (device.locked && it is Notice) it.whileLocked(settings.lockScreenContent) else it }
}

/** Highest priority first, and newest first within the same priority. */
private fun List<LiveItem>.byImportance() = asReversed().sortedByDescending { it.priority }

fun present(state: IslandState, settings: IslandSettings): Presentation {
    val device = state.device
    if (!settings.enabled || !device.screenOn || device.placing) return Presentation.Hidden
    if (device.locked && !settings.showOnLockScreen) return Presentation.Hidden

    val all = visibleLive(state, settings)
    val ringing = all.firstOrNull()?.isRinging == true
    val outOfTheWay = (device.landscape && settings.hideInLandscape) ||
        (device.fullscreen && settings.hideInFullscreen && !device.locked) ||
        (device.foregroundPkg in settings.hiddenInApps && !device.locked)
    if (outOfTheWay && !ringing) return Presentation.Hidden
    // A call that breaks through brings nothing else along.
    val live = if (outOfTheWay) all.filter { it.isRinging } else all

    if (state.open == IslandState.Open.PANEL && !device.locked) return Presentation.Panel

    val chosen = live.firstOrNull { it.key == state.selected }
    val current = chosen ?: live.firstOrNull()
    // What was open can go out of view without ending. That is no reason to open what comes after it.
    val open = state.open == IslandState.Open.ITEM && (chosen != null || state.selected == null)

    // Nothing that is only passing through covers a ringing call.
    val flash = state.flash?.takeIf { settings.allows(it) && !ringing }
        ?.let { if (device.locked && it is Notice) it.whileLocked(settings.lockScreenContent) else it }
    if (flash is Notice) {
        return when {
            state.open == IslandState.Open.ITEM -> Presentation.Expanded(flash)
            settings.messagePreview -> Presentation.Peek(flash)
            else -> Presentation.Compact(flash, null)
        }
    }
    if (open && current != null) return Presentation.Expanded(current)
    // The live one has the latest on it. Without that, the song is over or not to be seen.
    val song = (flash as? Media)?.let { live.firstOrNull { item -> item.key == it.key } }
    if (song != null) return Presentation.Compact(song, null, titled = true)
    if (flash != null && flash !is Media) return Presentation.Compact(flash, null)
    if (current != null) return Presentation.Compact(current, live.firstOrNull { it.key != current.key })
    // In a sideways video or game the camera is elsewhere, and what is here is the app's to be touched.
    val overApp = device.landscape && device.fullscreen && !device.locked
    return if (settings.cameraTakesTouches && !overApp) Presentation.Idle else Presentation.Hidden
}

private val LiveItem.isRinging get() = this is Notice && incomingCall

/**
 * Whether the ring around the camera is there: only while the island is not, and only where it would
 * appear if there were something to show. Unlike the camera's gestures, it stays out of full screen.
 */
fun showsBatteryRing(state: IslandState, settings: IslandSettings): Boolean =
    settings.batteryRing && state.device.battery != null && !state.device.fullscreen &&
        present(state, settings.copy(cameraGestures = CAMERA_GESTURES)) == Presentation.Idle

/** Whether [item] is in view, or would be if it were live, once nothing is open or passing through. */
fun hasRoomFor(item: LiveItem, state: IslandState, settings: IslandSettings): Boolean {
    val calm = state.copy(flash = null, open = IslandState.Open.NONE)
    val shown = present(if (calm.live.any { it.key == item.key }) calm else calm.withLive(item), settings)
    return shown is Presentation.Compact && (shown.item.key == item.key || shown.second?.key == item.key)
}

// Transitions. Each returns the next state and has no side effects.

/** [mayOpen] is false for items the user has turned off, which must not open or switch anything. */
fun IslandState.withLive(item: LiveItem, mayOpen: Boolean = true): IslandState {
    val index = live.indexOfFirst { it.key == item.key }
    val previous = live.getOrNull(index)
    val wasRinging = (previous as? Notice)?.incomingCall == true
    val updated = if (previous != null) live.toMutableList().also { it[index] = item.continuing(previous) } else live + item
    val next = copy(live = updated)
    val startsRinging = item is Notice && item.incomingCall && !wasRinging && mayOpen
    return if (startsRinging) {
        next.copy(
            open = IslandState.Open.ITEM,
            selected = item.key,
            flash = null,
            dismissed = dismissed - item.key,
        )
    } else if (index < 0 && mayOpen && open == IslandState.Open.NONE) {
        // Something new gets a chance to lead, whatever the user last switched to.
        next.copy(selected = null)
    } else {
        next
    }
}

/** Keeps the full length of a timer, which later updates no longer know. */
private fun LiveItem.continuing(previous: LiveItem): LiveItem {
    val now = (this as? Notice)?.chronometer ?: return this
    val before = (previous as? Notice)?.chronometer ?: return this
    // Pausing and adding time only ever move the end back. An earlier end is another timer's.
    if (now.countsDown && now.baseMs < before.baseMs - 2000) return this
    return copy(chronometer = now.copy(totalMs = maxOf(now.totalMs, before.totalMs)))
}

fun IslandState.withoutLive(key: String): IslandState {
    val showing = selected ?: live.filter { it.key !in dismissed }.byImportance().firstOrNull()?.key
    val closes = open == IslandState.Open.ITEM && flash == null && showing == key
    return copy(
        live = live.filterNot { it.key == key },
        dismissed = dismissed - key,
        selected = selected.takeUnless { it == key },
        flash = flash.takeUnless { it is Media && it.key == key },
        open = if (closes) IslandState.Open.NONE else open,
    )
}

/** A flash never interrupts something the user has open, except an update to that same thing. */
fun IslandState.withFlash(item: IslandItem): IslandState =
    if (open != IslandState.Open.NONE && flash?.key != item.key) this else copy(flash = item)

fun IslandState.withoutFlash(): IslandState =
    if (flash is Notice && open == IslandState.Open.ITEM) {
        copy(flash = null, open = IslandState.Open.NONE)
    } else {
        copy(flash = null)
    }

/** Opens the live item with this key, or without one whatever is showing. */
fun IslandState.expanded(key: String?): IslandState =
    copy(
        open = IslandState.Open.ITEM,
        // A message is not among the live items, and would only leave a key behind that nothing clears.
        selected = key.takeIf { live.any { it.key == key } } ?: selected,
        // System events have no expanded form: opening goes to what is underneath.
        flash = (flash as? Notice)?.takeIf { key == null || key == it.key },
    )

fun IslandState.collapsed(): IslandState =
    copy(open = IslandState.Open.NONE, flash = flash.takeUnless { open == IslandState.Open.ITEM && it is Notice })

fun IslandState.dismissing(key: String): IslandState =
    copy(
        // If it ended just before, the next one with this key is news.
        dismissed = if (live.any { it.key == key }) dismissed + key else dismissed,
        selected = selected.takeUnless { it == key },
        open = IslandState.Open.NONE,
    )

/** What the user can switch between, in arrival order: priority would reshuffle it under their finger. */
fun IslandState.pages(settings: IslandSettings): List<LiveItem> {
    val visible = visibleLive(this, settings).associateBy { it.key }
    return live.mapNotNull { visible[it.key] }
}

/** The next ([step] = 1) or previous (-1) live item, wrapping around. Null when there is no other. */
fun IslandState.neighbour(step: Int, settings: IslandSettings): LiveItem? {
    val pages = pages(settings)
    if (pages.size < 2) return null
    val current = pages.indexOfFirst { it.key == selected }.takeIf { it >= 0 }
        ?: pages.indexOf(visibleLive(this, settings).first())
    return pages[(current + step).mod(pages.size)]
}

fun IslandState.cycled(step: Int, settings: IslandSettings): IslandState =
    neighbour(step, settings)?.let { copy(selected = it.key) } ?: this
