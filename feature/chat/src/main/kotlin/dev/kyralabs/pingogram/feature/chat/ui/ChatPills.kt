package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialHorizontalDivider as HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import dev.kyralabs.pingogram.core.ui.component.LocalCallStarter
import dev.kyralabs.pingogram.core.ui.component.LocalVoiceChats
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.glass.GlassButton
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.core.ui.R as UiR

// The entries of the conversation that are not bubbles (docs/DESIGN_SYSTEM.md §2.2: service / date pill in
// surfaceContainerHighest / onSurfaceVariant). FloatingDatePill floats the date pill over the list while it scrolls.

/** "Today", "Monday, March 17": a date in a pill, inline above a day's first message or floating over the list. */
@Composable
internal fun DatePill(
    text: String,
    modifier: Modifier = Modifier,
    floating: Boolean = false,
) {
    // The floating pill: surfaceContainerHigh, its text onSurface (§13.5).
    val colors = MaterialTheme.colorScheme
    Text(
        text = text,
        modifier =
            modifier
                // Liquid glass (stage 2): only the floating pill refracts
                // the messages behind it (compact sampling); the inline
                // separator sits in the scrolling list, one of many, so
                // it is translucent glass with the in-page edge instead
                // of a lens per separator.
                .chatGlass(
                    shape = CircleShape,
                    tint =
                        (if (floating) colors.surfaceContainerHigh else colors.surfaceContainerHighest)
                            .copy(alpha = 0.62f),
                    sampleBackdrop = floating,
                    compactSample = floating,
                ).padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.extraSmall),
        color = if (floating) colors.onSurface else colors.onSurfaceVariant,
        maxLines = 1,
        style = MaterialTheme.typography.labelLarge,
    )
}

/** An inline date separator, centred; a heading for screen readers, so they can jump from day to day. */
@Composable
internal fun DateSeparatorRow(
    item: ChatItem.DateSeparator,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        DatePill(item.date.resolve(), Modifier.semantics { heading() })
    }
}

/**
 * A service message ("Alice joined the group"), centred in a pill. Long texts wrap within the width of a bubble, the
 * shape's corners rounding the lines. A call in a private chat ([ChatItem.Service.callUserId]) calls back when tapped,
 * a video call with the camera on ([ChatItem.Service.callIsVideo]), with the call symbol after its text; so does an
 * invitation to a conference call that goes on ([ChatItem.Service.groupCallChatId]), which opens the call. Where
 * [onWave] is given (someone else joined, the user can write), "Wave" ends the pill
 * (`docs/DESIGN_SYSTEM.md` §13.6): an extra-small tonal button that sends a greeting sticker in reply.
 */
@Composable
internal fun ServiceMessageRow(
    item: ChatItem.Service,
    modifier: Modifier = Modifier,
    canCallBack: Boolean = true,
    onWave: (() -> Unit)? = null,
) {
    val calls = LocalCallStarter.current
    val callUserId = item.callUserId?.takeIf { calls != null && canCallBack }
    val voiceChats = LocalVoiceChats.current
    val groupCallChatId = item.groupCallChatId?.takeIf { voiceChats != null && canCallBack }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val shape = MaterialTheme.shapes.extraLarge
        Row(
            modifier =
                Modifier
                    .widthIn(max = MaterialTheme.sizes.bubbleMaxWidth)
                    // Liquid glass (stage 2): service messages sit in a
                    // glass pill — in the scrolling list, so translucent
                    // glass with the in-page edge, no lens per row.
                    .chatGlass(
                        shape = shape,
                        tint = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = GlassCanonical.SURFACE_TINT_ALPHA),
                        sampleBackdrop = false,
                    )
                    .then(
                        if (voiceChats != null && groupCallChatId != null) {
                            Modifier.clickable(
                                onClickLabel = stringResource(R.string.chat_join_group_call),
                                role = Role.Button,
                                onClick = { voiceChats.joinInvitation(groupCallChatId, item.id) },
                            )
                        } else if (calls != null && callUserId != null) {
                            Modifier.clickable(
                                onClickLabel = stringResource(R.string.chat_call_back),
                                role = Role.Button,
                                // Back the way it was: a video call with the camera on.
                                onClick = {
                                    if (item.callIsVideo) calls.videoCall(callUserId) else calls.call(callUserId)
                                },
                            )
                        } else {
                            Modifier
                        },
                    ).padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.text.resolve(),
                modifier = Modifier.weight(1f, fill = false),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                // Names in it are isolated (`bidiIsolated`): it takes its language's direction, not the layout's.
                style = MaterialTheme.typography.labelLarge.userContent,
            )
            if (onWave != null) WaveButton(onWave)
            if (callUserId != null || groupCallChatId != null) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_call_filled),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier =
                        Modifier
                            .padding(
                                start = MaterialTheme.spacing.small,
                            ).size(MaterialTheme.sizes.inlineIconSmall),
                )
            }
        }
    }
}

/** "Wave", an extra-small tonal button at the end of a join message's pill, which sends a greeting sticker. */
@Composable
private fun WaveButton(onWave: () -> Unit) {
    GlassButton(
        onClick = onWave,
        modifier =
            Modifier
                .padding(start = MaterialTheme.spacing.small)
                .heightIn(ButtonDefaults.ExtraSmallContainerHeight),
        tint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA),
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        // Inside the service pill in the list: no second lens.
        sampleBackdrop = false,
        edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
    ) {
        Text(
            text = stringResource(R.string.chat_wave),
            style = ButtonDefaults.textStyleFor(ButtonDefaults.ExtraSmallContainerHeight),
        )
    }
}

/**
 * Above the first message that was unread when the chat was opened: `primary` lines around a `primary` pill counting
 * them ("4 unread posts", `docs/DESIGN_SYSTEM.md` §13.7), or "Unread messages" between two dividers without a count.
 */
@Composable
internal fun UnreadDividerRow(
    modifier: Modifier = Modifier,
    item: ChatItem.UnreadDivider? = null,
) {
    if (item != null && item.count > 0) {
        UnreadPill(item, modifier)
        return
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = stringResource(R.string.chat_unread_divider),
            modifier = Modifier.semantics { heading() },
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun UnreadPill(
    item: ChatItem.UnreadDivider,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    val plural = if (item.isChannel) R.plurals.chat_unread_posts_divider else R.plurals.chat_unread_messages_divider
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), thickness = MaterialTheme.sizes.avatarRing, color = colors.primary)
        Text(
            text = pluralStringResource(plural, item.count, item.count),
            modifier =
                Modifier
                    .semantics { heading() }
                    // Liquid glass (stage 2): the unread count in primary
                    // glass, inline in the list: translucent, no lens.
                    .chatGlass(
                        shape = CircleShape,
                        tint = colors.primary.copy(alpha = GlassCanonical.PRIMARY_TINT_ALPHA),
                        sampleBackdrop = false,
                    ).padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
            color = colors.onPrimary,
            style = MaterialTheme.typography.labelMediumEmphasized,
        )
        HorizontalDivider(Modifier.weight(1f), thickness = MaterialTheme.sizes.avatarRing, color = colors.primary)
    }
}
