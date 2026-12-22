package dev.kyralabs.pingogram.feature.chat.ui


import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.component.StateCrossfade
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.sticker.EmojiStatus
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R

// The conversation's top bar title (`docs/DESIGN_SYSTEM.md` §13.5): the avatar beside the name, or a centred block
// with a group's cluster of the people who wrote last; the online members in the status.

/**
 * The title: in the [compact] header the chat's avatar at the start beside the name and status; else a centred block
 * of the chat's avatar, or in a group up to five people who wrote last overlapping ([MemberCluster]), over them. The
 * name in `titleMediumEmphasized` (after a secret chat's lock, ending in an ellipsis where it is long), the status line
 * in `bodySmall` (a group's online members after its count, in `pingogramColors.online`). One heading and button for
 * screen readers: it opens
 * the profile ([onOpenProfile]) or the info page ([onOpenChatInfo]), the avatar growing into it
 * (`docs/DESIGN_SYSTEM.md` §5). While someone is doing something in the chat, or while TDLib is not connected
 * ([connecting], whose state then replaces the status), the heading is a polite live region, so screen readers
 * announce it ("Grace is typing…", "Connecting…"); the status is not, as "last seen" changes every minute.
 */
@Composable
internal fun ChatTitle(
    header: ChatHeader,
    @StringRes connecting: Int?,
    onOpenProfile: ((userId: Long) -> Unit)?,
    onOpenChatInfo: ((chatId: Long) -> Unit)?,
    compact: Boolean = false,
) {
    val title = header.title.resolve()
    val isAction = header.subtitle is ChatSubtitle.Action
    val userId = header.profileUserId
    val openLabel = stringResource(R.string.chat_open_profile)
    val infoLabel = stringResource(R.string.chat_open_info)
    val openInfo = onOpenChatInfo.takeIf { header.opensChatInfo }
    val spacing = MaterialTheme.spacing
    // Stage 3.3 (owner direction): one horizontal rounded glass bar across
    // the header — avatar, then name over the member/online line — sampling
    // the messages behind it. No more centred vertical card with the avatar
    // over the name, in either header style; clipped before the click so
    // its ripple keeps the bar's shape.
    val modifier =
        Modifier
            .testTag(CHAT_TITLE_TEST_TAG)
            .fillMaxWidth()
            .chatGlass(
                shape = RoundedCornerShape(50),
                // Stage 6.5: Surface, the round buttons' own tint. The
                // Selected tint (secondaryContainer at 0.32) over the
                // bar strip veiled the refraction out and read as flat
                // fake glass next to the buttons; thin tint + Half true
                // refraction of the screen backdrop is the same material
                // as the buttons and the pinned bar.
                tint = GlassTint.Surface,
            ).titleClick(
                when {
                    userId != null && onOpenProfile != null -> openLabel to { onOpenProfile(userId) }
                    openInfo != null -> infoLabel to { openInfo(header.chatId) }
                    else -> null
                },
            ).semantics(mergeDescendants = true) {
                heading()
                if (isAction || connecting != null) liveRegion = LiveRegionMode.Polite
            }.padding(
                horizontal = spacing.small,
                vertical = spacing.extraSmall,
            )
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val transformKey = avatarTransformKey(userId.takeIf { onOpenProfile != null }, openInfo, header)
        TitleAvatar(header, title, cluster = false, transformKey)
        Box(Modifier.weight(1f)) {
            TitleLines(header, title, connecting, Alignment.Start)
        }
    }
}

/**
 * The name (after a secret chat's lock, before the other user's emoji status) over the status line, both lined up at
 * [alignment].
 */
@Composable
private fun TitleLines(
    header: ChatHeader,
    title: String,
    @StringRes connecting: Int?,
    alignment: Alignment.Horizontal,
) {
    Column(horizontalAlignment = alignment) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (header.secret != null) SecretChatLock()
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMediumEmphasized.userContent,
            )
            EmojiStatus(header.emojiStatusId)
        }
        ChatStatus(header, connecting, if (alignment == Alignment.Start) Alignment.CenterStart else Alignment.Center)
    }
}

/** The title's click, its label for screen readers and what it does; none without one. */
private fun Modifier.titleClick(click: Pair<String, () -> Unit>?): Modifier =
    if (click == null) this else clickable(onClickLabel = click.first, role = Role.Button, onClick = click.second)

