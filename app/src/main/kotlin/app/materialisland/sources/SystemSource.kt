package app.materialisland.sources

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import app.materialisland.island.Island
import app.materialisland.island.IslandSettings
import app.materialisland.island.SettingsStore
import app.materialisland.island.SystemEvent
import app.materialisland.island.SystemEvent.Kind
import app.materialisland.island.Torch
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Turns changes in the phone's own state into island events. Needs no permissions. */
class SystemSource(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private var ringerMode = audio.ringerMode
    private var dndOn = isDndOn()
    private val headphones = HeadphoneSource(context) { flash(it) }
    private val charge = ChargeWatch(context) {
        // Most charging happens with the screen off, where nobody would see it.
        if (Island.state.value.device.screenOn) sayCharged() else chargedUnseen = true
    }
    /** To be said once the screen comes on. */
    private var chargedUnseen = false
    private val scope = MainScope()
    private val settings get() = SettingsStore.get(context).settings.value

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    flash(SystemEvent(Kind.CHARGING, "Charging", percent(), level()))
                    charge.start(chargeTarget(settings))
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    chargedUnseen = false
                    charge.stop()
                    flash(SystemEvent(Kind.UNPLUGGED, "On battery", percent(), level()))
                }
                Intent.ACTION_SCREEN_ON -> if (chargedUnseen) {
                    chargedUnseen = false
                    sayCharged()
                }
                Intent.ACTION_BATTERY_LOW -> flash(SystemEvent(Kind.BATTERY_LOW, "Low battery", percent(), level()))
                Intent.ACTION_USER_PRESENT -> flash(SystemEvent(Kind.UNLOCKED, "Unlocked"), 1_500)
                AudioManager.RINGER_MODE_CHANGED_ACTION -> onRingerMode()
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> onDnd()
            }
        }
    }

    private val devices = object : AudioDeviceCallback() {
        private var initial = true

        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            // Registration reports everything already connected; that is not news.
            if (initial) {
                initial = false
                return
            }
            val device = added.firstOrNull { it.isSink && it.type in EXTERNAL } ?: return
            val isWired = device.type != AudioDeviceInfo.TYPE_BLUETOOTH_A2DP &&
                device.type != AudioDeviceInfo.TYPE_BLE_HEADSET && device.type != AudioDeviceInfo.TYPE_BLE_SPEAKER
            // Wired jacks report the phone's own model as their name.
            val name = device.productName?.toString()?.takeIf { it.isNotBlank() && it != Build.MODEL && !isWired }
                ?: "Headphones"
            val kind = if (device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER) Kind.SPEAKER else Kind.HEADPHONES
            val event = SystemEvent(kind, name, "Connected")
            if (isWired) flash(event) else headphones.onConnected(event)
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (removed.any { it.isSink && it.type in EXTERNAL }) headphones.onDisconnected()
        }
    }

    private val torch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            val flash = flashCamera?.takeIf { it.id == cameraId } ?: return
            if (enabled) Island.show(Torch(currentTorchLevel(), flash.maxLevel)) else Island.remove(Torch.KEY)
        }

        /** Another app, usually the camera, took the flash over and turned the light off. */
        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == flashCamera?.id) Island.remove(Torch.KEY)
        }

        override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
            val flash = flashCamera?.takeIf { it.id == cameraId } ?: return
            if (Island.state.value.live.any { it is Torch }) {
                Island.show(Torch(newStrengthLevel, flash.maxLevel))
            }
        }
    }

    private val cameras = context.getSystemService(CameraManager::class.java)
    private val flashCamera = findFlash(cameras)

    fun start() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        headphones.start()
        audio.registerAudioDeviceCallback(devices, handler)
        cameras.registerTorchCallback(torch, handler)
        scope.launch {
            SettingsStore.get(context).settings.map(::chargeTarget).distinctUntilChanged().collect(charge::startIfPlugged)
        }
    }

    fun stop() {
        scope.cancel()
        charge.stop()
        context.unregisterReceiver(receiver)
        audio.unregisterAudioDeviceCallback(devices)
        headphones.stop()
        cameras.unregisterTorchCallback(torch)
        Island.remove(Torch.KEY)
    }

    private fun flash(event: SystemEvent, durationMs: Long? = null) {
        val settings = settings
        // Checked here and not only when drawing, or an event nobody sees would replace a visible message.
        if (settings.allows(event)) Island.flash(event, durationMs ?: (settings.statusSeconds * 1000L))
    }

    private fun sayCharged() = flash(SystemEvent(Kind.CHARGING, "Charged", percent(), level(), reached = true))

    private fun chargeTarget(settings: IslandSettings) = if (settings.battery) settings.chargedAt else 0

    private fun onRingerMode() {
        // The broadcast is sticky and also fires on registration.
        val mode = audio.ringerMode
        if (mode == ringerMode) return
        ringerMode = mode
        flash(
            when (mode) {
                AudioManager.RINGER_MODE_SILENT -> SystemEvent(Kind.SILENT, "Silent")
                AudioManager.RINGER_MODE_VIBRATE -> SystemEvent(Kind.VIBRATE, "Vibrate")
                else -> SystemEvent(Kind.RING, "Ring")
            },
        )
    }

    private fun onDnd() {
        val on = isDndOn()
        if (on == dndOn) return
        dndOn = on
        flash(
            if (on) SystemEvent(Kind.DND_ON, "Do Not Disturb", "On") else SystemEvent(Kind.DND_OFF, "Do Not Disturb", "Off"),
        )
    }

    private fun isDndOn() = notifications.currentInterruptionFilter.let {
        it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    private fun batteryPercent() = context.getSystemService(BatteryManager::class.java)
        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

    private fun percent() = "${batteryPercent()}%"
    private fun level() = batteryPercent() / 100f

    private fun currentTorchLevel(): Int {
        val flash = flashCamera ?: return 1
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || flash.maxLevel <= 1) return 1
        return runCatching { cameras.getTorchStrengthLevel(flash.id) }.getOrDefault(1)
    }

    private companion object {
        val EXTERNAL = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )
    }
}

/** Switches the flashlight. State comes back through [SystemSource]. */
class TorchControl(context: Context) {
    private val cameras = context.getSystemService(CameraManager::class.java)
    private val flash = findFlash(cameras)
    val available get() = flash != null

    fun set(on: Boolean) = attempt { cameras.setTorchMode(it.id, on) }

    fun setLevel(level: Int) = attempt {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && it.maxLevel > 1) {
            cameras.turnOnTorchWithStrengthLevel(it.id, level.coerceIn(1, it.maxLevel))
        }
    }

    private fun attempt(action: (FlashCamera) -> Unit) {
        try {
            flash?.let(action)
        } catch (e: CameraAccessException) {
            // The camera app has it. Nothing to do.
            Log.w("Island", "Flashlight is busy", e)
        }
    }
}

private class FlashCamera(val id: String, val maxLevel: Int)

private fun findFlash(cameras: CameraManager): FlashCamera? = try {
    cameras.cameraIdList.firstNotNullOfOrNull { id ->
        val info = cameras.getCameraCharacteristics(id)
        val hasFlash = info[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true
        val isBack = info[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK
        if (!hasFlash || !isBack) return@firstNotNullOfOrNull null
        val max = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            info[CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL] ?: 1
        } else {
            1
        }
        FlashCamera(id, max)
    }
} catch (e: CameraAccessException) {
    Log.w("Island", "Could not look for a flashlight", e)
    null
}
