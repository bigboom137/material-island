package app.materialisland.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialisland.island.Island
import app.materialisland.island.SettingsStore
import app.materialisland.island.Torch
import app.materialisland.sources.TorchControl
import app.materialisland.sources.appIcon
import app.materialisland.sources.appLabel
import app.materialisland.sources.openApp
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Volume, brightness, a few system shortcuts and the user's own apps. */
@Composable
fun PanelContent() {
    val context = LocalContext.current
    val state by Island.state.collectAsStateWithLifecycle()
    val settings by SettingsStore.get(context).settings.collectAsStateWithLifecycle()
    val torchOn = state.live.any { it is Torch }
    val torch = remember { TorchControl(context) }
    val width = openWidth()
    val colors = LocalIslandColors.current

    Column(Modifier.width(width)) {
        CameraRow(width, lead = { Caption("Quick panel") }, trail = {})
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VolumeSlider(context)
            if (remember { Settings.System.canWrite(context) }) BrightnessSlider(context)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (torch.available) {
                    MorphButton(
                        { torch.set(!torchOn) },
                        if (torchOn) "Turn flashlight off" else "Turn flashlight on",
                        Modifier.weight(1f),
                        container = if (torchOn) colors.accent else colors.raised,
                        contentColor = if (torchOn) colors.onAccent else colors.content,
                        restCorner = if (torchOn) 16.dp else 26.dp,
                    ) { Icon(Icons.Rounded.FlashlightOn, null) }
                }
                MorphButton(
                    { context.globalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) },
                    "Take screenshot",
                    Modifier.weight(1f),
                ) { Icon(Icons.Rounded.Screenshot, null) }
                MorphButton(
                    { context.globalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) },
                    "Lock screen",
                    Modifier.weight(1f),
                ) { Icon(Icons.Rounded.Lock, null) }
                MorphButton(
                    {
                        Island.collapse()
                        context.openApp(context.packageName)
                    },
                    "Island settings",
                    Modifier.weight(1f),
                ) { Icon(Icons.Rounded.Tune, null) }
            }
            if (settings.shortcuts.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    settings.shortcuts.forEach { key(it) { AppShortcut(it) } }
                }
            }
        }
    }
}

@Composable
private fun AppShortcut(pkg: String) {
    val context = LocalContext.current
    val icon = remember(pkg) { context.appIcon(pkg, 144) } ?: return
    val name = remember(pkg) { context.appLabel(pkg) }
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) {
                Island.collapse()
                context.openApp(pkg)
            }
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { Picture(icon, 48.dp, CircleShape) }
}

@Composable
private fun VolumeSlider(context: Context) {
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val stream = AudioManager.STREAM_MUSIC
    val max = remember { audio.getStreamMaxVolume(stream) }
    var value by remember { mutableFloatStateOf(audio.getStreamVolume(stream).toFloat() / max) }
    FatSlider(value, icon = Icons.AutoMirrored.Rounded.VolumeUp, label = "Media volume", onChange = {
        value = it
        audio.setStreamVolume(stream, (it * max).roundToInt(), 0)
    })
}

@Composable
private fun BrightnessSlider(context: Context) {
    val resolver = context.contentResolver
    // Eyes respond to brightness roughly by its square root, so the slider does too.
    var value by remember {
        mutableFloatStateOf(kotlin.math.sqrt(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f))
    }
    FatSlider(value, icon = Icons.Rounded.BrightnessMedium, label = "Brightness", onChange = {
        value = it
        Settings.System.putInt(
            resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
        )
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, (it * it * 255).roundToInt().coerceIn(1, 255))
    })
}

private fun Context.globalAction(action: Int) {
    val service = this as? AccessibilityService ?: return
    Island.collapse()
    CoroutineScope(Dispatchers.Main).launch {
        // Let the panel close first, so it is not in the screenshot.
        delay(500)
        service.performGlobalAction(action)
    }
}
