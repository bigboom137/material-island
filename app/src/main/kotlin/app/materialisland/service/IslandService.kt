package app.materialisland.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import app.materialisland.island.Island
import app.materialisland.overlay.IslandOverlay
import app.materialisland.sources.SystemSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hosts the overlay. An accessibility service is the only way for a normal app to draw above the
 * status bar and lock screen; beyond that it is only used to learn which app is in front.
 */
class IslandService : AccessibilityService() {
    private var system: SystemSource? = null

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                Island.collapse()
                overlay?.awake = false
            }
            refreshDevice()
        }
    }

    override fun onServiceConnected() {
        if (overlay != null) return
        registerReceiver(
            screen,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            },
        )
        refreshDevice()
        overlay = IslandOverlay(this).also { it.attach() }
        system = SystemSource(this).also { it.start() }
        _running.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // The keyguard can come and go without a screen or unlock broadcast.
        refreshDevice()
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        // Keyboards, toasts, dialogs and our own overlay send this too; only activities count.
        if (isActivity(ComponentName(pkg, cls))) {
            Island.updateDevice { copy(foregroundPkg = pkg) }
        }
    }

    private fun isActivity(name: ComponentName) = try {
        packageManager.getActivityInfo(name, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun refreshDevice() {
        val on = getSystemService(PowerManager::class.java).isInteractive
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        Island.updateDevice { copy(screenOn = on, locked = locked, landscape = landscape) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshDevice()
        overlay?.onConfigurationChanged()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        shutDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutDown()
        super.onDestroy()
    }

    private fun shutDown() {
        val current = overlay ?: return
        overlay = null
        current.detach()
        // Or what was open would open by itself once the service is back.
        Island.collapse()
        system?.stop()
        system = null
        unregisterReceiver(screen)
        _running.value = false
    }

    companion object {
        /** What is on the screen, while the service is on. */
        internal var overlay: IslandOverlay? = null
            private set

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}
