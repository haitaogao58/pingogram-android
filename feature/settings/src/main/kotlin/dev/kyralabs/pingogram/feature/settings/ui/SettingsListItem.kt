package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSegmentedListItem as SegmentedListItem
import dev.kyralabs.pingogram.core.ui.glass.GlassRowShape
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass

// Stage 4.1: rows are fallback glass (GlassSampling.Fallback) — sampling
// the aurora behind full-width text rows fringed the edge and embossed
// the glyphs (owner screenshot); the tint, sheen and rim stay.
// Every settings row is Material's segmented list item with its title in `titleMedium` (owner decision 2026-11-19,
// docs/DESIGN_SYSTEM.md §6 "Settings rows"): the list item sets its headline's style itself, so these set it again
// inside, and a row that adapts the style (user content, numbers) adapts `titleMedium`. Summaries keep the list item's
// `bodyMedium` in `onSurfaceVariant`.

/** A settings row that shows only: [SegmentedListItem] with its [content] in `titleMedium`. */
@Suppress("LongParameterList") // Material's list item slots, passed through.
@Composable
internal fun SettingsListItem(
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = settingsRowColors(),
    content: @Composable () -> Unit,
) {
    SegmentedListItem(
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        modifier = modifier.clip(GlassRowShape).canonicalGlass(shape = GlassRowShape, tint = GlassTint.Row, sampling = GlassSampling.Fallback),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent, selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)),
    ) { RowTitle(content) }
}

/** A clickable settings row: [SegmentedListItem] with its [content] in `titleMedium`. */
@Suppress("LongParameterList") // Material's list item slots, passed through.
@Composable
internal fun SettingsListItem(
    onClick: () -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = settingsRowColors(),
    content: @Composable () -> Unit,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        modifier = modifier.clip(GlassRowShape).canonicalGlass(shape = GlassRowShape, tint = GlassTint.Row, sampling = GlassSampling.Fallback),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent, selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)),
    ) { RowTitle(content) }
}

/** A selectable settings row: [SegmentedListItem] with its [content] in `titleMedium`. */
@Suppress("LongParameterList") // Material's list item slots, passed through.
@Composable
internal fun SettingsListItem(
    selected: Boolean,
    onClick: () -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = settingsRowColors(),
    content: @Composable () -> Unit,
) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        modifier = modifier.clip(GlassRowShape).canonicalGlass(shape = GlassRowShape, tint = GlassTint.Row, sampling = GlassSampling.Fallback),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent, selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)),
    ) { RowTitle(content) }
}

@Composable
private fun RowTitle(content: @Composable () -> Unit) {
    ProvideTextStyle(MaterialTheme.typography.titleMedium, content)
}
