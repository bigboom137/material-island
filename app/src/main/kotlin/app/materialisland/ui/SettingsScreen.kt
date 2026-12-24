package app.materialisland.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialisland.island.Demo
import app.materialisland.island.IslandSettings
import app.materialisland.island.IslandStyle
import app.materialisland.island.SettingsStore
import app.materialisland.island.TapAction
import app.materialisland.sources.appLabel

private enum class Picker { SHORTCUTS, MUTED }

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val s by store.settings.collectAsStateWithLifecycle()
    val access = rememberAccess()
    var picker by remember { mutableStateOf<Picker?>(null) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { LargeFlexibleTopAppBar(title = { Text("Material Island") }, scrollBehavior = scroll) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .wrapContentWidth()
                .widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            if (!access.accessibility || !access.notifications) Setup(access)
            if (access.accessibility) {
                TryIt()
                Section("Island") {
                    SwitchRow("Show the island", s.enabled) { store.update { copy(enabled = it) } }
                }
            }
            Shows(s, access, store::update) { picker = Picker.MUTED }
            Look(s, store::update)
            Behaviour(s, store::update)
            QuickPanel(s, access) { picker = Picker.SHORTCUTS }
            Gestures(s)
        }
    }

    when (picker) {
        Picker.SHORTCUTS -> AppPicker(
            "Pick up to ${IslandSettings.MAX_SHORTCUTS} apps",
            s.shortcuts,
            IslandSettings.MAX_SHORTCUTS,
            onToggle = { pkg -> store.update { copy(shortcuts = if (pkg in shortcuts) shortcuts - pkg else shortcuts + pkg) } },
            onClose = { picker = null },
        )
        Picker.MUTED -> AppPicker(
            "Keep these apps off the island",
            s.mutedApps,
            onToggle = { pkg -> store.update { copy(mutedApps = if (pkg in mutedApps) mutedApps - pkg else mutedApps + pkg) } },
            onClose = { picker = null },
        )
        null -> Unit
    }
}

@Composable
private fun Setup(access: Access) {
    val context = LocalContext.current
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Step(
                done = access.accessibility,
                title = "Accessibility service",
                detail = "Lets the island draw over the status bar and other apps. It cannot read your screen.",
                action = "Turn on",
                onClick = context::openAccessibilitySettings,
            )
            Step(
                done = access.notifications,
                title = "Notification access",
                detail = "Brings in music, calls, timers and messages. Nothing leaves your phone: the app has no internet access.",
                action = "Allow",
                onClick = context::openNotificationAccess,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Column {
                    Text(
                        "Switch greyed out? Open App info, tap the menu in the corner, then \"Allow restricted settings\".",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(context::openAppInfo) { Text("App info") }
                }
            }
        }
    }
}

