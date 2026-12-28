package app.materialisland.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedSettingsTest {
    private val defaults = IslandSettings()

    /** Nothing in here is as it is at first. */
    private val changed = IslandSettings(
        enabled = false,
        setupDone = true,
        camera = CameraSpot(0.5f, 0.06f, 0.07f, 0.07f, 0.45f),
        extraWidth = 12,
        extraHeight = -3,
        style = IslandStyle.VIVID,
        lively = false,
        glow = false,
        islandGestures = ISLAND_GESTURES + (Gesture.TAP to GestureAction.PLAY_PAUSE),
        cameraGestures = CAMERA_GESTURES + (Gesture.DOUBLE_TAP to GestureAction.LIGHT),
        haptics = false,
        popupSeconds = 9,
        statusSeconds = 7,
        pausedMinutes = 11,
        hidePaused = true,
        urgentOnly = false,
        swipeClearsMessages = true,
        announceTracks = true,
        chargedAt = 80,
        batteryRing = true,
        hideInLandscape = true,
        hideInFullscreen = true,
        hideForOpenApp = false,
        showOnLockScreen = false,
        lockScreenContent = true,
        media = false,
        messages = false,
        messagePreview = true,
        calls = false,
        liveUpdates = false,
        battery = false,
        sound = false,
        torch = false,
        cloudive = false,
        unlock = true,
        mutedApps = setOf("b.muted", "a.muted"),
        hiddenInApps = setOf("a.game"),
        shortcuts = listOf("z.first", "a.second"),
        shortcutNames = true,
        panelButtons = listOf(PanelButton.POWER, PanelButton.LIGHT),
        panelButtonNames = false,
        panelButtonsBeside = false,
        panelSliders = setOf(PanelSlider.ALARM),
        panelTop = PanelTop.DATE,
        panelBattery = true,
        panelHeadphones = false,
        panelCloudive = false,
        panelPlayer = false,
        panelCloseSeconds = 30,
    )

    @Test
    fun `the test covers every setting`() {
        IslandSettings::class.java.declaredFields.filterNot { it.isSynthetic || java.lang.reflect.Modifier.isStatic(it.modifiers) }.forEach {
            it.isAccessible = true
            assertNotEquals("Change ${it.name} in this test, and check that it is in SAVED", it.get(defaults), it.get(changed))
        }
    }

    @Test
    fun `everything saved comes back`() {
        assertEquals(changed, settingsFrom(changed.toSaved("Pixel"), "Pixel"))
        assertEquals(defaults, settingsFrom(defaults.toSaved("Pixel"), "Pixel"))
        assertEquals(defaults, settingsFrom(emptyMap(), "Pixel"))
    }

    @Test
    fun `another phone lines up its own camera`() {
        assertEquals(changed.copy(setupDone = false, camera = null), settingsFrom(changed.toSaved("Pixel"), "Galaxy"))
    }

    @Test
    fun `saved values keep the types they always had`() {
        val saved = changed.toSaved("Pixel")
        assertEquals(false, saved["enabled"])
        assertEquals(12, saved["extraWidth"])
        assertEquals("VIVID", saved["style"])
        assertEquals("z.first,a.second", saved["shortcuts"])
        assertEquals(setOf("a.game"), saved["hiddenInApps"])
        assertEquals("POWER,LIGHT", saved["panelButtons"])
        assertEquals("Pixel", saved["setupOn"])
        assertTrue("camera" in defaults.toSaved("Pixel"))
        assertNull(defaults.toSaved("Pixel")["camera"])
    }

    @Test
    fun `gestures from up to 1_3 still count`() {
        val old = settingsFrom(mapOf("tapAction" to "OPEN_APP", "holdAction" to "NOTHING", "panelFromCamera" to false), "Pixel")
        assertEquals(GestureAction.OPEN_APP, old.islandGestures[Gesture.TAP])
        assertEquals(GestureAction.NOTHING, old.islandGestures[Gesture.HOLD])
        assertEquals(GestureAction.CLEAR, old.islandGestures[Gesture.SWIPE_UP])
        assertFalse(old.cameraTakesTouches)
        val since = settingsFrom(mapOf("tapAction" to "OPEN_APP", "islandGestures" to "HOLD:LOCK"), "Pixel")
        assertEquals(GestureAction.EXPAND, since.islandGestures[Gesture.TAP])
        assertEquals(GestureAction.LOCK, since.islandGestures[Gesture.HOLD])
    }

    @Test
    fun `hiding saved up to 1_5 does not count`() {
        val old = settingsFrom(mapOf("hideInLandscape" to true, "hideInFullscreen" to true), "Pixel")
        assertFalse(old.hideInLandscape || old.hideInFullscreen)
    }

    @Test
    fun `odd types and values leave a setting as it was at first`() {
        val odd = listOf(true, 7, 7L, 1.5f, "", "?", ",,", "NaN,NaN,NaN,NaN,NaN", setOf("x"), emptySet<String>())
        val names = changed.toSaved("Pixel").keys + listOf("tapAction", "holdAction", "panelFromCamera")
        for (value in odd) settingsFrom(names.associateWith { value } + ("setupOn" to "Pixel"), "Pixel")
        assertEquals(
            defaults,
            settingsFrom(mapOf("enabled" to "maybe", "popupSeconds" to "soon", "style" to 3, "camera" to "0.5,0.1,-1,0,0", "setupOn" to "Pixel"), "Pixel"),
        )
        assertEquals(15, settingsFrom(mapOf("popupSeconds" to 999_999_999), "Pixel").popupSeconds)
    }

    @Test
    fun `a file brings everything back`() {
        val now = IslandSettings(setupDone = true)
        val loaded = settingsFromFile(changed.toFile("Pixel"), "Pixel", now)!!
        assertEquals(changed, loaded.settings)
        assertTrue(loaded.samePhone)
        assertEquals(now, settingsFromFile(now.toFile("Pixel"), "Pixel", changed)!!.settings)
    }

    @Test
    fun `empty lists stay empty in a file`() {
        val empty = IslandSettings(panelButtons = emptyList(), panelSliders = emptySet())
        assertEquals(empty, settingsFromFile(empty.toFile("Pixel"), "Pixel", defaults)!!.settings)
    }

    @Test
    fun `a file from another phone leaves the camera and setup alone`() {
        val here = CameraSpot(0.1f, 0.05f, 0.08f, 0.08f, 0.46f)
        val loaded = settingsFromFile(changed.toFile("Pixel"), "Galaxy", IslandSettings(camera = here, setupDone = false))!!
        assertFalse(loaded.samePhone)
        assertEquals(changed.copy(camera = here, setupDone = false), loaded.settings)
    }

    @Test
    fun `a file can be edited by hand, and be from another version`() {
        val text = "\uFEFF\r\n# Material Island settings\r\n\r\n# mine\r\nfromTheFuture = 3\r\n glow=false \r\nno value\r\nstyle = PLAID\r\npopupSeconds = 8\r\n"
        assertEquals(IslandSettings(glow = false, popupSeconds = 8), settingsFromFile(text, "Pixel", defaults)!!.settings)
    }

    @Test
    fun `other files are refused`() {
        val others = listOf("", "\n\n", "enabled = false", "{\"enabled\": false}", "# Material Island settings", "# Material Island settings\nfoo = bar", "\u0000PNG\uFFFD=\uFFFD")
        for (text in others) assertNull(text, settingsFromFile(text, "Pixel", defaults))
    }
}
