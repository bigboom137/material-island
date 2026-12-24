package app.materialisland.overlay

import android.content.Context
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import android.text.format.DateFormat
import android.view.accessibility.AccessibilityManager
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialisland.island.CloudiveTask
import app.materialisland.island.Island
import app.materialisland.island.IslandSettings
import app.materialisland.island.IslandState
import app.materialisland.island.PanelButton
import app.materialisland.island.PanelSlider
import app.materialisland.island.PanelTop
import app.materialisland.island.SettingsStore
import app.materialisland.island.Torch
import app.materialisland.island.besideSliders
import app.materialisland.island.panelColumns
import app.materialisland.service.CloudiveLink
import app.materialisland.sources.HEADPHONES_LOW
import app.materialisland.sources.PanelActions
import app.materialisland.sources.allowed
import app.materialisland.sources.appIcon
import app.materialisland.sources.appLabel
import app.materialisland.sources.openApp
import app.materialisland.sources.refreshHeadphones
import java.util.Date
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val APPS_PER_ROW = 5
private val APP_SIZE = 52.dp

/** About how tall the panel gets with these settings, for the window that has to hold it. */
fun panelHeightDp(s: IslandSettings, fontScale: Float): Int {
    val text = 22 * fontScale
    fun rows(count: Int, perRow: Int) = ceil(count / perRow.toFloat())
    // The brightness slider may lack its permission, and then there is no place beside it.
    val beside = if (s.panelButtonsBeside) (s.panelSliders - PanelSlider.BRIGHTNESS).size else 0
    val below = (s.panelButtons.size - beside).coerceAtLeast(0)
    val buttons = rows(below, panelColumns(below)) * (66 + if (s.panelButtonNames) text else 0f)
    val apps = rows(s.shortcuts.size, APPS_PER_ROW) * (66 + if (s.shortcutNames) text else 0f)
    // The rest is the island's own place on the screen, the camera row, the padding and the shadow.
    return (180 + s.panelSliders.size * 66 + buttons + apps + if (s.panelAsksCloudive) 66 else 0).roundToInt()
}

/** Volume, brightness, buttons and the user's own apps. Which ones is up to the settings. */
@Composable
fun PanelContent() {
    val context = LocalContext.current
    val state by Island.state.collectAsStateWithLifecycle()
    val settings by SettingsStore.get(context).settings.collectAsStateWithLifecycle()
    val actions = remember { PanelActions(context) }
    val width = openWidth()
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
            lead = { Caption(remember(settings.panelTop, tick) { context.topText(settings.panelTop) }) },
            trail = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (settings.panelHeadphones) state.device.headphones?.let { HeadphoneLevel(it) }
                    if (settings.panelBattery) PhoneLevel(remember(tick) { context.batteryPercent() })
                }
            },
        )
        val scroll = rememberScrollState()
        Column(
            Modifier
                .heightIn(max = (LocalConfiguration.current.screenHeightDp - 130).coerceAtLeast(160).dp)
                // Only where it doesn't fit, or it would take the swipe that closes the panel.
                .verticalScroll(scroll, enabled = scroll.maxValue > 0)
                .padding(OpenPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val canDim = remember { Settings.System.canWrite(context) }
            val sliders = settings.panelSliders.filter { it != PanelSlider.BRIGHTNESS || canDim }.sorted()
            val buttons = remember(settings.panelButtons) { settings.panelButtons.filter { actions.missing(it) == null } }
            val beside = if (settings.panelButtonsBeside) besideSliders(sliders, buttons) else emptyMap()
            val tile = @Composable { button: PanelButton, named: Boolean, modifier: Modifier ->
                val on = if (button == PanelButton.LIGHT) state.live.any { it is Torch } else remember(tick) { actions.isOn(button) }
                Tile(button.icon(on), button.shortName(on), named, on, modifier) {
                    actions.press(button, on)
                    // So that its effect shows at once.
                    tick++
                }
            }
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
            Buttons(buttons.drop(beside.size)) { tile(it, settings.panelButtonNames, Modifier.weight(1f)) }
            val cloudive by CloudiveLink.connected.collectAsStateWithLifecycle()
            if (cloudive && settings.panelAsksCloudive) AskCloudive()
            Apps(settings)
        }
    }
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
}

@Composable
private fun Tile(icon: ImageVector, label: String, named: Boolean, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalIslandColors.current
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MorphButton(
            onClick,
            label,
            Modifier.fillMaxWidth(),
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
        value = it
        allowed { audio.setStreamVolume(stream, steps(it), 0) }
    })
}

@Composable
private fun BrightnessSlider(context: Context, tick: Int) {
    val resolver = context.contentResolver
    // Eyes respond to brightness roughly by its square root, so the slider does too.
    fun read() = kotlin.math.sqrt(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
    fun level(value: Float) = (value * value * 255).roundToInt().coerceIn(1, 255)
    var value by remember { mutableFloatStateOf(read()) }
    LaunchedEffect(tick) { read().let { if (level(it) != level(value)) value = it } }
    FatSlider(value, icon = Icons.Rounded.BrightnessMedium, label = PanelSlider.BRIGHTNESS.label, onChange = {
        value = it
        Settings.System.putInt(
            resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
        )
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, level(it))
    })
}
