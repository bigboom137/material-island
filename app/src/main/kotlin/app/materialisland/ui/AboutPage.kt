package app.materialisland.ui

import android.content.Context
import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import app.materialisland.island.IslandSettings

private const val SOURCE = "github.com/bigboom137/material-island"

@Composable
fun AboutPage(s: IslandSettings, update: Update, onBack: () -> Unit) = PageFrame("Backup and about", onBack) {
    val context = LocalContext.current
    var resetting by rememberSaveable { mutableStateOf(false) }
    Section("Your settings") {
        LinkRow("Save to a file", "Keeps them when you reinstall the app or change phones", onClick = rememberSaving(s))
        LinkRow("Load from a file", "Replaces the settings you have now", onClick = rememberLoading(update))
        LinkRow("Reset", "Everything back to how it was at first") { resetting = true }
    }
    Section("Material Island") {
        InfoRow("Version", remember { context.versionName() })
        LinkRow("Source code", SOURCE) { context.open(Intent(Intent.ACTION_VIEW, "https://$SOURCE".toUri())) }
    }

    if (resetting) {
        AlertDialog(
            onDismissRequest = { resetting = false },
            title = { Text("Reset all settings?") },
            text = { Text("Your apps, gestures and quick panel go back to how they were at first. Where your camera is and the permissions stay.") },
            confirmButton = {
                TextButton({
                    resetting = false
                    update { IslandSettings(setupDone = setupDone, camera = camera) }
                }) { Text("Reset") }
            },
            dismissButton = { TextButton({ resetting = false }) { Text("Cancel") } },
        )
    }
}

fun Context.versionName(): String = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
