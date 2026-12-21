package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.transition.AvatarTransformKey
import dev.kyralabs.pingogram.core.ui.transition.avatarTransform

/**
 * The avatar of [ChatTitle]: the chat's, at `sizes.avatarSmall` in its type's shape, growing into the page that
 * [transformKey] names.
 */
@Composable
internal fun TitleAvatar(
    header: ChatHeader,
    title: String,
    transformKey: AvatarTransformKey?,
) {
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
