package app.materialisland.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import app.materialisland.island.Gesture
import app.materialisland.island.GestureAction
import app.materialisland.island.Island
import app.materialisland.island.IslandSettings
import app.materialisland.island.LiveItem
import app.materialisland.island.Media
import app.materialisland.island.Presentation
import app.materialisland.island.SettingsStore
import app.materialisland.island.neighbour
import app.materialisland.island.pages
import app.materialisland.island.present
import app.materialisland.island.showsBatteryRing
import kotlin.math.abs
import kotlinx.coroutines.launch

val LocalIslandColors = staticCompositionLocalOf<IslandColors> { error("Outside the island") }
val LocalGeometry = staticCompositionLocalOf<IslandGeometry> { error("Outside the island") }

/** One touch, from the finger going down until it lifts. */
class TouchSession {
    /** It has already done something, so however it goes on, that is no second gesture. */
    var spent = false
}

/** The whole overlay. [onBounds] receives the area that should take touches. */
@Composable
fun IslandRoot(cutout: Cutout, touch: TouchSession, onBounds: (IntRect) -> Unit, onTyping: (Boolean) -> Unit) {
    val store = SettingsStore.get(LocalContext.current)
    val settings by store.settings.collectAsStateWithLifecycle()
    val state by Island.state.collectAsStateWithLifecycle()
    val presentation = remember(state, settings) { present(state, settings) }
    val pages = remember(state, settings) { state.pages(settings).map { it.key } }
    val ring = remember(state, settings) { showsBatteryRing(state, settings) }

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
                if (settings.batteryRing && windowWidth > 0) BatteryRing(state.device.battery, ring)
                if (windowWidth > 0) IslandScene(presentation, pages, settings, geometry, touch, onBounds, onTyping)
            }
        }
    }
}

@Composable
private fun IslandScene(
    presentation: Presentation,
    pages: List<String>,
    settings: IslandSettings,
    geometry: IslandGeometry,
    touch: TouchSession,
    onBounds: (IntRect) -> Unit,
    onTyping: (Boolean) -> Unit,
) {
    val hidden = presentation == Presentation.Hidden
    // While hiding, keep drawing what was there so it can shrink away.
    var lastShown by remember { mutableStateOf<Presentation>(Presentation.Idle) }
    // Idle draws nothing either: the island grows out of the camera and disappears back into it.
    val drawn = !hidden && presentation != Presentation.Idle
    val appear by animateFloatAsState(if (drawn) 1f else 0f, bouncy(settings.lively && drawn), label = "appear")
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
    val split by animateFloatAsState(if (second != null) 1f else 0f, bouncy(settings.lively && second != null), label = "split")
    val apart by remember { derivedStateOf { split > 0.01f } }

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
                        val scale = (0.4f + 0.6f * split) * appear.coerceAtLeast(SMALLEST)
                        scaleX = scale
                        scaleY = scale
                        alpha = (split * 2f * appear).coerceIn(0f, 1f)
                    }
                    .onGloballyPositioned {
                        touchArea.bubble = IntRect(it.positionInWindow().round(), it.size)
                        onBounds(touchArea.rect())
                    },
            ) {
                (second ?: lastSecond)?.takeIf { apart }?.let { Bubble(it) }
            }
            Pill(shown, pages, settings, geometry, touch, appear = { appear }, onTyping, onPlaced = {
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
        AnimatedContent(
            item,
            transitionSpec = {
                (fadeIn() + scaleIn(initialScale = 0.5f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.5f))
            },
            contentAlignment = Alignment.Center,
            contentKey = { it.key },
            label = "bubble",
        ) { Box(contentAlignment = Alignment.Center) { BubbleGlyph(it) } }
    }
}

