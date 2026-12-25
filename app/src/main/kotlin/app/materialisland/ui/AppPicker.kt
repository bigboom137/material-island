package app.materialisland.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.materialisland.sources.appIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class InstalledApp(val pkg: String, val name: String)

/** Lets the user tick apps. [limit] caps how many can be ticked at once. */
@Composable
fun AppPicker(
    title: String,
    selected: Collection<String>,
    limit: Int = Int.MAX_VALUE,
    onToggle: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val apps by produceState<List<InstalledApp>?>(null) {
        // The ones that were ticked come first, or they could be anywhere in a long list.
        value = withContext(Dispatchers.IO) { launcherApps(context).sortedByDescending { it.pkg in selected } }
    }
    val icons = remember { mutableMapOf<String, ImageBitmap>() }
    var search by rememberSaveable { mutableStateOf("") }
    val sheet = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet) {
        Column {
            Text(
                title,
                Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            val list = apps
            if (list == null) {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            } else {
                // Apps uninstalled since they were picked must not use up the limit.
                val ticked = list.count { it.pkg in selected }
                val found = list.filter { it.name.contains(search.trim(), ignoreCase = true) }
                if (list.size > MANY_APPS) {
                    // Half open, the keyboard would cover everything that is found.
                    SearchField(search, onFocus = { scope.launch { sheet.expand() } }) { search = it }
                }
                // As tall as ever while searching, so that the sheet stays where it is.
                LazyColumn(if (list.size > MANY_APPS) Modifier.fillMaxHeight() else Modifier) {
                    items(found, key = { it.pkg }) { app ->
                        val checked = app.pkg in selected
                        AppRow(app, icons, checked, enabled = checked || ticked < limit) { onToggle(app.pkg) }
                    }
                    if (found.isEmpty()) item {
                        Text(
                            "No app is called that",
                            Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private const val MANY_APPS = 12

@Composable
private fun SearchField(text: String, onFocus: () -> Unit, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    TextField(
        text,
        onChange,
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
            .onFocusChanged { if (it.isFocused) onFocus() },
        placeholder = { Text("Search") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (text.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Clear") }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        shape = CircleShape,
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
    )
}

/** [icons] keeps what was loaded, so that scrolling back does not load it again. */
@Composable
private fun AppRow(app: InstalledApp, icons: MutableMap<String, ImageBitmap>, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val icon by produceState(icons[app.pkg], app.pkg) {
        if (value == null) value = withContext(Dispatchers.IO) { context.appIcon(app.pkg, 120)?.asImageBitmap() }?.also { icons[app.pkg] = it }
    }
    Row(
        Modifier
            .toggleable(checked, enabled, Role.Checkbox) { onToggle() }
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp)) { icon?.let { Image(it, null) } }
        Text(app.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
    }
}

private fun launcherApps(context: Context): List<InstalledApp> {
    val pm = context.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { InstalledApp(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(pm).toString()) }
        .distinctBy { it.pkg }
        .filter { it.pkg != context.packageName }
        .sortedBy { it.name.lowercase() }
}
