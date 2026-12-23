package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Reports the messages a conversation shows to TDLib as viewed ([ChatRepository.viewMessages]), for [ChatViewModel]
 * (`docs/PERFORMANCE.md` §3): TDLib then reads them and updates the chat's unread counts.
 *
 * - **Batched**: whatever came into view goes as soon as there is any, then at most once per [VIEW_INTERVAL_MILLIS],
 *   everything that came into view meanwhile in one call.
 * - **Once each** while the view model lives (the screen session), however often it scrolls back into view.
 * - **Only while the chat is open** in TDLib ([setOpen]), between the screen's start and stop; what came into view
 *   meanwhile waits for the next start.
 * - **Failures** are logged without the ids and not retried: TDLib then just does not read those messages yet.
 *
 * Runs in [scope] for as long as it lives, from [start] on; main thread only.
 */
internal class MessageViews(
    private val chatId: Long,
    private val repository: ChatRepository,
    private val scope: CoroutineScope,
    private val log: ChatLog,
) {
    private val isOpen = MutableStateFlow(false)

    /** What came into view and was not reported yet. */
    private val pending = MutableStateFlow<Set<Long>>(emptySet())

    private val viewed = HashSet<Long>()

    /** Starts reporting, once: the view model starts it after the frame that created it. */
    fun start() {
        scope.launch { report() }
    }

    /** Whether the chat is open in TDLib, which reading needs. */
    fun setOpen(open: Boolean) {
        isOpen.value = open
        // Stage 6.7: closing flushes whatever is still pending at once. Before, pending ids waited for
        // the next start, so entering a channel and leaving right away left its unread badge standing
        // until a later visit (owner: 必须在频道里看差不多一两秒才消失). The chat was open when these
        // were seen; the flush races closeChat, which TDLib orders after the viewMessages sent here.
        if (!open && pending.value.isNotEmpty()) {
            scope.launch { flush() }
        }
    }

    /** Sends the pending ids now, whatever the batching interval says. */
    private suspend fun flush() {
        val ids = pending.value - viewed
        if (ids.isEmpty()) return
        pending.value = emptySet()
        viewed += ids
        repository.viewMessages(chatId, ids.sorted()).onFailure { error ->
            // Stage 7.5: a read report is background behaviour — silent, counted, never a toast.
            log.warn("viewMessages failed: ${error::class.simpleName}")
            ErrorToastGuard.silent("read-report", error)
        }
    }

    /** The messages the screen shows now. */
    fun setVisible(messageIds: Set<Long>) {
        val new = messageIds - viewed
        if (new.isNotEmpty()) pending.update { it + new }
    }

    private suspend fun report() {
        while (true) {
            combine(isOpen, pending) { open, pending -> open && pending.isNotEmpty() }.first { it }
            flush()
            delay(VIEW_INTERVAL_MILLIS)
        }
    }

    companion object {
        /** How often at most the messages on screen go to TDLib (`docs/PERFORMANCE.md` §3). */
        const val VIEW_INTERVAL_MILLIS = 300L
    }
}
