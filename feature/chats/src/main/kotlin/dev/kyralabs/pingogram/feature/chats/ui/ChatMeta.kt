package dev.kyralabs.pingogram.feature.chats.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialBadge as Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.popIn
import dev.kyralabs.pingogram.core.ui.theme.popOut
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The end of a row: the time with the state of the current user's last message, over the unread badges or the pin.
 * Without [showTime] (large font scales, [timeOnPreviewLine]), only the state over the badges, a narrow column that
 * leaves the title its line. An unread chat that is not muted shows its time in `primary` (§13.3). On a [highlighted]
 * (selected or open) row's `secondaryContainer` the accents take `onSecondaryContainer`, as `primary` and `error` fall
 * under 3:1 there (§2.2). Screen readers get the row's description instead.
 */
@Composable
internal fun ChatMeta(
    item: ChatListItemModel,
    showTime: Boolean = true,
    highlighted: Boolean = false,
) {
    Column(
        modifier = Modifier.clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        horizontalAlignment = Alignment.End,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutgoingStatusSlot(item.outgoingStatus, spaced = showTime, highlighted)
            if (showTime) {
                // The time of an unread chat that is not muted: `primary`, emphasized (§13.3).
                val hot = item.isUnread && !item.isMuted
                val typography = MaterialTheme.typography
                val colors = MaterialTheme.colorScheme
                Text(
                    text = item.time,
                    color =
                        when {
                            !hot -> colors.onSurfaceVariant
                            highlighted -> colors.onSecondaryContainer
                            else -> colors.primary
                        },
                    maxLines = 1,
                    style = (if (hot) typography.labelSmallEmphasized else typography.labelSmall).userContent,
                )
            }
        }
        UnreadBadges(item, showsKeyword = showTime, highlighted = highlighted)
    }
}

/**
 * Whether rows show their time at the start of the preview's line instead of above the badges: at font scales of
 * [LARGE_FONT_SCALE] and more, where the time, the widest part of the end column, would take a third of the title's
 * line. The same for every row, so the list stays even.
 */
@Composable
@ReadOnlyComposable
internal fun timeOnPreviewLine(): Boolean = isLargeFontScale()

/** Whether the font scale is [LARGE_FONT_SCALE] or more, where the chat list rearranges what would be cut. */
@Composable
@ReadOnlyComposable
internal fun isLargeFontScale(): Boolean = LocalDensity.current.fontScale >= LARGE_FONT_SCALE

/**
 * The state of the user's last message, [spaced] from the time after it (audit MM-05): a new state crossfades into the
 * old one's place on the fast effects spring, and one that comes or goes pops in or out ([popIn], [popOut]), the
 * room it takes changing on the fast spatial spring. At rest it is the icon alone ([AnimatedOnChange]).
 */
@Composable
private fun OutgoingStatusSlot(
    status: OutgoingStatus?,
    spaced: Boolean,
    highlighted: Boolean,
) {
    val icon: @Composable (OutgoingStatus?) -> Unit = { shown ->
        if (shown != null) {
            Box(if (spaced) Modifier.padding(end = MaterialTheme.spacing.extraSmall) else Modifier) {
                OutgoingStatusIcon(shown, highlighted)
            }
        }
    }
    AnimatedOnChange(
        target = status,
        animated = { transition ->
            val motion = MaterialTheme.motionScheme
            transition.AnimatedContent(
                transitionSpec = {
                    val swap =
                        if (initialState != null && targetState != null) {
                            fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                        } else {
                            popIn(motion) togetherWith popOut(motion)
                        }
                    swap using SizeTransform(clip = false) { _, _ -> motion.fastSpatialSpec() }
                },
                content = { icon(it) },
            )
        },
        content = icon,
    )
}

/**
 * A clock while sending, an error when it failed, one check once sent, two in `primary` once read; on a [highlighted]
 * row the error and the read checks in `onSecondaryContainer`.
 */
@Composable
private fun OutgoingStatusIcon(
    status: OutgoingStatus,
    highlighted: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val (icon, tint) =
        when (status) {
            OutgoingStatus.Pending -> {
                UiR.drawable.ic_schedule to colors.onSurfaceVariant
            }

            OutgoingStatus.Failed -> {
                UiR.drawable.ic_error to
                    if (highlighted) colors.onSecondaryContainer else colors.error
            }

            OutgoingStatus.Sent -> {
                UiR.drawable.ic_done to colors.onSurfaceVariant
            }

            OutgoingStatus.Read -> {
                UiR.drawable.ic_done_all to
                    if (highlighted) colors.onSecondaryContainer else colors.primary
            }
        }
    InlineIcon(icon, tint, MaterialTheme.sizes.inlineIconSmall)
}

/**
 * The word of the user's keyword alerts a chat of the "Keyword alerts" tab matched (board 30): the tag and the word on
 * a `tertiaryContainer` pill (the board's gold), at most `sizes.rowChipMaxWidth` wide at the row's end ([capped]),
 * the word ellipsized.
 */
@Composable
internal fun KeywordChip(
    word: String,
    capped: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Badge(
        modifier = if (capped) Modifier.widthIn(max = MaterialTheme.sizes.rowChipMaxWidth) else Modifier,
        containerColor = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
    ) {
        BadgeIcon(UiR.drawable.ic_sell)
        Text(
            text = word,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall.userContent,
        )
    }
}

@Composable
internal fun BadgeIcon(
    @DrawableRes icon: Int,
) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier.size(MaterialTheme.sizes.badgeIcon),
    )
}

/** The count, capped at "999+" so the badge stays small. */
@Composable
@ReadOnlyComposable
internal fun unreadCountText(count: Int): String =
    if (count > MAX_UNREAD_SHOWN) {
        stringResource(R.string.chat_list_unread_overflow, MAX_UNREAD_SHOWN)
    } else {
        stringResource(R.string.chat_list_unread_count, count)
    }

private const val MAX_UNREAD_SHOWN = 999

/** 150%: from here on the time moves to the preview's line ([timeOnPreviewLine]). */
private const val LARGE_FONT_SCALE = 1.5f
