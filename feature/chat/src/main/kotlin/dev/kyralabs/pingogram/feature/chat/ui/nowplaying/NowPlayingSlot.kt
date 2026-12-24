package dev.kyralabs.pingogram.feature.chat.ui.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlinx.coroutines.flow.StateFlow

/**
 * The player pill's slot in conversation [chatId] ([LocalNowPlayingBar]): what [playing] says plays (the
 * [NowPlayingViewModel]'s state), unless its message is among the [visibleMessageIds] of this chat, whose bubble then
 * shows it. It reads both there alone, so playing and scrolling recompose the pill and not the conversation. Its
 * buttons go to [onEvent]; its two lines to [onOpen] too, with the chat and message.
 */
@Composable
internal fun rememberNowPlayingSlot(
    playing: StateFlow<NowPlayingState?>,
    chatId: Long,
    visibleMessageIds: StateFlow<Set<Long>>,
    onEvent: (NowPlayingEvent) -> Unit,
    onOpen: (chatId: Long, messageId: Long) -> Unit,
): @Composable (PaddingValues) -> Unit {
    val state = playing.collectAsStateWithLifecycle()
    val visible = visibleMessageIds.collectAsStateWithLifecycle()
    val currentOnEvent by rememberUpdatedState(onEvent)
    val currentOnOpen by rememberUpdatedState(onOpen)
    return remember(state, visible, chatId) {
        val shown =
            derivedStateOf {
                state.value?.takeUnless { it.chatId == chatId && it.messageId in visible.value }
            }
        val sendEvent = { event: NowPlayingEvent ->
            val now = shown.value
            if (event == NowPlayingEvent.Open && now != null && !now.isSong) currentOnOpen(now.chatId, now.messageId)
            currentOnEvent(event)
        }
        { padding -> NowPlayingSlot(shown, sendEvent, padding) }
    }
}

/** The pill, growing in and shrinking away on the default spatial spring like the conversation's other bars. */
@Composable
private fun NowPlayingSlot(
    playing: State<NowPlayingState?>,
    onEvent: (NowPlayingEvent) -> Unit,
    padding: PaddingValues,
) {
    val motion = MaterialTheme.motionScheme
    val current = playing.value
    val last = remember { mutableStateOf(current) }
    SideEffect { if (current != null) last.value = current }
    val shown = current ?: last.value
    val direction = LocalLayoutDirection.current
    val small = MaterialTheme.spacing.small
    AnimatedVisibility(
        visible = current != null,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
    ) {
        shown?.let {
            NowPlayingBar(
                pill = it.pill,
                progress = it.progress,
                onEvent = onEvent,
                modifier =
                    Modifier.padding(
                        start = padding.calculateStartPadding(direction) + small,
                        top = padding.calculateTopPadding() + small,
                        end = padding.calculateEndPadding(direction) + small,
                    ),
            )
        }
    }
}

/** The player pill's slot, provided by the conversation's route; null shows none. */
internal val LocalNowPlayingBar = compositionLocalOf<(@Composable (PaddingValues) -> Unit)?> { null }