/**
 * The status line: what TDLib is doing while not connected, what someone is doing (with [TypingDots]), else the status,
 * a group's online members after it ("1,248 members · 36 online").
 */
@Composable
private fun ChatStatus(
    header: ChatHeader,
    @StringRes connecting: Int?,
    alignment: Alignment,
) {
    val line = StatusLine(connecting, header.subtitle, header.onlineCount)
    val colors = MaterialTheme.colorScheme
    // The connection's state, an action and the status crossfade in place; a status that changes its words does not.
    StateCrossfade(
        targetState = line,
        contentAlignment = alignment,
        contentKey = { it.kind },
        label = "ChatStatus",
    ) { shown ->
        val subtitle = shown.subtitle
        when {
            shown.connecting != null -> StatusText(stringResource(shown.connecting), colors.onSurfaceVariant)
            subtitle is ChatSubtitle.Action -> ActionStatus(subtitle.text.resolve())
            subtitle is ChatSubtitle.Status -> GroupStatus(subtitle.text.resolve(), shown.onlineCount)
            else -> Unit
        }
    }
}

/** What the status line says: the connection's state while not connected, else the chat's [subtitle]. */
@Immutable
private data class StatusLine(
    @param:StringRes val connecting: Int?,
    val subtitle: ChatSubtitle?,
    val onlineCount: Int,
) {
    /** Which of the three it shows, the content the crossfade tells apart. */
    val kind: Int
        get() =
            when {
                connecting != null -> 0
                subtitle is ChatSubtitle.Action -> 1
                subtitle is ChatSubtitle.Status -> 2
                else -> 3
            }
}

/** What someone is doing, in `primary` after the typing dots. */
@Composable
private fun ActionStatus(text: String) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypingDots(color = primary, style = MaterialTheme.typography.bodySmall)
        StatusText(text, primary)
    }
}

/** The status, and while TDLib counted any, "· 36 online" in `pingogramColors.online` and the emphasized weight. */
@Composable
private fun GroupStatus(
    status: String,
    onlineCount: Int,
) {
    val resources = LocalResources.current
    val online = MaterialTheme.pingogramColors.online
    val weight = MaterialTheme.typography.bodySmallEmphasized.fontWeight
    val text =
        remember(status, onlineCount, online, weight, resources) {
            buildAnnotatedString {
                append(status)
                if (onlineCount > 0) {
                    append(resources.getString(R.string.chat_subtitle_separator))
                    withStyle(SpanStyle(color = online, fontWeight = weight)) {
                        append(resources.getQuantityString(R.plurals.chat_subtitle_online, onlineCount, onlineCount))
                    }
                }
            }
        }
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall.userContent,
    )
}

@Composable
private fun StatusText(
    text: String,
    color: Color,
) {
    Text(
        text = text,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall.userContent,
    )
}

/**
 * The top bar's height in [style], also the selection bar's and the search field's, which take the bar's place:
 * Material's standard 64 dp for the compact bar, the avatar over the two lines of the title with room above and below
 * for the detailed one; both grow with the font scale instead of clipping the title.
 */
@Composable
internal fun titleHeight(style: ChatHeaderStyle = MaterialTheme.chatStyle.headerStyle): Dp {
    val typography = MaterialTheme.typography
    val spacing = MaterialTheme.spacing
    val lines =
        with(LocalDensity.current) {
            typography.titleMediumEmphasized.lineHeight.toDp() + typography.bodySmall.lineHeight.toDp()
        }
    // Stage 3.3: both styles are the same horizontal bar now, so both take
    // the compact height — the detailed style only keeps its extra action
    // button beside the bar.
    val content = max(MaterialTheme.sizes.avatarSmall, lines) + spacing.large
    return max(TopAppBarDefaults.TopAppBarExpandedHeight, content)
}

/**
 * The lock before a secret chat's name, in `primary` like the chat list's; screen readers hear "Secret chat" in the
 * title's heading.
 */
@Composable
private fun SecretChatLock() {
    Icon(
        painter = painterResource(UiR.drawable.ic_lock),
        contentDescription = stringResource(R.string.secret_chat),
        modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
        tint = MaterialTheme.colorScheme.primary,
    )
}

/** The conversation's title, which opens the profile, for the Baseline Profile's journeys. */
internal const val CHAT_TITLE_TEST_TAG = "chat_title"
