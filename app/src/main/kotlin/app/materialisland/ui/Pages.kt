package app.materialisland.ui

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.materialisland.island.IslandSettings
import app.materialisland.island.IslandStyle
import app.materialisland.overlay.AppTheme
import app.materialisland.overlay.Waveform
import app.materialisland.overlay.islandColors
import app.materialisland.service.CloudiveLink
import app.materialisland.sources.appLabel

@Composable
fun PageFrame(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val color = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    FilledTonalIconButton(onBack, Modifier.padding(horizontal = 8.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = color, scrolledContainerColor = color),
                scrollBehavior = scroll,
            )
        },
        containerColor = color,
    ) { padding ->
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .wrapContentWidth()
                .widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) { content() }
    }
}

@Composable
fun ShowsPage(s: IslandSettings, access: Access, update: Update, onBack: () -> Unit) = PageFrame("What it shows", onBack) {
    val context = LocalContext.current
    Section("Activities") {
        SwitchRow("Music and video", s.media, icon = Icons.Rounded.MusicNote) { update { copy(media = it) } }
        if (s.media) {
            SwitchRow("Hide when paused", s.hidePaused, "An open card stays until you close it") { update { copy(hidePaused = it) } }
            if (!s.hidePaused) {
                SliderRow("Paused music stays for", s.pausedMinutes, 1..15, "min") { update { copy(pausedMinutes = it) } }
            }
            SwitchRow("Show the title of a new song", s.announceTracks, "For a moment, beside the camera") {
                update { copy(announceTracks = it) }
            }
        }
        SwitchRow("Calls", s.calls, icon = Icons.Rounded.Call) { update { copy(calls = it) } }
        if (s.calls && remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) }) {
            LinkRow(
                "Hang up without the phone app",
                if (access.calls) "On" else "If hanging up only opens the phone app, tap to allow Phone",
                onClick = rememberCallRequest(),
            )
        }
        SwitchRow("Live activities", s.liveUpdates, "Timers, navigation, downloads", Icons.Rounded.Timer) {
            update { copy(liveUpdates = it) }
        }
        if (remember { CloudiveLink.isInstalled(context) }) {
            SwitchRow("Cloudive", s.cloudive, "What it is doing, and a button for it in the quick panel", Icons.Rounded.Cloud) {
                update { copy(cloudive = it) }
            }
        }
    }
    Section("Messages") {
        SwitchRow("Messages", s.messages, "Appear for a moment when they arrive", Icons.AutoMirrored.Rounded.Chat) {
            update { copy(messages = it) }
        }
        if (s.messages) {
            SwitchRow("Only urgent messages", s.urgentOnly, "The ones Android itself would pop up") {
                update { copy(urgentOnly = it) }
            }
            SwitchRow("Show the text right away", s.messagePreview, "Otherwise only the icon, until you tap it") {
                update { copy(messagePreview = it) }
            }
            SwitchRow("Swiping clears them for good", s.swipeClearsMessages, "From the notification shade too, not only the island") {
                update { copy(swipeClearsMessages = it) }
            }
            SliderRow("Messages stay for", s.popupSeconds, 2..15, "s") { update { copy(popupSeconds = it) } }
        }
    }
    Section("Phone") {
        SwitchRow("Charging and battery", s.battery, icon = Icons.Rounded.BatteryChargingFull) { update { copy(battery = it) } }
        if (s.battery) {
            ChoiceRow("Say when it has charged to", listOf(0, 80, 90, 100), s.chargedAt, { if (it == 0) "Never" else "$it%" }) {
                update { copy(chargedAt = it) }
            }
        }
        SwitchRow("Sound", s.sound, "Silent mode, Do Not Disturb, headphones", Icons.AutoMirrored.Rounded.VolumeUp) {
            update { copy(sound = it) }
        }
        if (s.sound) {
            LinkRow(
                "Headphone battery",
                if (access.headphones) "On, when your headphones report it" else "Tap to allow Nearby devices",
                Icons.Rounded.Headphones,
                rememberHeadphoneRequest(),
            )
        }
        SwitchRow("Flashlight", s.torch, icon = Icons.Rounded.FlashlightOn) { update { copy(torch = it) } }
        SwitchRow("Unlocking", s.unlock, icon = Icons.Rounded.LockOpen) { update { copy(unlock = it) } }
        if (s.battery || s.sound) {
            SliderRow("Charging and sound stay for", s.statusSeconds, 1..10, "s") { update { copy(statusSeconds = it) } }
        }
    }
    Section("Access") {
        LinkRow("Notification access", if (access.notifications) "On" else "Off", onClick = context::openNotificationAccess)
    }
}

