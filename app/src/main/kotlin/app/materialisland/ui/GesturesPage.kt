package app.materialisland.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.materialisland.island.CAMERA_GESTURES
import app.materialisland.island.Gesture
import app.materialisland.island.GestureAction
import app.materialisland.island.Gestures
import app.materialisland.island.ISLAND_GESTURES
import app.materialisland.island.IslandSettings
import app.materialisland.island.gestureChoices
import app.materialisland.sources.Missing

private data class Choosing(val gesture: Gesture, val onCamera: Boolean)

@Composable
fun GesturesPage(s: IslandSettings, access: Access, update: Update, onBack: () -> Unit) = PageFrame("Gestures", onBack) {
    var choosing by remember { mutableStateOf<Choosing?>(null) }

    @Composable
    fun rows(gestures: Gestures, onCamera: Boolean) = gestures.forEach { (gesture, action) ->
        LinkRow(gesture.label, action.label) { choosing = Choosing(gesture, onCamera) }
    }
    Section("On the island") { rows(s.islandGestures, onCamera = false) }
    Section("On the camera, when nothing is showing") { rows(s.cameraGestures, onCamera = true) }
    Section("On open cards") {
        InfoRow("Always the same", "Tap to open the app, swipe sideways to switch, and swipe up or tap outside to close")
        if (s.messagePreview) {
            InfoRow("Messages with their text showing", "Tap to open the app, swipe down to expand, and swipe any other way to clear")
        }
    }
    Section("Touch") {
        SwitchRow("Vibrate on touch", s.haptics) { update { copy(haptics = it) } }
        if (s.islandGestures != ISLAND_GESTURES || s.cameraGestures != CAMERA_GESTURES) {
            LinkRow("Reset gestures", "Back to how they were at first") {
                update { copy(islandGestures = ISLAND_GESTURES, cameraGestures = CAMERA_GESTURES) }
            }
        }
    }

    choosing?.let { (gesture, onCamera) ->
        ActionPicker(
            title = "${gesture.label} on the ${if (onCamera) "camera" else "island"}",
            note = "Single taps then take a moment longer, to see if a second one follows".takeIf { gesture == Gesture.DOUBLE_TAP },
            choices = gestureChoices(gesture, onCamera),
            selected = (if (onCamera) s.cameraGestures else s.islandGestures).getValue(gesture),
            access = access,
            onPick = {
                update {
                    if (onCamera) {
                        copy(cameraGestures = cameraGestures + (gesture to it))
                    } else {
                        copy(islandGestures = islandGestures + (gesture to it))
                    }
                }
                choosing = null
            },
            onClose = { choosing = null },
        )
    }
}

@Composable
private fun ActionPicker(
    title: String,
    note: String?,
    choices: List<GestureAction>,
    selected: GestureAction,
    access: Access,
    onPick: (GestureAction) -> Unit,
    onClose: () -> Unit,
) = ModalBottomSheet(onDismissRequest = onClose) {
    val context = LocalContext.current
    val missing = rememberMissing(access)
    val groups = remember(choices, missing) {
        choices.filter { it.button == null || missing[it.button] != Missing.HARDWARE }
            .groupBy { if (it.button != null) "Phone" else if (it.isMusic) "Music" else "Island" }
    }
    Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    LazyColumn {
        groups.forEach { (group, actions) ->
            item(group) {
                Text(
                    group,
                    Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(actions, key = { it.name }) { action ->
                val allow = missing[action.button]?.let(context::allowing)
                Row(
                    Modifier
                        .selectable(action == selected, role = Role.RadioButton) {
                            if (allow != null) allow()
                            // Chosen all the same: it works from the moment it is allowed.
                            onPick(action)
                        }
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(action == selected, onClick = null)
                    PickerText(action.label, if (allow != null) ASKS_PERMISSION else null, Modifier.weight(1f))
                }
            }
        }
    }
}
