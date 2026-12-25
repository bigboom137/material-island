package app.materialisland.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.materialisland.island.Demo
import app.materialisland.island.IslandSettings
import app.materialisland.overlay.Cutout
import app.materialisland.overlay.IslandPreview

@Composable
fun HomeScreen(s: IslandSettings, access: Access, update: Update, open: (Page) -> Unit) = Column(
    Modifier
        .fillMaxSize()
        // Above the scrolling, so that nothing passes under the clock and the island.
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
        .verticalScroll(rememberScrollState())
        .safeDrawingPadding()
        .padding(horizontal = 16.dp, vertical = 24.dp)
        .wrapContentWidth()
        .widthIn(max = 640.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp),
) {
    Text(
        "Material Island",
        Modifier.padding(start = 8.dp, top = 16.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
    )
    Surface(shape = RoundedCornerShape(36.dp), color = MaterialTheme.colorScheme.surfaceBright) {
        Column {
            PhonePreview(s, Modifier.padding(8.dp))
            Row(
                Modifier
                    .toggleable(s.enabled, role = Role.Switch) { update { copy(enabled = it) } }
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Texts(
                    "Show the island",
                    when {
                        !access.accessibility -> "Needs the accessibility service"
                        s.enabled -> "Appears when something is going on"
                        else -> "Off"
                    },
                    Modifier.weight(1f),
                )
                Switch(s.enabled, onCheckedChange = null)
            }
        }
    }
    if (!access.accessibility || !access.notifications) AccessCards(access, onlyMissing = true)
    if (access.accessibility && s.enabled) TryIt(s)

    Column(Modifier.clip(GroupShape), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        NavRow(Icons.Rounded.CenterFocusStrong, "Camera and size", "Line the island up with your camera") { open(Page.FIT) }
        NavRow(Icons.Rounded.Notifications, "What it shows", "Music, calls, messages, phone status") { open(Page.SHOWS) }
        NavRow(Icons.Rounded.Swipe, "Gestures", "Choose what taps and swipes do") { open(Page.GESTURES) }
        NavRow(Icons.Rounded.Dashboard, "Quick panel", "Buttons, sliders and apps") { open(Page.PANEL) }
        NavRow(Icons.Rounded.Palette, "Look", "Colour and motion") { open(Page.LOOK) }
        NavRow(Icons.Rounded.VisibilityOff, "When to hide", "Full screen, landscape, lock screen") { open(Page.HIDING) }
        NavRow(Icons.Rounded.Apps, "Apps", "Turn the island off for some apps") { open(Page.APPS) }
    }
    Column(Modifier.clip(GroupShape)) {
        val version = LocalContext.current.let { remember { it.versionName() } }
        LinkRow("Backup and about", "Version $version. Save, load or reset your settings") { open(Page.ABOUT) }
    }
}

@Composable
private fun TryIt(s: IslandSettings) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionTitle("Try it")
    Row(
        Modifier.clip(RoundedCornerShape(24.dp)).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        (Demo.entries - s.switchedOff()).forEach { demo -> FilledTonalButton(demo::play) { Text(demo.label) } }
    }
}

/** Trying what is switched off would do nothing. */
private fun IslandSettings.switchedOff() = buildSet {
    if (!media) add(Demo.MUSIC)
    if (!calls) add(Demo.CALL)
    if (!liveUpdates) addAll(listOf(Demo.TIMER, Demo.DOWNLOAD))
    if (!messages) add(Demo.MESSAGE)
    if (!battery) add(Demo.CHARGING)
    if (!sound) add(Demo.HEADPHONES)
}

/** The top of a phone with the island at work, in the user's own size and colour. */
@Composable
fun PhonePreview(s: IslandSettings, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer))),
    ) {
        val width = constraints.maxWidth
        val lens = with(androidx.compose.ui.platform.LocalDensity.current) { 22.dp.roundToPx() }
        val center = Offset(width / 2f, constraints.maxHeight / 2f)
        val left = width / 2 - lens / 2
        val top = constraints.maxHeight / 2 - lens / 2
        val cutout = Cutout(IntRect(left, top, left + lens, top + lens), isReal = true, IntSize(width, constraints.maxHeight))
        IslandPreview(cutout, s, Modifier.fillMaxSize(), ring = s.batteryRing)
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color.Black, lens / 2f, center)
            drawCircle(Color(0xFF1B2233), lens / 3.4f, center)
            drawCircle(Color(0xFF6F86B5), lens / 14f, center - Offset(lens / 9f, lens / 9f))
        }
    }
}
