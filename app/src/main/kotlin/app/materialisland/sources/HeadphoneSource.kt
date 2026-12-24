package app.materialisland.sources

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import app.materialisland.island.Island
import app.materialisland.island.IslandState.Headphones
import app.materialisland.island.SystemEvent

/** Announces Bluetooth headphones and how full they are, when they connect and when they run low. */
class HeadphoneSource(private val context: Context, private val flash: (SystemEvent) -> Unit) {
    /** Headphones that connected but have not said how full they are, which takes them a moment. */
    private var waiting: SystemEvent? = null
    private var waitingSince = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val before = Island.state.value.device.headphones
            val now = context.connectedHeadphones() ?: fromBroadcast(intent)
            Island.updateDevice { copy(headphones = now) }
            if (now == null) return
            val event = waiting?.takeIf { SystemClock.elapsedRealtime() - waitingSince < WAIT_MS }
            waiting = null
            when {
                event != null -> flash(event.with(now))
                runsLow(before?.battery, now.battery) -> flash(SystemEvent(SystemEvent.Kind.HEADPHONES, now.name).with(now))
            }
        }
    }

    fun start() {
        // Sent by the Bluetooth app, and only to apps that hold the permission at that moment.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(BATTERY_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        context.refreshHeadphones()
    }

    fun stop() = context.unregisterReceiver(receiver)

    fun onConnected(event: SystemEvent) {
        context.refreshHeadphones()
        val known = Island.state.value.device.headphones
        waiting = event.takeIf { known == null }
        waitingSince = SystemClock.elapsedRealtime()
        flash(if (known != null) event.with(known) else event)
    }

    fun onDisconnected() {
        waiting = null
        context.refreshHeadphones()
    }

    private fun SystemEvent.with(headphones: Headphones) =
        copy(value = "${headphones.battery}%", level = headphones.battery / 100f)

    @SuppressLint("MissingPermission") // Only delivered to holders of the permission.
    private fun fromBroadcast(intent: Intent): Headphones? {
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        val battery = intent.getIntExtra(BATTERY_LEVEL, -1)
        if (device == null || battery !in 0..100 || !device.isHeadphones()) return null
        return Headphones(device.alias ?: "Headphones", battery)
    }

    private companion object {
        const val WAIT_MS = 30_000L

        // System API, like BluetoothDevice.getBatteryLevel.
        const val BATTERY_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
    }
}

const val HEADPHONES_LOW = 20

/** True once on the way down, not for every step below the line. */
fun runsLow(before: Int?, now: Int) = before != null && before > HEADPHONES_LOW && now <= HEADPHONES_LOW

fun Context.canReadHeadphones() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
    checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

fun Context.refreshHeadphones() {
    val now = connectedHeadphones()
    Island.updateDevice { copy(headphones = now) }
}

/** Only connected devices report a battery, so that is also how to tell which of them is in use. */
@SuppressLint("MissingPermission")
private fun Context.connectedHeadphones(): Headphones? {
    if (!canReadHeadphones()) return null
    val paired = getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
    return paired.filter { it.isHeadphones() }.firstNotNullOfOrNull { device ->
        device.battery()?.let { Headphones(device.alias ?: "Headphones", it) }
    }
}

@SuppressLint("MissingPermission")
private fun BluetoothDevice.isHeadphones(): Boolean {
    val type = bluetoothClass ?: return false
    return type.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO &&
        type.deviceClass != BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO
}

/** Not in the public API, but open to apps. Should that end, the broadcast still brings the level. */
private fun BluetoothDevice.battery(): Int? = try {
    (BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(this) as Int).takeIf { it in 0..100 }
} catch (e: ReflectiveOperationException) {
    Log.w("Island", "Could not read the headphone battery", e)
    null
}