@Composable
fun AppsPage(s: IslandSettings, update: Update, onBack: () -> Unit) = PageFrame("Apps", onBack) {
    val context = LocalContext.current
    // Apps that are gone are kept for when they come back, but there is no name for them.
    fun names(apps: Set<String>) = apps.map(context::appLabel).filterNot { it in apps }.sortedBy { it.lowercase() }.joinToString()
    var picking by rememberSaveable { mutableStateOf<AppList?>(null) }
    Section("Turn the island off") {
        val hidden = remember(s.hiddenInApps) { names(s.hiddenInApps) }
        val muted = remember(s.mutedApps) { names(s.mutedApps) }
        LinkRow("While these apps are open", hidden.ifEmpty { "None yet. Incoming calls still appear" }) { picking = AppList.HIDDEN_IN }
        LinkRow("For anything from these apps", muted.ifEmpty { "None yet. Covers their music, calls and notifications" }) {
            picking = AppList.MUTED
        }
    }
    when (picking) {
        AppList.HIDDEN_IN -> AppPicker(
            "Hide the island while these are open",
            s.hiddenInApps,
            onToggle = { pkg -> update { copy(hiddenInApps = hiddenInApps.toggled(pkg)) } },
            onClose = { picking = null },
        )
        AppList.MUTED -> AppPicker(
            "Keep these apps off the island",
            s.mutedApps,
            onToggle = { pkg -> update { copy(mutedApps = mutedApps.toggled(pkg)) } },
            onClose = { picking = null },
        )
        null -> Unit
    }
}

private enum class AppList { HIDDEN_IN, MUTED }

private fun Set<String>.toggled(pkg: String) = if (pkg in this) this - pkg else this + pkg

@Composable
fun LookPage(s: IslandSettings, update: Update, onBack: () -> Unit) = PageFrame("Look", onBack) {
    PhonePreview(s)
    Section("Colour") {
        RowSurface {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IslandStyle.entries.forEach { style ->
                    Swatch(style, style == s.style, Modifier.weight(1f)) { update { copy(style = style) } }
                }
            }
        }
    }
    Section("Motion") {
        SwitchRow("Bouncy motion", s.lively) { update { copy(lively = it) } }
    }
    Section("While nothing is showing") {
        SwitchRow("Battery ring around the camera", s.batteryRing, "Green while charging, red when low") {
            update { copy(batteryRing = it) }
        }
    }
    Section("Open cards") {
        SwitchRow("Colour glow", s.glow, "From the album art, the app or the kind of activity") { update { copy(glow = it) } }
    }
}

@Composable
private fun Swatch(style: IslandStyle, selected: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier
        .clip(RoundedCornerShape(20.dp))
        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        .border(
            2.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            RoundedCornerShape(20.dp),
        )
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    AppTheme(dark = true) {
        val colors = islandColors(style, MaterialTheme.colorScheme)
        Row(
            Modifier.fillMaxWidth().widthIn(max = 96.dp).height(32.dp).clip(CircleShape).background(colors.surface).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(colors.accent))
            Waveform(false, colors.accent, Modifier.size(18.dp, 14.dp))
        }
    }
    Text(style.label, style = MaterialTheme.typography.labelLarge)
}

@Composable
fun HidingPage(s: IslandSettings, update: Update, onBack: () -> Unit) = PageFrame("When to hide", onBack) {
    Section("Hide") {
        SwitchRow("What the open app already shows", s.hideForOpenApp, "Such as its own music. Incoming calls still appear") { update { copy(hideForOpenApp = it) } }
        SwitchRow("In full screen", s.hideInFullscreen, "Incoming calls still appear") { update { copy(hideInFullscreen = it) } }
        SwitchRow("In landscape", s.hideInLandscape, "Incoming calls still appear") { update { copy(hideInLandscape = it) } }
    }
    Section("Lock screen") {
        SwitchRow("Show on the lock screen", s.showOnLockScreen) { update { copy(showOnLockScreen = it) } }
        if (s.showOnLockScreen) {
            SwitchRow(
                "Show notification content",
                s.lockScreenContent,
                "Anyone holding your phone can read it. When off, Android's lock screen settings decide. Calls always show the caller",
            ) { update { copy(lockScreenContent = it) } }
        }
    }
    TileOffer()
}
