package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.component.LocalCallStarter
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.listen.LocalListenToUnread
import dev.kyralabs.pingogram.feature.chat.ui.menu.LocalChatMenuEnd
import dev.kyralabs.pingogram.feature.chat.ui.secret.SecretChatHeader
import kotlinx.coroutines.flow.flowOf
import dev.kyralabs.pingogram.core.ui.R as UiR

// The conversation's "More options" (`docs/DESIGN_SYSTEM.md` §13.5).

/** Opens the conversation's chat's own wallpaper page, its "Chat wallpaper"; null where the app has none. */
internal val LocalOpenChatWallpaper = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * What "More options" offers for [header]'s chat, in its order: search ([onSearch]) in every chat, the header's
 * [barActions] ([compactBarActions], or [detailedBarActions] for what the detailed one has no button for), "Chat
 * wallpaper" ([onOpenWallpaper]) where the chat can have its own, then the info page ([onOpenInfo]) and a channel's
 * "Listen to unread posts" ([LocalListenToUnread]).
 */
@Composable
internal fun moreItems(
    header: ChatHeader,
    onSearch: (() -> Unit)?,
    onOpenInfo: (() -> Unit)?,
    barActions: List<BarAction> = emptyList(),
    onOpenWallpaper: (() -> Unit)? = null,
): List<BarAction> {
    val listen = LocalListenToUnread.current.takeIf { header.isChannel }
    return buildList {
        onSearch?.let { add(BarAction(R.string.search_open, UiR.drawable.ic_search, onClick = it)) }
        addAll(barActions)
        if (onOpenWallpaper != null && header.canSetWallpaper) {
            add(BarAction(R.string.chat_wallpaper, UiR.drawable.ic_image, onClick = onOpenWallpaper))
        }
        onOpenInfo?.let {
            val label = if (header.isChannel) R.string.chat_channel_info else R.string.chat_group_info
            add(BarAction(label, UiR.drawable.ic_info, onClick = it))
        }
        listen?.let { add(BarAction(R.string.listen_unread, UiR.drawable.ic_graphic_eq, onClick = it)) }
    }
}

/**
 * The compact header's items, so nothing shows twice: "Mute" (forever) or "Unmute" ([onSetMuted]) in every chat that
 * can be muted, then what the detailed one shows as buttons ([DetailedActions]): a private chat's calls, a secret
 * chat's timer and key ([onSecretChatEvent]) and a forum's [topicAction].
 */
@Composable
internal fun compactBarActions(
    header: ChatHeader,
    onSetMuted: (Boolean) -> Unit,
    onSecretChatEvent: (SecretChatEvent) -> Unit,
    topicAction: BarAction?,
): List<BarAction> {
    val calls = callActions(header.callUserId)
    return buildList {
        if (header.canMute) add(muteAction(header.isMuted, onSetMuted))
        addAll(calls)
        header.secret?.let { addAll(secretActions(it, onSecretChatEvent)) }
        topicAction?.let(::add)
    }
}

/**
 * The detailed header's items for what it has no button for: "Mute" (forever) or "Unmute" ([onSetMuted]) in every chat
 * that can be muted but a channel, whose notifications toggle is a button ([DetailedActions]).
 */
internal fun detailedBarActions(
    header: ChatHeader,
    onSetMuted: (Boolean) -> Unit,
): List<BarAction> =
    listOfNotNull(muteAction(header.isMuted, onSetMuted).takeIf { header.canMute && !header.isChannel })

/** "Voice call", "Video call" where the other user can get one, and the debug build's demo call, for [userId]. */
@Composable
private fun callActions(userId: Long?): List<BarAction> {
    val calls = LocalCallStarter.current
    val canVideoCall by remember(calls, userId) {
        userId?.let { calls?.canVideoCall(it) } ?: flowOf(false)
    }.collectAsStateWithLifecycle(false)
    if (userId == null || calls == null) return emptyList()
    return buildList {
        add(BarAction(UiR.string.call_voice, UiR.drawable.ic_call, onClick = { calls.call(userId) }))
        if (canVideoCall) {
            add(
                BarAction(UiR.string.call_video, UiR.drawable.ic_videocam, onClick = { calls.videoCall(userId) }),
            )
        }
        if (calls.canReceiveDemoCall) {
            add(
                BarAction(UiR.string.call_receive_demo, UiR.drawable.ic_call_incoming, onClick = {
                    calls.receiveDemoCall(userId)
                }),
            )
        }
    }
}

