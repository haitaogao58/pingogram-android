package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.kyralabs.pingogram.core.ui.component.VoiceChatBarSlot
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.trace.tracedDisposal
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaViewport
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.drop.ChatDropZone
import dev.kyralabs.pingogram.feature.chat.ui.drop.chatDropTarget
import dev.kyralabs.pingogram.feature.chat.ui.drop.rememberChatDropState
import dev.kyralabs.pingogram.feature.chat.ui.keyword.ConversationCards
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.ScheduledBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.translation.TranslateBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackEvent
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackSlot
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackUi

/**
 * The messages, between the bars and the composer. A photo, video or GIF going to or from the media viewer ends within
 * them, below the top bars and above the composer; files dragged from another app drop on all of them, where the chat
 * takes attachments (board 35a). The conversation's top bars (its action bar, the voice chat, pinned messages,
 * translate, scheduled messages and welcome pack bars, [ConversationTopBars]) float over their top in one stack, as
 * the composer's bars over their bottom (`docs/DESIGN_SYSTEM.md` §6): the messages run under them, and the list's top
 * padding grows by the stack's height ([topBarsHeight], measured by the scaffold that draws the stack).
 *
 * Stage 6.2: the stack itself is drawn by `ChatScaffold`, as a sibling overlay outside this sheet's recording, not
 * here. Inside the sheet the only backdrop on offer was the wallpaper-only one the bubbles sample, so the pinned bar
 * (and every bar in the stack) refracted the bare wallpaper and painted it opaquely over the messages scrolling
 * behind it — on a plain theme-color wallpaper, a flat opaque pill the owner could not see through. Outside the
 * recording the stack samples the screen backdrop (wallpaper and messages together), exactly as the top bar capsule
 * and the composer already do.
 */
@Suppress("LongParameterList") // The state and the list's parts, the overlay drawn above them, the bars' height.
@Composable
internal fun ColumnScope.MessagesArea(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    listState: LazyListState,
    bubbleResources: BubbleResources,
    contentPadding: PaddingValues,
    nextChannel: NextChannel?,
    onSearch: (() -> Unit)?,
    topBarsHeight: IntState,
    overlay: @Composable () -> Unit,
) {
    val drop = rememberChatDropState()
    val density = LocalDensity.current
    val typingPadding = contentPadding.withTypingRoom(state.typing).withJumpRoom(state.content)
    val bodyPadding = remember(typingPadding, density) { FloatingTopPadding(typingPadding, topBarsHeight, density) }
    // The media's way to and from the viewer ends under the top bars, not over them.
    val viewportPadding = remember(contentPadding, density) { contentPadding.belowFloating(topBarsHeight, density) }
    val takesFiles = (state.composer as? ComposerUiState.Available)?.attachOptions?.isNotEmpty() == true
    Box(
        Modifier
            .weight(1f)
            .sharedMediaViewport(viewportPadding)
            .chatDropTarget(takesFiles, drop) { uris, isMedia ->
                onEvent(if (isMedia) ChatEvent.AttachMedia(uris) else ChatEvent.AttachFiles(uris))
            },
    ) {
        ChatBody(state, onEvent, listState, bubbleResources, bodyPadding, nextChannel, topBarsHeight, onSearch)
        MessagesBottom(state.typing, contentPadding)
        overlay()
        ChatDropZone(
            drop,
            state.header
                ?.title
                ?.resolve()
                .orEmpty(),
        )
    }
}

/**
 * The bars [MessagesArea] floats over the top of the messages: what TDLib suggests about a chat someone new started
 * and a keyword alert's matches, the chat's voice chat (joined on feature:calls' screen, ADR 0023), pinned messages,
 * translate, scheduled messages and the welcome pack.
 */
@Composable
internal fun ColumnScope.ConversationTopBars(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    contentPadding: PaddingValues,
    onOpenScheduledMessages: (() -> Unit)? = null,
    welcome: WelcomePackUi? = null,
    onWelcomeEvent: (WelcomePackEvent) -> Unit = {},
) {
    tracedDisposal("chat.bars.dispose") {
        ConversationCards(contentPadding)
        state.header?.let { VoiceChatBarSlot(it.chatId, contentPadding) }
        PinnedBarSlot(state.pinnedBar, onEvent, contentPadding)
        TranslateBarSlot(state.translateBar, onEvent, contentPadding)
        ScheduledBarSlot(state.scheduledBar, onOpenScheduledMessages, contentPadding)
        WelcomePackSlot(welcome, onWelcomeEvent, contentPadding)
    }
}

/** The floating stack of the conversation's top bars, for tests. */
internal const val TOP_BARS_TEST_TAG = "top_bars"

/**
 * [this] with room below the newest loaded entry for the centred jump button while the history does not reach the
 * newest message ([content]), when the button shows even at the list's end: the row saying newer messages load, or
 * could not, then sits above the button instead of under it.
 */
@Composable
private fun PaddingValues.withJumpRoom(content: ChatContent): PaddingValues {
    if ((content as? ChatContent.Content)?.reachedEnd != false) return this
    val direction = LocalLayoutDirection.current
    // The button's height and the room Scaffold leaves between it and the composer below.
    val room = ButtonDefaults.MediumContainerHeight + MaterialTheme.spacing.large
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = calculateTopPadding(),
        end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + room,
    )
}
