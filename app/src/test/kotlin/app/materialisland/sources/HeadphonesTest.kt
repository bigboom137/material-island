package app.materialisland.sources

import org.junit.Assert.assertEquals
import org.junit.Test

class HeadphonesTest {
    @Test
    fun `low battery is announced once on the way down`() {
        val levels = listOf(null, 40, 30, 20, 20, 10, 60, 15)
        val announced = levels.zipWithNext().map { (before, now) -> runsLow(before, now!!) }
        assertEquals(listOf(false, false, true, false, false, false, true), announced)
    }

    @Test
    fun `connecting already low is left to the connection message`() {
        assertEquals(false, runsLow(null, 10))
    }
}