@Composable
private fun Pill(
    shown: Presentation,
    pages: List<String>,
    settings: IslandSettings,
    geometry: IslandGeometry,
    touch: TouchSession,
    appear: () -> Float,
    onTyping: (Boolean) -> Unit,
    onPlaced: (IntRect) -> Unit,
) {
    val colors = LocalIslandColors.current
    val density = LocalDensity.current.density
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    // Only open cards cast a shadow, and it grows with them.
    val lift by animateFloatAsState(if (shown.isOpen) 1f else 0f, label = "lift")
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(shown)
    val prefs by rememberUpdatedState(settings)
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(if (pressed) 1f else 0f, bouncy(settings.lively), label = "press")
    val pull = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val pager = remember { Pager() }
    // On the island and not in its content, so it blends from one item to the next.
    val glow by animateColorAsState(shown.glowColor().let { if (settings.glow) it else it.copy(alpha = 0f) }, label = "glow")

    val buzz = { type: HapticFeedbackType -> if (prefs.haptics) haptics.performHapticFeedback(type) }
    val run = { gesture: Gesture, feel: HapticFeedbackType ->
        val did = current.perform(gesture, context, prefs)
        if (did) buzz(feel)
        did
    }
    val swipe = { total: Offset ->
        val gesture = when {
            abs(total.y) > abs(total.x) -> when {
                // Small, because there is hardly any screen above the island to swipe into.
                abs(total.y) < 8 * density -> null
                total.y > 0 -> Gesture.SWIPE_DOWN
                else -> Gesture.SWIPE_UP
            }
            abs(total.x) < SWITCH_DISTANCE.value * density -> null
            total.x < 0 -> Gesture.SWIPE_LEFT
            else -> Gesture.SWIPE_RIGHT
        }
        if (gesture != null) run(gesture, HapticFeedbackType.ContextClick)
    }
    // Waiting for a second tap holds up the first, so only where there is something to wait for.
    val doubleTap = shown.actionFor(Gesture.DOUBLE_TAP, settings) != GestureAction.NOTHING

    Box(
        Modifier
            .onGloballyPositioned { onPlaced(IntRect(it.positionInWindow().round(), it.size)) }
            // Outside the layer, so the camera still takes gestures while nothing is drawn.
            .pointerInput(doubleTap) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                        }
                    },
                    onDoubleTap = if (doubleTap) ({ run(Gesture.DOUBLE_TAP, HapticFeedbackType.ContextClick) }) else null,
                    onLongPress = { if (run(Gesture.HOLD, HapticFeedbackType.LongPress)) touch.spent = true },
                    onTap = { run(Gesture.TAP, HapticFeedbackType.ContextClick) },
                )
            }
            .pointerInput(Unit) {
                var total = Offset.Zero
                var from = 0f
                val settle = { scope.launch { pull.animateTo(Offset.Zero, bouncy(false)) } }
                detectDragGestures(
                    onDragStart = {
                        total = Offset.Zero
                        from = pager.x
                        pager.dragging = true
                    },
                    onDragCancel = {
                        pager.dragging = false
                        settle()
                    },
                    onDragEnd = {
                        pager.dragging = false
                        settle()
                        when {
                            touch.spent -> Unit
                            pager.other == null -> swipe(total)
                            abs(pager.x) > SWITCH_DISTANCE.toPx() -> {
                                buzz(HapticFeedbackType.SegmentTick)
                                Island.cycle(pager.side, prefs)
                            }
                        }
                    },
                ) { change, amount ->
                    change.consume()
                    total += amount
                    val x = from + total.x
                    val next = if (!touch.spent && (pager.other != null || abs(total.x) > abs(total.y))) {
                        current.beside(if (x < 0) 1 else -1, prefs)
                    } else {
                        null
                    }
                    if (next != null) {
                        pager.drag(x, next)
                        return@detectDragGestures
                    }
                    // Went back past the middle, to a side with nothing to switch to.
                    pager.other?.let { pager.drag(0f, it) }
                    // The system claims long pulls from the top edge for itself, so act before it does.
                    if (!touch.spent && total.y > PULL_DISTANCE.toPx() && total.y > abs(total.x)) {
                        touch.spent = true
                        swipe(total)
                    }
                    // Follows the finger with resistance, so it feels attached to the camera.
                    scope.launch { pull.snapTo(Offset(total.x * 0.12f, (total.y * 0.12f).coerceAtLeast(-8f))) }
                }
            }
            .graphicsLayer {
                val scale = appear().coerceAtLeast(SMALLEST) * (1f + 0.04f * press)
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
            .graphicsLayer {
                shadowElevation = 12.dp.toPx() * lift
                shape = PillShape
                clip = true
            }
            .background(colors.surface)
            .glow(glow)
            .semantics {
                contentDescription = shown.spokenText()
                onClick { run(Gesture.TAP, HapticFeedbackType.ContextClick); true }
            },
    ) {
        Morph(shown, settings.lively, pager) { target -> IslandContent(target, onTyping) }
        PageDots(pages, (shown as? Presentation.Expanded)?.item?.key, Modifier.align(Alignment.BottomCenter).padding(bottom = 9.dp))
    }
}

/**
 * The scale of an island that isn't there. At exactly 0 Compose can't work out where in it a touch is,
 * and goes on failing at that after it has grown.
 */
private const val SMALLEST = 0.01f

/** How far down counts as pulling the island open. */
val PULL_DISTANCE = 14.dp

/** How far sideways counts as switching; less slides back. */
private val SWITCH_DISTANCE = 20.dp

