package app.materialisland.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelPartsTest {
    @Test
    fun `buttons keep their order when saved`() {
        val buttons = listOf(PanelButton.POWER, PanelButton.LIGHT, PanelButton.DND)
        assertEquals(buttons, decodeNames<PanelButton>(encodeNames(buttons)))
    }

    @Test
    fun `an emptied list stays empty, and one never saved is the default`() {
        assertEquals(emptyList<PanelButton>(), decodeNames<PanelButton>(encodeNames(emptyList<PanelButton>())))
        assertNull(decodeNames<PanelButton>(null))
    }

    @Test
    fun `unknown and repeated names are skipped`() {
        assertEquals(listOf(PanelButton.LOCK), decodeNames<PanelButton>("LOCK,GONE_IN_THIS_VERSION,LOCK"))
    }

    @Test
    fun `moving stops at the ends`() {
        val list = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), list.moved("b", -1))
        assertEquals(listOf("a", "c", "b"), list.moved("b", 1))
        assertEquals(list, list.moved("a", -1))
        assertEquals(list, list.moved("c", 1))
        assertEquals(list, list.moved("x", 1))
    }

    @Test
    fun `the first buttons go beside the sliders, from the top`() {
        val buttons = listOf(PanelButton.POWER, PanelButton.LIGHT, PanelButton.DND)
        assertEquals(
            mapOf(PanelSlider.MEDIA to PanelButton.POWER, PanelSlider.BRIGHTNESS to PanelButton.LIGHT),
            besideSliders(setOf(PanelSlider.BRIGHTNESS, PanelSlider.MEDIA), buttons),
        )
        assertEquals(mapOf(PanelSlider.MEDIA to PanelButton.DND), besideSliders(PanelSlider.entries, listOf(PanelButton.DND)))
        assertEquals(emptyMap<PanelSlider, PanelButton>(), besideSliders(emptySet(), buttons))
    }

    @Test
    fun `buttons fill as few rows as they can, evenly`() {
        assertEquals(listOf(1, 1, 2, 3, 4, 3, 3, 4, 4, 3, 4, 4, 4, 4, 4, 4), (0..15).map(::panelColumns))
    }

    private fun media(key: String, playing: Boolean, pkg: String = "player") = Media(
        key = key, pkg = pkg, appName = "Player", title = "Song", artist = "Band", art = null, appIcon = null, accent = null,
        playing = playing, positionMs = 0, positionAt = 0, speed = 1f, durationMs = 0,
        canSkipPrevious = true, canSkipNext = true, canSeek = false,
        controls = object : MediaControls {
            override fun playPause() = Unit
            override fun next() = Unit
            override fun previous() = Unit
            override fun seekTo(positionMs: Long) = Unit
            override fun open() = Unit
        },
    )

    private fun player(vararg live: LiveItem, settings: IslandSettings = IslandSettings(), held: String? = null) =
        panelMedia(IslandState(live = live.toList(), open = IslandState.Open.PANEL), settings, held)?.key

    @Test
    fun `the player prefers what plays, and then what is newest`() {
        assertEquals("a", player(media("a", playing = true), media("b", playing = false)))
        assertEquals("b", player(media("a", playing = false), media("b", playing = false)))
        assertNull(player(Torch(1, 1)))
    }

    @Test
    fun `the player stays with what it is on, unless only something else plays`() {
        assertEquals("a", player(media("a", playing = true), media("b", playing = true), held = "a"))
        assertEquals("a", player(media("a", playing = false), media("b", playing = false), held = "a"))
        assertEquals("b", player(media("a", playing = false), media("b", playing = true), held = "a"))
    }

    @Test
    fun `hidden when paused, but not under the finger that paused it`() {
        val hides = IslandSettings(hidePaused = true)
        assertNull(player(media("a", playing = false), settings = hides))
        assertEquals("a", player(media("a", playing = false), settings = hides, held = "a"))
        assertNull(player(media("b", playing = false), settings = hides, held = "a"))
    }

    @Test
    fun `the player leaves out what the settings do`() {
        val song = media("a", playing = true)
        assertNull(player(song, settings = IslandSettings(panelPlayer = false)))
        assertNull(player(song, settings = IslandSettings(media = false)))
        assertNull(player(song, settings = IslandSettings(mutedApps = setOf("player"))))
        val open = IslandState(live = listOf(song), device = IslandState.Device(foregroundPkg = "player"))
        assertNull(panelMedia(open, IslandSettings()))
        assertNull(panelMedia(IslandState(live = listOf(song), dismissed = setOf("a")), IslandSettings()))
    }

    @Test
    fun `new buttons are in nobody's panel until they are picked`() {
        val new = setOf(PanelButton.AWAKE, PanelButton.TIMER)
        assertTrue(IslandSettings().panelButtons.none { it in new })
        // As saved by 1.7, letter for letter.
        val before = "LIGHT,SCREENSHOT,LOCK,SETTINGS,SOUND,DND,ROTATE,ADAPTIVE,INTERNET,BLUETOOTH,CAMERA,SHADE,TOGGLES,RECENTS,POWER"
        assertEquals(before, encodeNames(PanelButton.entries - new))
        assertEquals(PanelButton.entries - new, decodeNames<PanelButton>(before))
    }
}
