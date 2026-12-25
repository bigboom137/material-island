package app.materialisland.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.materialisland.island.SettingsStore
import app.materialisland.ui.MainActivity
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Turns the island on and off from Android's quick settings. */
class IslandTile : TileService() {
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        setAdded(this, true)
        scope?.cancel()
        scope = MainScope().also {
            it.launch { combine(SettingsStore.get(this@IslandTile).settings, IslandService.running, ::Pair).collect { show() } }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
    }

    override fun onDestroy() {
        scope?.cancel()
        super.onDestroy()
    }

    override fun onTileAdded() = setAdded(this, true)

    override fun onTileRemoved() = setAdded(this, false)

    override fun onClick() {
        // Without the service there is nothing to turn on, and the app says how to get it.
        if (IslandService.running.value) SettingsStore.get(this).update { copy(enabled = !enabled) } else openApp()
    }

    private fun show() {
        val tile = qsTile ?: return
        val running = IslandService.running.value
        val on = running && SettingsStore.get(this).settings.value.enabled
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (on) "On" else if (running) "Off" else "Tap to set up"
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // Before Android 14 there is no other.
    private fun openApp() {
        // On its first page, whatever was open before: that is where it says what is missing.
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        // Android does not say whether the tile is there. A backup must not carry this to another phone.
        private fun marker(context: Context) = File(context.noBackupFilesDir, "tile")

        fun isAdded(context: Context) = marker(context).exists()

        fun setAdded(context: Context, added: Boolean) {
            marker(context).run { if (added) createNewFile() else delete() }
        }
    }
}
