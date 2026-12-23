package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.SenderAction
import dev.kyralabs.pingogram.feature.chat.ui.thread.ThreadState
import kotlinx.coroutines.flow.first

internal class ChatSources(
    val chat: ChatLookup,
    val group: ChatGroup,
    val actions: List<SenderAction>,
    /** Null until the chat was first shown. */
    val unreadAfterId: Long?,
    val thread: ThreadState,
    /**
     * Stage 7.3: the newest message the screen has shown this session (0 for
     * none), for the jump badge's optimistic count ([ChatStateMapper]): what
     * the user has seen stops counting at once, without waiting for TDLib's
     * read-inbox receipt to come back through the chat.
     */
    val seenUpToId: Long = 0,
)
