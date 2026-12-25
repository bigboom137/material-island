package app.materialisland.overlay

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.materialisland.island.CloudiveTask
import app.materialisland.island.Island
import app.materialisland.island.LiveItem
import app.materialisland.island.Media
import app.materialisland.island.Notice
import app.materialisland.island.NoticeAction
import app.materialisland.island.NoticeKind
import app.materialisland.island.Presentation
import app.materialisland.island.Torch
import app.materialisland.service.CloudiveLink
import app.materialisland.service.NotificationService
import app.materialisland.sources.TorchControl

/** Open islands span the screen on phones and stop growing on anything wider. */
@Composable
fun openWidth(max: Dp = 420.dp): Dp {
    val g = LocalGeometry.current
    return with(LocalDensity.current) { minOf((g.windowWidth - 2 * g.margin).toDp(), max) }
}

/** Space beside everything in an open island, enough to clear its round corners. */
val OPEN_EDGE = 24.dp

/** Space around what is below the camera row. */
val OpenPadding = PaddingValues(start = OPEN_EDGE, end = OPEN_EDGE, top = 14.dp, bottom = OPEN_EDGE)

/** Colour rising from the bottom edge. The top stays plain, so the camera blends in. */
fun Modifier.glow(color: Color) = background(
    Brush.verticalGradient(0.3f to color.copy(alpha = 0f), 1f to color.copy(alpha = 0.24f * color.alpha)),
)

/** The colour an open item glows in. */
@Composable
fun Presentation.glowColor(): Color {
    val accent = LocalIslandColors.current.accent
    val item = (this as? Presentation.Expanded)?.item
    return when {
        item is Media -> item.accentOr(accent)
        item is CloudiveTask -> when (item.phase) {
            CloudiveTask.Phase.PAUSED, CloudiveTask.Phase.YOUR_TURN -> Amber
            CloudiveTask.Phase.DONE -> Green
            else -> Sky
        }
        item !is Notice || item.kind == NoticeKind.MESSAGE -> accent.copy(alpha = 0f)
        item.kind == NoticeKind.CALL -> Green
        item.kind == NoticeKind.TIMER -> Amber
        else -> item.accentOr(accent)
    }
}

