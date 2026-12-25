package app.materialisland.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.materialisland.R
import app.materialisland.service.IslandTile

/** Offers the quick settings tile, until it is there. Before Android 13 only the user can add one. */
@Composable
fun TileOffer() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    var added by remember { mutableStateOf(IslandTile.isAdded(context)) }
    var refused by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { added = IslandTile.isAdded(context) }
    if (added) return
    Section("Quick settings") {
        LinkRow(
            "Add a tile for the island",
            // Android stops asking once it was turned down a few times.
            if (refused) "Not added. You can also edit Android's quick settings and drag it in" else "Turns it on and off from Android's quick settings",
        ) {
            context.requestTile {
                added = it
                refused = !it
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Context.requestTile(onAnswer: (added: Boolean) -> Unit) =
    getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(this, IslandTile::class.java),
        getString(R.string.app_name),
        Icon.createWithResource(this, R.drawable.ic_tile),
        mainExecutor,
    ) { result ->
        val added = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
            result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
        if (added) IslandTile.setAdded(this, true)
        onAnswer(added)
    }
