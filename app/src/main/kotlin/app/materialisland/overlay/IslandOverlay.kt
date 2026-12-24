package app.materialisland.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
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
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.materialisland.island.Island
import app.materialisland.island.IslandState
import app.materialisland.island.Presentation
import app.materialisland.island.SettingsStore
import app.materialisland.island.present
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

/** Where the front camera is, in window pixels. */
data class Cutout(val rect: Rect, val isReal: Boolean)

/**
 * Owns the island's two windows.
 *
 * The canvas is full width, never takes touches and never resizes, so springs run without the
 * surface being reallocated under them. The touch window is invisible, follows the island's
 * bounds and hands its events to the canvas. Everything outside it stays usable.
 */
class IslandOverlay(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val canvasHeight get() = (CANVAS_HEIGHT_DP * context.resources.displayMetrics.density).roundToInt()
    private val owner = OverlayOwner()
    private lateinit var scope: CoroutineScope

    private var cutout by mutableStateOf(Cutout(Rect(), isReal = false))
    /** Set by the UI on every frame the island moves. Empty when hidden. */
    private var bounds by mutableStateOf(IntRect.Zero)

    /** A reply is being written, so the canvas has the keyboard. */
    private var typing = false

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
        scope.launch {
            snapshotFlow { bounds }.conflate().collect {
                fitTouchWindow(it)
                // While a spring runs, following at a coarser rate than the display is plenty.
                delay(48)
            }
        }
        scope.launch {
            combine(Island.state, SettingsStore.get(context).settings, ::present)
                .distinctUntilChanged()
                .collect {
                    val hidden = it == Presentation.Hidden
                    // Whatever was open must not spring back when the island returns.
                    if (hidden && touch.visibility == View.VISIBLE) Island.collapse()
                    touch.visibility = if (hidden) View.GONE else View.VISIBLE
                    touch.describe(it)
                }
        }
    }

    /** The user can change the display size while we run. */
    fun onConfigurationChanged() {
        if (canvasParams.height == canvasHeight) return
        canvasParams.height = canvasHeight
        if (canvas.isAttachedToWindow) windows.updateViewLayout(canvas, canvasParams)
    }

    fun detach() {
        scope.cancel()
        windows.removeViewImmediate(touch)
        windows.removeViewImmediate(canvas)
        owner.stop()
    }

    /**
     * The overlay sits above the status bar, so its own insets never mention it. The window
     * metrics do, but nothing announces a change, hence the slow poll while the screen is on.
     */
    private suspend fun watchFullscreen() {
        Island.state
            .map { Triple(it.device.screenOn, it.device.landscape, it.device.foregroundPkg) }
            .distinctUntilChanged()
            .collectLatest { (screenOn) ->
                while (screenOn) {
                    delay(150)
                    val bars = windows.currentWindowMetrics.windowInsets
                    Island.updateDevice { copy(fullscreen = !bars.isVisible(WindowInsets.Type.statusBars())) }
                    delay(850)
                }
            }
    }

    private fun findCutout(insets: WindowInsets) {
        val screen = windows.currentWindowMetrics.bounds
        val hole = insets.displayCutout?.let { cutout ->
            val exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                cutout.cutoutPath?.let { path ->
                    RectF().also { path.computeBounds(it, true) }.let { Rect().apply { it.round(this) } }
                }
            } else {
                null
            }
            // The path covers every cutout; only trust it when it describes the top one.
            exact?.takeIf { !it.isEmpty && Rect.intersects(it, cutout.boundingRectTop) && it.height() < screen.height() / 4 }
                ?: cutout.boundingRectTop.takeIf { !it.isEmpty }
        }
        cutout = if (hole != null) {
            Cutout(hole, isReal = true)
        } else {
            val bar = windows.currentWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
            val center = screen.width() / 2
            Cutout(Rect(center, bar / 2, center, bar / 2), isReal = false)
        }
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
            findCutout(insets)
            return super.dispatchApplyWindowInsets(insets)
        }
    }

    private inner class TouchView(context: Context) : View(context) {
        private val canvasOrigin = IntArray(2)
        private val actionIds = mutableListOf<Int>()
        private var shown: Presentation = Presentation.Hidden
        private var downY = 0f

        /**
         * Screen readers skip windows that take no touches, so they never see the canvas. This view
         * speaks for it: one description, and an action for each thing the island offers.
         */
        fun describe(p: Presentation) {
            shown = p
            contentDescription = p.spokenText()
            setOnClickListener { p.tap(SettingsStore.get(context).settings.value) }
            actionIds.forEach { ViewCompat.removeAccessibilityAction(this, it) }
            actionIds.clear()
            p.spokenActions(context).take(MAX_SPOKEN_ACTIONS).forEach { (label, run) ->
                actionIds += ViewCompat.addAccessibilityAction(this, label) { _, _ -> run(); true }
            }
        }

        @SuppressLint("ClickableViewAccessibility") // Clicks from services arrive through the listener above.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                // Keyboard touches count as outside too. While typing, losing focus is what closes us.
                if (!typing && Island.state.value.open != IslandState.Open.NONE) Island.collapse()
                return false
            }
            // This window moves during a gesture, so only the raw position can be trusted.
            canvas.getLocationOnScreen(canvasOrigin)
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
                    if (pulled > PULL_DISTANCE.value) shown.pullDown()
                }
            }
            return true
        }
    }

    private companion object {
        const val CANVAS_HEIGHT_DP = 480
        const val MAX_SPOKEN_ACTIONS = 6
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
