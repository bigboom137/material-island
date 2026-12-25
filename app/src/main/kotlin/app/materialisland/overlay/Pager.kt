package app.materialisland.overlay

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.materialisland.island.Presentation

/** Slides between what is showing and the item next to it, following the finger. */
class Pager {
    /** How far what is showing has been moved, in pixels. */
    var x by mutableFloatStateOf(0f)
        private set

    /** The item sliding in while dragging, or sliding out after the switch. */
    var other by mutableStateOf<Presentation?>(null)
        private set

    /** The side [other] is on: 1 for right, -1 for left. */
    var side by mutableIntStateOf(1)
        private set

    var dragging by mutableStateOf(false)

    /** Distance between the two, set when they are laid out. */
    var span = 0f

    fun drag(to: Float, next: Presentation) {
        other = next
        side = if (to < 0) 1 else -1
        x = if (span > 0) to.coerceIn(-span, span) else to
    }

    /** The two traded places: what was [other] is now showing, exactly where it already was. */
    fun switched(from: Presentation) {
        x += side * span
        side = -side
        other = from
    }

    fun clear() {
        x = 0f
        other = null
    }

    suspend fun settle() {
        animate(x, 0f, animationSpec = bouncy(false)) { value, _ -> x = value }
        other = null
    }
}

/** Shows that there is more to swipe to, and where in it this is. */
@Composable
fun PageDots(keys: List<String>, current: String?, modifier: Modifier = Modifier) {
    val alpha by animateFloatAsState(if (keys.size > 1 && current in keys) 1f else 0f, label = "dots")
    val colors = LocalIslandColors.current
    // In the order they are swiped through, which no language turns around.
    Row(modifier.graphicsLayer { this.alpha = alpha }, horizontalArrangement = Arrangement.Absolute.spacedBy(5.dp)) {
        keys.forEach { page ->
            key(page) {
                val width by animateDpAsState(if (page == current) 16.dp else 6.dp, label = "dot")
                Box(
                    Modifier
                        .size(width, 6.dp)
                        .clip(CircleShape)
                        .background(colors.content.copy(alpha = if (page == current) 0.9f else 0.35f)),
                )
            }
        }
    }
}
