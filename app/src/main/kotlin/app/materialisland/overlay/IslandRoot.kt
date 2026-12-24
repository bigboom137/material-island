package app.materialisland.overlay

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialisland.island.Island
import app.materialisland.island.IslandSettings
import app.materialisland.island.LiveItem
import app.materialisland.island.Presentation
import app.materialisland.island.SettingsStore
import app.materialisland.island.present
import kotlin.math.abs
import kotlinx.coroutines.launch

val LocalIslandColors = staticCompositionLocalOf<IslandColors> { error("Outside the island") }
val LocalGeometry = staticCompositionLocalOf<IslandGeometry> { error("Outside the island") }

/** The whole overlay. [onBounds] receives the area that should take touches. */
@Composable
fun IslandRoot(cutout: Cutout, onBounds: (IntRect) -> Unit, onTyping: (Boolean) -> Unit) {
    val store = SettingsStore.get(LocalContext.current)
    val settings by store.settings.collectAsStateWithLifecycle()
    val state by Island.state.collectAsStateWithLifecycle()
    val presentation = remember(state, settings) { present(state, settings) }

    AppTheme(dark = true, lively = settings.lively) {
        val density = LocalDensity.current
        var windowWidth by remember { mutableStateOf(0) }
        val geometry = remember(windowWidth, cutout, settings, density) {
            IslandGeometry.of(windowWidth, cutout.corrected(settings.camera), settings, density.density)
        }
        val colors = islandColors(settings.style, MaterialTheme.colorScheme)
        CompositionLocalProvider(
            LocalGeometry provides geometry,
            LocalIslandColors provides colors,
            LocalContentColor provides colors.content,
        ) {
            Box(Modifier.fillMaxSize().onSizeChanged { windowWidth = it.width }) {
                if (windowWidth > 0) IslandScene(presentation, settings, geometry, onBounds, onTyping)
            }
        }
    }
}

@Composable
private fun IslandScene(
    presentation: Presentation,
    settings: IslandSettings,
    geometry: IslandGeometry,
    onBounds: (IntRect) -> Unit,
    onTyping: (Boolean) -> Unit,
) {
    val hidden = presentation == Presentation.Hidden
    // While hiding, keep drawing what was there so it can shrink away.
    var lastShown by remember { mutableStateOf<Presentation>(Presentation.Idle) }
    // Idle draws nothing either: the island grows out of the camera and disappears back into it.
    val drawn = !hidden && presentation != Presentation.Idle
    val appear by animateFloatAsState(if (drawn) 1f else 0f, bouncy(settings.lively), label = "appear")
    // Once it is gone, let go of it, or its animations would run on unseen.
    val gone by remember { derivedStateOf { appear <= 0.01f } }
    val shown = when {
        !hidden -> presentation
        gone -> Presentation.Idle
        else -> lastShown
    }
    LaunchedEffect(shown) { lastShown = shown }
    LaunchedEffect(hidden) { if (hidden) onTyping(false) }

    val second = (shown as? Presentation.Compact)?.second
    var lastSecond by remember { mutableStateOf<LiveItem?>(null) }
    LaunchedEffect(second) { if (second != null) lastSecond = second }
    val split by animateFloatAsState(if (second != null) 1f else 0f, bouncy(settings.lively), label = "split")

    val touchArea = remember { TouchArea() }
    LaunchedEffect(hidden, second != null) {
        touchArea.hidden = hidden
        touchArea.split = second != null
        onBounds(touchArea.rect())
    }

    Layout(
        content = {
            Box(
                Modifier
                    .graphicsLayer {
                        val scale = (0.4f + 0.6f * split) * appear.coerceAtLeast(0f)
                        scaleX = scale
                        scaleY = scale
                        alpha = (split * 2f * appear).coerceIn(0f, 1f)
                    }
                    .onGloballyPositioned {
                        touchArea.bubble = IntRect(it.positionInWindow().round(), it.size)
                        onBounds(touchArea.rect())
                    },
            ) {
                (second ?: lastSecond)?.takeIf { split > 0.01f }?.let { Bubble(it) }
            }
            Pill(shown, settings, geometry, appear = { appear }, onTyping, onPlaced = {
                touchArea.pill = it
                onBounds(touchArea.rect())
            })
        },
        modifier = Modifier.fillMaxSize(),
    ) { (bubbleNode, pillNode), constraints ->
        val pill = pillNode.measure(Constraints(maxWidth = geometry.windowWidth - 2 * geometry.margin))
        val bubble = bubbleNode.measure(Constraints(maxWidth = geometry.height, maxHeight = geometry.height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val left = geometry.left(pill.width)
            // The bubble slides out from behind the pill.
            val travel = 6.dp.toPx() + bubble.width
            val bubbleX = if (geometry.anchor == Anchor.END) {
                left - travel * split
            } else {
                left + pill.width - bubble.width + travel * split
            }
            bubble.place(IntOffset(bubbleX.toInt(), geometry.top))
            pill.place(IntOffset(left, geometry.top))
        }
    }
}

private class TouchArea {
    var hidden = true
    var split = false
    var pill = IntRect.Zero
    var bubble = IntRect.Zero

    fun rect(): IntRect = when {
        hidden -> IntRect.Zero
        split && !bubble.isEmpty -> IntRect(
            minOf(pill.left, bubble.left), minOf(pill.top, bubble.top),
            maxOf(pill.right, bubble.right), maxOf(pill.bottom, bubble.bottom),
        )
        else -> pill
    }
}

@Composable
private fun Bubble(item: LiveItem) {
    val colors = LocalIslandColors.current
    val size = with(LocalDensity.current) { LocalGeometry.current.height.toDp() }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.surface)
            .clickable(onClickLabel = "Expand", role = Role.Button) { Island.expand(item.key) },
        contentAlignment = Alignment.Center,
    ) {
        BubbleGlyph(item)
    }
}

