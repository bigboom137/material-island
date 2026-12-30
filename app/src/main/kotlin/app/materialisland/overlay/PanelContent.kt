package app.materialisland.overlay

import android.content.Context
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import android.text.format.DateFormat
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialisland.island.CloudiveTask
import app.materialisland.island.Island
import app.materialisland.island.IslandSettings
import app.materialisland.island.IslandState
import app.materialisland.island.Media
import app.materialisland.island.PanelButton
import app.materialisland.island.PanelSlider
import app.materialisland.island.PanelTop
import app.materialisland.island.SettingsStore
import app.materialisland.island.TIMER_MINUTES
import app.materialisland.island.Torch
import app.materialisland.island.besideSliders
import app.materialisland.island.panelColumns
import app.materialisland.island.panelMedia
import app.materialisland.service.CloudiveLink
import app.materialisland.sources.HEADPHONES_LOW
import app.materialisland.sources.PanelActions
import app.materialisland.sources.allowed
import app.materialisland.sources.appIcon
import app.materialisland.sources.appLabel
import app.materialisland.sources.brightnessToSlider
import app.materialisland.sources.openApp
import app.materialisland.sources.refreshHeadphones
import app.materialisland.sources.sliderToBrightness
import java.util.Date
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val APPS_PER_ROW = 5
private val APP_SIZE = 52.dp

/** Narrower than this, two columns would leave too little for either. */
private const val TWO_COLUMNS_DP = 600

/** About how tall the panel gets with these settings in one column, for the window that has to hold it. */
fun panelHeightDp(s: IslandSettings, fontScale: Float): Int {
    val text = 22 * fontScale
    fun rows(count: Int, perRow: Int) = ceil(count / perRow.toFloat())
    // The brightness slider may lack its permission, and then there is no place beside it.
    val beside = if (s.panelButtonsBeside) (s.panelSliders - PanelSlider.BRIGHTNESS).size else 0
    val below = (s.panelButtons.size - beside).coerceAtLeast(0)
    val buttons = rows(below, panelColumns(below)) * (66 + if (s.panelButtonNames) text else 0f)
    val apps = rows(s.shortcuts.size, APPS_PER_ROW) * (66 + if (s.shortcutNames) text else 0f)
    // Two lines of text, which outgrow the picture beside them when large.
    val player = if (s.panelPlayer && s.media) maxOf(56f, 16 + 36 * fontScale) + 10 else 0f
    val cloudive = if (s.panelAsksCloudive) 66 else 0
    // The rest is the island's own place on the screen, the camera row, the padding and the shadow.
    return (180 + player + s.panelSliders.size * 66 + buttons + apps + cloudive).roundToInt()
}

