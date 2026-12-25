package app.materialisland.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.materialisland.island.IslandSettings
import app.materialisland.island.settingsFromFile
import app.materialisland.island.toFile
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val FILE_NAME = "material-island-settings.txt"

/** Ours is a few kilobytes. Someone may pick a film. */
private const val MAX_BYTES = 256 * 1024

/** Asks where to, and saves the settings there. */
@Composable
fun rememberSaving(s: IslandSettings): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val saved = context.inFile("save") {
                // "wt" also shortens a file that was there before.
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(s.toFile(Build.MODEL).toByteArray()) }
            }
            context.say(if (saved != null) "Settings saved" else "Couldn't save the settings there")
        }
    }
    return { launcher.open(context, FILE_NAME) }
}

/** Asks for a file, and replaces the settings with what is in it. [onLoaded] hears whether it is from the same phone. */
@Composable
fun rememberLoading(update: Update, onLoaded: (samePhone: Boolean) -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val text = context.inFile("load") {
                contentResolver.openInputStream(uri)?.use { String(it.start(MAX_BYTES)) }
            }
            var samePhone: Boolean? = null
            if (text != null) update {
                settingsFromFile(text, Build.MODEL, now = this)?.also { samePhone = it.samePhone }?.settings ?: this
            }
            context.say(
                when {
                    text == null -> "Couldn't read that file"
                    samePhone == null -> "There are no Material Island settings in that file"
                    else -> "Settings loaded"
                },
            )
            samePhone?.let(onLoaded)
        }
    }
    // Any type, as not every place that keeps files knows that this one is text.
    return { launcher.open(context, arrayOf("*/*")) }
}

private fun <T> ManagedActivityResultLauncher<T, *>.open(context: Context, input: T) = try {
    launch(input)
} catch (_: ActivityNotFoundException) {
    context.say("There is no app here to choose a file with")
}

/** The file can be in any app's keeping, which can refuse or fail in ways of its own. Null then. */
private suspend fun <T> Context.inFile(what: String, use: Context.() -> T?): T? = withContext(Dispatchers.IO) {
    runCatching { use() }.onFailure { Log.w("Island", "Could not $what the settings", it) }.getOrNull()
}

private fun InputStream.start(max: Int): ByteArray {
    val bytes = ByteArray(max)
    var size = 0
    while (size < max) {
        val read = read(bytes, size, max - size)
        if (read < 0) break
        size += read
    }
    return bytes.copyOf(size)
}

private fun Context.say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
