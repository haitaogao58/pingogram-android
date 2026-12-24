package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.PollEffect
import dev.kyralabs.pingogram.feature.chat.ui.ReplyEffect
import dev.kyralabs.pingogram.feature.chat.ui.interactions.MessageInteractionsRequest

/** One-off effects of the pinned messages page. */
sealed interface PinnedPageEffect {
    /** The page leaves, back to the conversation, which shows the message jumped to. */
    data object Leave : PinnedPageEffect

    data class CopyText(
        val text: String,
    ) : PinnedPageEffect {
        override fun toString() = "CopyText(…)"
    }

    /** Show a file's full [name] in a dialog, untruncated, with a copy button (stage 7.7). */
    data class ShowFileName(
        val name: String,
    ) : PinnedPageEffect {
        override fun toString() = "ShowFileName(…)"
    }

    /** Open the photo, video or GIF of message [messageId] of chat [chatId] in the media viewer, above the page. */
    data class OpenMedia(
        val chatId: Long,
        val messageId: Long,
    ) : PinnedPageEffect

    /** Open a downloaded document in another app ([open]); a snackbar if no app takes it. */
    data class OpenFile(
        val open: ChatEffect.OpenFile,
    ) : PinnedPageEffect

    /** Open the profile of user [userId], above the page. */
    data class OpenProfile(
        val userId: Long,
    ) : PinnedPageEffect

    /** Open chat [chatId], above the page. */
    data class OpenChat(
        val chatId: Long,
    ) : PinnedPageEffect

    /** Open chat [chatId] at message [messageId], above the page: where a forward comes from. */
    data class OpenMessage(
        val chatId: Long,
        val messageId: Long,
    ) : PinnedPageEffect

    /** Open the comments or replies of a pinned message, [topic] of chat [chatId], above the page. */
    data class OpenThread(
        val chatId: Long,
        val topic: MessageTopic,
    ) : PinnedPageEffect

    /** Open a pinned location or venue in a maps app ([open]); a snackbar if there is none. */
    data class OpenLocation(
        val open: ChatEffect.OpenLocation,
    ) : PinnedPageEffect

    /** The forward's sender hides their account: a snackbar says so. */
    data object ForwardSourceHidden : PinnedPageEffect

    /** Open the link [url] of a poll's text, as the conversation does; a snackbar if no app can. */
    data class OpenUrl(
        val url: String,
    ) : PinnedPageEffect {
        override fun toString() = "OpenUrl(…)"
    }

    /** Telegram took the answer to a quiz, [correct] or not: the conversation's haptic. */
    data class QuizAnswered(
        val correct: Boolean,
    ) : PinnedPageEffect

    /** What was tapped is no longer possible for that message: a snackbar says so. */
    data object ActionUnavailable : PinnedPageEffect

    /** A message's link copied, a found date or address opened, or a quote refused, as in the conversation. */
    data class Reply(
        val effect: ReplyEffect,
    ) : PinnedPageEffect

    /** Open who saw a pinned message or reacted to it ([request]), as in the conversation. */
    data class OpenInteractions(
        val request: MessageInteractionsRequest,
    ) : PinnedPageEffect

    /** A voice message's or song's file could not be played: a snackbar says so. */
    data object PlaybackFailed : PinnedPageEffect

    data object UnpinnedAll : PinnedPageEffect

    data class ShowError(
        val error: DomainError,
    ) : PinnedPageEffect
}

/**
 * What the conversation's helpers the page shares (mentions, forwards, polls, the message menu) send, as the page's own
 * effect; null for what the page does not do.
 */
internal fun ChatEffect.toPinnedEffect(): PinnedPageEffect? =
    when (this) {
        is ChatEffect.OpenProfile -> PinnedPageEffect.OpenProfile(userId)
        is ChatEffect.OpenChat -> PinnedPageEffect.OpenChat(chatId)
        is ChatEffect.OpenMessage -> PinnedPageEffect.OpenMessage(chatId, messageId)
        is ChatEffect.OpenUrl -> PinnedPageEffect.OpenUrl(url)
        is PollEffect.QuizAnswered -> PinnedPageEffect.QuizAnswered(correct)
        is ChatEffect.CopyText -> PinnedPageEffect.CopyText(text)
        is ChatEffect.ShowFileName -> PinnedPageEffect.ShowFileName(name)
        is ReplyEffect -> PinnedPageEffect.Reply(this)
        is ChatEffect.OpenInteractions -> PinnedPageEffect.OpenInteractions(request)
        ChatEffect.ForwardSourceHidden -> PinnedPageEffect.ForwardSourceHidden
        ChatEffect.ActionUnavailable -> PinnedPageEffect.ActionUnavailable
        is ChatEffect.ShowError -> PinnedPageEffect.ShowError(error)
        else -> null
    }
