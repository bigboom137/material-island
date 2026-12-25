package app.materialisland.island

import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTest {
    private val settings = IslandSettings(announceTracks = true)
    private val none = object : MediaControls {
        override fun playPause() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun open() = Unit
    }
    private val song = Media(
        key = "song", pkg = "player", appName = "Player", title = "Title", artist = "Artist", art = null, appIcon = null,
        accent = null, playing = true, positionMs = 10_000, positionAt = 0, speed = 1f, durationMs = 200_000,
        canSkipPrevious = true, canSkipNext = true, canSeek = true, controls = none,
    )
    private val call = Notice("call", "phone", NoticeKind.CALL, "Phone", null, "Ada", "")
    private val message = call.copy(key = "message", kind = NoticeKind.MESSAGE)
    private val charging = SystemEvent(SystemEvent.Kind.CHARGING, "Charging")
    private val playing = IslandState().withLive(song)

    private fun announced(state: IslandState = playing, before: Track? = null, media: Media = song, s: IslandSettings = settings) =
        announces(media, before, state, s)

    // Saying what plays

    @Test
    fun `a song that starts or follows another is announced`() {
        assertTrue(announced())
        assertTrue(announced(before = Track("Another", "Artist")))
        assertTrue(announced(before = Track("Title", "Somebody else")))
        assertFalse("off by default", announced(s = IslandSettings()))
    }

    @Test
    fun `repeats are not, however they come in`() {
        assertFalse(announced(before = song.track))
        assertFalse("the artist came later", announced(before = Track("Title", "")))
        assertFalse("and went again", announced(before = Track("Title", "Artist"), media = song.copy(artist = "")))
    }

    @Test
    fun `a paused song is not announced`() {
        val paused = song.copy(playing = false)
        assertFalse(announced(IslandState().withLive(paused), media = paused))
    }

    @Test
    fun `nothing the user looks at is interrupted`() {
        assertFalse(announced(playing.copy(open = IslandState.Open.ITEM)))
        assertFalse(announced(playing.copy(open = IslandState.Open.PANEL)))
        assertFalse(announced(playing.withFlash(message)))
        assertFalse(announced(playing.withFlash(charging)))
        assertTrue("the song before it", announced(playing.withFlash(song.copy(title = "Before"))))
    }

    @Test
    fun `calls and a working Cloudive come first`() {
        assertFalse(announced(playing.withLive(call)))
        assertFalse("even when they are not shown", announced(playing.withLive(call), s = settings.copy(calls = false)))
        assertFalse(announced(playing.withLive(CloudiveTask(CloudiveTask.Phase.ACTING))))
        assertTrue(announced(playing.withLive(CloudiveTask(CloudiveTask.Phase.DONE))))
    }

    @Test
    fun `songs that are not on the island are not announced`() {
        val inFront = playing.copy(device = IslandState.Device(foregroundPkg = "player"))
        assertFalse(announced(inFront))
        assertTrue(announced(inFront, s = settings.copy(hideForOpenApp = false)))
        assertFalse(announced(playing.dismissing("song")))
        assertFalse(announced(s = settings.copy(media = false)))
        assertFalse(announced(s = settings.copy(mutedApps = setOf("player"))))
        assertFalse(announced(s = settings.copy(enabled = false)))
        assertFalse(announced(playing.copy(device = IslandState.Device(screenOn = false))))
        val fullscreen = playing.copy(device = IslandState.Device(fullscreen = true))
        assertFalse(announced(fullscreen, s = settings.copy(hideInFullscreen = true)))
    }

    @Test
    fun `an announced song shows its title over the rest, as it is now`() {
        val download = call.copy(key = "download", kind = NoticeKind.TIMER)
        val state = playing.withLive(download).withFlash(song)
        assertEquals(Presentation.Compact(song, null, titled = true), present(state, settings))
        val updated = song.copy(artist = "Now known")
        assertEquals(Presentation.Compact(updated, null, titled = true), present(state.withLive(updated), settings))
        assertEquals(Presentation.Compact(download, song), present(state.withoutFlash(), settings))
    }

    @Test
    fun `an announced song that ends, or is hidden, leaves nothing behind`() {
        val state = playing.withFlash(song)
        assertNull(state.withoutLive("song").flash)
        assertEquals(Presentation.Idle, present(state.withoutLive("song"), settings))
        assertEquals(Presentation.Idle, present(state.withLive(song.copy(playing = false)), settings.copy(hidePaused = true)))
    }

    @Test
    fun `a message takes over from an announced song`() {
        assertEquals(Presentation.Compact(message, null), present(playing.withFlash(song).withFlash(message), settings))
    }

    // Position

    @Test
    fun `position moves with the speed and stays inside the song`() {
        assertEquals(14_000, song.positionNow(4_000))
        assertEquals(16_000, song.copy(speed = 1.5f).positionNow(4_000))
        assertEquals("buffering", 10_000, song.copy(speed = 0f).positionNow(4_000))
        assertEquals(10_000, song.copy(playing = false).positionNow(4_000))
        assertEquals(200_000, song.positionNow(1_000_000))
        assertEquals("live", 1_010_000, song.copy(durationMs = 0).positionNow(1_000_000))
    }

    @Test
    fun `a clock behind the report does not move it back`() {
        assertEquals(10_000, song.copy(positionAt = 600_000).positionNow(500))
    }

    @Test
    fun `a jump holds until the player gets there`() {
        val seek = Seek(fromMs = 10_000, toMs = 100_000, at = 0)
        assertTrue("still where it was", seek.isPending(song, 200))
        assertTrue(seek.isPending(song, 1_500))
        assertFalse("there", seek.isPending(song.copy(positionMs = 100_200, positionAt = 300), 400))
        assertFalse("not quite there, but moved", seek.isPending(song.copy(positionMs = 92_000, positionAt = 300), 400))
        assertFalse("never answered", seek.isPending(song, 3_500))
    }

    @Test
    fun `a jump waits longer while the player loads`() {
        val loading = song.copy(speed = 0f)
        assertTrue(Seek(10_000, 100_000, 0).isPending(loading, 5_000))
        assertFalse(Seek(10_000, 100_000, 0).isPending(loading, 11_000))
        assertFalse(Seek(100_000, 10_000, 0).isPending(loading, 200))
    }

    @Test
    fun `a jump back counts as done anywhere before the start of it`() {
        val seek = Seek(fromMs = 100_000, toMs = 10_000, at = 0)
        assertTrue(seek.isPending(song.copy(positionMs = 100_000), 500))
        assertFalse(seek.isPending(song.copy(positionMs = 14_000, positionAt = 400), 500))
    }

    // Buttons

    private val skips = PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SKIP_TO_NEXT
    private val jumps = PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD
    private val hour = 3_600_000L

    @Test
    fun `jumping stands in for skipping only when there is nothing to skip to`() {
        assertEquals(MediaSteps(back = true, forward = true), mediaSteps(skips or jumps, 200_000))
        assertEquals(MediaSteps(back = true, forward = true, jump = true), mediaSteps(jumps, 200_000))
        assertEquals(MediaSteps(back = false, forward = true, jump = true), mediaSteps(PlaybackState.ACTION_FAST_FORWARD, 0))
        // The last song of a list.
        assertEquals(MediaSteps(back = true, forward = false), mediaSteps(PlaybackState.ACTION_SKIP_TO_PREVIOUS or jumps, 200_000))
        assertEquals(MediaSteps(back = false, forward = false), mediaSteps(0, 0))
    }

    @Test
    fun `long ones get both`() {
        assertEquals(MediaSteps(back = true, forward = true, jumpsToo = true), mediaSteps(skips or jumps, hour))
        assertEquals(MediaSteps(back = true, forward = true), mediaSteps(skips or PlaybackState.ACTION_REWIND, hour))
    }

    @Test
    fun `buttons without a picture go by their name`() {
        fun kind(id: String, label: String = "Etwas") = MediaExtra(id, label).kind()
        assertEquals(ExtraKind.LIKE, kind("com.app.ACTION_TOGGLE_LIKE"))
        assertEquals(ExtraKind.LIKE, kind("thumbsUp"))
        assertEquals(ExtraKind.DISLIKE, kind("thumbs_down"))
        assertEquals(ExtraKind.LIKED, kind("toggleLike", "Remove from favorites"))
        assertEquals(ExtraKind.SHUFFLE, kind("toggleShuffle"))
        assertEquals(ExtraKind.REPEAT, kind("REPEAT_ALL"))
        assertEquals(ExtraKind.BACK, kind("x", "Back 10 seconds"))
        assertEquals(ExtraKind.FORWARD, kind(MediaExtra.FAST_FORWARD))
        assertEquals(ExtraKind.BACK, kind(MediaExtra.REWIND))
        assertNull("not every word with 'like' in it", kind("unlikely", "Lyrics"))
    }
}