@Composable
private fun Pill(
    shown: Presentation,
    settings: IslandSettings,
    geometry: IslandGeometry,
    appear: () -> Float,
    onTyping: (Boolean) -> Unit,
    onPlaced: (IntRect) -> Unit,
) {
    val colors = LocalIslandColors.current
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(shown)
    val prefs by rememberUpdatedState(settings)
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(if (pressed) 1f else 0f, bouncy(settings.lively), label = "press")
    val pull = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    val buzz = { type: HapticFeedbackType -> if (prefs.haptics) haptics.performHapticFeedback(type) }
    val tap = {
        buzz(HapticFeedbackType.ContextClick)
        current.tap(prefs)
    }
    val swipe = { total: Offset ->
        // Small, because there is hardly any screen above the island to swipe into.
        val threshold = 8 * density
        val vertical = abs(total.y) > abs(total.x)
        val p = current
        when {
            maxOf(abs(total.x), abs(total.y)) < threshold -> Unit
            vertical && total.y > 0 -> p.pullDown()
            vertical -> when (p) {
                is Presentation.Compact -> if (p.item is LiveItem) Island.dismiss(p.item.key) else Island.clearFlash()
                is Presentation.Peek -> Island.clearFlash()
                is Presentation.Expanded, Presentation.Panel -> Island.collapse()
                else -> Unit
            }
            p is Presentation.Peek -> Island.clearFlash()
            else -> Island.cycle(if (total.x < 0) 1 else -1, prefs)
        }
    }

    Box(
        Modifier
            .onGloballyPositioned { onPlaced(IntRect(it.positionInWindow().round(), it.size)) }
            // Outside the layer, so the camera still takes gestures while nothing is drawn.
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onLongPress = {
                        if (current is Presentation.Idle || current is Presentation.Compact) {
                            buzz(HapticFeedbackType.LongPress)
                            Island.openPanel()
                        }
                    },
                    onTap = { tap() },
                )
            }
            .pointerInput(Unit) {
                var total = Offset.Zero
                var done = false
                val settle = { scope.launch { pull.animateTo(Offset.Zero, bouncy(true)) } }
                detectDragGestures(
                    onDragStart = {
                        total = Offset.Zero
                        done = false
                    },
                    onDragCancel = { settle() },
                    onDragEnd = {
                        settle()
                        if (!done) swipe(total)
                    },
                ) { change, amount ->
                    change.consume()
                    total += amount
                    // The system claims long pulls from the top edge for itself, so act before it does.
                    if (!done && total.y > PULL_DISTANCE.toPx() && total.y > abs(total.x)) {
                        done = true
                        swipe(total)
                    }
                    // Follows the finger with resistance, so it feels attached to the camera.
                    scope.launch { pull.snapTo(Offset(total.x * 0.12f, (total.y * 0.12f).coerceAtLeast(-8f))) }
                }
            }
            .graphicsLayer {
                val scale = appear().coerceAtLeast(0f) * (1f + 0.04f * press)
                scaleX = scale
                scaleY = scale
                alpha = (appear() * 2f).coerceIn(0f, 1f)
                translationX = pull.value.x
                translationY = pull.value.y
                val camera = geometry.holeCenter - geometry.left(size.width.toInt())
                transformOrigin = TransformOrigin(
                    (camera / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f),
                    geometry.height / 2f / size.height.coerceAtLeast(1f),
                )
            }
            .shadow(if (shown is Presentation.Compact || shown == Presentation.Idle) 0.dp else 12.dp, PillShape)
            .clip(PillShape)
            .background(colors.surface)
            .semantics {
                contentDescription = shown.spokenText()
                onClick { tap(); true }
            },
    ) {
        Morph(shown, settings.lively) { target -> IslandContent(target, onTyping) }
    }
}