/** What is playing, volume, brightness, buttons and the user's own apps. Which ones is up to the settings. */
@Composable
fun PanelContent() {
    val context = LocalContext.current
    val state by Island.state.collectAsStateWithLifecycle()
    val settings by SettingsStore.get(context).settings.collectAsStateWithLifecycle()
    val actions = remember { PanelActions(context) }
    LaunchedEffect(Unit) { context.refreshHeadphones() }

    // Volume keys, other apps and the clock change what is shown here. Nothing reports all of it.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            tick++
        }
    }

    var touches by remember { mutableIntStateOf(0) }
    val closeSeconds = settings.panelCloseSeconds
    LaunchedEffect(touches, closeSeconds) {
        if (closeSeconds == 0) return@LaunchedEffect
        // Longer for people who told Android that they need more time.
        val wait = context.getSystemService(AccessibilityManager::class.java)
            .getRecommendedTimeoutMillis(closeSeconds * 1000, AccessibilityManager.FLAG_CONTENT_CONTROLS)
        delay(wait.toLong())
        Island.collapse()
    }

    val choosingTimer by PanelActions.choosingTimer.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { onDispose { PanelActions.choosingTimer.value = false } }

    val held = remember { arrayOfNulls<String>(1) }
    val media = panelMedia(state, settings, held[0])
    SideEffect { held[0] = media?.key }
    val cloudive by CloudiveLink.connected.collectAsStateWithLifecycle()
    val asksCloudive = cloudive && settings.panelAsksCloudive
    val canDim = remember { Settings.System.canWrite(context) }
    val sliders = settings.panelSliders.filter { it != PanelSlider.BRIGHTNESS || canDim }.sorted()
    val buttons = remember(settings.panelButtons) { settings.panelButtons.filter { actions.missing(it) == null } }
    val beside = if (settings.panelButtonsBeside) besideSliders(sliders, buttons) else emptyMap()

    // On its side a phone is too low for all of it, but has room for half of it next to the other half.
    val screen = LocalConfiguration.current
    val hasTwoHalves = (media != null || sliders.isNotEmpty()) &&
        (buttons.size > beside.size || asksCloudive || settings.shortcuts.isNotEmpty())
    val twoColumns = hasTwoHalves && screen.screenWidthDp >= TWO_COLUMNS_DP &&
        panelHeightDp(settings, screen.fontScale) > screen.screenHeightDp
    val width = openWidth(if (twoColumns) 720.dp else 420.dp)

    val tile = @Composable { button: PanelButton, named: Boolean, modifier: Modifier ->
        val on = if (button == PanelButton.LIGHT) state.live.any { it is Torch } else remember(tick) { actions.isOn(button) }
        val silent = button == PanelButton.SOUND && remember(tick) { actions.isSilent }
        val icon = if (silent) Icons.Rounded.NotificationsOff else button.icon(on)
        val name = if (silent) "Silent" else button.shortName(on)
        // The name alone doesn't say whether it is on, and the colour can't be heard.
        val spoken = if (button.isToggle) Modifier.semantics { stateDescription = if (on) "On" else "Off" } else Modifier
        Tile(icon, name, named, on, modifier, spoken) {
            actions.press(button, on)
            // So that its effect shows at once.
            tick++
        }
    }
    val levels = @Composable {
        if (media != null) Player(media)
        sliders.forEach { slider ->
            key(slider) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        when (slider) {
                            PanelSlider.MEDIA -> VolumeSlider(slider, AudioManager.STREAM_MUSIC, Icons.AutoMirrored.Rounded.VolumeUp, tick)
                            PanelSlider.RING -> VolumeSlider(slider, AudioManager.STREAM_RING, Icons.Rounded.RingVolume, tick)
                            PanelSlider.ALARM -> VolumeSlider(slider, AudioManager.STREAM_ALARM, Icons.Rounded.Alarm, tick)
                            PanelSlider.BRIGHTNESS -> BrightnessSlider(context, tick)
                        }
                    }
                    // No name, which would push the rows apart.
                    beside[slider]?.let { key(it) { tile(it, false, Modifier.width(72.dp)) } }
                }
            }
        }
    }
    val rest = @Composable {
        Buttons(buttons.drop(beside.size)) { tile(it, settings.panelButtonNames, Modifier.weight(1f)) }
        if (asksCloudive) AskCloudive()
        Apps(settings)
    }

    Column(
        Modifier.width(width).pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    touches++
                }
            }
        },
    ) {
        CameraRow(
            width,
            lead = {
                Caption(if (choosingTimer) "Timer" else remember(settings.panelTop, tick) { context.topText(settings.panelTop) })
            },
            trail = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Also for whoever turned it on with a gesture, and has no button that shows it.
                    if (remember(tick) { actions.isOn(PanelButton.AWAKE) }) {
                        Icon(PanelButton.AWAKE.icon(), "The screen stays on", Modifier.size(16.dp), LocalIslandColors.current.accent)
                    }
                    if (settings.panelHeadphones) state.device.headphones?.let { HeadphoneLevel(it) }
                    if (settings.panelBattery) PhoneLevel(remember(tick) { context.batteryPercent() })
                }
            },
        )
        AnimatedContent(
            choosingTimer,
            // The island around it is what changes size, not this.
            transitionSpec = {
                fadeIn(tween(200, 60)) togetherWith fadeOut(tween(100)) using SizeTransform(clip = false) { _, _ -> snap() }
            },
            label = "page",
        ) { timers ->
            Body {
                when {
                    timers -> TimerLengths(if (twoColumns) TIMER_MINUTES.size else 3, actions::startTimer)
                    twoColumns -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { levels() }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { rest() }
                    }
                    else -> {
                        levels()
                        rest()
                    }
                }
            }
        }
    }
}

