package app.materialisland.overlay

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.materialisland.island.Chronometer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Equalizer bars that settle to dots when paused. */
@Composable
fun Waveform(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val level by animateFloatAsState(if (playing) 1f else 0f, tween(300), label = "level")
    val phase = if (playing) {
        rememberInfiniteTransition(label = "wave").animateFloat(
            0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1_600, easing = LinearEasing), RepeatMode.Restart),
            label = "phase",
        )
    } else {
        null
    }
    Canvas(modifier) {
        val bars = 4
        val bar = size.width / (bars * 2 - 1)
        repeat(bars) { i ->
            // Whole multiples of the phase, so the loop has no seam.
            val t = phase?.value ?: 0f
            val wave = abs(sin(t * (1 + i % 2) + i * 1.3f)) * 0.6f + abs(sin(t * (3 - i % 2) + i)) * 0.4f
            val h = (bar + (size.height - bar) * (0.2f + 0.8f * wave) * level).coerceAtLeast(bar)
            drawRoundRect(color, Offset(i * bar * 2, (size.height - h) / 2), Size(bar, h), CornerRadius(bar / 2))
        }
    }
}

@Composable
fun Picture(bitmap: Bitmap, size: Dp, shape: Shape, modifier: Modifier = Modifier) {
    Image(
        remember(bitmap) { bitmap.asImageBitmap() },
        contentDescription = null,
        modifier = modifier.size(size).clip(shape),
        contentScale = ContentScale.Crop,
    )
}

/** A button whose corners tighten as it is pressed. */
@Composable
fun MorphButton(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    container: Color = LocalIslandColors.current.raised,
    contentColor: Color = LocalIslandColors.current.content,
    enabled: Boolean = true,
    restCorner: Dp = 28.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 10.dp else restCorner, bouncy(true), label = "corner")
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Box(
        modifier
            .height(56.dp)
            .clip(shape)
            .background(container)
            .clickable(interactions, ripple(color = contentColor), enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) contentColor else contentColor.copy(alpha = 0.38f),
        ) { content() }
    }
}

/**
 * A thick slider with its icon inside, in the style of the system volume panel. While it is dragged it is where
 * the finger is, even if [value] only knows a few steps or can't follow.
 */
@Composable
fun FatSlider(
    value: Float,
    onChange: (Float) -> Unit,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIslandColors.current
    val change by rememberUpdatedState(onChange)
    var held by remember { mutableStateOf<Float?>(null) }
    val shown by animateFloatAsState((held ?: value).coerceIn(0f, 1f), bouncy(false), label = "slider")
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.raised)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
                setProgress { change(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) { detectTapGestures { change((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { held = null }, onDragCancel = { held = null }) { pointer, _ ->
                    pointer.consume()
                    val at = (pointer.position.x / size.width).coerceIn(0f, 1f)
                    held = at
                    change(at)
                }
            },
    ) {
        Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
            // Never shorter than the icon it carries.
            val width = 56.dp.toPx() + (size.width - 56.dp.toPx()) * shown
            drawRoundRect(colors.accent, size = Size(width, size.height), cornerRadius = CornerRadius(20.dp.toPx()))
        }
        // The slider fills from the left in every language, so its icon must not turn around either.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Icon(icon, null, Modifier.align(AbsoluteAlignment.CenterLeft).absolutePadding(left = 16.dp).size(24.dp), colors.onAccent)
        }
    }
}

/** Current text of a running count, updated on the second. */
@Composable
fun chronometerText(c: Chronometer): String {
    var now by remember(c) { mutableLongStateOf(c.stoppedAt ?: System.currentTimeMillis()) }
    LaunchedEffect(c) {
        while (c.stoppedAt == null) {
            now = System.currentTimeMillis()
            val elapsed = if (c.countsDown) c.baseMs - now else now - c.baseMs
            val intoSecond = Math.floorMod(elapsed, 1000L)
            delay((if (c.countsDown) intoSecond else 1000 - intoSecond).coerceAtLeast(20))
        }
    }
    val ms = if (c.countsDown) c.baseMs - now else now - c.baseMs
    // A count down reaches zero at zero, not a second early.
    val seconds = if (c.countsDown) -Math.floorDiv(-ms, 1000L) else Math.floorDiv(ms, 1000L)
    return formatSeconds(seconds)
}

/**
 * How much of a ring a running count fills: what is left of a count down, or the seconds of the
 * current minute, like a clock's hand, for a count that has no end.
 */
@Composable
fun chronometerFraction(c: Chronometer): Float {
    var now by remember(c) { mutableLongStateOf(c.stoppedAt ?: System.currentTimeMillis()) }
    LaunchedEffect(c) {
        while (c.stoppedAt == null) {
            now = System.currentTimeMillis()
            delay(200)
        }
    }
    return if (c.countsDown) {
        if (c.totalMs > 0) ((c.baseMs - now).toFloat() / c.totalMs).coerceIn(0f, 1f) else 0f
    } else {
        Math.floorMod(now - c.baseMs, 60_000L) / 60_000f
    }
}

fun formatSeconds(total: Long): String {
    val sign = if (total < 0) "-" else ""
    val s = abs(total)
    return if (s >= 3600) {
        "%s%d:%02d:%02d".format(sign, s / 3600, s / 60 % 60, s % 60)
    } else {
        "%s%d:%02d".format(sign, s / 60, s % 60)
    }
}

/** Playback position that moves while [playing], a few times a second. */
@Composable
fun mediaPosition(media: app.materialisland.island.Media): Long {
    var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(media.playing, media.positionAt) {
        now = SystemClock.elapsedRealtime()
        while (media.playing) {
            delay(200)
            now = SystemClock.elapsedRealtime()
        }
    }
    return media.positionNow(now)
}
