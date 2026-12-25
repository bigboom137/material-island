package app.materialisland.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialisland.island.IslandSettings
import app.materialisland.island.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

typealias Update = (IslandSettings.() -> IslandSettings) -> Unit

enum class Page { HOME, FIT, SHOWS, GESTURES, PANEL, LOOK, HIDING, APPS, ABOUT }

/** Setup until it has been finished once, then the settings. */
@Composable
fun App() {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val s by store.settings.collectAsStateWithLifecycle()
    val access = rememberAccess()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
        if (!s.setupDone) {
            SetupFlow(s, access, store::update) { store.update { copy(setupDone = true) } }
        } else {
            Pages(s, access, store::update)
        }
    }
}

@Composable
private fun Pages(s: IslandSettings, access: Access, update: Update) {
    // The page that is open, after the ones it was reached through.
    var path by rememberSaveable { mutableStateOf(listOf(Page.HOME)) }
    val shown = remember { SeekableTransitionState(path) }
    LaunchedEffect(path) { shown.animateTo(path) }
    val kept = rememberSaveableStateHolder()
    fun leave() {
        // Opened again, a page starts at its top. The one below is as it was left.
        kept.removeState(path.last())
        path = path.dropLast(1)
    }

    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled = path.size > 1) { swipe ->
        try {
            swipe.collect { shown.seekTo(it.progress, path.dropLast(1)) }
            leave()
        } catch (e: CancellationException) {
            scope.launch { shown.animateTo(path) }
            throw e
        }
    }

    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    rememberTransition(shown, "page").AnimatedContent(
        transitionSpec = {
            val side = if (targetState.size < initialState.size) -forward else forward
            (fadeIn() + slideInHorizontally { side * it / 8 }) togetherWith
                (fadeOut() + slideOutHorizontally { -side * it / 8 })
        },
        contentKey = { it.last() },
    ) { here ->
        val page = here.last()
        // A page on its way out can still be touched, and must not take the next one with it.
        val open = { next: Page -> if (path == here) path = here + next }
        val back = { if (path == here) leave() }
        kept.SaveableStateProvider(page) {
            when (page) {
                Page.HOME -> HomeScreen(s, access, update, open)
                Page.FIT -> FitScreen(s, update, onBack = back, onDone = back)
                Page.SHOWS -> ShowsPage(s, access, update, back)
                Page.APPS -> AppsPage(s, update, back)
                Page.LOOK -> LookPage(s, update, back)
                Page.HIDING -> HidingPage(s, update, back)
                Page.PANEL -> PanelPage(s, access, update, onGestures = { open(Page.GESTURES) }, back)
                Page.GESTURES -> GesturesPage(s, access, update, back)
                Page.ABOUT -> AboutPage(s, update, back)
            }
        }
    }
}