/** "Mute", forever, or "Unmute" where the chat is muted. */
private fun muteAction(
    isMuted: Boolean,
    onSetMuted: (Boolean) -> Unit,
): BarAction =
    if (isMuted) {
        BarAction(R.string.chat_unmute, UiR.drawable.ic_notifications, onClick = { onSetMuted(false) })
    } else {
        BarAction(R.string.chat_mute, UiR.drawable.ic_notifications_off, onClick = { onSetMuted(true) })
    }

/** A secret chat's "Self-destruct timer" while it can be changed, and its "Encryption key". */
private fun secretActions(
    secret: SecretChatHeader,
    onEvent: (SecretChatEvent) -> Unit,
): List<BarAction> =
    buildList {
        if (secret.canSetTimer) {
            add(
                BarAction(
                    R.string.secret_timer_title,
                    UiR.drawable.ic_timer,
                    onClick = { onEvent(SecretChatEvent.OpenTimer) },
                ),
            )
        }
        add(BarAction(R.string.secret_key_button, UiR.drawable.ic_key, onClick = { onEvent(SecretChatEvent.OpenKey) }))
    }

/**
 * "More options" with [items] in their order, in an expressive [DropdownMenuPopup], then the chat's [destructive] items
 * ([LocalChatMenuEnd], [MoreMenuGroups]); nothing when there are none. An item with a menu of its own opens it in the
 * menu's place, anchored to the same button.
 */
@Composable
internal fun MoreMenu(
    items: List<BarAction>,
    destructive: List<BarAction> = LocalChatMenuEnd.current,
) {
    if (items.isEmpty() && destructive.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    // The label of the item whose own menu shows.
    var opened by remember { mutableStateOf<Int?>(null) }
    Box {
        TonalBarButton(R.string.chat_more_options, UiR.drawable.ic_more_vert) { expanded = true }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            MoreMenuGroups(items, destructive) { item ->
                expanded = false
                if (item.menu != null) opened = item.label else item.onClick()
            }
        }
        items.forEach { item -> item.menu?.invoke(opened == item.label) { opened = null } }
    }
}

/** [action] as a filled tonal icon button, the detailed header's; its menu, where it has one, anchored to it. */
@Composable
internal fun BarActionButton(action: BarAction) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TonalBarButton(action.label, action.icon) { if (action.menu != null) expanded = true else action.onClick() }
        action.menu?.invoke(expanded) { expanded = false }
    }
}

/** A filled tonal icon button with the expressive press shapes, as every button of the conversation's top bar. */
@Composable
internal fun TonalBarButton(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
) {
    ChatGlassIconButton(onClick = onClick) {
        Icon(painter = painterResource(icon), contentDescription = stringResource(label))
    }
}

/** A channel's notifications on and off in the detailed header, a filled tonal toggle. */
@Composable
internal fun MuteToggle(
    isMuted: Boolean,
    onSetMuted: (Boolean) -> Unit,
) {
    // Notifications on reads as chosen: a deeper primary glass; off, the plain chat glass.
    val colors = MaterialTheme.colorScheme
    ChatGlassIconButton(
        onClick = { onSetMuted(!isMuted) },
        tint =
            if (isMuted) {
                colors.secondaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA)
            } else {
                colors.primaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA)
            },
        contentColor = if (isMuted) colors.onSurface else colors.onPrimaryContainer,
    ) {
        Icon(
            painter =
                painterResource(if (isMuted) UiR.drawable.ic_notifications_off else UiR.drawable.ic_notifications),
            contentDescription = stringResource(R.string.chat_notifications),
        )
    }
}
