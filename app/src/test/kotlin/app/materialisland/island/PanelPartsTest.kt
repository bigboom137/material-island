package app.materialisland.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
