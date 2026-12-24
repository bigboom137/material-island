package app.materialisland.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.materialisland.island.Island
import app.materialisland.island.IslandSettings
import app.materialisland.island.PanelButton
import app.materialisland.island.PanelSlider
import app.materialisland.island.PanelTop
import app.materialisland.island.moved
import app.materialisland.overlay.icon
import app.materialisland.sources.Missing
import app.materialisland.sources.PanelActions
import app.materialisland.sources.appLabel

private enum class Picking { BUTTONS, APPS }

private const val NEEDS_PERMISSION = "Tap to allow it, or it stays hidden"

@Composable
fun PanelPage(s: IslandSettings, access: Access, update: Update, onBack: () -> Unit) = PageFrame("Quick panel", onBack) {
    val context = LocalContext.current
    var picking by remember { mutableStateOf<Picking?>(null) }
    // Asked again whenever the user comes back from granting something.
    val missing = remember(access) { PanelActions(context).let { actions -> PanelButton.entries.associateWith(actions::missing) } }
    val buttons = s.panelButtons.filter { missing[it] != Missing.HARDWARE }

    if (access.accessibility && s.enabled) {
        FilledTonalButton(Island::openPanel, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Open the panel") }
    }
    Section("Buttons") {
        buttons.forEachIndexed { index, button ->
            key(button) {
                ButtonRow(
                    button,
                    allow = when (missing[button]) {
                        Missing.SYSTEM_SETTINGS -> context::openBrightnessAccess
                        Missing.DND_ACCESS -> context::openDndAccess
                        else -> null
                    },
                    onUp = if (index == 0) null else ({ update { copy(panelButtons = buttons.moved(button, -1)) } }),
                    onDown = if (index == buttons.lastIndex) null else ({ update { copy(panelButtons = buttons.moved(button, 1)) } }),
                )
            }
        }
        LinkRow("Choose buttons", "Up to ${IslandSettings.MAX_PANEL_BUTTONS}") { picking = Picking.BUTTONS }
        if (buttons.isNotEmpty()) {
            SwitchRow("Names under the buttons", s.panelButtonNames) { update { copy(panelButtonNames = it) } }
        }
    }
    Section("Sliders") {
        PanelSlider.entries.forEach { slider ->
            SwitchRow(slider.label, slider in s.panelSliders, icon = slider.icon) { on ->
                update { copy(panelSliders = if (on) panelSliders + slider else panelSliders - slider) }
            }
        }
        if (PanelSlider.BRIGHTNESS in s.panelSliders && !access.brightness) {
            LinkRow("Allow changing the brightness", "Until then, its slider stays hidden", context::openBrightnessAccess)
        }
    }
    Section("Apps") {
        val names = remember(s.shortcuts) { s.shortcuts.map(context::appLabel) }
        LinkRow("Choose apps", names.joinToString().ifEmpty { "None yet" }) { picking = Picking.APPS }
        if (s.shortcuts.isNotEmpty()) {
            SwitchRow("Names under the apps", s.shortcutNames) { update { copy(shortcutNames = it) } }
        }
    }
    Section("Beside the camera") {
        ChoiceRow("Show the", PanelTop.entries, s.panelTop, { it.label }) { update { copy(panelTop = it) } }
        SwitchRow("Phone battery", s.panelBattery) { update { copy(panelBattery = it) } }
    }
    Section("Opening and closing") {
        SwitchRow("Open from the camera", s.panelFromCamera, "Tap or hold the camera when nothing is showing") {
            update { copy(panelFromCamera = it) }
        }
        ChoiceRow(
            "Close when not touched for",
            CLOSE_SECONDS,
            s.panelCloseSeconds,
            { if (it == 0) "Never" else "$it s" },
        ) { update { copy(panelCloseSeconds = it) } }
    }

    when (picking) {
        Picking.BUTTONS -> ButtonPicker(
            PanelButton.entries.filter { missing[it] != Missing.HARDWARE },
            buttons,
            onToggle = { update { copy(panelButtons = if (it in buttons) buttons - it else buttons + it) } },
            onClose = { picking = null },
        )
        Picking.APPS -> AppPicker(
            "Pick up to ${IslandSettings.MAX_SHORTCUTS} apps",
            s.shortcuts,
            IslandSettings.MAX_SHORTCUTS,
            onToggle = { pkg -> update { copy(shortcuts = if (pkg in shortcuts) shortcuts - pkg else shortcuts + pkg) } },
            onClose = { picking = null },
        )
        null -> Unit
    }
}

private val CLOSE_SECONDS = listOf(0, 5, 10, 30)

private val PanelSlider.icon
    get() = when (this) {
        PanelSlider.MEDIA -> Icons.AutoMirrored.Rounded.VolumeUp
        PanelSlider.RING -> Icons.Rounded.RingVolume
        PanelSlider.ALARM -> Icons.Rounded.Alarm
        PanelSlider.BRIGHTNESS -> Icons.Rounded.BrightnessMedium
    }

/** One of the chosen buttons, with arrows to change its place. [allow] is set while it lacks a permission. */
@Composable
private fun ButtonRow(button: PanelButton, allow: (() -> Unit)?, onUp: (() -> Unit)?, onDown: (() -> Unit)?) = RowSurface {
    Row(
        Modifier
            .then(if (allow != null) Modifier.clickable(role = Role.Button, onClick = allow) else Modifier)
            .heightIn(min = 64.dp)
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(button.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Texts(button.label, if (allow != null) NEEDS_PERMISSION else null, Modifier.weight(1f).padding(horizontal = 16.dp))
        IconButton({ onUp?.invoke() }, enabled = onUp != null) {
            Icon(Icons.Rounded.KeyboardArrowUp, "Move ${button.label} earlier")
        }
        IconButton({ onDown?.invoke() }, enabled = onDown != null) {
            Icon(Icons.Rounded.KeyboardArrowDown, "Move ${button.label} later")
        }
    }
}

@Composable
private fun ButtonPicker(
    options: List<PanelButton>,
    selected: List<PanelButton>,
    onToggle: (PanelButton) -> Unit,
    onClose: () -> Unit,
) = ModalBottomSheet(onDismissRequest = onClose) {
    Column {
        Text(
            "Pick up to ${IslandSettings.MAX_PANEL_BUTTONS} buttons",
            Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        LazyColumn {
            items(options, key = { it.name }) { button ->
                val checked = button in selected
                val enabled = checked || selected.size < IslandSettings.MAX_PANEL_BUTTONS
                Row(
                    Modifier
                        .toggleable(checked, enabled, Role.Checkbox) { onToggle(button) }
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(button.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(button.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Checkbox(checked, onCheckedChange = null, enabled = enabled)
                }
            }
        }
    }
}
