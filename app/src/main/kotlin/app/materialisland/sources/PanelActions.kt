package app.materialisland.sources

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.VibratorManager
import android.os.Build
import android.os.Vibrator
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import app.materialisland.island.Island
import app.materialisland.island.PanelButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Why a button can't work at the moment. */
enum class Missing { HARDWARE, SYSTEM_SETTINGS, DND_ACCESS }

/** What the quick panel's buttons do, and whether they are on. */
class PanelActions(private val context: Context) {
    private val torch = TorchControl(context)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val resolver = context.contentResolver

    private val canVibrate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator.hasVibrator()
    } else {
        context.getSystemService(Vibrator::class.java).hasVibrator()
    }

    fun missing(button: PanelButton): Missing? = when (button) {
        PanelButton.LIGHT -> Missing.HARDWARE.takeUnless { torch.available }
        PanelButton.SOUND -> Missing.HARDWARE.takeUnless { canVibrate }
        PanelButton.DND -> Missing.DND_ACCESS.takeUnless { notifications.isNotificationPolicyAccessGranted }
        PanelButton.ROTATE, PanelButton.ADAPTIVE -> Missing.SYSTEM_SETTINGS.takeUnless { Settings.System.canWrite(context) }
        else -> null
    }

    /** Always false for buttons that only do something once. The flashlight is followed elsewhere. */
    fun isOn(button: PanelButton): Boolean = when (button) {
        PanelButton.SOUND -> audio.ringerMode == AudioManager.RINGER_MODE_NORMAL
        PanelButton.DND -> isDndOn()
        PanelButton.ROTATE -> system(Settings.System.ACCELEROMETER_ROTATION) == 1
        PanelButton.ADAPTIVE ->
            system(Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        else -> false
    }

    fun press(button: PanelButton, on: Boolean) {
        when (button) {
            PanelButton.LIGHT -> torch.set(!on)
            PanelButton.SOUND -> allowed {
                audio.ringerMode = if (on) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
            }
            PanelButton.DND -> setDnd(!on)
            PanelButton.ROTATE -> Settings.System.putInt(resolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 0 else 1)
            PanelButton.ADAPTIVE -> Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL else Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            )
            PanelButton.SETTINGS -> {
                Island.collapse()
                context.openApp(context.packageName)
            }
            PanelButton.INTERNET -> open(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            PanelButton.BLUETOOTH -> open(Settings.ACTION_BLUETOOTH_SETTINGS)
            PanelButton.CAMERA -> open(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            // Let the panel close first, so it is not in the screenshot.
            PanelButton.SCREENSHOT -> global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, afterMs = 500)
            PanelButton.LOCK -> global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, afterMs = 500)
            PanelButton.SHADE -> global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            PanelButton.TOGGLES -> global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            PanelButton.RECENTS -> global(AccessibilityService.GLOBAL_ACTION_RECENTS)
            PanelButton.POWER -> global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
        }
    }

    private fun system(name: String) = Settings.System.getInt(resolver, name, 0)

    private fun isDndOn() = notifications.currentInterruptionFilter.let {
        it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    private fun setDnd(on: Boolean) {
        allowed {
            notifications.setInterruptionFilter(
                if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
            )
        }
        if (on) return
        // Since Android 15 an app can only end what it started itself. For the rest, go to where the user can.
        main.launch {
            delay(400)
            if (isDndOn()) open("android.settings.ZEN_MODE_SETTINGS")
        }
    }

    private fun open(action: String) {
        Island.collapse()
        try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Log.w("Island", "Nothing opens $action", e)
        }
    }

    private fun global(action: Int, afterMs: Long = 150) {
        val service = context as? AccessibilityService ?: return
        Island.collapse()
        main.launch {
            delay(afterMs)
            service.performGlobalAction(action)
        }
    }

    private companion object {
        val main = CoroutineScope(Dispatchers.Main)
    }
}

/** Runs something Android refuses while Do Not Disturb is on, unless the app may change that too. */
fun allowed(change: () -> Unit) {
    try {
        change()
    } catch (e: SecurityException) {
        Log.w("Island", "Do Not Disturb is in the way", e)
    }
}
