package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.TextQuote
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import dev.kyralabs.pingogram.feature.chat.ui.ActionContext
import dev.kyralabs.pingogram.feature.chat.ui.BookmarkEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatMessageActions
import dev.kyralabs.pingogram.feature.chat.ui.DeleteMessagesDialog
import dev.kyralabs.pingogram.feature.chat.ui.ListenEvent
import dev.kyralabs.pingogram.feature.chat.ui.MessageActionsSheet
import dev.kyralabs.pingogram.feature.chat.ui.MessageDrafts
import dev.kyralabs.pingogram.feature.chat.ui.PollEvent
import dev.kyralabs.pingogram.feature.chat.ui.ReminderEvent
import dev.kyralabs.pingogram.feature.chat.ui.ReplyEvent
import dev.kyralabs.pingogram.feature.chat.ui.SelectionEvent
import dev.kyralabs.pingogram.feature.chat.ui.SummaryEvent
import dev.kyralabs.pingogram.feature.chat.ui.TranslationEvent
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReplaceMedia
import dev.kyralabs.pingogram.feature.chat.ui.poll.ChatPolls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * The conversation's message menu on the pinned messages page (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page"):
 * its own [ChatMessageActions], acting on the pins ([current]) as in the conversation, checking what TDLib allows.
 *
 * - **On the page**: the menu itself ([sheet]) and its reactions, who saw or reacted ([ChatEffect.OpenInteractions]),
 *   copying the text or the link, a pressed link opened or copied, unpinning, deleting ([deleteDialog]), and taking a
 *   vote back or stopping a poll ([ChatPolls]).
 * - **In the conversation**: what needs it ([Output.handOver] the message and the event its own menu sends, which it
 *   checks again): replying and editing (the composer), quoting, replying in another chat, forwarding, selecting,
 *   reporting, saving to Downloads, a reminder, a bookmark, listening, translating and a poll's statistics.
 * - Pins are sent and pinned: sending again and pinning are not offered.
 */
