package dev.kyralabs.pingogram.feature.chat.ui.forward

import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialListItem as ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.component.performToggle
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.core.ui.glass.GlassButton
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.chatGlass
import dev.kyralabs.pingogram.feature.chat.ui.ForwardEvent
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerField
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.insetContentPadding
import dev.kyralabs.pingogram.feature.chat.ui.sheetRowInsets
import dev.kyralabs.pingogram.core.ui.R as UiR

// The rows, options and send button of the forward sheet (ForwardBottomSheet).

/**
 * One chat: its avatar and name (a lock first for a secret chat) in a list item inset in the sheet, toggled by a tap.
 * Picked ([selected]), the row takes the list item's selected colors and shape (`large`) and its avatar morphs into a
 * check.
 */
@Composable
internal fun ForwardTargetRow(
    target: ForwardTarget,
    selected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = target.title.resolve()
    val insets = sheetRowInsets()
    val shapes = ListItemDefaults.shapes()
    ListItem(
        checked = selected,
        onCheckedChange = { onToggle() },
        // Liquid glass (stage 2): each target is a fallback-glass card in the sheet; the picked
        // one in deeper secondary glass.
        modifier =
            modifier
                .padding(insets)
                .chatGlass(
                    shape = RoundedCornerShape(24.dp),
                    tint =
                        MaterialTheme.colorScheme.secondaryContainer.copy(
                            alpha = if (selected) 0.6f else 0.28f,
                        ),
                    sampleBackdrop = false,
                ),
        leadingContent = {
            Avatar(
                photo = target.photo,
                name = title,
                id = target.chatId,
                size = MaterialTheme.sizes.avatarSmall,
                placeholderIcon = target.placeholderIcon,
                shape = target.avatarShape,
                selected = selected,
            )
        },
        shapes = if (selected) shapes.copy(shape = shapes.selectedShape) else shapes,
        colors = listItemColors(selected),
        contentPadding = insetContentPadding(insets),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (target.isSecret) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_lock),
                    contentDescription = null,
                    modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = LocalTextStyle.current.userContent,
            )
        }
    }
}

/** Once a chat is picked: the comment field and the send button. */
@Composable
internal fun ForwardOptions(
    sheet: ForwardSheet,
    comment: ComposerText,
    onSend: () -> Unit,
    onLink: (TextRange) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = spacing.small)
                .padding(horizontal = spacing.medium, vertical = spacing.small),
        horizontalArrangement = Arrangement.spacedBy(spacing.small),
        verticalAlignment = Alignment.Bottom,
    ) {
        ComposerField(
            text = comment,
            onSend = onSend,
            onLink = onLink,
            onFocusChanged = {},
            modifier = Modifier.weight(1f),
            placeholder = stringResource(R.string.forward_comment),
            sampleBackdrop = false,
        )
        SendButton(count = sheet.selectedIds.size, onClick = onSend)
    }
}

/** Send: a default-size button whose shape morphs when pressed; screen readers hear to how many chats. */
@Composable
private fun SendButton(
    count: Int,
    onClick: () -> Unit,
) {
    val resources = LocalResources.current
    GlassButton(
        onClick = onClick,
        modifier =
            Modifier.semantics {
                contentDescription = resources.getQuantityString(R.plurals.forward_send_description, count, count)
            },
        tint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        sampleBackdrop = false,
        edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
    ) {
        Text(text = stringResource(R.string.forward_send), style = MaterialTheme.typography.labelLargeEmphasized)
    }
}

/**
 * "Hide sender's name", and "Hide captions" where the messages have any, as filter chips under the sheet's title, so
 * they show before a chat is picked and without scrolling; each a check box for screen readers, toggled with a toggle
 * haptic, a check leading the label while on. Nothing where the messages cannot go as copies.
 */
@Composable
internal fun ForwardCopyOptions(
    sheet: ForwardSheet,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!sheet.canHideSenderName) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        OptionChip(stringResource(R.string.forward_hide_sender), sheet.hideSenderName) {
            onEvent(ForwardEvent.SetHideSenderName(it))
        }
        if (sheet.hasCaptions) {
            OptionChip(stringResource(R.string.forward_hide_captions), sheet.hideCaptions) {
                onEvent(ForwardEvent.SetHideCaptions(it))
            }
        }
    }
}

/** One forward option as a `FilterChip` with its press morph, [checked] showing a check before [label]. */
@Composable
private fun OptionChip(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    // Liquid glass (stage 2): fallback-glass chip in the sheet; chosen in deeper secondary glass
    // with its check, as the filter chip showed it.
    val colors = MaterialTheme.colorScheme
    GlassButton(
        onClick = {
            haptics.performToggle(!checked)
            onCheckedChange(!checked)
        },
        modifier = Modifier.semantics { role = Role.Checkbox },
        tint =
            if (checked) {
                colors.secondaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA)
            } else {
                colors.surfaceContainerHighest.copy(alpha = GlassCanonical.SURFACE_TINT_ALPHA)
            },
        contentColor = if (checked) colors.onSecondaryContainer else colors.onSurface,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        sampleBackdrop = false,
        edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
    ) {
        if (checked) {
            Icon(
                painter = painterResource(UiR.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(6.dp))
        }
        Text(label)
    }
}

/** The list item's colors on the sheet's color, or its selected colors for a picked chat. */
@Composable
private fun listItemColors(selected: Boolean): ListItemColors {
    // Transparent containers: the row's glass card is its container (stage 2).
    if (!selected) return ListItemDefaults.colors(containerColor = Color.Transparent)
    val colors = ListItemDefaults.colors()
    return colors.copy(
        containerColor = Color.Transparent,
        contentColor = colors.selectedContentColor,
        leadingContentColor = colors.selectedLeadingContentColor,
    )
}
