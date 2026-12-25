package app.materialisland.sources

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrightnessTest {
    @Test
    fun `every setting survives the way to the slider and back`() {
        (1..255).forEach { assertEquals(it, sliderToBrightness(brightnessToSlider(it))) }
    }

    @Test
    fun `the ends are the ends`() {
        assertEquals(0f, brightnessToSlider(1), 0f)
        assertEquals(1f, brightnessToSlider(255), 0.001f)
        assertEquals(1, sliderToBrightness(0f))
        assertEquals(255, sliderToBrightness(1f))
        // Out of range on some phones, or missing.
        assertEquals(0f, brightnessToSlider(0), 0f)
        assertEquals(1f, brightnessToSlider(4095), 0.001f)
    }

    @Test
    fun `half way is a twelfth of the light, as on Android's own slider`() {
        assertEquals(1 + 254 / 12, sliderToBrightness(0.5f))
    }

    @Test
    fun `more is always brighter`() {
        val places = (1..255).map(::brightnessToSlider)
        assertTrue(places.zipWithNext().all { (a, b) -> a < b })
    }
}