/** What is below the camera row, which scrolls where the screen is too low for it. */
@Composable
private fun Body(content: @Composable () -> Unit) {
    val g = LocalGeometry.current
    val surface = LocalIslandColors.current.surface
    val above = with(LocalDensity.current) { (g.top + g.height).toDp() }
    // The camera row may hang lower than the camera, and some of what is below the panel stays in reach.
    val room = LocalConfiguration.current.screenHeightDp.dp - above - 44.dp
    val scroll = rememberScrollState()
    Column(
        Modifier
            .heightIn(max = room.coerceAtLeast(160.dp))
            .drawWithContent {
                drawContent()
                val fade = 24.dp.toPx()
                val clear = surface.copy(alpha = 0f)
                if (scroll.canScrollBackward) drawRect(Brush.verticalGradient(listOf(surface, clear), endY = fade))
                if (scroll.canScrollForward) {
                    drawRect(Brush.verticalGradient(listOf(clear, surface), startY = size.height - fade, endY = size.height))
                }
            }
            // Only where it doesn't fit, or it would take the swipe that closes the panel.
            .verticalScroll(scroll, enabled = scroll.maxValue > 0)
            .padding(OpenPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

/** The media card in one row. Its text opens the whole card. */
@Composable
private fun Player(media: Media) {
    val colors = LocalIslandColors.current
    val accent = media.accentOr(colors.accent)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.raised),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .clickable(onClickLabel = "Show more", role = Role.Button) { Island.expand(media.key) }
                .heightIn(min = 56.dp)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val art = media.art ?: media.appIcon
            if (art != null) {
                Picture(art, 40.dp, RoundedCornerShape(12.dp))
            } else {
                Icon(Icons.Rounded.MusicNote, null, Modifier.padding(8.dp).size(24.dp), accent)
            }
            Column {
                Line(media.title, MaterialTheme.typography.titleSmall, colors.content)
                if (media.artist.isNotBlank()) Line(media.artist, MaterialTheme.typography.bodySmall, colors.muted)
            }
        }
        // Next is to the right in every language's media controls.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.padding(end = 4.dp)) {
                val button = @Composable { icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit ->
                    MorphButton(onClick, label, Modifier.width(48.dp), Color.Transparent, enabled = enabled) { Icon(icon, null) }
                }
                button(if (media.jumps) Icons.Rounded.FastRewind else Icons.Rounded.SkipPrevious, media.previousLabel, media.canSkipPrevious, media.controls::previous)
                button(
                    if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (media.playing) "Pause" else "Play",
                    true,
                    media.controls::playPause,
                )
                button(if (media.jumps) Icons.Rounded.FastForward else Icons.Rounded.SkipNext, media.nextLabel, media.canSkipNext, media.controls::next)
            }
        }
    }
}