/** What this would look like one item further on, or null when there is nothing to switch to. */
private fun Presentation.beside(step: Int, settings: IslandSettings): Presentation? {
    if (actionFor(if (step > 0) Gesture.SWIPE_LEFT else Gesture.SWIPE_RIGHT, settings) != GestureAction.SWITCH) return null
    val state = Island.state.value
    if (state.flash != null) return null
    val item = state.neighbour(step, settings) ?: return null
    return when (this) {
        is Presentation.Compact -> Presentation.Compact(item, null)
        is Presentation.Expanded -> Presentation.Expanded(item)
        else -> null
    }
}

val PillShape = RoundedCornerShape(38.dp)

/**
 * Springs between the sizes of successive contents while they blur past each other.
 * AnimatedContent would do most of this, but it does not animate content that resizes itself.
 * Items switched to through the [pager] slide instead.
 */
@Composable
fun Morph(target: Presentation, lively: Boolean, pager: Pager = remember { Pager() }, content: @Composable (Presentation) -> Unit) {
    val targetKey = contentKey(target)
    val latest = remember { mutableMapOf<String, Presentation>() }
    val previous = remember { mutableStateOf(target) }
    if (contentKey(previous.value) != targetKey) {
        if (pager.other?.let(::contentKey) == targetKey) pager.switched(previous.value) else pager.clear()
    }
    if (previous.value != target) previous.value = target
    latest[targetKey] = target
    LaunchedEffect(pager.dragging, targetKey) {
        if (!pager.dragging && pager.other != null) pager.settle()
    }
    val transition = updateTransition(targetKey, label = "morph")
    val keys = remember { mutableStateListOf(targetKey) }
    if (targetKey !in keys) keys.add(targetKey)
    if (transition.currentState == targetKey && !transition.isRunning && keys.size > 1) {
        keys.removeAll { it != targetKey }
        latest.keys.retainAll(setOf(targetKey))
    }
    val other = pager.other
    val otherKey = other?.let(::contentKey)
    if (other != null && otherKey != null && otherKey != targetKey) latest[otherKey] = other
    val drawn = if (otherKey == null || otherKey in keys) keys.toList() else keys + otherKey

    Layout(
        modifier = Modifier.animateContentSize(bouncySize(lively && target.isOpen), Alignment.TopCenter),
        content = {
            drawn.forEach { itemKey ->
                key(itemKey) {
                    val visible by transition.animateFloat(
                        transitionSpec = {
                            if (itemKey == targetState) tween(240, delayMillis = 60) else tween(110)
                        },
                        label = "content",
                    ) { if (it == itemKey) 1f else 0f }
                    Box(
                        Modifier.graphicsLayer {
                            val beside = pager.other
                            if (beside != null) {
                                // Side by side, like pages.
                                val isOther = itemKey == contentKey(beside)
                                translationX = pager.x + if (isOther) pager.side * pager.span else 0f
                                alpha = if (isOther || itemKey == targetKey) 1f else 0f
                                return@graphicsLayer
                            }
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
        val main = placeables[drawn.indexOf(targetKey).coerceIn(placeables.indices)]
        pager.span = placeables.maxOf { it.width } + 12.dp.toPx()
        layout(main.width, main.height) {
            placeables.forEach { it.place((main.width - it.width) / 2, 0) }
        }
    }
}

private fun contentKey(p: Presentation) = when (p) {
    Presentation.Hidden, Presentation.Idle -> "idle"
    is Presentation.Compact -> if (p.titled) "titled:${p.item.key}" else "compact:${p.item.key}"
    is Presentation.Peek -> "peek:${p.notice.key}"
    is Presentation.Expanded -> "expanded:${p.item.key}"
    Presentation.Panel -> "panel"
}

@Composable
fun IslandContent(p: Presentation, onTyping: (Boolean) -> Unit) {
    when (p) {
        Presentation.Hidden, Presentation.Idle -> IdleContent()
        is Presentation.Compact -> if (p.titled && p.item is Media) TitledMedia(p.item) else CompactContent(p.item)
        is Presentation.Peek -> PeekContent(p.notice)
        is Presentation.Expanded -> ExpandedContent(p.item, onTyping)
        Presentation.Panel -> PanelContent()
    }
}

val Presentation.isOpen
    get() = this is Presentation.Peek || this is Presentation.Expanded || this == Presentation.Panel

// Things bounce as they arrive. Leaving, they just settle, or closing would look like a wobble.

fun <T> bouncy(lively: Boolean): FiniteAnimationSpec<T> =
    spring(if (lively) 0.68f else Spring.DampingRatioNoBouncy, if (lively) 420f else 500f)

private fun bouncySize(lively: Boolean): FiniteAnimationSpec<IntSize> = spring(
    if (lively) 0.72f else Spring.DampingRatioNoBouncy,
    if (lively) 380f else 500f,
    IntSize.VisibilityThreshold,
)
