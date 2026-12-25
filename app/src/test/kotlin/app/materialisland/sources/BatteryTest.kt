package app.materialisland.sources

import android.os.BatteryManager
import app.materialisland.island.IslandState.Battery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryTest {
    private fun battery(level: Int, scale: Int = 100, plugged: Boolean = false, status: Int = BatteryManager.BATTERY_STATUS_DISCHARGING) =
        batteryOf(level, scale, plugged, status)

    @Test
    fun `level is a share of the phone's own scale`() {
        assertEquals(Battery(42, charging = false), battery(42))
        assertEquals(Battery(50, charging = false), battery(100, scale = 200))
        assertNull(battery(-1))
        assertNull(battery(50, scale = 0))
    }

    @Test
    fun `charging means on a charger that does something`() {
        assertTrue(battery(50, plugged = true, status = BatteryManager.BATTERY_STATUS_CHARGING)!!.charging)
        assertTrue(battery(100, plugged = true, status = BatteryManager.BATTERY_STATUS_FULL)!!.charging)
        assertTrue(battery(80, plugged = true, status = BatteryManager.BATTERY_STATUS_NOT_CHARGING)!!.charging)
        assertFalse(battery(50, plugged = true, status = BatteryManager.BATTERY_STATUS_DISCHARGING)!!.charging)
        assertFalse(battery(100, status = BatteryManager.BATTERY_STATUS_FULL)!!.charging)
    }

    @Test
    fun `low from fifteen percent down`() {
        assertTrue(battery(15)!!.low)
        assertFalse(battery(16)!!.low)
    }
}
