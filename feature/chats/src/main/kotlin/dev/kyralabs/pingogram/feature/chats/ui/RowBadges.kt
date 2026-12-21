package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColor
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialBadge as Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import dev.kyralabs.pingogram.core.ui.theme.popIn
import dev.kyralabs.pingogram.core.ui.theme.popOut
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.theme.unreadBadgeColors
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Reactions, mentions and the unread count as badges in [unreadBadgeColors], muted ones apart from a [highlighted]
 * row's container too (a forum's topics with unread messages instead of its messages, [UnreadTopicsBadge]); a dot for a
 * chat marked as unread; the pin of a pinned chat with nothing unread.
 *
 * They change with motion (`docs/DESIGN_SYSTEM.md` §5, audit MM-04): a badge pops in and out ([ShownOnChange]), the
 * count rolls ([RollingCount]), the count, the dot and the pin pop in each other's place ([LastBadgeSlot]), and muting
 * or unmuting the chat, or highlighting its row, recolors them on the fast effects spring. Only a change composes a
 * transition ([AnimatedOnChange]), so rows at rest and rows composed as the list scrolls cost what they did.
 */
@Composable
internal fun UnreadBadges(
    item: ChatListItemModel,
    showsKeyword: Boolean,
    highlighted: Boolean,
) {
    AnimatedOnChange(
        target = BadgeTone(item.isMuted, highlighted),
        animated = { transition ->
            val colors = MaterialTheme.colorScheme
            val spec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
            val container by transition.animateColor({ spec }, label = "badgeContainer") {
                colors.unreadBadgeColors(it.muted, it.onSelectedRow).container
            }
            val content by transition.animateColor({ spec }, label = "badgeContent") {
                colors.unreadBadgeColors(it.muted, it.onSelectedRow).content
            }
            BadgeRow(item, showsKeyword, container, content)
        },
    ) { tone ->
        val (container, content) = MaterialTheme.colorScheme.unreadBadgeColors(tone.muted, tone.onSelectedRow)
        BadgeRow(item, showsKeyword, container, content)
    }
}

/** What the badges' colors follow ([unreadBadgeColors]). */
private data class BadgeTone(
    val muted: Boolean,
    val onSelectedRow: Boolean,
)

@Composable
private fun BadgeRow(
    item: ChatListItemModel,
    showsKeyword: Boolean,
    container: Color,
    content: Color,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // At large font scales the chip moves under the preview (RowSupporting), so the title keeps its line.
        item.keyword?.takeIf { showsKeyword }?.let { KeywordChip(it) }
        ShownOnChange(item.hasUnreadReactions) {
            Badge(containerColor = container, contentColor = content) { BadgeIcon(UiR.drawable.ic_favorite_filled) }
        }
        ShownOnChange(item.hasUnreadMention) {
            Badge(containerColor = container, contentColor = content) { BadgeIcon(UiR.drawable.ic_alternate_email) }
        }
        LastBadgeSlot(lastBadgeOf(item), container, content)
    }
}

/** What a row shows after its other badges: a count of topics or messages, a dot, the pin, or nothing. */
private sealed interface LastBadge {
    data class Topics(
        val count: Int,
    ) : LastBadge

    data class Messages(
        val count: Int,
    ) : LastBadge

    data object Dot : LastBadge

    data object Pin : LastBadge

    data object Nothing : LastBadge
}

private fun lastBadgeOf(item: ChatListItemModel): LastBadge {
    val topics = item.unreadTopicCount
    return when {
        topics != null -> LastBadge.Topics(topics)
        item.unreadCount > 0 -> LastBadge.Messages(item.unreadCount)
        item.isMarkedAsUnread -> LastBadge.Dot
        item.isPinned && !item.hasUnreadMention && !item.hasUnreadReactions -> LastBadge.Pin
        else -> LastBadge.Nothing
    }
}

/**
 * The [badge] after the others: one kind taking another's place, or coming or going, pops ([popIn], [popOut]) while
 * the room it takes changes on the fast spatial spring; a count changing within its badge rolls instead.
 */
@Composable
private fun LastBadgeSlot(
    badge: LastBadge,
    container: Color,
    content: Color,
) {
    AnimatedOnChange(
        target = badge,
        key = { it::class },
        animated = { transition ->
            val motion = MaterialTheme.motionScheme
            transition.AnimatedContent(
                transitionSpec = {
                    popIn(motion) togetherWith popOut(motion) using
                        SizeTransform(clip = false) { _, _ -> motion.fastSpatialSpec() }
                },
                contentKey = { it::class },
            ) { LastBadgeContent(it, container, content) }
        },
    ) { LastBadgeContent(it, container, content) }
}

@Composable
private fun LastBadgeContent(
    badge: LastBadge,
    container: Color,
    content: Color,
) {
    when (badge) {
        is LastBadge.Topics -> {
            UnreadTopicsBadge(badge.count, container, content)
        }

        is LastBadge.Messages -> {
            Badge(containerColor = container, contentColor = content) { RollingCount(badge.count) }
        }

        LastBadge.Dot -> {
            Badge(containerColor = container)
        }

        LastBadge.Pin -> {
            val colors = MaterialTheme.colorScheme
            InlineIcon(UiR.drawable.ic_push_pin, colors.onSurfaceVariant, MaterialTheme.sizes.inlineIconSmall)
        }

        // Nothing after the other badges.
        LastBadge.Nothing -> {}
    }
}
