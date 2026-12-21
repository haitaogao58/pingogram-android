package dev.kyralabs.pingogram.feature.settings.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSegmentedListItem as SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import dev.kyralabs.pingogram.core.ui.glass.GlassRowShape
import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical
import dev.kyralabs.pingogram.core.ui.glass.liquidGlass
import dev.kyralabs.pingogram.core.ui.theme.growInVertically
import top.yukonga.miuix.kmp.preference.ArrowPreference
import dev.kyralabs.pingogram.core.ui.theme.isAmoledBlack
import dev.kyralabs.pingogram.core.ui.theme.shrinkOutVertically

// The groups of rows on every settings screen (docs/DESIGN_SYSTEM.md §6, "Settings rows"): Material 3 Expressive
// segmented lists, each row its own container on `surface` (`surfaceContainer` with AMOLED black, settingsRowColors),
// its corners from its place in the group (ListItemDefaults.segmentedShapes), ListItemDefaults.SegmentedGap from its
// neighbours, its leading icon on its own in the row's text color (SettingsItemIcon).

/**
 * The rows of a [SettingsGroup], collected in order by its builder like a lazy list's items: each [item] is composed
 * with the [ListItemShapes] of its place in the group, for its [SegmentedListItem] or [SettingsSegment]. A [key]
 * keeps a row's state (its press, its animations) with it when rows before it come and go.
 */
internal class SettingsGroupScope {
    internal val items = mutableListOf<SettingsGroupItem>()

    fun item(
        key: Any? = null,
        content: @Composable (shapes: ListItemShapes) -> Unit,
    ) {
        items += SettingsGroupItem(key, content)
    }
}

internal class SettingsGroupItem(
    val key: Any?,
    val content: @Composable (shapes: ListItemShapes) -> Unit,
)

/**
 * A group of rows, Material 3 Expressive's segmented list (`docs/DESIGN_SYSTEM.md` §6, "Settings rows"): [title], if
 * any, as a heading ([SettingsSectionHeader]), then the [items], each in a container of its own,
 * `ListItemDefaults.SegmentedGap` apart, with large outer corners at the ends of the group and small ones between rows
 * (`ListItemDefaults.segmentedShapes`), and a [footer] note below them ([SettingsFooter]). [rowsModifier] applies to
 * the rows alone, e.g. `Modifier.selectableGroup()` for radio rows.
 */
@Composable
internal fun SettingsGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    rowsModifier: Modifier = Modifier,
    items: SettingsGroupScope.() -> Unit,
) {
    val rows = SettingsGroupScope().apply(items).items
    val shown = remember { ShownRows() }
    val entries = shown.update(rows)
    val motion = MaterialTheme.motionScheme
    val enter = remember(motion) { growInVertically(motion) }
    val exit = remember(motion) { shrinkOutVertically(motion) }
    Column(modifier) {
        if (title != null) SettingsSectionHeader(title)
        Column(rowsModifier, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            entries.forEach { entry ->
                key(entry.key) {
                    if (entry.key is RowIndex) {
                        entry.item.content(ListItemDefaults.segmentedShapes(entry.index, entry.count))
                    } else {
                        AnimatedVisibility(visibleState = entry.visibility, enter = enter, exit = exit) {
                            entry.item.content(ListItemDefaults.segmentedShapes(entry.index, entry.count))
                        }
                    }
                }
            }
        }
        if (footer != null) SettingsFooter(footer)
    }
}

/** The key of a row given none: its place in the group, so it comes and goes at once, as rows did before. */
private data class RowIndex(
    val index: Int,
)

/** A row a group shows: one of its [SettingsGroupScope] items, or one on its way out, until that way ends. */
private class ShownRow(
    val key: Any,
    var item: SettingsGroupItem,
    var index: Int,
    var count: Int,
    val visibility: MutableTransitionState<Boolean>,
)

/**
 * The rows of a [SettingsGroup] as they come and go (`docs/DESIGN_SYSTEM.md` §5.1): a keyed row that comes after the
 * group first showed grows in, and one that goes shrinks away in its place, on the motion scheme's springs, so the rows
 * and groups below move rather than jump; the others keep their shapes from their place among the rows that stay. Rows
 * without a key come and go at once, as their place is all that tells them apart.
 */
private class ShownRows {
    private var rows = emptyList<ShownRow>()
    private var started = false

    /** The rows to show for [items]: theirs in order, with the rows leaving at the places they had. */
    fun update(items: List<SettingsGroupItem>): List<ShownRow> {
        val previous = rows.associateBy { it.key }
        val current =
            items.mapIndexed { index, item ->
                val key = item.key ?: RowIndex(index)
                previous[key]?.also {
                    it.item = item
                    it.index = index
                    it.count = items.size
                    it.visibility.targetState = true
                } ?: ShownRow(
                    key,
                    item,
                    index,
                    items.size,
                    MutableTransitionState(!started || key is RowIndex).apply {
                        targetState = true
                    },
                )
            }
        val currentKeys = current.mapTo(HashSet()) { it.key }
        val result = current.toMutableList()
        rows.forEachIndexed { place, row ->
            val leaving = row.key !in currentKeys && row.key !is RowIndex
            val gone = row.visibility.isIdle && !row.visibility.currentState
            if (leaving && !gone) {
                row.visibility.targetState = false
                // After the row that was above it, if it stays; at the top otherwise.
                val above = rows.subList(0, place).lastOrNull { it.key in currentKeys || it in result }
                result.add(above?.let { result.indexOf(it) + 1 } ?: 0, row)
            }
        }
        rows = result
        started = true
        return result
    }
}

