package app.materialisland.overlay

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    /** As Images.accentColor makes them, all around the colour wheel. */
    private val accents = (0 until 360 step 15).flatMap { hue ->
        listOf(0.25f, 0.55f).map { Color.hsv(hue.toFloat(), it, 0.95f) }
    }

    /** Raised parts of a black island, and of vivid ones in a dark and in a light colour. */
    private val surfaces = listOf(Color(0xFF242426), Color(0xFF66559A), Color(0xFF2F6A6A), Color(0xFFE0B8E8))

    @Test
    fun `accents stand out on every surface`() {
        for (surface in surfaces) for (accent in accents) {
            val shown = accent.readableOn(surface)
            assertTrue("$accent on $surface", contrast(shown, surface) >= 3f)
        }
    }

    @Test
    fun `a colour that is fine stays as it is`() {
        val peach = Color(0xFFFFB08A)
        assertEquals(peach, peach.readableOn(Color(0xFF242426)))
    }

    @Test
    fun `symbols on an accent can be seen`() {
        for (accent in accents) assertTrue("$accent", contrast(accent.ink(), accent) >= 3f)
    }
}
