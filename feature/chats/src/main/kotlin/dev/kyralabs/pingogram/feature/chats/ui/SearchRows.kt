package dev.kyralabs.pingogram.feature.chats.ui

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.MatchHighlight
import dev.kyralabs.pingogram.core.ui.text.TextBlocksLayout
import dev.kyralabs.pingogram.core.ui.text.bidiIsolated
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.spokenList
import dev.kyralabs.pingogram.core.ui.text.textBlocks
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.glass.GlassButton
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.SearchPreviewData
import kotlinx.collections.immutable.ImmutableList
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A chat or contact in a plain list, as the New chat screen lists contacts (`docs/DESIGN_SYSTEM.md` §6): an M3
 * [ListItem] with the small avatar, the name with the chat list's badges ([ChatTitle]), and the username or member
 * count below, on whatever [containerColor] the row lies on. Search shows the same rows in segmented groups
 * ([SearchChatSegment]). A recent chat has a button that removes it ([onRemove]). Screen readers hear the row as one
 * ([chatDescription]), and the remove button on its own.
 */
@Composable
internal fun SearchChatRow(
    item: SearchChatItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    containerColor: Color = rowContainerColor,
) {
    val title = item.title.resolve()
    val subtitle = item.subtitle?.resolve()
    val description = chatDescription(item, title, subtitle)
    ListItem(
        onClick = onClick,
        // Liquid glass (stage 2): each row is a glass card (the New chat contacts, plain lists).
        modifier =
            modifier
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .chatsGlass(
                    shape = RoundedCornerShape(24.dp),
                    tint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f),
                    refractionScale = 0.55f,
                ).semantics { contentDescription = description },
        leadingContent = { ChatAvatar(item, title, containerColor) },
        trailingContent = chatTrailing(title, onRemove),
        supportingContent = subtitle?.let { text -> { ChatSubtitle(text) } },
        colors = rowColors(),
        content = { ChatTitle(title, item.isSecret, item.badge, item.isMuted, isUnread = false) },
    )
}

/**
 * A chat, contact, public chat or recent chat in search's results (`docs/DESIGN_SYSTEM.md` §6, "Global search"): what
 * [SearchChatRow] shows, as a [SegmentedListItem] of its section's group, its corners from its place there ([shapes]),
 * on the segmented list item's container. An app's ends with "Open" where [onOpenApp] is given (the Apps tab), which
 * opens its main Mini App. Screen readers hear the row as one, and the remove or "Open" button on its own.
 */
@Composable
internal fun SearchChatSegment(
    item: SearchChatItem,
    shapes: ListItemShapes,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    onOpenApp: (() -> Unit)? = null,
) {
    val title = item.title.resolve()
    val subtitle = item.subtitle?.resolve()
    val description = chatDescription(item, title, subtitle)
    val colors = ListItemDefaults.segmentedColors()
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        // Liquid glass (stage 2): each result row is a glass card in its segmented shape.
        modifier =
            modifier
                .chatsGlass(
                    shape = shapes.shape,
                    tint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f),
                    refractionScale = 0.55f,
                ).semantics { contentDescription = description },
        leadingContent = { ChatAvatar(item, title, colors.containerColor) },
        trailingContent = onOpenApp?.let { open -> { OpenAppButton(title, open) } } ?: chatTrailing(title, onRemove),
        supportingContent = subtitle?.let { text -> { ChatSubtitle(text) } },
        // Material tops the avatar and the end in rows past a height meant for three lines; a chat's row has two at
        // most, however large the font, so they stay centred as at 100%.
        verticalAlignment = Alignment.CenterVertically,
        colors = ListItemDefaults.segmentedColors(containerColor = Color.Transparent),
        content = { ChatTitle(title, item.isSecret, item.badge, item.isMuted, isUnread = false) },
    )
}

/** A chat's small avatar, its online dot ringed in [ringColor], the color the row lies on. */
@Composable
private fun ChatAvatar(
    item: SearchChatItem,
    title: String,
    ringColor: Color,
) {
    Avatar(
        photo = item.photo,
        name = title,
        id = item.id,
        size = MaterialTheme.sizes.avatarSmall,
        isOnline = item.isOnline,
        placeholderIcon = item.placeholderIcon,
        onlineRingColor = ringColor,
        shape = item.avatarShape,
    )
}

/** The button that takes the recent chat [title] out of the recent chats. */
@Composable
internal fun RemoveRecentButton(
    title: String,
    onRemove: () -> Unit,
) {
    ChatsGlassIconButton(onClick = onRemove) {
        Icon(
            painter = painterResource(UiR.drawable.ic_close),
            contentDescription = stringResource(R.string.search_remove_recent, title),
        )
    }
}