/**
 * A row of a [SettingsGroup] that holds something other than a list item's slots, e.g. segmented buttons, text fields
 * or a loading indicator: [content] on the rows' container color ([settingsRowColors]), in the resting shape of
 * [shapes].
 */
@Composable
internal fun SettingsSegment(
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(GlassRowShape)
                .liquidGlass(
                    shape = GlassRowShape,
                    tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.38f),
                    sampleBackdrop = false,
                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                ),
        content = content,
    )
}

/**
 * A row of a [SettingsGroup]: a [SegmentedListItem] with an [icon] (a Material Symbols drawable, [SettingsItemIcon];
 * [iconTone] in the error role for a destructive row), [title] in the list item's
 * `bodyLarge`, [supportingContent] and [trailingContent]. With [onClick] it is clickable, and its shape morphs to the
 * list item's pressed shape on the motion scheme's fast spatial spring (the list item's own); without, it only shows.
 * Either way screen readers read it as one item. With [selected] as well (a page row of Settings home beside the open
 * page, `docs/DESIGN_SYSTEM.md` §7) it is selectable, in the list item's selected colors and shape while [selected]
 * is true. Without an [icon], [leading] is its leading content where it draws its own (a Focus profile's badge).
 */
@Suppress("LongParameterList") // A list item's slots and states, and the icon's tone.
@Composable
internal fun SettingsRow(
    title: String,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: ListItemColors = settingsRowColors(),
    iconTone: SettingsIconTone? = null,
    selected: Boolean? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val leadingContent: (@Composable () -> Unit)? =
        icon?.let {
            { SettingsItemIcon(it, iconTone ?: SettingsIconTone.Default, enabled, selected = selected == true) }
        } ?: leading
    if (onClick != null && selected != null) {
        SettingsListItem(
            selected = selected,
            onClick = onClick,
            shapes = shapes,
            modifier = modifier,
            enabled = enabled,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            colors = colors,
        ) {
            Text(title)
        }
    } else if (onClick != null) {
        SettingsListItem(
            onClick = onClick,
            shapes = shapes,
            modifier = modifier,
            enabled = enabled,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            colors = colors,
        ) {
            Text(title)
        }
    } else {
        SettingsListItem(
            shapes = shapes,
            modifier = modifier,
            enabled = enabled,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            colors = colors,
        ) {
            Text(title)
        }
    }
}

/**
 * A row that opens another settings page: its [title] and [summary], after its [icon] where it is an action or an item
 * (`docs/DESIGN_SYSTEM.md` §13.10, "Row icons"); selectable with [selected] (see [SettingsRow]). Nothing
 * at its end says it opens a page (`docs/DESIGN_SYSTEM.md` §13.10).
 */
@Composable
internal fun PageItem(
    title: String,
    summary: String,
    shapes: ListItemShapes,
    onClick: () -> Unit,
    @DrawableRes icon: Int? = null,
    selected: Boolean? = null,
) {
    // Stage 3: miuix ArrowPreference on liquid glass (Settings home rows).
    ArrowPreference(
        title = title,
        summary = summary,
        modifier =
            Modifier
                .clip(GlassRowShape)
                .liquidGlass(
                    shape = GlassRowShape,
                    tint =
                        if (selected == true) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.38f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.38f)
                        },
                    sampleBackdrop = false,
                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                ),
        startAction = icon?.let { { SettingsItemIcon(it, selected = selected == true) } },
        onClick = onClick,
    )
}

/**
 * The colors of a row that holds other rows or a heading inside a [SettingsSegment]: transparent, so the segment's
 * container shows, with the segmented list item's colors otherwise (selected rows included).
 */
@Composable
internal fun nestedItemColors(): ListItemColors =
    ListItemDefaults.segmentedColors(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent)

/**
 * The colors of a settings row (`docs/DESIGN_SYSTEM.md` §2.2): the segmented list item's, on `surface`; with AMOLED
 * black, where the page itself is black ([settingsPageColor]), on `surfaceContainer`. [contentColor] and
 * [leadingContentColor] replace the list item's, e.g. for a destructive row.
 */
@Composable
internal fun settingsRowColors(
    contentColor: Color = Color.Unspecified,
    leadingContentColor: Color = Color.Unspecified,
    supportingContentColor: Color = Color.Unspecified,
    containerColor: Color = settingsRowContainerColor(),
): ListItemColors =
    ListItemDefaults.segmentedColors(
        containerColor = containerColor,
        contentColor = contentColor,
        leadingContentColor = leadingContentColor,
        supportingContentColor = supportingContentColor,
    )

/** The container of a settings row: `surface`, or `surfaceContainer` with AMOLED black (§2.2, owner decision D22). */
@Composable
@ReadOnlyComposable
internal fun settingsRowContainerColor(): Color =
    if (isAmoledBlack()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface

/** A row icon's color (`docs/DESIGN_SYSTEM.md` §13.10): the row's text color, or `error` for a destructive row. */
internal enum class SettingsIconTone { Default, Error }

/**
 * A row's leading icon, a Material Symbols drawable, on its own in the row's text color, `error` for an
 * [SettingsIconTone.Error] row (`docs/DESIGN_SYSTEM.md` §13.10: circles are Settings home's alone); the row's text
 * names it for screen readers. A disabled or [selected] row's icon takes the list item's leading color for that state.
 */
@Composable
internal fun SettingsItemIcon(
    @DrawableRes icon: Int,
    tone: SettingsIconTone = SettingsIconTone.Default,
    enabled: Boolean = true,
    selected: Boolean = false,
) {
    val tint =
        when {
            !enabled || selected -> LocalContentColor.current
            tone == SettingsIconTone.Error -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurface
        }
    Icon(painter = painterResource(icon), contentDescription = null, tint = tint)
}
