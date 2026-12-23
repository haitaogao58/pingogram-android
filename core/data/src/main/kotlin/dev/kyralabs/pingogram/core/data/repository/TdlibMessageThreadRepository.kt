package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.toMessage
import dev.kyralabs.pingogram.core.domain.model.MessageThread
import dev.kyralabs.pingogram.core.domain.repository.MessageThreadRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.collections.immutable.toImmutableList
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/**
 * [MessageThreadRepository] on TDLib's `getMessageThread`, without a cache: the conversation of a thread asks once as
 * it opens, and its replies come through `MessageRepository`. TDLib answers with the thread's chat (the discussion
 * group of a channel post), its id, the messages that start it (newest first, which the domain turns around) and the
 * read state of its replies.
 *
 * Stage 7.5: `getMessageThread` may only be used where `messageProperties.can_get_message_thread` is true
 * (td_api.tl); asking anyway — a message inside the discussion group, a comment other comments replied to — is
 * refused with a deterministic 400 every time. The properties are worked out locally, so they are asked first and
 * a message with no thread of its own answers [DomainError.NotFound] without the doomed request ever being sent.
 * A properties failure proves nothing either way, so the thread is still asked for then, as before.
 */
@AccountScoped
class TdlibMessageThreadRepository
    @Inject
    constructor(
        private val client: TdlibClient,
    ) : MessageThreadRepository {
        override suspend fun thread(
            chatId: Long,
            messageId: Long,
        ): Outcome<MessageThread> {
            val properties = client.request(TdApi.GetMessageProperties(chatId, messageId))
            if (properties is Outcome.Success && !properties.value.canGetMessageThread) {
                return Outcome.Failure(DomainError.NotFound)
            }
            return client.request(TdApi.GetMessageThread(chatId, messageId)).map { info ->
                MessageThread(
                    chatId = info.chatId,
                    threadId = info.messageThreadId,
                    head =
                        info.messages
                            .filterNotNull()
                            .map { it.toMessage() }
                            .sortedBy { it.id }
                            .toImmutableList(),
                    replyCount = info.replyInfo?.replyCount ?: 0,
                    unreadCount = info.unreadMessageCount,
                    lastReadInboxMessageId = info.replyInfo?.lastReadInboxMessageId ?: 0,
                    lastReadOutboxMessageId = info.replyInfo?.lastReadOutboxMessageId ?: 0,
                )
            }
        }
    }