/** How far down counts as pulling the island open. */
val PULL_DISTANCE = 14.dp

val PillShape = RoundedCornerShape(38.dp)

/**
 * Springs between the sizes of successive contents while they blur past each other.
 * AnimatedContent would do most of this, but it does not animate content that resizes itself.
 */
@Composable
fun Morph(target: Presentation, lively: Boolean, content: @Composable (Presentation) -> Unit) {
    val targetKey = contentKey(target)
    val latest = remember { mutableMapOf<String, Presentation>() }
    latest[targetKey] = target
    val transition = updateTransition(targetKey, label = "morph")
    val keys = remember { mutableStateListOf(targetKey) }
    if (targetKey !in keys) keys.add(targetKey)
    if (transition.currentState == targetKey && !transition.isRunning && keys.size > 1) {
        keys.removeAll { it != targetKey }
        latest.keys.retainAll(setOf(targetKey))
    }

    Layout(
        modifier = Modifier.animateContentSize(bouncySize(lively), Alignment.TopCenter),
        content = {
            keys.forEach { itemKey ->
                key(itemKey) {
                    val visible by transition.animateFloat(
                        transitionSpec = {
                            if (itemKey == targetState) tween(240, delayMillis = 60) else tween(110)
                        },
                        label = "content",
                    ) { if (it == itemKey) 1f else 0f }
                    Box(
                        Modifier.graphicsLayer {
                            alpha = visible
                            val scale = 0.92f + 0.08f * visible
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            val blur = (1f - visible) * 10.dp.toPx()
                            renderEffect = if (blur > 0.5f) BlurEffect(blur, blur) else null
                        },
                    ) { content(latest[itemKey] ?: target) }
                }
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val main = placeables[keys.indexOf(targetKey).coerceIn(placeables.indices)]
        layout(main.width, main.height) {
            placeables.forEach { it.place((main.width - it.width) / 2, 0) }
        }
    }
}

private fun contentKey(p: Presentation) = when (p) {
    Presentation.Hidden, Presentation.Idle -> "idle"
    is Presentation.Compact -> "compact:${p.item.key}"
    is Presentation.Peek -> "peek:${p.notice.key}"
    is Presentation.Expanded -> "expanded:${p.item.key}"
    Presentation.Panel -> "panel"
}

@Composable
fun IslandContent(p: Presentation, onTyping: (Boolean) -> Unit) {
    when (p) {
        Presentation.Hidden, Presentation.Idle -> IdleContent()
        is Presentation.Compact -> CompactContent(p.item)
        is Presentation.Peek -> PeekContent(p.notice)
        is Presentation.Expanded -> ExpandedContent(p.item, onTyping)
        Presentation.Panel -> PanelContent()
    }
}

fun <T> bouncy(lively: Boolean): FiniteAnimationSpec<T> =
    spring(if (lively) 0.68f else Spring.DampingRatioNoBouncy, if (lively) 420f else 500f)

private fun bouncySize(lively: Boolean): FiniteAnimationSpec<IntSize> = spring(
    if (lively) 0.72f else Spring.DampingRatioNoBouncy,
    if (lively) 380f else 500f,
    IntSize.VisibilityThreshold,
)
