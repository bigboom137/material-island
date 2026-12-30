package app.materialisland.sources

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrightnessTest {
    @Test
    fun `every setting survives the way to the slider and back`() {
        (MIN_BRIGHTNESS..255).forEach { assertEquals(it, sliderToBrightness(brightnessToSlider(it))) }
    }

    @Test
    fun `the ends are the ends`() {
        assertEquals(0f, brightnessToSlider(MIN_BRIGHTNESS), 0f)
        assertEquals(1f, brightnessToSlider(255), 0.001f)
        assertEquals(MIN_BRIGHTNESS, sliderToBrightness(0f))
        assertEquals(255, sliderToBrightness(1f))
        // Set darker elsewhere, or out of range on some phones.
        assertEquals(0f, brightnessToSlider(1), 0f)
        assertEquals(0f, brightnessToSlider(0), 0f)
        assertEquals(1f, brightnessToSlider(4095), 0.001f)
    }

    @Test
    fun `half way is a twelfth of the light`() {
        assertEquals(MIN_BRIGHTNESS + (255 - MIN_BRIGHTNESS) / 12, sliderToBrightness(0.5f))
    }

    @Test
    fun `more is always brighter`() {
        val places = (MIN_BRIGHTNESS..255).map(::brightnessToSlider)
        assertTrue(places.zipWithNext().all { (a, b) -> a < b })
    }
}