@Composable
fun PeekContent(notice: Notice) {
    val width = openWidth()
    Column(Modifier.width(width)) {
        CameraRow(width, lead = { AppName(notice) }, trail = { Age(notice.sentAt) })
        Row(
            Modifier.padding(OpenPadding),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NoticePicture(notice, 48.dp)
            TitleAndText(notice.title, notice.text, textLines = 2, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun ExpandedContent(item: LiveItem, onTyping: (Boolean) -> Unit) {
    when (item) {
        is Media -> ExpandedMedia(item)
        is Notice -> ExpandedNotice(item, onTyping)
        is Torch -> ExpandedTorch(item)
        is CloudiveTask -> ExpandedCloudive(item)
    }
}

@Composable
private fun ExpandedMedia(media: Media) {
    val colors = LocalIslandColors.current
    val accent = media.accentOr(colors.accent)
    val onAccent = if (accent.luminance() > 0.4f) Color(0xFF16161A) else Color.White
    val width = openWidth()
    Column(Modifier.width(width)) {
        CameraRow(
            width,
            lead = { Caption(media.appName) },
            trail = { Waveform(media.playing, accent, Modifier.size(20.dp, 16.dp)) },
        )
        Column(
            Modifier.padding(OpenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (media.art != null) {
                    Picture(media.art, 72.dp, RoundedCornerShape(20.dp))
                } else {
                    Badge(72.dp, colors.raised) { Icon(Icons.Rounded.MusicNote, null, tint = accent) }
                }
                TitleAndText(media.title, media.artist, textLines = 1, modifier = Modifier.weight(1f), large = true)
            }
            // Time runs left to right in every language's media controls.
            if (media.durationMs > 0) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Scrubber(media, accent) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MorphButton(media.controls::previous, "Previous", Modifier.weight(1f), enabled = media.canSkipPrevious) {
                    Icon(Icons.Rounded.SkipPrevious, null, Modifier.size(28.dp))
                }
                MorphButton(
                    media.controls::playPause,
                    if (media.playing) "Pause" else "Play",
                    Modifier.weight(1.5f),
                    container = accent,
                    contentColor = onAccent,
                    restCorner = if (media.playing) 18.dp else 28.dp,
                ) {
                    Icon(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(30.dp))
                }
                MorphButton(media.controls::next, "Next", Modifier.weight(1f), enabled = media.canSkipNext) {
                    Icon(Icons.Rounded.SkipNext, null, Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
private fun Scrubber(media: Media, accent: Color) {
    val colors = LocalIslandColors.current
    val latest by rememberUpdatedState(media)
    // Where the finger is, while it is down. Negative means not scrubbing.
    var scrub by remember { mutableFloatStateOf(-1f) }
    val position = mediaPosition(media)
    val played = position.toFloat() / media.durationMs
    val fraction = if (scrub >= 0) scrub else played
    val shownMs = if (scrub >= 0) (scrub * media.durationMs).toLong() else position
    val seek = { to: Float -> latest.controls.seekTo((to.coerceIn(0f, 1f) * latest.durationMs).toLong()) }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .semantics {
                    contentDescription = "Position"
                    progressBarRangeInfo = ProgressBarRangeInfo(played, 0f..1f)
                    if (media.canSeek) setProgress { seek(it); true }
                }
                .then(
                    if (!media.canSeek) {
                        Modifier
                    } else {
                        Modifier
                            .pointerInput(Unit) { detectTapGestures { seek(it.x / size.width) } }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragEnd = { seek(scrub); scrub = -1f },
                                    onDragCancel = { scrub = -1f },
                                ) { change, _ ->
                                    change.consume()
                                    scrub = (change.position.x / size.width).coerceIn(0f, 1f)
                                }
                            }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            LinearWavyProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                color = accent,
                trackColor = colors.raised,
                amplitude = { if (media.playing && scrub < 0) 1f else 0f },
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption(formatSeconds(shownMs / 1000))
            Caption(formatSeconds(media.durationMs / 1000))
        }
    }
}

@Composable
private fun ExpandedNotice(notice: Notice, onTyping: (Boolean) -> Unit) {
    val context = LocalContext.current
    val colors = LocalIslandColors.current
    val width = openWidth()
    var replying by remember { mutableStateOf<NoticeAction?>(null) }
    var failed by remember { mutableStateOf(false) }
    // The keyboard needs the room while a reply is being written.
    val photo = rememberPhoto(notice.photo).takeIf { replying == null }
    val room = rememberNoticeRoom(hasPhoto = photo != null, hasBar = notice.progress != null || notice.indeterminate)
    val text = notice.longText ?: notice.text
    DisposableEffect(replying != null) {
        onTyping(replying != null)
        onDispose { onTyping(false) }
    }

    Column(Modifier.width(width)) {
        CameraRow(width, lead = { AppName(notice) }, trail = { NoticeCorner(notice) })
        Column(
            Modifier.padding(OpenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                // Beside a long text the picture would float in the middle of nowhere.
                verticalAlignment = if (text.length > 140 || text.count { it == '\n' } > 2) Alignment.Top else Alignment.CenterVertically,
            ) {
                NoticePicture(notice, 56.dp)
                TitleAndText(
                    notice.title, text,
                    textLines = if (replying != null) minOf(room.textLines, 4) else room.textLines,
                    modifier = Modifier.weight(1f), titleLines = 2,
                )
                if (notice.chronometer != null) {
                    Text(
                        chronometerText(notice.chronometer),
                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (notice.kind == NoticeKind.CALL) Green else Amber,
                    )
                }
            }
            if (photo != null && room.photoDp > 0) PhotoView(photo, notice.photo?.description, room.photoDp.dp)
            if (notice.progress != null && notice.track != null) {
                TrackBar(notice.track, notice.progress, notice.accentOr(colors.accent))
            } else if (notice.progress != null) {
                LinearWavyProgressIndicator(
                    progress = { notice.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = notice.accentOr(colors.accent),
                    trackColor = colors.raised,
                )
            } else if (notice.indeterminate) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = notice.accentOr(colors.accent),
                    trackColor = colors.raised,
                )
            }
            // An update may have brought a newer version of the action, and withdrawn this one.
            val reply = replying?.let { old -> notice.actions.firstOrNull { it.reply?.resultKey == old.reply?.resultKey } ?: old }
            if (reply != null) {
                ReplyField(
                    hint = reply.reply?.label?.toString() ?: "Reply",
                    onSend = { text ->
                        failed = !NotificationService.run(context, reply, text)
                        if (!failed) Island.collapse()
                    },
                )
                if (failed) Text("Not sent. Open the app to reply.", color = Red, style = MaterialTheme.typography.bodyMedium)
            } else if (notice.actions.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    notice.actions.forEach { action ->
                        ActionButton(action, Modifier.weight(1f)) {
                            if (action.reply != null) {
                                replying = action
                            } else {
                                NotificationService.run(context, action)
                                // Only the demo call has no intent to end it.
                                if (action.intent == null) Island.remove(notice.key)
                                // Mute and speaker are for during a call, and may be wanted again.
                                val inCall = notice.kind == NoticeKind.CALL && !notice.incomingCall && action.style == NoticeAction.Style.NORMAL
                                if (notice.kind == NoticeKind.MESSAGE || notice.kind == NoticeKind.CALL && !inCall) Island.collapse()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeCorner(notice: Notice) {
    when {
        notice.incomingCall -> if (notice.text.isBlank()) Caption("Incoming call")
        // Navigation apps tend to repeat it in the title.
        notice.shortText != null && notice.shortText !in notice.title && notice.shortText !in notice.text -> Label(notice.shortText, notice.accentOr(LocalIslandColors.current.accent))
        notice.progress != null -> Caption("${(notice.progress * 100).toInt()}%")
        notice.kind == NoticeKind.MESSAGE -> Age(notice.sentAt)
    }
}

@Composable
private fun ActionButton(action: NoticeAction, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalIslandColors.current
    val (container, content) = when (action.style) {
        NoticeAction.Style.NORMAL -> colors.raised to colors.content
        NoticeAction.Style.ACCEPT -> Green to Color(0xFF00390F)
        NoticeAction.Style.DECLINE -> Red to Color(0xFF410002)
    }
    MorphButton(onClick, action.title, modifier.height(48.dp), container, content) {
        when (action.style) {
            NoticeAction.Style.NORMAL -> Text(
                action.title,
                Modifier.padding(horizontal = 10.dp),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            NoticeAction.Style.ACCEPT -> Icon(Icons.Rounded.Call, null)
            NoticeAction.Style.DECLINE -> Icon(Icons.Rounded.CallEnd, null)
        }
    }
}

@Composable
private fun ReplyField(hint: String, onSend: (String) -> Unit) {
    val colors = LocalIslandColors.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val field = rememberTextFieldState()
    val send = { if (field.text.isNotBlank()) onSend(field.text.trim().toString()) }
    LaunchedEffect(Unit) {
        focus.requestFocus()
        // The window only just became focusable; the keyboard ignores requests until it is focused.
        repeat(5) {
            kotlinx.coroutines.delay(80)
            keyboard?.show()
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            field,
            Modifier
                .weight(1f)
                .focusRequester(focus)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.raised)
                .padding(horizontal = 18.dp, vertical = 13.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.content, textDirection = TextDirection.Content),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            onKeyboardAction = { send() },
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 3),
            decorator = { inner ->
                Box {
                    if (field.text.isEmpty()) {
                        Text(hint, color = colors.muted, style = MaterialTheme.typography.bodyLarge)
                    }
                    inner()
                }
            },
        )
        MorphButton(
            { send() }, "Send", Modifier.size(48.dp),
            container = colors.accent, contentColor = colors.onAccent, enabled = field.text.isNotBlank(),
        ) { Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(22.dp)) }
    }
}

@Composable
private fun ExpandedTorch(torch: Torch) {
    val context = LocalContext.current
    val control = remember { TorchControl(context) }
    val width = openWidth(320.dp)
    Column(Modifier.width(width)) {
        CameraRow(width, lead = { Caption("Flashlight") }, trail = {})
        Row(
            Modifier.padding(OpenPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (torch.maxLevel > 1) {
                FatSlider(
                    value = (torch.level - 1f) / (torch.maxLevel - 1),
                    onChange = { control.setLevel(1 + Math.round(it * (torch.maxLevel - 1))) },
                    icon = Icons.Rounded.FlashlightOn,
                    label = "Flashlight brightness",
                    modifier = Modifier.weight(1f),
                )
                MorphButton({ control.set(false) }, "Turn off", Modifier.size(width = 64.dp, height = 48.dp)) {
                    Icon(Icons.Rounded.FlashlightOff, null)
                }
            } else {
                MorphButton({ control.set(false) }, "Turn off", Modifier.weight(1f)) { Text("Turn off") }
            }
        }
    }
}

@Composable
private fun ExpandedCloudive(task: CloudiveTask) {
    val colors = LocalIslandColors.current
    val phase = task.phase
    val width = openWidth()
    Column(Modifier.width(width)) {
        CameraRow(
            width,
            lead = { Caption("Cloudive") },
            trail = {
                if (phase == CloudiveTask.Phase.LISTENING) Waveform(task.speaking, Sky, Modifier.size(20.dp, 16.dp))
            },
        )
        Column(Modifier.padding(OpenPadding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (task.icon != null) {
                    Picture(task.icon, 56.dp, CircleShape)
                } else {
                    Badge(56.dp, colors.raised) { Icon(Icons.Rounded.Cloud, null, tint = Sky) }
                }
                // It says something new every few seconds, too often to jump from one to the next.
                Crossfade(task.text, Modifier.weight(1f), label = "status") { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (phase == CloudiveTask.Phase.THINKING || phase == CloudiveTask.Phase.ACTING) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth(), color = Sky, trackColor = colors.raised)
            }
            if (phase != CloudiveTask.Phase.DONE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton("Stop", Modifier.weight(1f), Red, Color(0xFF410002)) { CloudiveLink.stop() }
                    if (task.canCarryOn) {
                        TextButton("Carry on", Modifier.weight(1f), Sky, Color(0xFF00344F)) { CloudiveLink.carryOn() }
                    }
                    TextButton(if (phase == CloudiveTask.Phase.LISTENING) "Type" else "Message", Modifier.weight(1f)) {
                        Island.collapse()
                        CloudiveLink.ask()
                    }
                }
            }
        }
    }
}

@Composable
private fun TextButton(
    text: String,
    modifier: Modifier,
    container: Color = LocalIslandColors.current.raised,
    content: Color = LocalIslandColors.current.content,
    onClick: () -> Unit,
) = MorphButton(onClick, text, modifier.height(48.dp), container, content) {
    Text(
        text,
        Modifier.padding(horizontal = 10.dp),
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun AppName(notice: Notice) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
) {
    // Without a picture of its own, the notice already shows this icon large.
    if (notice.appIcon != null && notice.largeIcon != null) Picture(notice.appIcon, 18.dp, CircleShape)
    Caption(notice.appName)
}

@Composable
private fun NoticePicture(notice: Notice, size: Dp) {
    val colors = LocalIslandColors.current
    when {
        notice.largeIcon != null -> Picture(
            notice.largeIcon, size,
            // Faces go in a soft shape; turn arrows and thumbnails would lose their corners.
            if (notice.kind == NoticeKind.MESSAGE || notice.kind == NoticeKind.CALL) {
                MaterialShapes.Cookie12Sided.toShape()
            } else {
                RoundedCornerShape(14.dp)
            },
        )
        notice.kind == NoticeKind.CALL -> Badge(size, Green.copy(alpha = 0.2f)) {
            Icon(Icons.Rounded.Call, null, tint = Green)
        }
        notice.appIcon != null -> Picture(notice.appIcon, size, CircleShape)
        notice.kind == NoticeKind.TIMER -> Badge(size, Amber.copy(alpha = 0.2f)) {
            Icon(Icons.Rounded.Timer, null, tint = Amber)
        }
        else -> Badge(size, colors.raised) { Icon(Icons.Rounded.Notifications, null, tint = colors.accent) }
    }
}

@Composable
private fun Badge(size: Dp, color: Color, content: @Composable () -> Unit) = Box(
    Modifier.size(size).clip(MaterialShapes.Cookie12Sided.toShape()).background(color),
    contentAlignment = Alignment.Center,
) { content() }

@Composable
private fun TitleAndText(
    title: String,
    text: String,
    textLines: Int,
    modifier: Modifier = Modifier,
    titleLines: Int = 1,
    large: Boolean = false,
) {
    val type = MaterialTheme.typography
    val colors = LocalIslandColors.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            style = (if (large) type.titleLarge else type.titleMedium).copy(
                fontWeight = FontWeight.SemiBold,
                // By its own language and not the phone's.
                textDirection = TextDirection.Content,
            ),
            color = colors.content,
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (text.isNotBlank()) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                color = colors.muted,
                maxLines = textLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun Caption(text: String, color: Color = LocalIslandColors.current.muted) = Text(
    text,
    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
    color = color,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)
