package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialBadge as Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A count of topics (a forum's) or chats (a community's) with unread messages, rather than of messages (owner decision
 * 2026-11-15, `docs/DESIGN_SYSTEM.md` §6 "Chat list row"): Material's `Badge` with its sizes and the count in its
 * style, the
 * topic symbol (`ic_mode_comment`, [sizes.badgeIcon]) before the number, so it does not read as a message count. In
 * [container] and [content]: `primary` / `onPrimary`, or the muted colors. Decorative: the row's description says it.
 *
 * Stage 6.7 (owner: 消息角标左下角多了一块角): the speech-bubble tail is
 * gone. It was a `background(container, speechBubbleShape)` modifier in
 * front of the glass badge, whose own pill clip only clips what draws
 * after it — the tail's square bottom-start corner protruded past the
 * pill as a dark block. The badge is one clean glass pill now, its
 * container colour classifying onto the glass tint role like every
 * other row badge.
 */
@Composable
internal fun UnreadTopicsBadge(
    count: Int,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Badge(
        modifier = modifier,
        containerColor = container,
        contentColor = content,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall / 2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(UiR.drawable.ic_mode_comment),
                contentDescription = null,
                modifier = Modifier.size(MaterialTheme.sizes.badgeIcon),
            )
            RollingCount(count)
        }
    }
}
