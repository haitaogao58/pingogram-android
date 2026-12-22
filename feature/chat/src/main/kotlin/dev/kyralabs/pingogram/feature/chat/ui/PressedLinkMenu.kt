package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.ui.unit.dp

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.round
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.feature.chat.R
import kotlin.math.roundToInt

/**
 * The menu of the link a long press landed on, in a message's text or a bot's button ([MessageLiftState.link]): an
 * expressive [DropdownMenuPopup] at the link, one group of its address over "Open link" and "Copy link"
 * (`docs/DESIGN_SYSTEM.md` §6 "Message actions"). Choosing one, a tap outside it or Back closes it. Laid out over this
 * screen's content, where the link is in the window.
 */
@Composable
internal fun PressedLinkMenu(
    lift: MessageLiftState,
    onEvent: (ChatEvent) -> Unit,
) {
    val link = lift.link ?: return
    var container by remember { mutableStateOf<LayoutCoordinates?>(null) }
    HoldPressed(link)
    Box(Modifier.fillMaxSize().onPlaced { container = it }) {
        // A bot's button shows itself pressed (HoldPressed); a link of a text keeps a highlight on each of its lines,
        // as a selection has, while its menu is open.
        val highlight = LocalTextSelectionColors.current.backgroundColor
        val shape = MaterialTheme.shapes.extraSmall
        link.highlight.forEach { box ->
            Box(Modifier.atWindowBounds(box) { container }.background(highlight, shape))
        }
        Box(Modifier.atWindowBounds(link.bounds) { container }) {
            DropdownMenuPopup(expanded = container != null, onDismissRequest = lift::closeLink) {
                LinkMenuGroup(link.url, maxWidth = menuWidth(link.bounds)) { event ->
                    lift.closeLink()
                    onEvent(event)
                }
            }
        }
    }
}

/** Holds [link]'s button pressed, if it is one ([PressedPart.Link.pressed]), while its menu is open. */
@Composable
private fun HoldPressed(link: PressedPart.Link) {
    val source = link.pressed ?: return
    DisposableEffect(link) {
        val press = PressInteraction.Press(link.bounds.size.center)
        source.tryEmit(press)
        onDispose { source.tryEmit(PressInteraction.Release(press)) }
    }
}

/**
 * How wide the menu of a link at [bounds] in the window may be, keeping the window's margins on both sides: aligned to
 * the link's start, as the menu is where it fits, or to its end, as it is where it does not.
 */
@Composable
private fun menuWidth(bounds: Rect): Dp {
    val density = LocalDensity.current
    val window =
        LocalWindowInfo.current.containerSize.width
            .toFloat()
    val margin = with(density) { windowMargin().toPx() }
    val width = maxOf(window - margin - bounds.left, bounds.right - margin).coerceAtMost(window - margin * 2)
    return with(density) { width.coerceAtLeast(0f).toDp() }
}

/**
 * [url] over its actions, "Open link" and "Copy link", which send their events to [onChoose]: on Material's menu
 * container and shadow, as wide as the address needs up to [maxWidth].
 */
@Composable
private fun LinkMenuGroup(
    url: String,
    maxWidth: Dp,
    onChoose: (ChatEvent) -> Unit,
) {
    // The label's start padding at its end too, as a long address reaches it (Material's end padding is narrower).
    val direction = LocalLayoutDirection.current
    val labelInset = MenuDefaults.DropdownMenuGroupLabelHorizontalPadding.calculateStartPadding(direction)
    val labelPadding = PaddingValues(start = labelInset, end = labelInset)
    val address =
        rememberLinkAddress(
            url = url,
            maxWidth =
                maxWidth - MenuDefaults.DropdownMenuGroupContentPadding.horizontal(direction) -
                    labelPadding.horizontal(direction),
        )
    DropdownMenuGroup(
        shapes = MenuDefaults.groupShape(index = 0, count = 1),
        modifier = Modifier.testTag(LINK_MENU_TAG).canonicalGlass(
            shape = MenuDefaults.groupShape(index = 0, count = 1).shape,
            tint = GlassTint.Menu,
            sampling = GlassSampling.Fallback,
        ),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        // A set width, as a group's label is otherwise no wider than an item can be; the items then fill the group.
        MenuDefaults.DropdownMenuGroupLabel(
            modifier = Modifier.width(address.width + labelInset * 2),
            padding = labelPadding,
        ) {
            Text(address.text, maxLines = ADDRESS_LINES, overflow = TextOverflow.Clip)
        }
        LinkMenuItem(R.string.message_action_open_link, R.drawable.ic_open_in_new, index = 0) {
            onChoose(ReplyEvent.OpenUrl(url))
        }
        LinkMenuItem(R.string.message_action_copy_link, UiR.drawable.ic_content_copy, index = 1) {
            onChoose(ReplyEvent.CopyUrl(url))
        }
    }
}

