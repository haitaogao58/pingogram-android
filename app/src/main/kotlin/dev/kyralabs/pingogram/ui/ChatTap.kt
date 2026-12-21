package dev.kyralabs.pingogram.ui

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.domain.usecase.PrefetchChatHistory
import dev.kyralabs.pingogram.core.ui.trace.OpenChatTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * A tap on a chat in the chat list: the tap's feedback shows at once, its open-chat trace begins ([begin]), the
 * conversation opens ([open]) in the same frame, and its messages are read ahead ([prefetch]) in parallel, the
 * conversation joining the reading. Stage 3.3 (owner direction): it used to wait for the prefetch (up to
 * CHAT_PREFETCH_TIMEOUT, 150 ms) before the transition even started, which read as tap and Back both lagging;
 * opening at once and letting the messages land during the centre-expand is the responsive trade. A second tap on
 * the chat just opened does nothing; a tap on another chat takes its place, its reading cancelling the first.
 * Main thread only.
 */
internal class ChatTap(
    private val prefetch: PrefetchChatHistory,
    private val scope: CoroutineScope,
    private val slides: () -> Boolean,
    private val begin: (chatId: Long) -> Unit,
    private val open: (chatId: Long) -> Unit,
) {
    /** The chat whose messages the tap waits for before it opens. */
    private var waitingFor: Long? = null

    fun tap(chatId: Long) {
        if (waitingFor == chatId) return
        begin(chatId)
        waitingFor = null
        scope.launch { prefetch.prefetch(chatId) }
        open(chatId)
    }

    /** The chat list left the screen: nothing opens, and the reading stops unless the conversation joined it. */
    fun cancel() {
        waitingFor = null
        OpenChatTrace.endStep(OpenChatTrace.PREFETCH_WAIT)
        prefetch.cancel()
    }
}

/** The prefetch a [ChatTap] uses, for the Chats tab's destination. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ChatTapEntryPoint {
    fun prefetchChatHistory(): PrefetchChatHistory
}
