package app.materialisland

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.materialisland.island.Demo
import app.materialisland.island.Island

/**
 * Drives debug builds from a computer, where taps on a moving island are hard to aim:
 * `adb shell am broadcast -n app.materialisland/.DebugReceiver --es do MUSIC`, or EXPAND, PANEL, COLLAPSE.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val what = intent.getStringExtra("do")) {
            "EXPAND" -> Island.expand()
            "PANEL" -> Island.openPanel()
            "COLLAPSE" -> Island.collapse()
            else -> Demo.entries.firstOrNull { it.name == what }?.play()
        }
    }
}
