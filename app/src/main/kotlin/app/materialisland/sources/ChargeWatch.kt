package app.materialisland.sources

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat

/**
 * Says once per charge that the battery has reached a level. The level changes all day, so this only
 * listens while the phone is charging towards it.
 */
class ChargeWatch(private val context: Context, private val onReached: (percent: Int) -> Unit) {
    private var target = 0
    private var listening = false
    private var last: Int? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val now = intent.percent() ?: return
            val before = last
            last = now
            if (now >= target) stop()
            if (chargesTo(target, before, now)) onReached(now)
        }
    }

    /** For when the charger is already in, such as when the user picks another level. */
    fun startIfPlugged(percent: Int) {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) start(percent) else stop()
    }

    /** For when the charger was just connected. With 0 there is nothing to wait for. */
    fun start(percent: Int) {
        stop()
        target = percent
        if (percent <= 0) return
        listening = true
        // Brings the current level at once, which is where this charge starts from.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_EXPORTED)
    }

    fun stop() {
        if (listening) context.unregisterReceiver(receiver)
        listening = false
        last = null
    }

    private fun Intent.percent(): Int? {
        val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = getIntExtra(BatteryManager.EXTRA_SCALE, 0)
        return if (level < 0 || scale <= 0) null else level * 100 / scale
    }
}

/** True when a charge gets to [target], but not when it started from there. */
fun chargesTo(target: Int, before: Int?, now: Int) = target > 0 && before != null && before < target && now >= target
