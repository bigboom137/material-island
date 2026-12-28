package app.materialisland.ui

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialisland.island.PanelButton
import app.materialisland.service.IslandService
import app.materialisland.service.NotificationService
import app.materialisland.sources.Missing
import app.materialisland.sources.PanelActions
import app.materialisland.sources.canEndCalls
import app.materialisland.sources.canReadHeadphones
import app.materialisland.sources.refreshHeadphones
import kotlinx.coroutines.delay

data class Access(
    /** The service that draws the island is on. */
    val accessibility: Boolean,
    /** Android says that service is on, but it is not there: it crashed, or Android gave up on it. */
    val stuck: Boolean,
    val notifications: Boolean,
    val brightness: Boolean,
    val doNotDisturb: Boolean,
    val headphones: Boolean,
    val calls: Boolean,
)

/** What the user has granted, re-read whenever they come back from system settings. */
@Composable
fun rememberAccess(): Access {
    val context = LocalContext.current
    fun read() = Access(
        accessibility = false,
        stuck = false,
        notifications = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context),
        brightness = Settings.System.canWrite(context),
        doNotDisturb = context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted,
        headphones = context.canReadHeadphones(),
        calls = context.canEndCalls(),
    )
    var access by remember { mutableStateOf(read()) }
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        access = read()
        resumed++
    }
    val running by IslandService.running.collectAsStateWithLifecycle()
    val enabled = remember(running, resumed) { context.isServiceEnabled() }
    // Right after the app starts the service is still on its way, which is no reason to ask for it.
    var waiting by remember(running, enabled) { mutableStateOf(enabled && !running) }
    LaunchedEffect(running, enabled) {
        delay(3_000)
        waiting = false
    }
    return access.copy(accessibility = running || waiting, stuck = enabled && !running && !waiting)
}

private fun Context.isServiceEnabled(): Boolean {
    val ours = ComponentName(this, IslandService::class.java)
    return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        .split(':').any { ComponentName.unflattenFromString(it) == ours }
}

/** What the quick panel's buttons lack at the moment. Asked again once the user has granted something. */
@Composable
fun rememberMissing(access: Access): Map<PanelButton, Missing?> {
    val context = LocalContext.current
    return remember(access) { PanelActions(context).let { actions -> PanelButton.entries.associateWith(actions::missing) } }
}

/** Where the user can grant what is [missing], if it can be granted. */
fun Context.allowing(missing: Missing): (() -> Unit)? = when (missing) {
    Missing.SYSTEM_SETTINGS -> ::openBrightnessAccess
    Missing.DND_ACCESS -> ::openDndAccess
    Missing.HARDWARE -> null
}

fun Context.openAccessibilitySettings() = open(
    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).highlight(ComponentName(this, IslandService::class.java)),
)

fun Context.openNotificationAccess() {
    val component = ComponentName(this, NotificationService::class.java)
    open(
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString()),
        fallback = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
    )
}

/** Access can only be given in a list of all apps, as there is no page for a single one. */
fun Context.openDndAccess() = open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

fun Context.openBrightnessAccess() = open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, packageUri()))

@Composable
fun rememberHeadphoneRequest(): () -> Unit {
    val context = LocalContext.current
    val request = rememberPermissionRequest(Manifest.permission.BLUETOOTH_CONNECT, onGranted = context::refreshHeadphones)
    // Before Android 12 there is nothing to ask for.
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) request else context::openAppInfo
}

@Composable
fun rememberCallRequest(): () -> Unit = rememberPermissionRequest(Manifest.permission.ANSWER_PHONE_CALLS)

/** Asks for the permission, or goes to where it can be given once Android no longer lets us ask. */
@Composable
private fun rememberPermissionRequest(permission: String, onGranted: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun saidNoOnce() = activity?.shouldShowRequestPermissionRationale(permission) == true
    var couldAsk by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        when {
            granted -> onGranted()
            // The user has just said no, so leave it at that.
            couldAsk || saidNoOnce() -> Unit
            else -> context.openAppInfo()
        }
    }
    return {
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            couldAsk = saidNoOnce()
            request.launch(permission)
        } else {
            context.openAppInfo()
        }
    }
}

fun Context.openAppInfo() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri()))

private fun Context.packageUri() = Uri.fromParts("package", packageName, null)

/** Undocumented, but Pixel and most other settings apps scroll to and flash the matching row. */
private fun Intent.highlight(component: ComponentName) = apply {
    val key = component.flattenToString()
    putExtra(":settings:fragment_args_key", key)
    putExtra(":settings:show_fragment_args", android.os.Bundle().apply { putString(":settings:fragment_args_key", key) })
}

/** Not every phone has every page of Android's settings, or a browser. */
fun Context.open(intent: Intent, fallback: Intent? = null) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        if (fallback != null) open(fallback) else Toast.makeText(this, "This phone has nothing to open that with", Toast.LENGTH_LONG).show()
    }
}
