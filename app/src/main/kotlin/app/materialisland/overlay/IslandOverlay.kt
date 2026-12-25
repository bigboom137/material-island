package app.materialisland.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.materialisland.island.Gesture
import app.materialisland.island.GestureAction
import app.materialisland.island.Island
import app.materialisland.island.IslandSettings
import app.materialisland.island.IslandState
import app.materialisland.island.Presentation
import app.materialisland.island.SettingsStore
import app.materialisland.island.present
import app.materialisland.service.CloudiveLink
import app.materialisland.sources.phoneBattery
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Owns the island's two windows.
 *
 * The canvas is full width and never takes touches. It only resizes when the settings ask for a taller
 * quick panel, so springs run without the surface being reallocated under them. The touch window is invisible, follows the island's
 * bounds and hands its events to the canvas. Everything outside it stays usable.
 */
class IslandOverlay(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val canvasHeight: Int
        get() {
            val wanted = maxOf(
                CANVAS_HEIGHT_DP,
                panelHeightDp(SettingsStore.get(context).settings.value, context.resources.configuration.fontScale),
            )
            return (wanted * context.resources.displayMetrics.density).roundToInt()
                .coerceAtMost(windows.maximumWindowMetrics.bounds.height())
        }
    private val owner = OverlayOwner()
    private lateinit var scope: CoroutineScope

    private var cutout by mutableStateOf(Cutout(IntRect.Zero, isReal = false, IntSize.Zero))
    /** Set by the UI on every frame the island moves. Empty when hidden. */
    private var bounds by mutableStateOf(IntRect.Zero)

    /** A reply is being written, so the canvas has the keyboard. */
    private var typing = false

    private val session = TouchSession()
    private val canvas = CanvasView(context)
    private val touch = TouchView(context)

    private val canvasParams = params(LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_NOT_FOCUSABLE).apply {
        width = LayoutParams.MATCH_PARENT
        height = canvasHeight
        title = "Island"
        softInputMode = LayoutParams.SOFT_INPUT_ADJUST_NOTHING
    }
    private val touchParams = params(
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
    ).apply {
        @SuppressLint("RtlHardcoded") // x is measured from the left in every language.
        gravity = Gravity.TOP or Gravity.LEFT
        width = 1
        height = 1
        title = "Island touch"
    }

    private fun params(flags: Int) = LayoutParams(
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP
        layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
    }

    fun attach() {
        scope = MainScope()
        owner.start()
        canvas.apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            addView(
                ComposeView(context).apply {
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                    setContent {
                        IslandRoot(
                            cutout = cutout,
                            touch = session,
                            onBounds = { bounds = it },
                            onTyping = ::setTyping,
                        )
                    }
                },
            )
        }
        windows.addView(canvas, canvasParams)
        windows.addView(touch, touchParams)

        scope.launch { watchFullscreen() }
        scope.launch { watchBattery() }
        scope.launch {
            SettingsStore.get(context).settings.collect {
                fitCanvas()
                // The button that ends it goes away with the island.
                if (!it.enabled && awake) awake = false
            }
        }
        scope.launch {
            snapshotFlow { bounds }.conflate().collect {
                fitTouchWindow(it)
                // While a spring runs, following at a coarser rate than the display is plenty.
                delay(48)
            }
        }
        scope.launch {
            combine(Island.state, SettingsStore.get(context).settings) { state, settings ->
                val shown = present(state, settings)
                Triple(shown, settings, state.open != IslandState.Open.NONE && !shown.isOpen)
            }
                .distinctUntilChanged()
                .collect { (it, settings, nothingOpen) ->
                    val hidden = it == Presentation.Hidden
                    // What was open went out of view. It must not spring back later, or keep messages away until
                    // then. A call that came in while hidden, as with the screen off, opens once it can be seen.
                    if (nothingOpen && (!hidden || touch.visibility == View.VISIBLE)) Island.collapse()
                    touch.visibility = if (hidden) View.GONE else View.VISIBLE
                    touch.describe(it, settings)
                }
        }
    }

    /** The user can change the display size while we run. */
    fun onConfigurationChanged() {
        fitCanvas()
        // The camera may be somewhere else now, or a different size, even where the insets stay the same.
        canvas.requestApplyInsets()
    }

    private fun fitCanvas() {
        if (canvasParams.height == canvasHeight) return
        canvasParams.height = canvasHeight
        if (canvas.isAttachedToWindow) windows.updateViewLayout(canvas, canvasParams)
    }

    fun detach() {
        scope.cancel()
        main.removeCallbacks(comeBack)
        main.removeCallbacks(takeTouches)
        windows.removeViewImmediate(touch)
        windows.removeViewImmediate(canvas)
        owner.stop()
    }

    /**
     * The overlay sits above the status bar, so its own insets never mention it. The window
     * metrics do, but nothing announces a change, hence the slow poll while the screen is on and it matters.
     */
    private suspend fun watchFullscreen() {
        val matters = SettingsStore.get(context).settings.map { it.enabled && (it.hideInFullscreen || it.batteryRing) }
        combine(Island.state.map { it.device }, matters) { device, always ->
            // Sideways it always does: an empty island takes no touches from a video or game.
            Triple(device.screenOn && (always || device.landscape), device.landscape, device.foregroundPkg)
        }
            .distinctUntilChanged()
            .collectLatest { (watch) ->
                while (watch) {
                    delay(150)
                    val bars = windows.currentWindowMetrics.windowInsets
                    Island.updateDevice { copy(fullscreen = !bars.isVisible(WindowInsets.Type.statusBars())) }
                    delay(850)
                }
            }
    }

    private suspend fun watchBattery() {
        combine(Island.state, SettingsStore.get(context).settings) { state, settings -> settings.enabled && settings.batteryRing && state.device.screenOn }
            .distinctUntilChanged()
            .collectLatest { watch ->
                if (watch) context.phoneBattery().collect { Island.updateDevice { copy(battery = it) } }
            }
    }

    // Making room for Cloudive.

    private val main = Handler(Looper.getMainLooper())
    private val comeBack = Runnable { setAway(false) }
    private val takeTouches = Runnable { letThrough(null) }

    /** Cloudive is touching the screen, or did a moment ago, so a touch next to the island may not be the user's. */
    private var guestTouching = false
    private var guestTouchedAt = 0L

    /** Clears the island off the screen for a screenshot. It never stays away for long, whatever Cloudive does. */
    fun setAway(away: Boolean) {
        canvas.blank = away
        main.removeCallbacks(comeBack)
        if (away) main.postDelayed(comeBack, 5_000)
    }

    /**
     * Lets touches in [area] through to the app below until this is called with null.
     * Returns whether anything had to change for that.
     */
    fun letThrough(area: Rect?): Boolean {
        main.removeCallbacks(takeTouches)
        if (area == null) {
            if (guestTouching) guestTouchedAt = SystemClock.uptimeMillis()
            guestTouching = false
        } else {
            guestTouching = true
            main.postDelayed(takeTouches, 10_000)
        }
        val slack = (12 * context.resources.displayMetrics.density).toInt()
        val inTheWay = area != null && touch.visibility == View.VISIBLE &&
            Rect(bounds.left, bounds.top, bounds.right, bounds.bottom).apply { inset(-slack, -slack) }.let { Rect.intersects(it, area) }
        val flag = LayoutParams.FLAG_NOT_TOUCHABLE
        val flags = if (inTheWay) touchParams.flags or flag else touchParams.flags and flag.inv()
        if (flags == touchParams.flags) return false
        touchParams.flags = flags
        if (touch.isAttachedToWindow) windows.updateViewLayout(touch, touchParams)
        return true
    }

    /** Runs [then] once the island has been drawn as it now is. */
    fun afterDrawn(then: () -> Unit) {
        val run = inTime(then)
        canvas.viewTreeObserver.registerFrameCommitCallback { main.post(run) }
        canvas.invalidate()
    }

    /** Runs [then] once the system has been told about a change to the touch window. */
    fun afterLayout(then: () -> Unit) {
        val run = inTime(then)
        val frames = Choreographer.getInstance()
        // The first comes before the views are laid out, and the second after.
        frames.postFrameCallback { frames.postFrameCallback { run.run() } }
    }

    /** Runs [then] only once, and in a second at the latest: no frames come while the screen is off. */
    private fun inTime(then: () -> Unit): Runnable {
        var pending = true
        val run = Runnable {
            if (pending) {
                pending = false
                then()
            }
        }
        main.postDelayed(run, 1_000)
        return run
    }

    private fun fitTouchWindow(b: IntRect) {
        if (touchParams.x == b.left && touchParams.y == b.top &&
            touchParams.width == b.width && touchParams.height == b.height
        ) {
            return
        }
        touchParams.x = b.left
        touchParams.y = b.top
        touchParams.width = b.width.coerceAtLeast(1)
        touchParams.height = b.height.coerceAtLeast(1)
        if (touch.isAttachedToWindow) windows.updateViewLayout(touch, touchParams)
    }

    /** Whether the screen stays on for the user. The window asks for that, so it ends with the service. */
    var awake = false
        set(value) {
            field = value
            val flag = LayoutParams.FLAG_KEEP_SCREEN_ON
            canvasParams.flags = if (value) canvasParams.flags or flag else canvasParams.flags and flag.inv()
            if (canvas.isAttachedToWindow) windows.updateViewLayout(canvas, canvasParams)
        }

    /** The canvas only takes focus while a reply is being typed; otherwise it would steal it from the app below. */
    private fun setTyping(typing: Boolean) {
        this.typing = typing
        val flag = LayoutParams.FLAG_NOT_FOCUSABLE
        val flags = if (typing) canvasParams.flags and flag.inv() else canvasParams.flags or flag
        if (flags == canvasParams.flags) return
        canvasParams.flags = flags
        canvas.acceptFocus(typing)
        if (canvas.isAttachedToWindow) windows.updateViewLayout(canvas, canvasParams)
    }

    /** Compose claims the insets listener of its own view, so the insets are read one level up. */
    private inner class CanvasView(context: Context) : FrameLayout(context) {
        init {
            acceptFocus(false)
        }

        /** Draws nothing, while everything on it goes on as it was. */
        var blank = false
            set(value) {
                field = value
                invalidate()
            }

        override fun dispatchDraw(canvas: Canvas) {
            if (!blank) super.dispatchDraw(canvas)
        }

        /** Without this, any hardware key press highlights the island. */
        fun acceptFocus(accept: Boolean) {
            descendantFocusability = if (accept) FOCUS_AFTER_DESCENDANTS else FOCUS_BLOCK_DESCENDANTS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) listenForBack(accept)
        }

        private var backCallback: Any? = null

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        private fun listenForBack(listen: Boolean) {
            val dispatcher = findOnBackInvokedDispatcher() ?: return
            (backCallback as OnBackInvokedCallback?)?.let(dispatcher::unregisterOnBackInvokedCallback)
            backCallback = if (listen) {
                OnBackInvokedCallback { Island.collapse() }
                    .also { dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it) }
            } else {
                null
            }
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (typing && event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) Island.collapse()
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        /** Touching another app takes the focus; touching the keyboard does not. */
        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (!hasWindowFocus && typing) Island.collapse()
        }

        override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
            cutout = windows.detectCutout(insets)
            return super.dispatchApplyWindowInsets(insets)
        }
    }

    private inner class TouchView(context: Context) : View(context) {
        private val canvasOrigin = IntArray(2)
        private val actionIds = mutableListOf<Int>()
        private var shown: Presentation = Presentation.Hidden
        private var downY = 0f

        init {
            // Otherwise a hardware key shows where it is.
            defaultFocusHighlightEnabled = false
        }

        /**
         * Screen readers skip windows that take no touches, so they never see the canvas. This view
         * speaks for it: one description, and an action for each thing the island offers.
         */
        fun describe(p: Presentation, settings: IslandSettings) {
            shown = p
            contentDescription = p.spokenText()
            setOnClickListener { p.perform(Gesture.TAP, context, settings) }
            val tap = p.actionFor(Gesture.TAP, settings).takeUnless { it == GestureAction.NOTHING }
            ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_CLICK, tap?.label, null)
            actionIds.forEach { ViewCompat.removeAccessibilityAction(this, it) }
            actionIds.clear()
            p.spokenActions(context, settings).take(MAX_SPOKEN_ACTIONS).forEach { (label, run) ->
                actionIds += ViewCompat.addAccessibilityAction(this, label) { _, _ -> run(); true }
            }
        }

        @SuppressLint("ClickableViewAccessibility") // Clicks from services arrive through the listener above.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                if (guestTouching || event.eventTime - guestTouchedAt < 500) return false
                // Keyboard touches count as outside too. While typing, losing focus is what closes us.
                if (!typing && Island.state.value.open != IslandState.Open.NONE) Island.collapse()
                return false
            }
            // Meant for what is below, and only here because the system was slow to let it through.
            // A finger has a device. It may be pressing Stop.
            if (event.deviceId < 0 && guestTouching && touchParams.flags and LayoutParams.FLAG_NOT_TOUCHABLE != 0) {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) CloudiveLink.caught()
                return true
            }
            if (event.actionMasked == MotionEvent.ACTION_DOWN) CloudiveLink.touched()
            // This window moves during a gesture, so only the raw position can be trusted.
            canvas.getLocationOnScreen(canvasOrigin)
            if (event.actionMasked == MotionEvent.ACTION_DOWN) session.spent = false
            val forwarded = MotionEvent.obtain(event)
            forwarded.offsetLocation(
                event.rawX - canvasOrigin[0] - event.x,
                event.rawY - canvasOrigin[1] - event.y,
            )
            canvas.dispatchTouchEvent(forwarded)
            forwarded.recycle()

            // The system takes over quick pulls from the top edge, sometimes before a single move
            // arrives. The cancel still says how far the finger got.
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> downY = event.rawY
                MotionEvent.ACTION_CANCEL -> {
                    val pulled = (event.rawY - downY) / resources.displayMetrics.density
                    if (pulled > PULL_DISTANCE.value && !session.spent) {
                        shown.perform(Gesture.SWIPE_DOWN, context, SettingsStore.get(context).settings.value)
                    }
                }
            }
            return true
        }
    }

    private companion object {
        const val CANVAS_HEIGHT_DP = 480
        /** Android keeps room for 32. */
        const val MAX_SPOKEN_ACTIONS = 24
    }
}

/** The bits of an activity that Compose needs from its host. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry

    fun start() {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