@Composable
private fun Line(text: String, style: TextStyle, color: Color) =
    Text(text, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** What the Timer button leads to. [start] takes minutes, or null to set the length in the clock app. */
@Composable
private fun TimerLengths(columns: Int, start: (Int?) -> Unit) {
    val button = @Composable { text: String, label: String, modifier: Modifier, onClick: () -> Unit ->
        MorphButton(onClick, label, modifier) { Line(text, MaterialTheme.typography.labelLarge, LocalContentColor.current) }
    }
    TIMER_MINUTES.chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { minutes ->
                button("$minutes min", if (minutes == 1) "1 minute" else "$minutes minutes", Modifier.weight(1f)) { start(minutes) }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MorphButton({ PanelActions.choosingTimer.value = false }, "Back", Modifier.width(72.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null)
        }
        button("Other length", "Other length, in the clock app", Modifier.weight(1f)) { start(null) }
    }
}

/**
 * The panel for screen readers, which can't reach the buttons themselves. What they are called stays the same
 * while the panel is open, so each toggle says how it was left.
 */
fun Context.spokenPanel(settings: IslandSettings): List<Pair<String, () -> Unit>> = buildList {
    val actions = PanelActions(this@spokenPanel)
    fun media() = panelMedia(Island.state.value, settings.copy(hidePaused = false))
    media()?.let {
        add("Play or pause" to { media()?.controls?.playPause() })
        add("Show what is playing" to { media()?.let { Island.expand(it.key) } })
    }
    settings.panelButtons.filter { actions.missing(it) == null }.forEach { button ->
        add(
            button.label to {
                val on = if (button == PanelButton.LIGHT) Island.state.value.live.any { it is Torch } else actions.isOn(button)
                actions.press(button, on)
                if (button.isToggle) announce("${button.label}, ${if (on) "off" else "on"}")
                if (button == PanelButton.SOUND) announce(button.shortName(!on))
            },
        )
    }
}

private fun Context.announce(text: String) {
    val manager = getSystemService(AccessibilityManager::class.java)
    if (!manager.isEnabled) return
    @Suppress("DEPRECATION") // What replaces it needs a view that shows the text.
    val event = AccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT)
    event.packageName = packageName
    event.text.add(text)
    manager.sendAccessibilityEvent(event)
}

private fun Context.topText(top: PanelTop): String = when (top) {
    PanelTop.TITLE -> "Quick panel"
    PanelTop.TIME -> DateFormat.getTimeFormat(this).format(Date())
    PanelTop.DATE -> DateFormat.format(
        DateFormat.getBestDateTimePattern(resources.configuration.locales[0], "EEEdMMM"), Date(),
    ).toString()
}

private fun Context.batteryPercent() = getSystemService(BatteryManager::class.java)
    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

@Composable
private fun HeadphoneLevel(headphones: IslandState.Headphones) =
    Level(Icons.Rounded.Headphones, headphones.name, headphones.battery, low = headphones.battery <= HEADPHONES_LOW)

@Composable
private fun PhoneLevel(percent: Int) = Level(Icons.Rounded.BatteryFull, "Phone battery", percent, low = percent <= 15)

@Composable
private fun Level(icon: ImageVector, name: String, percent: Int, low: Boolean) = Row(
    Modifier.clearAndSetSemantics { contentDescription = "$name, $percent%" },
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val color = if (low) Red else LocalIslandColors.current.muted
    Icon(icon, null, Modifier.size(16.dp), color)
    Caption("$percent%", color)
}

@Composable
private fun Buttons(buttons: List<PanelButton>, tile: @Composable RowScope.(PanelButton) -> Unit) {
    val columns = panelColumns(buttons.size)
    buttons.chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { key(it) { tile(it) } }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun AskCloudive() {
    val context = LocalContext.current
    val icon = remember { context.appIcon(CloudiveTask.PKG, 96) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MorphButton({ Island.collapse(); CloudiveLink.ask() }, "Ask Cloudive", Modifier.weight(1f)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) Picture(icon, 32.dp, CircleShape)
                Text("Ask Cloudive", style = MaterialTheme.typography.titleSmall)
            }
        }
        MorphButton({ Island.collapse(); CloudiveLink.listen() }, "Talk to Cloudive", Modifier.width(72.dp)) {
            Icon(Icons.Rounded.Mic, null)
        }
    }
}

private fun PanelButton.shortName(on: Boolean) = if (this == PanelButton.SOUND && !on) "Vibrate" else short