@Composable
private fun Step(done: Boolean, title: String, detail: String, action: String, onClick: () -> Unit) = Row(
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodyMedium)
    }
    if (done) {
        Icon(Icons.Rounded.CheckCircle, "Done", Modifier.size(28.dp), MaterialTheme.colorScheme.primary)
    } else {
        Button(onClick) { Text(action) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TryIt() = Section("Try it") {
    RowSurface {
        FlowRow(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Demo.entries.forEach { demo -> FilledTonalButton(demo::play) { Text(demo.label) } }
        }
    }
}

private typealias Update = (IslandSettings.() -> IslandSettings) -> Unit

@Composable
private fun Shows(s: IslandSettings, access: Access, update: Update, pickMuted: () -> Unit) {
    val context = LocalContext.current
    Section("What it shows") {
        SwitchRow("Music and video", s.media) { update { copy(media = it) } }
        SwitchRow("Calls", s.calls) { update { copy(calls = it) } }
        SwitchRow("Live activities", s.liveUpdates, "Timers, navigation, downloads") { update { copy(liveUpdates = it) } }
        SwitchRow("Messages", s.messages, "Pop up when they arrive") { update { copy(messages = it) } }
        if (s.messages) {
            SwitchRow("Only urgent messages", s.urgentOnly, "The ones Android itself would pop up") {
                update { copy(urgentOnly = it) }
            }
            SliderRow("Messages stay for", s.popupSeconds, 2..15, "s") { update { copy(popupSeconds = it) } }
        }
        SwitchRow("Charging and battery", s.battery) { update { copy(battery = it) } }
        SwitchRow("Sound", s.sound, "Silent mode, Do Not Disturb, headphones") { update { copy(sound = it) } }
        SwitchRow("Flashlight", s.torch) { update { copy(torch = it) } }
        SwitchRow("Unlocking", s.unlock) { update { copy(unlock = it) } }
        val muted = remember(s.mutedApps) { s.mutedApps.map(context::appLabel).sorted() }
        LinkRow("Muted apps", muted.joinToString().ifEmpty { "None" }, pickMuted)
        if (access.notifications) {
            LinkRow("Notification access", "On", context::openNotificationAccess)
        }
    }
}

@Composable
private fun Look(s: IslandSettings, update: Update) = Section("Look") {
    ChoiceRow("Colour", IslandStyle.entries, s.style, { it.label }) { update { copy(style = it) } }
    SwitchRow("Bouncy motion", s.lively) { update { copy(lively = it) } }
    SwitchRow("Keep around the camera when idle", s.showWhenIdle) { update { copy(showWhenIdle = it) } }
    SliderRow("Left or right", s.offsetX, -60..60, "dp") { update { copy(offsetX = it) } }
    SliderRow("Up or down", s.offsetY, -20..40, "dp") { update { copy(offsetY = it) } }
    SliderRow("Extra width", s.extraWidth, 0..80, "dp") { update { copy(extraWidth = it) } }
    SliderRow("Extra height", s.extraHeight, -10..20, "dp") { update { copy(extraHeight = it) } }
}

@Composable
private fun Behaviour(s: IslandSettings, update: Update) = Section("Behaviour") {
    ChoiceRow("Tap to", TapAction.entries, s.tapAction, { it.label }) { update { copy(tapAction = it) } }
    SwitchRow("Vibrate on touch", s.haptics) { update { copy(haptics = it) } }
    SwitchRow("Hide what the open app already shows", s.hideForOpenApp) { update { copy(hideForOpenApp = it) } }
    SwitchRow("Hide in full screen", s.hideInFullscreen, "Incoming calls still appear") { update { copy(hideInFullscreen = it) } }
    SwitchRow("Hide in landscape", s.hideInLandscape, "Incoming calls still appear") { update { copy(hideInLandscape = it) } }
    SwitchRow("Show on the lock screen", s.showOnLockScreen, "Follows your lock screen privacy settings. Calls always show") {
        update { copy(showOnLockScreen = it) }
    }
}

@Composable
private fun QuickPanel(s: IslandSettings, access: Access, pick: () -> Unit) {
    val context = LocalContext.current
    Section("Quick panel") {
        val names = remember(s.shortcuts) { s.shortcuts.map(context::appLabel) }
        LinkRow("Apps", names.joinToString().ifEmpty { "None yet" }, pick)
        LinkRow(
            "Brightness slider",
            if (access.brightness) "On" else "Needs permission to change system settings",
            context::openBrightnessAccess,
        )
    }
}

@Composable
private fun Gestures(s: IslandSettings) = Section("Gestures") {
    val tap = if (s.tapAction == TapAction.EXPAND) "Expand" else "Open the app"
    listOf(
        "Tap" to "$tap. On a message, open its app. When idle, open the quick panel",
        "Hold" to "Open the quick panel",
        "Swipe down" to "Expand",
        "Swipe up" to "Close, or clear what is showing",
        "Swipe sideways" to "Switch between activities",
    ).forEach { (gesture, result) ->
        RowSurface {
            Texts(gesture, result, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
        }
    }
}
