package app.materialisland.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.materialisland.island.IslandSettings

private enum class SetupStep { WELCOME, FIT, ACCESS }

/** First run: line up with the camera, then turn on the two permissions. */
@Composable
fun SetupFlow(s: IslandSettings, access: Access, update: Update, onDone: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(SetupStep.WELCOME) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (step) {
            SetupStep.WELCOME -> Welcome(
                s,
                onNext = { step = SetupStep.FIT },
                // Settings from this phone know where its camera is.
                onLoad = rememberLoading(update) { samePhone -> step = if (samePhone) SetupStep.ACCESS else SetupStep.FIT },
            )
            SetupStep.FIT -> FitScreen(
                s, update,
                onBack = { step = SetupStep.WELCOME },
                onDone = { step = SetupStep.ACCESS },
                firstRun = true,
            )
            SetupStep.ACCESS -> {
                BackHandler { step = SetupStep.FIT }
                AccessStep(access, onDone)
            }
        }
    }
}

@Composable
private fun SetupPage(footer: @Composable () -> Unit, content: @Composable () -> Unit) = Column(
    Modifier.fillMaxHeight().safeDrawingPadding().widthIn(max = 560.dp).padding(horizontal = 24.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) { content() }
    footer()
}

@Composable
private fun Welcome(s: IslandSettings, onNext: () -> Unit, onLoad: () -> Unit) = SetupPage(
    footer = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Button(onNext, Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                Text("Get started", style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onLoad, Modifier.heightIn(min = 48.dp)) { Text("I have saved settings") }
        }
    },
) {
    PhonePreview(s)
    Title(
        "Material Island",
        "Music, calls, timers and messages appear around your front camera, and leave when they are done.",
    )
    Text(
        "First you'll show the app where your camera is and how big it is. Then you'll turn on two permissions.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AccessStep(access: Access, onDone: () -> Unit) = SetupPage(
    footer = {
        if (access.accessibility && access.notifications) {
            Button(onDone, Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                Text("Finish", style = MaterialTheme.typography.titleMedium)
            }
        } else {
            TextButton(onDone, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Text("Do this later") }
        }
    },
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Step 3 of 3", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Title("Turn on the island", "Nothing leaves your phone: the app has no internet access.")
    }
    AccessCards(access)
}

@Composable
private fun Title(title: String, detail: String) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold))
    Text(detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The two permissions and whether each is granted. After setup, [onlyMissing] is about one that got lost. */
@Composable
fun AccessCards(access: Access, onlyMissing: Boolean = false) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!access.accessibility || !onlyMissing) AccessCard(
            access.accessibility,
            Icons.Rounded.Accessibility,
            "Accessibility service",
            if (access.stuck) {
                "It says it is on, but it has stopped. Turn it off and on again there."
            } else if (onlyMissing) {
                "The island cannot be drawn without it. Android turns it off when the app is force stopped."
            } else {
                "Lets the island draw over the status bar and other apps. It cannot read your screen."
            },
            if (access.stuck) "Open" else "Turn on",
            context::openAccessibilitySettings,
        )
        if (!access.notifications || !onlyMissing) AccessCard(
            access.notifications,
            Icons.Rounded.Notifications,
            "Notification access",
            "Brings in music, calls, timers and messages.",
            "Allow",
            context::openNotificationAccess,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !(access.accessibility && access.notifications)) {
            Column(Modifier.padding(horizontal = 8.dp)) {
                Text(
                    "Switch greyed out? Open App info, tap the menu in the corner, then \"Allow restricted settings\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(context::openAppInfo) { Text("App info") }
            }
        }
    }
}

@Composable
private fun AccessCard(
    done: Boolean,
    icon: ImageVector,
    title: String,
    detail: String,
    action: String,
    onClick: () -> Unit,
) = Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceBright) {
    Row(
        Modifier.fillMaxWidth().padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconBadge(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Texts(title, detail)
            if (!done) Button(onClick) { Text(action) }
        }
        if (done) Icon(Icons.Rounded.CheckCircle, "Done", Modifier.size(28.dp), MaterialTheme.colorScheme.primary)
    }
}
