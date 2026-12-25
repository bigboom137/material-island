package app.materialisland.overlay

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import app.materialisland.island.CameraSpot
import app.materialisland.island.IslandSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandGeometryTest {
    private val screen = IntSize(1080, 2400)
    private val reported = Cutout(IntRect(500, 30, 580, 110), isReal = true, screen)
    private val spot = CameraSpot(centerX = 0.1f, centerY = 0.08f, width = 0.06f, height = 0.06f, aspect = 1080f / 2400)

    private fun geometry(cutout: Cutout, settings: IslandSettings = IslandSettings()) =
        IslandGeometry.of(cutout.screen.width, cutout, settings, 2.625f)

    @Test
    fun `camera set by hand replaces the reported one`() {
        val g = geometry(reported.corrected(spot))
        assertEquals(108, g.holeCenter)
        assertEquals(65, g.holeWidth)
        assertEquals(Anchor.START, g.anchor)
        // Centred on the camera from top to bottom, give or take rounding.
        assertEquals(0.08f * 1080, g.top + g.height / 2f, 1.5f)
    }

    @Test
    fun `camera set by hand is ignored when rotated or unfolded`() {
        assertEquals(reported.copy(screen = IntSize(2400, 1080)), reported.copy(screen = IntSize(2400, 1080)).corrected(spot))
        assertEquals(reported.copy(screen = IntSize(2000, 2200)), reported.copy(screen = IntSize(2000, 2200)).corrected(spot))
    }

    @Test
    fun `camera follows a change of resolution`() {
        val smaller = reported.copy(screen = IntSize(720, 1600)).corrected(spot)
        assertEquals(72f, (smaller.rect.left + smaller.rect.right) / 2f, 1f)
    }

    @Test
    fun `setup starts from the reported camera`() {
        assertEquals(reported.rect, reported.corrected(reported.toSpot(lensIfNone = 60)).rect)
        // A cutout that reaches the screen edge has its lens at the lower end.
        val notch = Cutout(IntRect(500, 0, 580, 110), isReal = true, screen)
        assertEquals(IntRect(500, 30, 580, 110), notch.corrected(notch.toSpot(lensIfNone = 60)).rect)
    }

    @Test
    fun `island always covers the camera`() {
        val g = geometry(reported, IslandSettings(extraHeight = -8))
        assertTrue(g.height > reported.lens)
        assertTrue(g.idleWidth > g.holeWidth)
    }

    @Test
    fun `battery ring is concentric with the camera, wherever that is`() {
        fun check(cutout: Cutout) {
            val g = geometry(cutout)
            val ring = g.ring(gap = 4f, stroke = 6f)!!
            val camera = g.camera!!
            assertEquals((camera.left + camera.right) / 2f, ring.center.x, 0.01f)
            assertEquals((camera.top + camera.bottom) / 2f, ring.center.y, 0.01f)
            // Clear of the lens, and in the middle of the island that grows over it.
            assertEquals(camera.top - 7f, ring.top, 0.01f)
            assertEquals(g.holeCenter.toFloat(), ring.center.x, 1f)
            assertEquals(g.top + g.height / 2f, ring.center.y, 1f)
        }
        check(reported)
        check(Cutout(IntRect(40, 30, 120, 110), isReal = true, screen))
        check(Cutout(IntRect(960, 30, 1040, 110), isReal = true, screen))
        check(reported.corrected(spot))
        // Reported as reaching the edge, though the lens does not.
        check(Cutout(IntRect(500, 0, 580, 110), isReal = true, screen))
        // Two lenses in one.
        check(Cutout(IntRect(860, 30, 1000, 110), isReal = true, screen))
    }

    @Test
    fun `battery ring needs a camera with room around it`() {
        assertNull(geometry(Cutout(IntRect(540, 40, 540, 40), isReal = false, screen)).ring(4f, 6f))
        assertNull(geometry(Cutout(IntRect(300, 0, 780, 90), isReal = true, screen)).ring(4f, 6f))
        // Tighter close to the edge, and still in the middle.
        val close = geometry(Cutout(IntRect(500, 8, 580, 88), isReal = true, screen)).ring(4f, 6f)!!
        assertEquals(3f, close.top, 0.01f)
        assertEquals(48f, close.center.y, 0.01f)
        // Where it was set by hand it is there even when the phone reports nothing.
        assertEquals(108f, geometry(Cutout(IntRect(540, 40, 540, 40), isReal = false, screen).corrected(spot)).ring(4f, 6f)!!.center.x, 1f)
    }

    @Test
    fun `camera survives being saved`() {
        assertEquals(spot, CameraSpot.decode(spot.encode()))
        assertNull(CameraSpot.decode(null))
        assertNull(CameraSpot.decode("1,2,3"))
        assertNull(CameraSpot.decode("1,2,NaN,4,5"))
    }
}