fun PanelButton.icon(on: Boolean = true): ImageVector = when (this) {
    PanelButton.LIGHT -> Icons.Rounded.FlashlightOn
    PanelButton.SCREENSHOT -> Icons.Rounded.Screenshot
    PanelButton.LOCK -> Icons.Rounded.Lock
    PanelButton.SETTINGS -> Icons.Rounded.Tune
    PanelButton.SOUND -> if (on) Icons.Rounded.NotificationsActive else Icons.Rounded.Vibration
    PanelButton.DND -> Icons.Rounded.DoNotDisturbOn
    PanelButton.ROTATE -> Icons.Rounded.ScreenRotation
    PanelButton.ADAPTIVE -> Icons.Rounded.BrightnessAuto
    PanelButton.INTERNET -> Icons.Rounded.Wifi
    PanelButton.BLUETOOTH -> Icons.Rounded.Bluetooth
    PanelButton.CAMERA -> Icons.Rounded.PhotoCamera
    PanelButton.SHADE -> Icons.Rounded.Notifications
    PanelButton.TOGGLES -> Icons.Rounded.ToggleOn
    PanelButton.RECENTS -> Icons.Rounded.ViewCarousel
    PanelButton.POWER -> Icons.Rounded.PowerSettingsNew
    PanelButton.AWAKE -> Icons.Rounded.Coffee
    PanelButton.TIMER -> Icons.Rounded.Timer
}

@Composable
private fun Tile(
    icon: ImageVector,
    label: String,
    named: Boolean,
    on: Boolean,
    modifier: Modifier,
    spoken: Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalIslandColors.current
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MorphButton(
            onClick,
            label,
            spoken.fillMaxWidth(),
            container = if (on) colors.accent else colors.raised,
            contentColor = if (on) colors.onAccent else colors.content,
            restCorner = if (on) 16.dp else 28.dp,
        ) { Icon(icon, null) }
        if (named) Caption(label)
    }
}

@Composable
private fun Apps(settings: IslandSettings) {
    val rows = settings.shortcuts.chunked(APPS_PER_ROW)
    rows.forEach { row ->
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            row.forEach { key(it) { AppShortcut(it, settings.shortcutNames) } }
            // A second row lines up with the first.
            if (rows.size > 1) repeat(APPS_PER_ROW - row.size) { Spacer(Modifier.width(APP_SIZE)) }
        }
    }
}

@Composable
private fun AppShortcut(pkg: String, named: Boolean) {
    val context = LocalContext.current
    val icon = remember(pkg) { context.appIcon(pkg, 144) } ?: return
    val name = remember(pkg) { context.appLabel(pkg) }
    Column(
        Modifier.width(APP_SIZE),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .size(APP_SIZE)
                .clip(CircleShape)
                .clickable(role = Role.Button) {
                    Island.collapse()
                    context.openApp(pkg)
                }
                .semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) { Picture(icon, 48.dp, CircleShape) }
        if (named) Caption(name)
    }
}

@Composable
private fun VolumeSlider(slider: PanelSlider, stream: Int, icon: ImageVector, tick: Int) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val max = remember { audio.getStreamMaxVolume(stream) }
    val min = remember { audio.getStreamMinVolume(stream) }
    fun steps(value: Float) = (value * max).roundToInt().coerceIn(min, max)
    var value by remember { mutableFloatStateOf(audio.getStreamVolume(stream).toFloat() / max) }
    LaunchedEffect(tick) {
        val now = audio.getStreamVolume(stream)
        if (now != steps(value)) value = now.toFloat() / max
    }
    FatSlider(value, icon = icon, label = slider.label, onChange = {
        val step = steps(it)
        // A finger moves many times within one step.
        val moved = step != steps(value)
        value = it
        if (moved) allowed { audio.setStreamVolume(stream, step, 0) }
    })
}

@Composable
private fun BrightnessSlider(context: Context, tick: Int) {
    val resolver = context.contentResolver
    fun read() = brightnessToSlider(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128))
    var value by remember { mutableFloatStateOf(read()) }
    LaunchedEffect(tick) { read().let { if (sliderToBrightness(it) != sliderToBrightness(value)) value = it } }
    FatSlider(value, icon = Icons.Rounded.BrightnessMedium, label = PanelSlider.BRIGHTNESS.label, onChange = {
        val level = sliderToBrightness(it)
        value = it
        val manual = Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        if (Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, manual) != manual) {
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, manual)
        }
        // Against the phone's own value, which may be darker than the slider goes.
        if (Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, -1) != level) {
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, level)
        }
    })
}
