package app.materialisland.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.materialisland.sources.appIcon
import kotlinx.coroutines.Dispatchers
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
        value = withContext(Dispatchers.IO) { launcherApps(context) }
    }
    ModalBottomSheet(onDismissRequest = onClose) {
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
                LazyColumn {
                    items(list, key = { it.pkg }) { app ->
                        val checked = app.pkg in selected
                        AppRow(app, checked, enabled = checked || ticked < limit) { onToggle(app.pkg) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(app: InstalledApp, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, app.pkg) {
        value = withContext(Dispatchers.IO) { context.appIcon(app.pkg, 120)?.asImageBitmap() }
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
