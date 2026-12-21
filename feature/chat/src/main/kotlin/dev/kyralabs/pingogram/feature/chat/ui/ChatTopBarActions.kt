package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.Box
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialBadge as Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import dev.kyralabs.pingogram.core.ui.component.CallButtonMenu
import dev.kyralabs.pingogram.core.ui.component.CallStarter
import dev.kyralabs.pingogram.core.ui.component.LocalCallStarter
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.secret.SecretChatHeader
import dev.kyralabs.pingogram.feature.chat.ui.secret.selfDestructShortText
import dev.kyralabs.pingogram.feature.chat.ui.secret.selfDestructText
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The detailed header's buttons for [header]'s chat (`docs/DESIGN_SYSTEM.md` §13.5), before "More options": a forum's
 * [topicAction] ("New topic", "Manage topic"), a channel's notifications toggle ([onSetMuted]), a secret chat's
 * self-destruct timer ([SecretChatActions], through [onSecretChatEvent]), or the call button of a private chat with a
 * person ([ChatHeader.callUserId], through [LocalCallStarter]).
 */
@Composable
internal fun DetailedActions(
    header: ChatHeader,
    onSecretChatEvent: (SecretChatEvent) -> Unit,
    onSetMuted: (Boolean) -> Unit,
    topicAction: BarAction?,
) {
    val secret = header.secret
    val callUserId = header.callUserId
    val calls = LocalCallStarter.current
    when {
        topicAction != null -> BarActionButton(topicAction)
        header.isChannel -> MuteToggle(header.isMuted, onSetMuted)
        secret != null -> SecretChatActions(secret, onSecretChatEvent)
        callUserId != null && calls != null -> CallAction(callUserId, calls)
    }
}

/**
 * The self-destruct timer of a secret chat, a filled tonal icon button with the expressive press shapes, whose sheet
 * opens the encryption key (`docs/DESIGN_SYSTEM.md` §6). A timer that is on shows in short on a `primary` badge
 * ("30s"); the timer cannot change before the chat is ready or after it ended, and is disabled then.
 */
@Composable
private fun SecretChatActions(
    secret: SecretChatHeader,
    onEvent: (SecretChatEvent) -> Unit,
) {
    val resources = LocalResources.current
    val seconds = secret.selfDestructSeconds
    val timerLabel =
        if (seconds > 0) {
            stringResource(R.string.secret_timer_button, selfDestructText(resources, seconds))
        } else {
            stringResource(R.string.secret_timer_button_off)
        }
    // The badge over the button's top end, inside its touch target, so it never covers the next button; not inside
    // the button, which clips its content to its shape.
    Box {
        ChatGlassIconButton(onClick = { onEvent(SecretChatEvent.OpenTimer) }, enabled = secret.canSetTimer) {
            Icon(painter = painterResource(UiR.drawable.ic_timer), contentDescription = timerLabel)
        }
        if (seconds > 0) {
            Badge(
                modifier = Modifier.align(Alignment.TopEnd),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                // Its text grows with the font up to BADGE_MAX_FONT_SCALE only: larger, the badge would hide the timer
                // it labels (the button's name says the timer in full for screen readers).
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides
                        Density(
                            density.density,
                            density.fontScale.coerceAtMost(BADGE_MAX_FONT_SCALE),
                        ),
                ) {
                    Text(selfDestructShortText(resources, seconds), maxLines = 1)
                }
            }
        }
    }
}

/** The largest font scale the timer's badge follows, where it still leaves the timer's icon to be seen. */
private const val BADGE_MAX_FONT_SCALE = 1.3f

/**
 * Calls the other side of a private chat (`REQUIREMENTS.md` FR-V1), a filled tonal icon button as the others: a voice
 * call at once, or a menu of a voice and a video call where the user can get a video call ([CallButtonMenu]).
 */
@Composable
private fun CallAction(
    userId: Long,
    calls: CallStarter,
) {
    CallButtonMenu(userId = userId, calls = calls) { onClick, modifier ->
        ChatGlassIconButton(onClick = onClick, modifier = modifier) {
            Icon(
                painter = painterResource(UiR.drawable.ic_call_filled),
                contentDescription = stringResource(R.string.chat_call),
            )
        }
    }
}

/**
 * The top bar's navigation icon: close in selection mode ([selectedCount] not null, [onClearSelection]), else back
 * ([onBack]); nothing without back, in the detail pane beside the chat list. Filled tonal as "More options" at the
 * other end (owner decision 2026-12-04).
 */
@Composable
internal fun ChatNavigationIcon(
    selectedCount: Int?,
    onClearSelection: () -> Unit,
    onBack: (() -> Unit)?,
) {
    when {
        selectedCount != null -> TonalBarButton(R.string.selection_clear, UiR.drawable.ic_close, onClearSelection)
        onBack != null -> TonalBarButton(R.string.chat_back, UiR.drawable.ic_arrow_back, onBack)
    }
}
