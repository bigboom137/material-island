package app.materialisland.overlay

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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import app.materialisland.island.IslandSettings
import app.materialisland.island.Presentation
import app.materialisland.island.sampleItems
import kotlinx.coroutines.delay

/** The closed island drawn inside the app, going through a few examples. Uses [cutout]'s coordinates. */
@Composable
fun IslandPreview(cutout: Cutout, settings: IslandSettings, modifier: Modifier = Modifier) {
    val samples = remember { sampleItems() }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_800)
            index = (index + 1) % samples.size
        }
    }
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
                    Box(Modifier.clip(PillShape).background(colors.surface)) {
                        Morph(Presentation.Compact(samples[index], null), settings.lively) { IslandContent(it) {} }
                    }
                },
                modifier = modifier.clearAndSetSemantics {},
            ) { (pillNode), constraints ->
                val pill = pillNode.measure(
                    Constraints(maxWidth = (geometry.windowWidth - 2 * geometry.margin).coerceAtLeast(0)),
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    pill.place(geometry.left(pill.width), geometry.top)
                }
            }
        }
    }
}