/** An app's "Open" (`docs/DESIGN_SYSTEM.md` §6, "Global search", Apps): opens app [title]'s main Mini App. */
@Composable
private fun OpenAppButton(
    title: String,
    onOpen: () -> Unit,
) {
    val description = stringResource(R.string.search_open_app_description, title.bidiIsolated())
    GlassButton(
        onClick = onOpen,
        modifier = Modifier.semantics { contentDescription = description },
        tint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(stringResource(R.string.search_open_app))
    }
}

/** A chat's second line, which screen readers hear with the row. */
@Composable
private fun ChatSubtitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.clearAndSetSemantics {},
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        style = MaterialTheme.typography.bodyMedium.userContent,
    )
}

/**
 * A message in search, a [SegmentedListItem] of the messages' group ([shapes]): its chat's small avatar and name, the
 * date at the end, and two lines of the message after its sender in a group, the query's words highlighted
 * ([highlight]) in `primary`; [trailingContent] at its end where a page gives one (Unanswered's Dismiss). Screen
 * readers hear "Chat, Sender: text, date".
 */
@Composable
internal fun SearchMessageRow(
    item: SearchMessageItem,
    highlight: MatchHighlight,
    shapes: ListItemShapes,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val chatTitle = item.chatTitle.resolve()
    val sender = item.sender?.let { stringResource(R.string.chat_list_sender, it.resolve()) }
    val text = item.preview.resolve()
    val preview = foundMessageText(sender, text, highlight)
    val resources = LocalResources.current
    val itemColors = ListItemDefaults.segmentedColors()
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        modifier =
            modifier
                .chatsGlass(
                    shape = shapes.shape,
                    tint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f),
                    refractionScale = 0.55f,
                ).semantics {
                    val message =
                        sender?.let { resources.getString(R.string.chat_list_a11y_sender_text, it, text) } ?: text
                    contentDescription = spokenList(resources, listOf(chatTitle, message, item.date))
                },
        leadingContent = {
            Avatar(
                photo = item.photo,
                name = chatTitle,
                id = item.chatId,
                size = MaterialTheme.sizes.avatarSmall,
                placeholderIcon = item.placeholderIcon,
                onlineRingColor = itemColors.containerColor,
                shape = item.avatarShape,
            )
        },
        supportingContent = { MessagePreview(preview) },
        trailingContent = trailingContent,
        colors = ListItemDefaults.segmentedColors(containerColor = Color.Transparent),
        content = {
            TitleWithDate(item.date) {
                ChatTitle(chatTitle, isSecret = false, badge = item.badge, isMuted = false, isUnread = false)
            }
        },
    )
}

/** The list item's colors on the search bar's container instead of its own. */
@Composable
private fun rowColors(): ListItemColors {
    val colors = ListItemDefaults.colors()
    return colors.copy(containerColor = Color.Transparent, contentColor = colors.contentColor)
}

/**
 * What screen readers say for a chat in search (`docs/DESIGN_SYSTEM.md` §9): "Ada Lovelace, Verified, Online, Muted,
 * @ada", with the chat list's words for the states.
 */
@Composable
@ReadOnlyComposable
internal fun chatDescription(
    item: SearchChatItem,
    title: String,
    subtitle: String?,
): String {
    val resources: Resources = LocalResources.current
    return buildList {
        add(title)
        when (item.badge) {
            TitleBadge.Verified -> add(resources.getString(R.string.chat_list_a11y_verified))
            TitleBadge.Scam -> add(resources.getString(R.string.chat_list_badge_scam))
            TitleBadge.Fake -> add(resources.getString(R.string.chat_list_badge_fake))
            null -> Unit
        }
        if (item.isSecret) add(resources.getString(R.string.chat_list_a11y_secret))
        if (item.isOnline) add(resources.getString(R.string.chat_list_a11y_online))
        if (item.isMuted) add(resources.getString(R.string.chat_list_a11y_muted))
        if (subtitle != null) add(subtitle)
    }.let { spokenList(resources, it) }
}

@PingogramPreviews
@Composable
private fun SearchRowsPreview() {
    PingogramPreview {
        Column {
            SearchChatRow(SearchPreviewData.chats.first(), onClick = {})
            SearchChatSegment(SearchPreviewData.chats.last(), ListItemDefaults.segmentedShapes(0, 2), {}, onRemove = {})
            SearchMessageRow(
                item = SearchPreviewData.messages.first(),
                highlight = SearchPreviewData.highlight,
                shapes = ListItemDefaults.segmentedShapes(1, 2),
                onClick = {},
            )
        }
    }
}
