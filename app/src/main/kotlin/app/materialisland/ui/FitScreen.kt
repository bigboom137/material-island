package app.materialisland.ui

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.materialisland.island.CameraSpot
import app.materialisland.island.Island
import app.materialisland.island.IslandSettings
import app.materialisland.overlay.AppTheme
import app.materialisland.overlay.IslandPreview
import app.materialisland.overlay.detectCutout
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Lines the island up with the camera: first a ring to put around the lens, then the island's own
 * size. Changes are saved as they are made. Always light, because the lens itself is black.
 */
@Composable
fun FitScreen(s: IslandSettings, update: Update, onBack: () -> Unit, onDone: () -> Unit, firstRun: Boolean = false) {
    var sizing by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (sizing) sizing = false else onBack() }
    HoldUpright()
    DarkSystemIcons()
    LifecycleResumeEffect(Unit) {
        Island.updateDevice { copy(placing = true) }
        onPauseOrDispose { Island.updateDevice { copy(placing = false) } }
    }

    AppTheme(dark = false) {
        val activity = LocalActivity.current ?: return@AppTheme
        val configuration = LocalConfiguration.current
        val density = LocalDensity.current
        val windows = remember { activity.getSystemService(WindowManager::class.java) }
        val detected = remember(configuration) { windows.detectCutout(windows.maximumWindowMetrics.windowInsets) }
        // Everything is placed in screen coordinates; in split screen this window starts elsewhere.
        val origin = remember(configuration) { windows.currentWindowMetrics.bounds.let { IntOffset(it.left, it.top) } }
        val screen = detected.screen
        val byHand = s.camera?.takeIf { it.fits(screen.width, screen.height) }
        val spot = byHand ?: detected.toSpot(lensIfNone = with(density) { 24.dp.roundToPx() })
        val latest by rememberUpdatedState(spot)
        val dp = with(density) { 1.dp.toPx() } / screen.width

        val move = { x: Float, y: Float ->
            val from = latest
            update {
                copy(
                    camera = from.copy(
                        centerX = (from.centerX + x).coerceIn(0f, 1f),
                        centerY = (from.centerY + y).coerceIn(0f, 0.25f / from.aspect),
                    ),
                )
            }
        }
        val resize = { height: Float ->
            val from = latest
            val to = height.coerceIn(MIN_LENS * dp, MAX_LENS * dp)
            // Wide cutouts keep their proportions.
            update { copy(camera = from.copy(height = to, width = from.width * to / from.height)) }
        }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.primaryContainer)
                .pointerInput(sizing, screen) {
                    // The ring moves with the finger wherever it is, so the finger never covers the camera.
                    if (!sizing) {
                        detectDragGestures { change, amount ->
                            change.consume()
                            move(amount.x / screen.width, amount.y / screen.width)
                        }
                    }
                },
        ) {
            if (sizing) {
                val cutout = if (byHand == null) detected else detected.corrected(byHand)
                IslandPreview(cutout, s, Modifier.fillMaxSize().offset { IntOffset(-origin.x, -origin.y) })
            } else {
                Ring(spot, screen.width, Offset(origin.x.toFloat(), origin.y.toFloat()))
            }

            Surface(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
                    .navigationBarsPadding()
                    .widthIn(max = 560.dp)
                    .heightIn(max = maxHeight * 0.72f),
                shape = RoundedCornerShape(36.dp),
            ) {
                AnimatedContent(sizing, label = "step") { onSize ->
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        if (onSize) {
                            Heading(if (firstRun) "Step 2 of 3" else null, "Set the island's size", "This is how it looks when something is going on.")
                            Adjuster("Height", s.extraHeight.toFloat(), -8f..20f, 1f, signed(s.extraHeight)) {
                                update { copy(extraHeight = it.roundToInt()) }
                            }
                            Adjuster("Width", s.extraWidth.toFloat(), 0f..80f, 2f, signed(s.extraWidth)) {
                                update { copy(extraWidth = it.roundToInt()) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TextButton({ sizing = false }) { Text("Back") }
                                Wide(if (firstRun) "Continue" else "Done", Modifier.weight(1f), onDone)
                            }
                        } else {
                            Heading(
                                if (firstRun) "Step 1 of 3" else null,
                                "Where is your camera?",
                                "Drag anywhere to move the ring onto it, then match its size.",
                            )
                            Nudges { x, y -> move(x * 0.5f * dp, y * 0.5f * dp) }
                            Adjuster(
                                "Camera size", spot.height, MIN_LENS * dp..MAX_LENS * dp, 0.5f * dp,
                                "%.1f dp".format(spot.height / dp), resize,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (!detected.isReal) {
                                    TextButton({ update { copy(camera = null) }; sizing = true }) { Text("No camera hole") }
                                } else if (byHand != null) {
                                    TextButton({ update { copy(camera = null) } }) { Text("Reset") }
                                }
                                Wide("Continue", Modifier.weight(1f)) {
                                    // A ring the phone did not report only counts once it is saved.
                                    if (!detected.isReal) update { copy(camera = spot) }
                                    sizing = true
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val MIN_LENS = 8f
private const val MAX_LENS = 60f

private fun signed(dp: Int) = if (dp > 0) "+$dp dp" else "$dp dp"

@Composable
private fun Heading(step: String?, title: String, detail: String) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    if (step != null) {
        Text(step, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
    Text(detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Wide(text: String, modifier: Modifier, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 56.dp)) { Text(text, style = MaterialTheme.typography.titleMedium) }

/** The tint inside the ring shows wherever the lens does not reach, and the lines help centre it. */
@Composable
private fun Ring(spot: CameraSpot, screenWidth: Int, origin: Offset) {
    val line = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val center = Offset(spot.centerX * screenWidth, spot.centerY * screenWidth) - origin
        val hole = Size(spot.width * screenWidth, spot.height * screenWidth)
        val corner = CornerRadius(hole.height / 2)
        val topLeft = center - Offset(hole.width / 2, hole.height / 2)
        val gap = 10.dp.toPx()
        val reach = 44.dp.toPx()
        val faint = line.copy(alpha = 0.45f)
        val thin = 1.5.dp.toPx()
        for (side in listOf(-1, 1)) {
            val x = center.x + side * (hole.width / 2 + gap)
            drawLine(faint, Offset(x, center.y), Offset(x + side * reach, center.y), thin)
            val y = center.y + side * (hole.height / 2 + gap)
            drawLine(faint, Offset(center.x, y), Offset(center.x, y + side * reach), thin)
        }
        drawRoundRect(line.copy(alpha = 0.3f), topLeft, hole, corner)
        // Drawn outside the edge, so its inner side is exactly the size being set.
        val stroke = 3.dp.toPx()
        drawRoundRect(
            line,
            topLeft - Offset(stroke / 2, stroke / 2),
            Size(hole.width + stroke, hole.height + stroke),
            CornerRadius((hole.height + stroke) / 2),
            style = Stroke(stroke),
        )
    }
}

@Composable
private fun Nudges(move: (Float, Float) -> Unit) =
    // Physical directions, whichever way the language runs.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoldButton(Icons.Rounded.KeyboardArrowUp, "Move left", Modifier.weight(1f), turn = -90f) { move(-1f, 0f) }
            HoldButton(Icons.Rounded.KeyboardArrowUp, "Move up", Modifier.weight(1f)) { move(0f, -1f) }
            HoldButton(Icons.Rounded.KeyboardArrowDown, "Move down", Modifier.weight(1f)) { move(0f, 1f) }
            HoldButton(Icons.Rounded.KeyboardArrowUp, "Move right", Modifier.weight(1f), turn = 90f) { move(1f, 0f) }
        }
    }

@Composable
private fun Adjuster(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    nudge: Float,
    shown: String,
    onChange: (Float) -> Unit,
) = Column {
    val latest by rememberUpdatedState(value)
    val set = { to: Float -> onChange(to.coerceIn(range)) }
    Row(Modifier.fillMaxWidth()) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(shown, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        HoldButton(Icons.Rounded.Remove, "$title, smaller") { set(latest - nudge) }
        val state = remember(range) { SliderState(value.coerceIn(range), 0, range) }
        state.value = value.coerceIn(range)
        Slider(
            state,
            onValueChange = set,
            modifier = Modifier.weight(1f).semantics { contentDescription = title; stateDescription = shown },
        )
        HoldButton(Icons.Rounded.Add, "$title, larger") { set(latest + nudge) }
    }
}

/** One step per tap, and a stream of them while held. */
@Composable
private fun HoldButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    turn: Float = 0f,
    onStep: () -> Unit,
) {
    val step by rememberUpdatedState(onStep)
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        delay(400)
        while (true) {
            step()
            delay(40)
        }
    }
    FilledTonalIconButton({ step() }, modifier.heightIn(min = 48.dp), interactionSource = interactions) {
        Icon(icon, label, Modifier.rotate(turn))
    }
}

/** The camera is only at the top while the phone is upright. */
@SuppressLint("SourceLockedOrientationActivity")
@Composable
private fun HoldUpright() {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
}

/** This screen is light even when the rest of the app is dark. */
@Composable
private fun DarkSystemIcons() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val status = bars.isAppearanceLightStatusBars
        val navigation = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = true
        bars.isAppearanceLightNavigationBars = true
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}
