package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.transition.AvatarTransformKey
import dev.kyralabs.pingogram.core.ui.transition.avatarTransform

/**
 * The avatar of [ChatTitle]: the chat's, at `sizes.avatarSmall` in its type's shape, growing into the page that
 * [transformKey] names; where [cluster] (the detailed header) and a group has more than one person who wrote last,
 * up to five of them overlapping ([MemberCluster]).
 */
@Composable
internal fun TitleAvatar(
    header: ChatHeader,
    title: String,
    cluster: Boolean,
    transformKey: AvatarTransformKey?,
) {
    if (cluster && header.members.size > 1) {
        MemberCluster(header.members)
    } else {
        Avatar(
            photo = header.photo,
            name = title,
            id = header.chatId,
            size = MaterialTheme.sizes.avatarSmall,
            modifier = Modifier.avatarTransform(transformKey),
            placeholderIcon = header.placeholderIcon,
            shape = header.avatarShape,
        )
    }
}

/**
 * Up to five people of a group overlapping by a third, each `sizes.avatarExtraSmall` in a ring of the bar's
 * `surfaceContainer`, the newest first at the start; decorative, as the title names the group.
 */
@Composable
private fun MemberCluster(members: List<HeaderMember>) {
    val sizes = MaterialTheme.sizes
    val ring = sizes.avatarRing
    val container = MaterialTheme.colorScheme.surfaceContainer
    Row(horizontalArrangement = Arrangement.spacedBy(-(sizes.avatarExtraSmall / CLUSTER_OVERLAP))) {
        members.forEach { member ->
            Box(
                modifier = Modifier.background(container, CircleShape).padding(ring),
                contentAlignment = Alignment.Center,
            ) {
                Avatar(
                    photo = member.photo,
                    name = member.name.resolve(),
                    id = member.userId,
                    size = sizes.avatarExtraSmall,
                )
            }
        }
    }
}

/** How much of an avatar the next one in the cluster covers: a third. */
private const val CLUSTER_OVERLAP = 3

/** The key of the title's avatar transform: into [profileUserId]'s profile, else the info page [openInfo] opens. */
internal fun avatarTransformKey(
    profileUserId: Long?,
    openInfo: ((chatId: Long) -> Unit)?,
    header: ChatHeader,
): AvatarTransformKey? =
    when {
        profileUserId != null -> AvatarTransformKey.profile(profileUserId)
        openInfo != null -> AvatarTransformKey.chatInfo(header.chatId)
        else -> null
    }
