package app.materialisland.overlay

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import app.materialisland.island.IslandSettings
import app.materialisland.island.IslandState
import app.materialisland.island.Presentation
import app.materialisland.island.sampleItems
import kotlinx.coroutines.delay

/**
 * The closed island drawn inside the app, going through a few examples. Uses [cutout]'s coordinates.
 * With [ring], it also goes away now and then to show the battery ring, starting with that.
 */
@Composable
fun IslandPreview(cutout: Cutout, settings: IslandSettings, modifier: Modifier = Modifier, ring: Boolean = false) {
    val samples = remember { sampleItems() }
    var index by remember { mutableIntStateOf(if (ring) samples.size else 0) }
    LaunchedEffect(ring) {
        index = if (ring) samples.size else 0
        while (true) {
            delay(2_800)
            index = (index + 1) % (samples.size + if (ring) 1 else 0)
        }
    }
    val item = samples.getOrNull(index)
    val appear by animateFloatAsState(if (item != null) 1f else 0f, bouncy(settings.lively && item != null), label = "appear")
    val geometry = IslandGeometry.of(cutout.screen.width, cutout, settings, LocalDensity.current.density)
    AppTheme(dark = true, lively = settings.lively) {
        val colors = islandColors(settings.style, MaterialTheme.colorScheme)
        CompositionLocalProvider(
            LocalGeometry provides geometry,
            LocalIslandColors provides colors,
            LocalContentColor provides colors.content,
        ) {
            Layout(
                content = {
                    BatteryRing(SAMPLE_BATTERY, visible = ring && item == null)
                    Box(
                        Modifier
                            .graphicsLayer {
                                scaleX = appear
                                scaleY = appear
                                alpha = (appear * 2f).coerceIn(0f, 1f)
                            }
                            .clip(PillShape)
                            .background(colors.surface),
                    ) {
                        val shown = item?.let { Presentation.Compact(it, null) } ?: Presentation.Idle
                        Morph(shown, settings.lively) { IslandContent(it) {} }
                    }
                },
                modifier = modifier.clearAndSetSemantics {},
            ) { (ringNode, pillNode), constraints ->
                val behind = ringNode.measure(constraints)
                val pill = pillNode.measure(
                    Constraints(maxWidth = (geometry.windowWidth - 2 * geometry.margin).coerceAtLeast(0)),
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    behind.place(0, 0)
                    pill.place(geometry.left(pill.width), geometry.top)
                }
            }
        }
    }
}

private val SAMPLE_BATTERY = IslandState.Battery(72, charging = false)