internal class PinnedMenu(
    chatId: Long,
    actions: MessageActionRepository,
    polls: ChatPolls,
    scope: CoroutineScope,
    current: suspend () -> ActionContext?,
    output: Output,
) {
    private val handOver = output.handOver

    private val menu =
        ChatMessageActions(
            chatId = chatId,
            repository = actions,
            composer = HandedOverDrafts(handOver),
            scope = scope,
            current = current,
            onEffect = output.onEffect,
            onForward = { album -> handOver(album.first().id, ChatEvent.Forward(album.first().id)) },
            onSelect = { ids -> handOver(ids.first(), SelectionEvent.Select(ids.first())) },
            onReport = { ids -> handOver(ids.first(), SelectionEvent.Report(ids.first())) },
            onReplyElsewhere = { id -> handOver(id, ReplyEvent.ReplyElsewhere(id)) },
            onSave = { album -> handOver(album.first().id, SelectionEvent.SaveToDownloads(album.first().id)) },
            onRetractVote = polls::retract,
            onStopPoll = polls::askStop,
        )

    /** The menu open; null while none is. */
    val sheet: StateFlow<MessageActionsSheet?> get() = menu.sheet

    /** The delete confirmation shown; null while none is. */
    val deleteDialog: StateFlow<DeleteMessagesDialog?> get() = menu.deleteDialog

    /** Takes [event], one of the menu's or of a screen reader's message actions; nothing for others. */
    fun onEvent(event: ChatEvent) {
        when (event) {
            is ChatEvent.ShowMessageActions -> menu.show(event.messageId)
            is ChatEvent.ShowAllReactions -> menu.show(event.messageId, showsPicker = true)
            is ChatEvent.ShowInteractions -> menu.showInteractions(event.messageId, event.reactions)
            ChatEvent.ExpandReactions -> menu.showPicker(true)
            ChatEvent.CollapseReactions -> menu.showPicker(false)
            ChatEvent.DismissMessageActions -> menu.dismiss()
            is ChatEvent.ToggleReaction -> menu.toggleReaction(event.messageId, event.label)
            is ChatEvent.Copy -> menu.copy(event.messageId)
            is ChatEvent.Reply -> menu.reply(event.messageId)
            is ChatEvent.Edit -> menu.edit(event.messageId)
            is ChatEvent.Forward -> menu.forward(event.messageId)
            is ChatEvent.ShowFileName -> menu.showFileName(event.messageId)
            is ChatEvent.Unpin -> menu.unpin(event.messageId)
            is ChatEvent.Delete -> menu.delete(event.messageId)
            is ChatEvent.ConfirmDelete -> menu.confirmDelete(event.forEveryone)
            ChatEvent.DismissDelete -> menu.dismissDelete()
            is PollEvent.RetractVote -> menu.retractVote(event.messageId)
            is PollEvent.StopPoll -> menu.stopPoll(event.messageId)
            is ReplyEvent -> onReplyEvent(event)
            is SelectionEvent -> onSelectionEvent(event)
            else -> event.handedOverMessageId()?.let { handOverNow(it, event) }
        }
    }

    private fun onReplyEvent(event: ReplyEvent) {
        when (event) {
            is ReplyEvent.ReplyElsewhere -> menu.replyElsewhere(event.messageId)
            is ReplyEvent.CopyLink -> menu.copyLink(event.messageId)
            is ReplyEvent.OpenUrl -> menu.openUrl(event.url)
            is ReplyEvent.CopyUrl -> menu.copyUrl(event.url)
            is ReplyEvent.AddToCalendar -> menu.addToCalendar(event.messageId, event.event)
            is ReplyEvent.OpenInMaps -> menu.openInMaps(event.address)
            is ReplyEvent.Quote -> handOverNow(event.messageId, event)
            else -> Unit
        }
    }

    private fun onSelectionEvent(event: SelectionEvent) {
        when (event) {
            is SelectionEvent.Select -> menu.select(event.messageId)
            is SelectionEvent.Report -> menu.report(event.messageId)
            is SelectionEvent.SaveToDownloads -> menu.saveToDownloads(event.messageId)
            else -> Unit
        }
    }

    /** Closes the menu and hands [event] for message [messageId] to the conversation, which checks it. */
    private fun handOverNow(
        messageId: Long,
        event: ChatEvent,
    ) {
        menu.dismiss()
        handOver(messageId, event)
    }

    /** Where the menu's snackbars and other effects go ([onEffect]), and what it hands on ([handOver]). */
    class Output(
        val handOver: (messageId: Long, event: ChatEvent) -> Unit,
        val onEffect: (ChatEffect) -> Unit,
    )

    /** Replies and edits, which need the composer: the conversation starts them ([handOver]). */
    private class HandedOverDrafts(
        private val handOver: (messageId: Long, event: ChatEvent) -> Unit,
    ) : MessageDrafts {
        override fun reply(
            messageId: Long,
            quote: TextQuote?,
        ) = handOver(messageId, ChatEvent.Reply(messageId))

        override fun edit(
            message: Message,
            replace: ReplaceMedia?,
        ) = handOver(message.id, ChatEvent.Edit(message.id))
    }
}

/** The message of a menu action the page hands to the conversation as it is, unchecked; null for other events. */
private fun ChatEvent.handedOverMessageId(): Long? =
    when (this) {
        is ReminderEvent.Open -> messageId
        is BookmarkEvent.Open -> messageId
        is ListenEvent.Message -> messageId
        is TranslationEvent.Translate -> messageId
        is TranslationEvent.ShowOriginal -> messageId
        is SummaryEvent.Summarize -> messageId
        is SummaryEvent.ShowFullText -> messageId
        is PollEvent.OpenStatistics -> messageId
        else -> null
    }
