package app.materialisland.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** A titled stack of rows that reads as one card with hairline gaps. */
@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(title)
        Column(
            Modifier.clip(GroupShape),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

@Composable
fun SectionTitle(title: String) = Text(
    title,
    Modifier.padding(start = 12.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmallEmphasized,
    color = MaterialTheme.colorScheme.primary,
)

val GroupShape = RoundedCornerShape(28.dp)

@Composable
fun RowSurface(content: @Composable () -> Unit) = Surface(
    Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(6.dp),
    color = MaterialTheme.colorScheme.surfaceBright,
    content = content,
)

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    detail: String? = null,
    icon: ImageVector? = null,
    onChange: (Boolean) -> Unit,
) = RowSurface {
    Row(
        Modifier
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 72.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Texts(title, detail, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

/** A row that opens a page of its own. */
@Composable
fun NavRow(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) = RowSurface {
    Row(
        Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 80.dp)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon)
        Texts(title, detail, Modifier.weight(1f))
    }
}

@Composable
fun IconBadge(icon: ImageVector) = Box(
    Modifier
        .size(48.dp)
        .clip(MaterialShapes.Cookie9Sided.toShape())
        .background(MaterialTheme.colorScheme.primaryContainer),
    contentAlignment = Alignment.Center,
) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }

@Composable
fun InfoRow(title: String, detail: String) = RowSurface {
    Texts(title, detail, Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
}

@Composable
fun LinkRow(title: String, detail: String, icon: ImageVector? = null, onClick: () -> Unit) = RowSurface {
    Row(
        Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Texts(title, detail, Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SliderRow(title: String, value: Int, range: IntRange, unit: String, onChange: (Int) -> Unit) = RowSurface {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(
                "$value $unit",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // With a step for every value, a screen reader or keyboard always gets to the next one.
        val state = remember(range) { SliderState(value.toFloat(), range.last - range.first - 1, range.first.toFloat()..range.last.toFloat()) }
        state.value = value.toFloat()
        Slider(
            state,
            onValueChange = { onChange(it.roundToInt()) },
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = "$value $unit"
            },
            track = { SliderDefaults.Track(it, drawTick = { _, _ -> }) },
        )
    }
}

@Composable
fun <T> ChoiceRow(title: String, options: List<T>, selected: T, label: (T) -> String, onChange: (T) -> Unit) = RowSurface {
    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            options.forEachIndexed { index, option ->
                ToggleButton(
                    checked = option == selected,
                    onCheckedChange = { onChange(option) },
                    modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                ) {
                    // Large text would be cut off in a narrow button.
                    val largest = LocalTextStyle.current.fontSize
                    Text(label(option), maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = largest))
                }
            }
        }
    }
}

@Composable
fun Texts(title: String, detail: String?, modifier: Modifier = Modifier) = Column(modifier) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    if (detail != null) {
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

const val ASKS_PERMISSION = "Asks for a permission first"

/** The text of one choice in a sheet. */
@Composable
fun PickerText(label: String, detail: String?, modifier: Modifier = Modifier) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.bodyLarge)
    if (detail != null) {
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
