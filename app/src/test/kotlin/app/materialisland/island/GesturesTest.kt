package app.materialisland.island

import app.materialisland.overlay.actionFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturesTest {
    private val timer = Notice(
        key = "timer", pkg = "clock", kind = NoticeKind.TIMER, appName = "Clock", appIcon = null, title = "Tea", text = "",
    )

    @Test
    fun `gestures survive being saved`() {
        val mine = ISLAND_GESTURES + (Gesture.TAP to GestureAction.LIGHT) + (Gesture.SWIPE_LEFT to GestureAction.NEXT)
        assertEquals(mine, decodeGestures(encodeGestures(mine), ISLAND_GESTURES))
    }

    @Test
    fun `nothing saved is not the same as saved`() {
        assertNull(decodeGestures(null, ISLAND_GESTURES))
    }

    @Test
    fun `what this version does not know stays as it was at first`() {
        val saved = "TAP:TELEPORT,WAVE:PANEL,HOLD:NOTHING,,SWIPE_UP:LOCK"
        // There is no swiping up on the camera.
        assertEquals(CAMERA_GESTURES + (Gesture.HOLD to GestureAction.NOTHING), decodeGestures(saved, CAMERA_GESTURES))
    }

    @Test
    fun `every default can be chosen again`() {
        ISLAND_GESTURES.forEach { (gesture, action) -> assertTrue(action in gestureChoices(gesture, onCamera = false)) }
        CAMERA_GESTURES.forEach { (gesture, action) -> assertTrue(action in gestureChoices(gesture, onCamera = true)) }
    }

    @Test
    fun `the bare camera has nothing to expand, and only sideways swipes switch`() {
        assertTrue(gestureChoices(Gesture.TAP, onCamera = true).none { it.needsItem })
        assertFalse(GestureAction.SWITCH in gestureChoices(Gesture.TAP, onCamera = false))
    }

    @Test
    fun `every button of the panel can be put on a gesture`() {
        assertEquals(PanelButton.entries.toSet(), GestureAction.entries.mapNotNull { it.button }.toSet())
    }

    @Test
    fun `the settings decide while closed, and never lock anyone into an open card`() {
        val nothing = IslandSettings(
            islandGestures = ISLAND_GESTURES.mapValues { GestureAction.NOTHING },
            cameraGestures = CAMERA_GESTURES + (Gesture.TAP to GestureAction.LIGHT),
        )
        assertEquals(GestureAction.NOTHING, Presentation.Compact(timer, null).actionFor(Gesture.TAP, nothing))
        assertEquals(GestureAction.LIGHT, Presentation.Idle.actionFor(Gesture.TAP, nothing))
        assertEquals(GestureAction.CLEAR, Presentation.Expanded(timer).actionFor(Gesture.SWIPE_UP, nothing))
        assertEquals(GestureAction.CLEAR, Presentation.Panel.actionFor(Gesture.SWIPE_UP, nothing))
    }
}
