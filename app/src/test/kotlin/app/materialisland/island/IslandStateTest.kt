package app.materialisland.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandStateTest {
    private val settings = IslandSettings()
    private val untouchable = settings.copy(cameraGestures = CAMERA_GESTURES.mapValues { GestureAction.NOTHING })

    private fun notice(key: String, kind: NoticeKind, pkg: String = key) = Notice(
        key = key, pkg = pkg, kind = kind, appName = pkg, appIcon = null, title = "Title $key", text = "Text",
    )

    private val timer = notice("timer", NoticeKind.TIMER)
    private val download = notice("download", NoticeKind.PROGRESS)
    private val navigation = notice("nav", NoticeKind.NAVIGATION)
    private val message = notice("message", NoticeKind.MESSAGE)
    private val ringing = notice("call", NoticeKind.CALL).copy(incomingCall = true)
    private val charging = SystemEvent(SystemEvent.Kind.CHARGING, "Charging", "80%")

    private fun stateOf(vararg items: LiveItem) = items.fold(IslandState()) { s, i -> s.withLive(i) }
    private fun IslandState.shown(s: IslandSettings = settings) = present(this, s)
    private fun IslandState.on(change: IslandState.Device.() -> IslandState.Device) = copy(device = device.change())

    @Test
    fun `nothing going on leaves only the camera gestures, if they are on`() {
        assertEquals(Presentation.Idle, IslandState().shown())
        assertEquals(Presentation.Hidden, IslandState().shown(untouchable))
    }

    @Test
    fun `most important item leads and the next one becomes the bubble`() {
        assertEquals(Presentation.Compact(timer, download), stateOf(download, timer).shown())
    }

    @Test
    fun `updating an item keeps its place`() {
        val state = stateOf(download, timer).withLive(download.copy(progress = 0.5f))
        assertEquals(listOf("download", "timer"), state.live.map { it.key })
    }

    @Test
    fun `newest wins between equals`() {
        val other = notice("download2", NoticeKind.PROGRESS)
        assertEquals(Presentation.Compact(other, download), stateOf(download, other).shown())
    }

    @Test
    fun `cycling visits every item and wraps`() {
        var state = stateOf(download, timer, navigation)
        val visited = List(3) {
            state = state.cycled(1, settings)
            (state.shown() as Presentation.Compact).item.key
        }
        assertEquals(setOf("download", "timer", "nav"), visited.toSet())
        assertEquals("timer", visited.last())
    }

    @Test
    fun `neighbour is what a swipe that way switches to`() {
        val state = stateOf(download, timer, navigation).copy(selected = "timer")
        assertEquals(navigation, state.neighbour(1, settings))
        assertEquals(download, state.neighbour(-1, settings))
        assertEquals("nav", state.cycled(1, settings).selected)
        assertEquals(listOf(download, timer, navigation), state.pages(settings))
        assertNull(stateOf(timer).neighbour(1, settings))
        assertNull(stateOf(timer, download).neighbour(1, settings.copy(mutedApps = setOf("download"))))
    }

    @Test
    fun `cycling a single item does nothing`() {
        val state = stateOf(timer)
        assertEquals(state, state.cycled(1, settings))
    }

    @Test
    fun `ringing call opens itself over whatever was selected`() {
        val state = stateOf(timer).copy(selected = "timer").withLive(ringing)
        assertEquals(Presentation.Expanded(ringing), state.shown())
    }

    @Test
    fun `closing a ringing call keeps it closed through updates`() {
        val state = stateOf(ringing).collapsed().withLive(ringing.copy(text = "Still ringing"))
        assertTrue(state.shown() is Presentation.Compact)
    }

    @Test
    fun `answered call stays, ended call goes`() {
        val answered = ringing.copy(incomingCall = false)
        val state = stateOf(ringing).withLive(answered)
        assertEquals(Presentation.Expanded(answered), state.shown())
        assertEquals(Presentation.Idle, state.withoutLive("call").shown())
    }

    @Test
    fun `ending the open item does not open the next one`() {
        val state = stateOf(download, timer).copy(open = IslandState.Open.ITEM).copy(selected = "timer")
        assertEquals(Presentation.Compact(download, null), state.withoutLive("timer").shown())
    }

    @Test
    fun `ending the open item closes it even when it was only shown by priority`() {
        val state = stateOf(download, timer).copy(open = IslandState.Open.ITEM)
        assertEquals(Presentation.Compact(download, null), state.withoutLive("timer").shown())
    }

    @Test
    fun `ending a background item leaves the open one open`() {
        val state = stateOf(download, timer).copy(open = IslandState.Open.ITEM)
        assertEquals(Presentation.Expanded(timer), state.withoutLive("download").shown())
    }

    @Test
    fun `something new leads again after the user switched`() {
        val state = stateOf(download, navigation).copy(selected = "download")
        assertEquals(Presentation.Compact(download, navigation), state.shown())
        assertEquals(Presentation.Compact(timer, navigation), state.withLive(timer).shown())
    }

    @Test
    fun `something new does not replace what is open`() {
        val state = stateOf(download).copy(selected = "download", open = IslandState.Open.ITEM)
        assertEquals(Presentation.Expanded(download), state.withLive(timer).shown())
    }

    @Test
    fun `message peeks over live items then gives way`() {
        val state = stateOf(timer).withFlash(message)
        assertEquals(Presentation.Compact(message, null), state.shown())
        assertEquals(Presentation.Peek(message), state.shown(settings.copy(messagePreview = true)))
        assertEquals(Presentation.Compact(timer, null), state.withoutFlash().shown())
    }

    @Test
    fun `island stays away inside chosen apps, except for a ringing call`() {
        val game = settings.copy(hiddenInApps = setOf("game"))
        val inGame = stateOf(timer).on { copy(foregroundPkg = "game") }
        assertEquals(Presentation.Hidden, inGame.shown(game))
        assertEquals(Presentation.Hidden, inGame.withFlash(message).shown(game))
        assertEquals(Presentation.Hidden, IslandState().on { copy(foregroundPkg = "game") }.shown(game))
        assertEquals(Presentation.Expanded(ringing), inGame.withLive(ringing).shown(game))
        assertEquals(Presentation.Compact(timer, null), inGame.on { copy(foregroundPkg = "other") }.shown(game))
        // The game is still the last app that was open, but it is not what is on the screen.
        assertEquals(Presentation.Compact(timer, null), inGame.on { copy(locked = true) }.shown(game))
    }

    @Test
    fun `timer remembers its full length through updates`() {
        fun left(ms: Long) = timer.copy(chronometer = Chronometer(baseMs = 0, countsDown = true, totalMs = ms))
        fun IslandState.total() = (live.single() as Notice).chronometer?.totalMs
        val state = stateOf(left(60_000)).withLive(left(20_000))
        assertEquals(60_000L, state.total())
        assertEquals(120_000L, state.withLive(left(120_000)).total())
        assertEquals(5_000L, state.withoutLive("timer").withLive(left(5_000)).total())
    }

    @Test
    fun `a timer that ends sooner is another one, with a length of its own`() {
        fun ending(at: Long, total: Long) = timer.copy(chronometer = Chronometer(at, countsDown = true, totalMs = total))
        fun IslandState.total() = (live.single() as Notice).chronometer?.totalMs
        val state = stateOf(ending(600_000, 600_000))
        assertEquals(25_000L, state.withLive(ending(40_000, 25_000)).total())
        // Resumed after a pause.
        assertEquals(600_000L, state.withLive(ending(700_000, 500_000)).total())
    }

    @Test
    fun `paused music goes at once when asked to, but not from under the finger`() {
        fun music(playing: Boolean) = Media(
            key = "music", pkg = "music", appName = "Music", title = "Song", artist = "Band", art = null, appIcon = null,
            accent = null, playing = playing, positionMs = 0, positionAt = 0, speed = 1f, durationMs = 0,
            canSkipPrevious = false, canSkipNext = false, canSeek = false, controls = NoControls,
        )
        val away = settings.copy(hidePaused = true)
        val paused = music(playing = false)
        assertEquals(Presentation.Compact(paused, null), stateOf(paused).shown())
        assertEquals(Presentation.Idle, stateOf(paused).shown(away))
        assertEquals(Presentation.Compact(timer, null), stateOf(paused, timer).shown(away))
        assertEquals(Presentation.Compact(music(playing = true), null), stateOf(paused).withLive(music(playing = true)).shown(away))

        val open = stateOf(music(playing = true)).copy(open = IslandState.Open.ITEM).withLive(paused)
        assertEquals(Presentation.Expanded(paused), open.shown(away))
        assertEquals(Presentation.Idle, open.collapsed().shown(away))
    }

    private object NoControls : MediaControls {
        override fun playPause() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun open() = Unit
    }

    @Test
    fun `flash does not interrupt something open`() {
        val open = stateOf(timer).copy(open = IslandState.Open.ITEM)
        assertNull(open.withFlash(message).flash)
        assertNull(open.withFlash(charging).flash)
    }

    @Test
    fun `closing an opened message removes it instead of peeking again`() {
        val state = IslandState().withFlash(message).copy(open = IslandState.Open.ITEM)
        assertEquals(Presentation.Expanded(message), state.shown())
        assertEquals(Presentation.Idle, state.collapsed().shown())
    }

    @Test
    fun `swiped away item stays away until its source restarts it`() {
        val state = stateOf(download).dismissing("download").withLive(download.copy(progress = 0.9f))
        assertEquals(Presentation.Idle, state.shown())
        assertTrue(state.withoutLive("download").withLive(download).shown() is Presentation.Compact)
    }

    @Test
    fun `open app hides its own items but not its ringing call`() {
        assertEquals(Presentation.Idle, stateOf(timer).on { copy(foregroundPkg = "timer") }.shown())
        assertEquals(
            Presentation.Compact(timer, null),
            stateOf(timer).on { copy(foregroundPkg = "timer") }.shown(settings.copy(hideForOpenApp = false)),
        )
        assertEquals(Presentation.Expanded(ringing), stateOf(ringing).on { copy(foregroundPkg = "call") }.shown())
    }

    @Test
    fun `the island stays in full screen and landscape`() {
        assertEquals(Presentation.Compact(timer, null), stateOf(timer).on { copy(fullscreen = true) }.shown())
        assertEquals(Presentation.Compact(timer, null), stateOf(timer).on { copy(landscape = true, fullscreen = true) }.shown())
    }

    @Test
    fun `only ringing calls break into full screen and landscape when it hides there`() {
        val away = settings.copy(hideInFullscreen = true, hideInLandscape = true)
        assertEquals(Presentation.Hidden, stateOf(timer).on { copy(fullscreen = true) }.shown(away))
        assertEquals(Presentation.Hidden, stateOf(timer).on { copy(landscape = true) }.shown(away))
        assertEquals(Presentation.Expanded(ringing), stateOf(ringing).on { copy(fullscreen = true) }.shown(away))
    }

    @Test
    fun `an empty island takes no touches from a sideways video or game`() {
        assertEquals(Presentation.Hidden, IslandState().on { copy(landscape = true, fullscreen = true) }.shown())
        assertEquals(Presentation.Idle, IslandState().on { copy(landscape = true) }.shown())
        assertEquals(Presentation.Idle, IslandState().on { copy(fullscreen = true) }.shown())
    }

    @Test
    fun `lock screen hides private content and its actions`() {
        val private = message.copy(onLockScreen = LockScreen.REDACT, actions = listOf(NoticeAction("Reply", null)), longText = "More", photo = Photo(), track = ProgressTrack(emptyList(), emptyList()))
        val shown = IslandState().withFlash(private).on { copy(locked = true) }.shown() as Presentation.Compact
        assertEquals("Unlock to view", (shown.item as Notice).text)
        assertEquals("message", shown.item.title)
        assertTrue(shown.item.actions.isEmpty())
        assertNull(shown.item.longText)
        assertNull(shown.item.photo)
        assertNull(shown.item.track)

        val live = stateOf(timer.copy(onLockScreen = LockScreen.REDACT)).on { copy(locked = true) }.shown() as Presentation.Compact
        assertEquals("Unlock to view", (live.item as Notice).text)
    }

    @Test
    fun `private content shows on the lock screen if the user wants it to`() {
        val open = settings.copy(lockScreenContent = true)
        val snooze = NoticeAction("Snooze", null)
        val guarded = NoticeAction("Unlock door", null, needsUnlock = true)
        val private = message.copy(onLockScreen = LockScreen.REDACT, actions = listOf(snooze, guarded))
        val locked = IslandState().withFlash(private).on { copy(locked = true) }
        assertEquals(Presentation.Compact(private.copy(actions = listOf(snooze)), null), locked.shown(open))

        val live = timer.copy(onLockScreen = LockScreen.REDACT)
        assertEquals(Presentation.Compact(live, null), stateOf(live).on { copy(locked = true) }.shown(open))

        val secret = message.copy(onLockScreen = LockScreen.HIDE)
        assertEquals(Presentation.Idle, IslandState().withFlash(secret).on { copy(locked = true) }.shown(open))
    }

    @Test
    fun `notifications hidden from the lock screen do not appear on it at all`() {
        val secret = message.copy(onLockScreen = LockScreen.HIDE)
        assertEquals(Presentation.Idle, IslandState().withFlash(secret).on { copy(locked = true) }.shown())
        assertEquals(Presentation.Compact(secret, null), IslandState().withFlash(secret).shown())
        val live = stateOf(timer.copy(onLockScreen = LockScreen.HIDE))
        assertEquals(Presentation.Idle, live.on { copy(locked = true) }.shown())
    }

    @Test
    fun `actions that need the user unlocked are withheld while locked`() {
        val open = NoticeAction("Snooze", null)
        val guarded = NoticeAction("Unlock door", null, needsUnlock = true)
        val shown = IslandState().withFlash(message.copy(actions = listOf(open, guarded)))
            .on { copy(locked = true) }.shown() as Presentation.Compact
        assertEquals(listOf(open), (shown.item as Notice).actions)
    }

    @Test
    fun `a call the user turned off does not open what is playing`() {
        val state = stateOf(timer).withLive(ringing, mayOpen = false)
        assertEquals(Presentation.Compact(timer, null), state.shown(settings.copy(calls = false)))
    }

    @Test
    fun `panel stays shut on the lock screen`() {
        val state = IslandState(open = IslandState.Open.PANEL)
        assertEquals(Presentation.Panel, state.shown())
        assertEquals(Presentation.Idle, state.on { copy(locked = true) }.shown())
    }

    @Test
    fun `screen off hides everything`() {
        assertEquals(Presentation.Hidden, stateOf(ringing).on { copy(screenOn = false) }.shown())
    }

    @Test
    fun `settings filter by kind and by app`() {
        assertEquals(Presentation.Idle, stateOf(timer).shown(settings.copy(liveUpdates = false)))
        assertEquals(Presentation.Idle, stateOf(timer).shown(settings.copy(mutedApps = setOf("timer"))))
        assertEquals(Presentation.Idle, IslandState().withFlash(charging).shown(settings.copy(battery = false)))
    }

    @Test
    fun `a ringing call is not covered, and brings nothing else into an app the island stays out of`() {
        val closed = stateOf(timer, ringing).collapsed()
        assertEquals(Presentation.Compact(ringing, timer), closed.shown())
        assertEquals(Presentation.Compact(ringing, timer), closed.withFlash(message).shown())
        val game = settings.copy(hiddenInApps = setOf("game"))
        val inGame = closed.on { copy(foregroundPkg = "game") }
        assertEquals(Presentation.Compact(ringing, null), inGame.shown(game))
        assertEquals(Presentation.Compact(ringing, null), inGame.withFlash(message).shown(game))
    }

    @Test
    fun `an open item that goes out of view does not open the next one`() {
        val open = stateOf(download, timer).expanded("timer").on { copy(foregroundPkg = "timer") }
        assertEquals(Presentation.Compact(download, null), open.shown())
    }

    @Test
    fun `opening a message leaves nothing selected behind`() {
        val open = stateOf(timer).withFlash(message).expanded("message")
        assertEquals(Presentation.Expanded(message), open.shown())
        assertNull(open.selected)
        assertEquals(Presentation.Compact(timer, null), open.withoutFlash().shown())
    }

    @Test
    fun `opening an item while a message arrives opens that item`() {
        assertEquals(Presentation.Expanded(timer), stateOf(timer).withFlash(message).expanded("timer").shown())
        assertEquals(Presentation.Expanded(timer), stateOf(timer).withFlash(charging).expanded(null).shown())
    }

    @Test
    fun `swiping away what just ended does not hide the next one`() {
        val state = stateOf(download).withoutLive("download").dismissing("download")
        assertTrue(state.dismissed.isEmpty())
        assertEquals(Presentation.Compact(download, null), state.withLive(download).shown())
    }

    @Test
    fun `something the user turned off does not undo a switch`() {
        val state = stateOf(download, timer).copy(selected = "download")
        assertEquals("download", state.withLive(navigation, mayOpen = false).selected)
        assertNull(state.withLive(navigation).selected)
    }

    @Test
    fun `battery ring shows only where nothing else does`() {
        val on = settings.copy(batteryRing = true)
        val idle = IslandState().on { copy(battery = IslandState.Battery(60, charging = false)) }
        assertTrue(showsBatteryRing(idle, on))
        assertFalse(showsBatteryRing(idle, settings))
        assertFalse(showsBatteryRing(IslandState(), on))
        assertFalse(showsBatteryRing(idle.withLive(timer), on))
        assertFalse(showsBatteryRing(idle.withFlash(message), on))
        assertFalse(showsBatteryRing(idle.copy(open = IslandState.Open.PANEL), on))
        // It takes no touches, so it does not need the camera's gestures.
        val quiet = untouchable.copy(batteryRing = true)
        assertTrue(showsBatteryRing(idle, quiet))
        assertEquals(Presentation.Hidden, idle.shown(quiet))
    }

    @Test
    fun `battery ring stays away wherever the island does, and in full screen`() {
        val on = settings.copy(batteryRing = true)
        val idle = IslandState().on { copy(battery = IslandState.Battery(60, charging = false)) }
        assertFalse(showsBatteryRing(idle.on { copy(fullscreen = true) }, on))
        assertFalse(showsBatteryRing(idle.on { copy(screenOn = false) }, on))
        assertFalse(showsBatteryRing(idle.on { copy(placing = true) }, on))
        assertFalse(showsBatteryRing(idle, on.copy(enabled = false)))
        assertFalse(showsBatteryRing(idle.on { copy(foregroundPkg = "game") }, on.copy(hiddenInApps = setOf("game"))))
        assertFalse(showsBatteryRing(idle.on { copy(landscape = true) }, on.copy(hideInLandscape = true)))
        assertTrue(showsBatteryRing(idle.on { copy(locked = true) }, on))
        assertFalse(showsBatteryRing(idle.on { copy(locked = true) }, on.copy(showOnLockScreen = false)))
    }

    private val task = CloudiveTask(CloudiveTask.Phase.ACTING, "Opening Settings")
    private fun IslandState.hasRoom(s: IslandSettings = settings) = hasRoomFor(task, this, s)

    @Test
    fun `Cloudive leads over everything but calls`() {
        assertEquals(Presentation.Compact(task, timer), stateOf(task, timer, download).shown())
        assertEquals(ringing, (stateOf(task, ringing).shown() as Presentation.Expanded).item)
        val call = ringing.copy(incomingCall = false)
        assertEquals(Presentation.Compact(call, task), stateOf(task, call, timer).shown())
    }

    @Test
    fun `there is room for Cloudive before it has anything to show`() {
        assertTrue(IslandState().hasRoom())
        assertTrue(IslandState().hasRoom(untouchable))
        assertTrue(stateOf(timer, download, ringing).hasRoom())
    }

    @Test
    fun `something passing through or open does not take the room away`() {
        assertTrue(stateOf(task).withFlash(message).hasRoom())
        assertTrue(stateOf(task).copy(open = IslandState.Open.PANEL).hasRoom())
        assertTrue(stateOf(task, download).copy(open = IslandState.Open.ITEM, selected = "download").hasRoom())
    }

    @Test
    fun `there is no room for Cloudive where the island does not go`() {
        val state = stateOf(task)
        assertFalse(state.on { copy(locked = true) }.hasRoom())
        assertFalse(state.on { copy(landscape = true) }.hasRoom(settings.copy(hideInLandscape = true)))
        assertFalse(state.on { copy(fullscreen = true) }.hasRoom(settings.copy(hideInFullscreen = true)))
        assertFalse(state.on { copy(foregroundPkg = "game") }.hasRoom(settings.copy(hiddenInApps = setOf("game"))))
        assertFalse(state.hasRoom(settings.copy(cloudive = false)))
        assertFalse(state.hasRoom(settings.copy(mutedApps = setOf(CloudiveTask.PKG))))
        assertFalse(state.hasRoom(settings.copy(enabled = false)))
        assertFalse(state.dismissing(task.key).hasRoom())
    }

    @Test
    fun `Cloudive gets another chance with its next task, and shows over its own settings`() {
        assertTrue(stateOf(task).dismissing(task.key).withoutLive(task.key).hasRoom())
        assertTrue(stateOf(task).on { copy(foregroundPkg = CloudiveTask.PKG) }.hasRoom())
    }

    @Test
    fun `being the third thing on the island is not being in view`() {
        val state = stateOf(task, timer, navigation).copy(selected = "nav")
        assertEquals(Presentation.Compact(navigation, task), state.shown())
        assertTrue(state.hasRoom())
        val call = ringing.copy(incomingCall = false)
        assertFalse(stateOf(task, timer, call).copy(selected = "timer").hasRoom())
    }
}