/** A link's address as its menu shows it: its [text] and the [width] that text takes. */
@Immutable
private class LinkAddress(
    val text: String,
    val width: Dp,
)

/**
 * [url] as it fits [ADDRESS_LINES] lines of [maxWidth] in a group label's style: whole when it does, else its start and
 * its end, as many of their characters as fit, around an ellipsis.
 */
@Composable
private fun rememberLinkAddress(
    url: String,
    maxWidth: Dp,
): LinkAddress {
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(url, maxWidth, style, measurer, density) {
        val constraints = Constraints(maxWidth = with(density) { maxWidth.roundToPx() }.coerceAtLeast(0))

        fun measure(text: String) = measurer.measure(text, style, constraints = constraints)

        fun kept(count: Int) = url.take(count - count / 2) + ELLIPSIS + url.takeLast(count / 2)
        var text = url
        if (measure(url).lineCount > ADDRESS_LINES) {
            var low = 0
            var high = url.length - 1
            while (low < high) {
                val mid = (low + high + 1) / 2
                if (measure(kept(mid)).lineCount <= ADDRESS_LINES) low = mid else high = mid - 1
            }
            text = kept(low)
        }
        LinkAddress(text, with(density) { measure(text).size.width.toDp() })
    }
}

private fun PaddingValues.horizontal(direction: LayoutDirection): Dp =
    calculateStartPadding(direction) + calculateEndPadding(direction)

private const val ADDRESS_LINES = 2
private const val ELLIPSIS = "\u2026"

/** Item [index] of the link's two actions: its [label] and [icon], as wide as the menu. */
@Composable
private fun LinkMenuItem(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    index: Int,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        onClick = onClick,
        text = { Text(stringResource(label)) },
        modifier = Modifier.fillMaxWidth(),
        shape = MenuDefaults.itemShape(index, count = 2).shape,
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        colors = MenuDefaults.itemColors().copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
    )
}

/**
 * Lays this anchor out at [bounds], a place in the window, inside the [container] it is drawn in, read in the layout
 * phase; nothing until the container is placed.
 */
private fun Modifier.atWindowBounds(
    bounds: Rect,
    container: () -> LayoutCoordinates?,
): Modifier =
    layout { measurable, _ ->
        val origin = container()?.takeIf { it.isAttached }
        val width = bounds.width.roundToInt().coerceAtLeast(0)
        val height = bounds.height.roundToInt().coerceAtLeast(0)
        val placeable = measurable.measure(Constraints.fixed(width, height))
        layout(placeable.width, placeable.height) {
            origin?.let { placeable.place(it.windowToLocal(bounds.topLeft).round()) }
        }
    }

/** The link menu's group, for tests. */
internal const val LINK_MENU_TAG = "link_menu"

@PingogramPreviews
@Composable
private fun LinkMenuGroupPreview() {
    PingogramPreview {
        LinkMenuGroup(
            url = "https://developer.android.com/develop/ui/compose/designsystems/material3",
            maxWidth = LocalWindowInfo.current.containerDpSize.width,
            onChoose = {},
        )
    }
}
