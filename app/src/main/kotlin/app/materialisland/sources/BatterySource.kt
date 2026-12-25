package app.materialisland.sources

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import app.materialisland.island.IslandState.Battery
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** The phone's battery, now and whenever it changes. Listens only while it is collected. */
fun Context.phoneBattery(): Flow<Battery> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            batteryOf(
                level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
                plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0,
                status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN),
            )?.let { trySend(it) }
        }
    }
    // It is sticky, so the current level arrives at once.
    registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    awaitClose { unregisterReceiver(receiver) }
}

/** Null when the phone does not say how full it is. */
fun batteryOf(level: Int, scale: Int, plugged: Boolean, status: Int): Battery? {
    if (level < 0 || scale <= 0) return null
    // Full, or held at 80% to spare the battery, is still on the charger. A port too weak to keep up is not charging.
    val charging = plugged && status != BatteryManager.BATTERY_STATUS_DISCHARGING
    return Battery((level * 100 / scale).coerceIn(0, 100), charging)
}
