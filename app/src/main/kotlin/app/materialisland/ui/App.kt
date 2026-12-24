package app.materialisland.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialisland.island.IslandSettings
import app.materialisland.island.SettingsStore

typealias Update = (IslandSettings.() -> IslandSettings) -> Unit

enum class Page { HOME, FIT, SHOWS, GESTURES, PANEL, LOOK, HIDING, APPS }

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
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    val home = { page = Page.HOME }
    BackHandler(enabled = page != Page.HOME && page != Page.FIT) { home() }
    AnimatedContent(
        page,
        transitionSpec = {
            val side = if (targetState == Page.HOME) -1 else 1
            (fadeIn() + slideInHorizontally { side * it / 8 }) togetherWith
                (fadeOut() + slideOutHorizontally { -side * it / 8 })
        },
        label = "page",
    ) { shown ->
        when (shown) {
            Page.HOME -> HomeScreen(s, access, update) { page = it }
            Page.FIT -> FitScreen(s, update, onBack = home, onDone = home)
            Page.SHOWS -> ShowsPage(s, access, update, home)
            Page.APPS -> AppsPage(s, update, home)
            Page.LOOK -> LookPage(s, update, home)
            Page.HIDING -> HidingPage(s, update, home)
            Page.PANEL -> PanelPage(s, access, update, onGestures = { page = Page.GESTURES }, home)
            Page.GESTURES -> GesturesPage(s, access, update, home)
        }
    }
}
