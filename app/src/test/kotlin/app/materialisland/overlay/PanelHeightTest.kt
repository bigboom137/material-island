package app.materialisland.overlay

import app.materialisland.island.IslandSettings
import app.materialisland.island.PanelButton
import app.materialisland.island.PanelSlider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelHeightTest {
    private val bare = IslandSettings(
        panelPlayer = false, panelCloudive = false, panelSliders = emptySet(), panelButtons = emptyList(),
    )

    private fun added(s: IslandSettings, fontScale: Float = 1f) = panelHeightDp(s, fontScale) - panelHeightDp(bare, fontScale)

    @Test
    fun `there is room for the player`() {
        assertEquals(66, added(bare.copy(panelPlayer = true)))
        assertEquals(0, added(bare.copy(panelPlayer = true, media = false)))
    }

    @Test
    fun `large text makes the player taller`() {
        // Two lines of 20 and 16 sp, with 8 dp above and below and 10 to the next row.
        assertTrue(added(bare.copy(panelPlayer = true), fontScale = 2f) >= 2 * (20 + 16) + 16 + 10)
    }

    @Test
    fun `buttons beside the sliders take no height`() {
        val sliders = bare.copy(panelSliders = setOf(PanelSlider.MEDIA, PanelSlider.RING))
        val buttons = sliders.copy(panelButtons = listOf(PanelButton.LIGHT, PanelButton.TIMER))
        assertEquals(added(sliders), added(buttons))
        assertEquals(added(sliders) + 88, added(buttons.copy(panelButtonsBeside = false)))
    }

    @Test
    fun `everything at once is the sum of its rows`() {
        val all = bare.copy(
            panelPlayer = true, panelCloudive = true, panelSliders = PanelSlider.entries.toSet(),
            // Three go beside the sliders, as brightness may not be there. Fourteen are left for four rows.
            panelButtons = PanelButton.entries.toList(), shortcuts = List(10) { "app$it" }, shortcutNames = true,
        )
        assertEquals(66 + 66 + 4 * 66 + 4 * 88 + 2 * 88, added(all))
    }
}
