package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Composable
import dev.kyralabs.pingogram.core.ui.transition.LocalCoverSettled
import dev.kyralabs.pingogram.core.ui.transition.rememberEnterSettled

/**
 * Whether the conversation's messages may show now: messages composed in the middle of the slide drop its frames
 * (`docs/audit/smoothness-audit-2026-12.md`, F1), so unless they were in memory as it opened ([opensWithMessages], at
 * the start of the enter), they wait for the enter to settle.
 */
@Composable
internal fun rememberShowsMessages(opensWithMessages: Boolean): Boolean {
    val enterSettled = rememberEnterSettled()
    // Stage 6.5: inside the cover slide (chat over the list) even
    // in-memory messages wait for the slide to nearly settle. Composing
    // them in the waited first frame was the click-then-stall: the
    // slide could not start until that composition landed, and a
    // channel's media/file bubbles made it a long frame. The page
    // (wallpaper, title pill, composer) slides in at once; messages
    // fill in on the slide's slow tail. Pushed destinations keep the
    // in-memory bypass, as before.
    val inCover = LocalCoverSettled.current != null
    return (opensWithMessages && !inCover) || enterSettled
}

/** This state, its content still loading until the messages may show ([rememberShowsMessages]). */
internal fun ChatUiState.untilMessagesShow(showsMessages: Boolean): ChatUiState =
    if (showsMessages) this else copy(content = ChatContent.Loading)
