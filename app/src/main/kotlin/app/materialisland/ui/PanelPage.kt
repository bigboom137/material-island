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
import androidx.compose.material.icons.rounded.Close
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
import app.materialisland.island.GestureAction
import app.materialisland.island.Gestures
import app.materialisland.island.Island
import app.materialisland.island.IslandSettings
import app.materialisland.island.PanelButton
import app.materialisland.island.PanelSlider
import app.materialisland.island.PanelTop
import app.materialisland.island.besideSliders
import app.materialisland.island.moved
import app.materialisland.overlay.icon
import app.materialisland.service.CloudiveLink
import app.materialisland.sources.Missing
import app.materialisland.sources.appLabel

private enum class Picking { BUTTONS, APPS }

private const val NEEDS_PERMISSION = "Tap to allow it, or it stays hidden"

@Composable
fun PanelPage(
    s: IslandSettings,
    access: Access,
    update: Update,
    onGestures: () -> Unit,
    onBack: () -> Unit,
) = PageFrame("Quick panel", onBack) {
    val context = LocalContext.current
    var picking by remember { mutableStateOf<Picking?>(null) }
    val missing = rememberMissing(access)
    val offered = PanelButton.entries.filter { missing[it] != Missing.HARDWARE }
    fun List<PanelButton>.usable() = filter { it in offered }
    val buttons = s.panelButtons.usable()
    val sliders = s.panelSliders.filter { it != PanelSlider.BRIGHTNESS || access.brightness }
    val places = besideSliders(sliders, buttons.filter { missing[it] == null })
    val beside = if (s.panelButtonsBeside) places.entries.associate { (slider, button) -> button to slider } else emptyMap()
    // Works from the latest list and not the one on the screen, which may lag behind quick taps.
    fun change(how: List<PanelButton>.() -> List<PanelButton>) = update { copy(panelButtons = panelButtons.usable().how()) }

    if (access.accessibility && s.enabled) {
        FilledTonalButton(Island::openPanel, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Open the panel") }
    }
    Section("Buttons") {
        buttons.forEachIndexed { index, button ->
            key(button) {
                ButtonRow(
                    button,
                    beside[button],
                    allow = missing[button]?.let(context::allowing),
                    onUp = if (index == 0) null else ({ change { moved(button, -1) } }),
                    onDown = if (index == buttons.lastIndex) null else ({ change { moved(button, 1) } }),
                    onRemove = { change { this - button } },
                )
            }
        }
        LinkRow("Add or remove buttons", "${buttons.size} of ${offered.size} in the panel") { picking = Picking.BUTTONS }
        if (places.isNotEmpty()) {
            SwitchRow("Beside the sliders", s.panelButtonsBeside, "The first buttons, one for each slider") {
                update { copy(panelButtonsBeside = it) }
            }
        }
        if (buttons.isNotEmpty()) {
            SwitchRow("Names under the buttons", s.panelButtonNames, if (beside.isEmpty()) null else "Not beside the sliders") { update { copy(panelButtonNames = it) } }
        }
    }
    if (s.media) {
        Section("Music and video") {
            SwitchRow("Player", s.panelPlayer, "What is playing, with its buttons") { update { copy(panelPlayer = it) } }
        }
    }
    Section("Sliders") {
        PanelSlider.entries.forEach { slider ->
            SwitchRow(slider.label, slider in s.panelSliders, icon = slider.icon) { on ->
                update { copy(panelSliders = if (on) panelSliders + slider else panelSliders - slider) }
            }
        }
        if (PanelSlider.BRIGHTNESS in s.panelSliders && !access.brightness) {
            LinkRow("Allow changing the brightness", "Until then, its slider stays hidden", onClick = context::openBrightnessAccess)
        }
    }
    Section("Apps") {
        // One that was uninstalled since has no name, and nothing shows in the panel either.
        val names = remember(s.shortcuts) { s.shortcuts.map { it to context.appLabel(it) }.filter { (pkg, name) -> pkg != name }.map { it.second } }
        LinkRow("Add or remove apps", names.joinToString().ifEmpty { "None yet" }) { picking = Picking.APPS }
        if (s.shortcuts.isNotEmpty()) {
            SwitchRow("Names under the apps", s.shortcutNames) { update { copy(shortcutNames = it) } }
        }
    }
    if (s.cloudive && remember { CloudiveLink.isInstalled(context) }) {
        Section("Cloudive") {
            SwitchRow("Ask and talk", s.panelCloudive, "Shown while Cloudive is on") { update { copy(panelCloudive = it) } }
        }
    }
    Section("Beside the camera") {
        ChoiceRow("Show the", PanelTop.entries, s.panelTop, { it.label }) { update { copy(panelTop = it) } }
        SwitchRow("Phone battery", s.panelBattery) { update { copy(panelBattery = it) } }
        SwitchRow("Headphone battery", s.panelHeadphones, "While headphones that report it are connected") {
            update { copy(panelHeadphones = it) }
        }
    }
    Section("Opening and closing") {
        LinkRow("Opens with", s.panelOpeners(), onClick = onGestures)
        ChoiceRow(
            "Close when not touched for",
            CLOSE_SECONDS,
            s.panelCloseSeconds,
            { if (it == 0) "Never" else "$it s" },
        ) { update { copy(panelCloseSeconds = it) } }
    }

    when (picking) {
        Picking.BUTTONS -> ButtonPicker(
            offered,
            buttons,
            allowing = { missing[it]?.let(context::allowing) },
            onToggle = { change { if (it in this) this - it else this + it } },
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

/** The gestures that open the panel, in words. */
private fun IslandSettings.panelOpeners(): String {
    fun Gestures.openers(place: String) = filterValues { it == GestureAction.PANEL }.keys
        .joinToString(" or ") { it.label.lowercase() }
        .let { if (it.isEmpty()) null else "$it on $place" }
    return listOfNotNull(islandGestures.openers("the island"), cameraGestures.openers("the camera"))
        .joinToString(", ").replaceFirstChar(Char::uppercase)
        .ifEmpty { "No gesture. Tap to choose one" }
}

private val CLOSE_SECONDS = listOf(0, 5, 10, 30)

private val PanelSlider.icon
    get() = when (this) {
        PanelSlider.MEDIA -> Icons.AutoMirrored.Rounded.VolumeUp
        PanelSlider.RING -> Icons.Rounded.RingVolume
        PanelSlider.ALARM -> Icons.Rounded.Alarm
        PanelSlider.BRIGHTNESS -> Icons.Rounded.BrightnessMedium
    }

/**
 * One of the chosen buttons, with arrows to change its place and a cross to take it out. [allow] is set
 * while it lacks a permission, [beside] when it shares a row with a slider.
 */
@Composable
private fun ButtonRow(
    button: PanelButton,
    beside: PanelSlider?,
    allow: (() -> Unit)?,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onRemove: () -> Unit,
) = RowSurface {
    Row(
        Modifier
            .then(if (allow != null) Modifier.clickable(role = Role.Button, onClick = allow) else Modifier)
            .heightIn(min = 64.dp)
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(button.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        val detail = if (allow != null) NEEDS_PERMISSION else beside?.let { "Beside ${it.label.lowercase()}" }
        Texts(button.label, detail, Modifier.weight(1f).padding(horizontal = 16.dp))
        IconButton({ onUp?.invoke() }, enabled = onUp != null) {
            Icon(Icons.Rounded.KeyboardArrowUp, "Move ${button.label} earlier")
        }
        IconButton({ onDown?.invoke() }, enabled = onDown != null) {
            Icon(Icons.Rounded.KeyboardArrowDown, "Move ${button.label} later")
        }
        IconButton(onRemove) { Icon(Icons.Rounded.Close, "Remove ${button.label}") }
    }
}

@Composable
private fun ButtonPicker(
    options: List<PanelButton>,
    selected: List<PanelButton>,
    allowing: (PanelButton) -> (() -> Unit)?,
    onToggle: (PanelButton) -> Unit,
    onClose: () -> Unit,
) = ModalBottomSheet(onDismissRequest = onClose) {
    Column {
        Text(
            "Buttons in the panel",
            Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        LazyColumn {
            items(options, key = { it.name }) { button ->
                val checked = button in selected
                val allow = allowing(button)
                Row(
                    Modifier
                        .toggleable(checked, role = Role.Checkbox) { on ->
                            onToggle(button)
                            if (on) allow?.invoke()
                        }
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(button.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    PickerText(button.label, if (allow != null) ASKS_PERMISSION else null, Modifier.weight(1f))
                    Checkbox(checked, onCheckedChange = null)
                }
            }
        }
    }
}
