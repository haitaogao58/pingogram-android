package dev.kyralabs.pingogram.feature.chat.ui.thread

import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.ChatMemberStatus
import dev.kyralabs.pingogram.core.domain.model.DirectMessagesTopic
import dev.kyralabs.pingogram.core.domain.model.ForumTopic
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.MessageThread
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.SavedMessagesTopic
import dev.kyralabs.pingogram.core.domain.model.SavedTopicKind
import dev.kyralabs.pingogram.core.domain.model.Supergroup
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.InlineBotRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.repository.VideoNoteRepository
import dev.kyralabs.pingogram.core.domain.repository.VoiceNoteRepository
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.fullName
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatHeader
import dev.kyralabs.pingogram.feature.chat.ui.ChatPeople
import dev.kyralabs.pingogram.feature.chat.ui.ChatSubtitle
import dev.kyralabs.pingogram.feature.chat.ui.ThreadRepositories
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.pinned.ChatPinnedMessages
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedFollowUp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

/**
 * Where in chat [chatId] the conversation shows messages, for `ChatViewModel` (`REQUIREMENTS.md` FR-C9): the whole
 * chat ([topic] null), one of its forum topics, a message thread (a channel post's comments, which live in the
 * channel's discussion group, or the replies to a group's message), or a tab of Saved Messages (one of its topics). A
 * topic's or thread's conversation is the chat's, scoped to it:
 *
 * - **Repositories** ([messages], [attachments], [voiceNotes], [videoNotes], [chats]): its own history and pages,
 *   every message sent into it, its messages viewed there (`TopicMessageRepository` and the others). A thread's
 *   history starts with the messages that start it (its head: the channel post, or the message replied to), without
 *   their link to the thread.
 * - **The chat** ([inThread]) reads as the topic or thread: its unread count, read state and last message, so the jump
 *   button's badge, the read checks and opening at the first unread message follow it; it has no draft, as topics and
 *   threads keep drafts of their own, which the composer does not sync yet ([drafts]: none).
 * - **Header** ([header]): the topic's name over the forum's, or the chat's name over "12 comments" (what someone
 *   is doing still shows).
 * - **Composer** ([composer]): a closed topic takes messages from its administrators only; a discussion group that does
 *   not ask to join takes comments from anyone; in Saved Messages only the user's notes take new messages, as what the
 *   user sends there goes into them (`SendOptions.topic` of Saved Messages is not passed to TDLib).
 *
 * [state] follows the topic (`ForumTopicRepository.topic`) while the conversation collects it, in [scope]:
 * [ThreadState.Missing] when it cannot be found. A thread is asked for once (`MessageThreadRepository.thread`), again
 * with each of [attempts] (the conversation's "Try again"): its replies then come and go with the history. [open]
 * finds the thread of a message of this conversation and hands it to [onEffect] to open.
 */
internal class ChatThread(
    private val chatId: Long,
    val topic: MessageTopic?,
    private val repositories: ThreadRepositories,
    attempts: Flow<Int>,
    private val scope: CoroutineScope,
    private val onEffect: (ChatEffect) -> Unit,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: Flow<ThreadState> =
        when (topic) {
            null -> {
                flowOf(ThreadState.WholeChat)
            }

            is MessageTopic.Forum -> {
                repositories.forumTopics
                    .topic(chatId, topic.topicId)
                    .map { found -> found?.let(ThreadState::Topic) ?: ThreadState.Pending }
            }

            is MessageTopic.Thread -> {
                // Stage 6.8: Pending first. Asking TDLib for the thread is a server round trip
                // (3-4s under the owner's proxy); it used to gate the whole conversation —
                // chat lookup, history head and uiState all combine this flow, so local
                // history could not render until the answer came back.
                attempts.transformLatest {
                    emit(ThreadState.Pending)
                    emit(replies(topic.threadId))
                }
            }

            is MessageTopic.SavedMessages -> {
                repositories.savedTopics.topics
                    .map { topics -> ThreadState.SavedTopic(topics.firstOrNull { it.id == topic.topicId }) }
                    .distinctUntilChanged()
            }

            is MessageTopic.DirectMessages -> {
                repositories.directTopicState(chatId, topic.topicId)
            }
        }.shareIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), replay = 1)

    /** The messages that start a message thread, without their link to it; none elsewhere. */
    private val head: Flow<List<Message>> =
        state.onStart { emit(ThreadState.Pending) }.map { state ->
            (state as? ThreadState.Replies)
                ?.thread
                ?.head
                .orEmpty()
                .map(Message::withoutThread)
        }

    /** Stage 7.5: one thread request at a time, deterministic failures never retried, transient ones backed off. */
    private val threadGate = ThreadRequestGate()

    /**
     * The thread's state, or [ThreadState.Degraded] where asking failed (stage 7.5): the owner's discussion
     * group answered thread requests with a deterministic 400 again and again, and each failure used to
     * become an error page/toast over messages that were already there. Degraded shows the conversation as
     * the whole chat — no error page, no toast — and the gate caps retries: a 400-class failure is not
     * asked again in this view model's life, a transient one only after a capped backoff.
     */
    private suspend fun replies(threadId: Long): ThreadState {
        if (!threadGate.begin(threadId)) return ThreadState.Degraded
        try {
            return when (val found = repositories.threads.thread(chatId, threadId)) {
                is Outcome.Success -> {
                    threadGate.finish(threadId, error = null)
                    ThreadState.Replies(found.value)
                }

                is Outcome.Failure -> {
                    threadGate.finish(threadId, found.error)
                    ErrorToastGuard.silent("thread-load", found.error)
                    ThreadState.Degraded
                }
            }
        } catch (cancelled: CancellationException) {
            threadGate.abandon(threadId)
            throw cancelled
        }
    }

    /**
     * The pinned messages of the conversation ([ChatPinnedMessages]): of the topic or thread, if any. [actions] unpin
     * them, [chat] is the chat as the conversation shows it, [people] name their senders, [onShow] shows a tapped
     * one in the list, and [followUp] runs what the pinned messages page handed over with a jump.
     */
    fun pinnedMessages(
        actions: MessageActionRepository,
        chat: Flow<Chat>,
        people: Flow<ChatPeople>,
        onShow: (messageId: Long) -> Unit,
        followUp: PinnedFollowUp? = null,
    ): ChatPinnedMessages =
        ChatPinnedMessages(chatId, topic, repositories, actions, chat, people, scope, onShow, onEffect, followUp)

    /**
     * Opens the thread of message [messageId]: its comments or replies. Stage 7.5 (owner's exported log:
     * repeated `thread-open Unknown 400` toasts over a discussion group in normal use): this request is
     * background behaviour, never a toast — a failure is counted silently through [ErrorToastGuard] and
     * the conversation simply stays where it is. The gate de-duplicates in-flight opens, stops retrying
     * deterministic failures (400-class) for this view model's life, and backs transient ones off.
     */
    fun open(messageId: Long) {
        if (!threadGate.begin(messageId)) {
            ErrorToastGuard.silent("thread-open-suppressed", "Gate")
            return
        }
        scope.launch {
            try {
                when (val found = repositories.threads.thread(chatId, messageId)) {
                    is Outcome.Success -> {
                        threadGate.finish(messageId, error = null)
                        onEffect(ChatEffect.OpenThread(found.value.chatId, found.value.topic))
                    }

                    is Outcome.Failure -> {
                        threadGate.finish(messageId, found.error)
                        ErrorToastGuard.silent("thread-open", found.error)
                    }
                }
            } catch (cancelled: CancellationException) {
                threadGate.abandon(messageId)
                throw cancelled
            }
        }
    }

    fun messages(messages: MessageRepository): MessageRepository =
        topic?.let { TopicMessageRepository(messages, it, head) } ?: messages

    fun attachments(attachments: AttachmentRepository): AttachmentRepository =
        topic?.let { TopicAttachmentRepository(attachments, it) } ?: attachments

    fun voiceNotes(voiceNotes: VoiceNoteRepository): VoiceNoteRepository =
        topic?.let { TopicVoiceNoteRepository(voiceNotes, it) } ?: voiceNotes

    fun videoNotes(videoNotes: VideoNoteRepository): VideoNoteRepository =
        topic?.let { TopicVideoNoteRepository(videoNotes, it) } ?: videoNotes

    fun inlineBots(inlineBots: InlineBotRepository): InlineBotRepository =
        topic?.let { TopicInlineBotRepository(inlineBots, it) } ?: inlineBots

    fun chats(chats: ChatRepository): ChatRepository = topic?.let { TopicChatRepository(chats, it) } ?: chats

    /** The drafts of [chat] for the composer, as they change: none in a topic or thread. */
    fun drafts(chat: Flow<Chat?>): Flow<ChatDraft?> =
        if (topic == null) chat.filterNotNull().map { it.draft }.distinctUntilChanged() else emptyFlow()

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** A channel's direct messages topic with its sender's name, which TDLib announces before the topic. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun ThreadRepositories.directTopicState(
    chatId: Long,
    topicId: Long,
): Flow<ThreadState> =
    directTopics
        .topic(chatId, topicId)
        .flatMapLatest { topic ->
            val name =
                when (val sender = topic?.sender) {
                    is MessageSender.User -> {
                        users.user(sender.userId).map { it?.fullName() }
                    }

                    is MessageSender.Chat -> {
                        chats.chat(sender.chatId).map { it?.title?.let(UiText::Plain) }
                    }

                    null -> {
                        flowOf(null)
                    }
                }
            name.map { ThreadState.DirectTopic(topic, it) }
        }.distinctUntilChanged()

/** What the conversation shows of a chat: all of it, one of its forum topics, or a message thread. */
internal sealed interface ThreadState {
    data object WholeChat : ThreadState

    /** Stage 6.8: the topic/thread is still being asked for; the conversation renders local history meanwhile. */
    data object Pending : ThreadState

    data class Topic(
        val topic: ForumTopic,
    ) : ThreadState

    /** A message thread: a channel post's comments, or the replies to a group's message. */
    data class Replies(
        val thread: MessageThread,
    ) : ThreadState

    /** The topic cannot be found: deleted, no access, or offline before it was ever loaded. */
    data object Missing : ThreadState

    /** The thread could not be fetched: it has none (any more), or as every request can fail. */
    data class Failed(
        val error: DomainError,
    ) : ThreadState

    /**
     * Stage 7.5: asking for the thread failed (or the retry gate is holding it off), so the conversation
     * degrades to the whole chat: messages show as they are, no error page and no toast. Retries are
     * capped by `ThreadRequestGate`; a deterministic failure is not asked again in this view model's life.
     */
    data object Degraded : ThreadState

    /** A tab of Saved Messages: [topic], null until TDLib announced it (or once it was emptied). */
    data class SavedTopic(
        val topic: SavedMessagesTopic?,
    ) : ThreadState

    /**
     * One person's conversation in a channel's direct messages, as its administrators see it: [topic] (null until TDLib
     * announced it) and who wrote ([senderName], null until known).
     */
    data class DirectTopic(
        val topic: DirectMessagesTopic?,
        val senderName: UiText?,
    ) : ThreadState
}

/** The message without its link to its thread, as the thread's head shows it. */
private fun Message.withoutThread(): Message = copy(interactionInfo = interactionInfo?.copy(replyCount = null))

/**
 * [chat] as the conversation of [this] shows it: a topic's or thread's unread count, read state and last message (a
 * thread's as it was when the conversation asked for it), no draft.
 */
internal fun ThreadState.inThread(chat: Chat): Chat =
    when (this) {
        is ThreadState.Topic -> {
            chat.copy(
                unreadCount = topic.unreadCount,
                unreadMentionCount = topic.unreadMentionCount,
                lastReadInboxMessageId = topic.lastReadInboxMessageId,
                lastReadOutboxMessageId = topic.lastReadOutboxMessageId,
                lastMessage = topic.lastMessage,
                draft = null,
            )
        }

        is ThreadState.Replies -> {
            chat.copy(
                unreadCount = thread.unreadCount,
                unreadMentionCount = 0,
                lastReadInboxMessageId = thread.lastReadInboxMessageId,
                lastReadOutboxMessageId = thread.lastReadOutboxMessageId,
                lastMessage = null,
                draft = null,
            )
        }

        // Saved Messages has nothing unread: the user sent or saved every message.
        is ThreadState.SavedTopic -> {
            chat.copy(lastMessage = topic?.lastMessage, draft = null)
        }

        is ThreadState.DirectTopic -> {
            topic?.let {
                chat.copy(
                    unreadCount = it.unreadCount.toInt(),
                    unreadMentionCount = 0,
                    lastReadInboxMessageId = it.lastReadInboxMessageId,
                    lastMessage = it.lastMessage,
                    draft = null,
                )
            } ?: chat.copy(draft = null)
        }

        ThreadState.WholeChat, ThreadState.Pending, ThreadState.Missing, is ThreadState.Failed,
        ThreadState.Degraded -> {
            chat
        }
    }

/**
 * The top bar of a topic or thread. A topic: its name, then what someone does in the chat or else the forum's name. A
 * thread: the chat's name (the discussion group's, whose photo the bar shows), then what someone does in the chat or
 * else "12 comments" ("12 replies").
 */
internal fun ThreadState.header(
    header: ChatHeader,
    chat: Chat,
): ChatHeader {
    val action = header.subtitle as? ChatSubtitle.Action
    return when (this) {
        is ThreadState.Topic -> {
            header.copy(
                title = UiText.Plain(topic.name),
                subtitle = action ?: ChatSubtitle.Status(UiText.Plain(chat.title)),
            )
        }

        is ThreadState.Replies -> {
            header.copy(subtitle = action ?: ChatSubtitle.Status(thread.countText()))
        }

        // Who wrote, over the channel's direct messages.
        is ThreadState.DirectTopic -> {
            header.copy(
                title = senderName ?: header.title,
                subtitle = action ?: ChatSubtitle.Status(UiText.Plain(chat.title)),
            )
        }

        // The tabs above say which topic shows: the top bar stays Saved Messages'.
        ThreadState.WholeChat, ThreadState.Pending, ThreadState.Missing, is ThreadState.Failed,
        ThreadState.Degraded, is ThreadState.SavedTopic -> {
            header
        }
    }
}

/** "12 comments", "1 reply"; "Comments" or "Replies" while there are none. */
private fun MessageThread.countText(): UiText =
    when {
        replyCount == 0 && isComments -> UiText.resource(R.string.thread_title_comments)
        replyCount == 0 -> UiText.resource(R.string.thread_title_replies)
        isComments -> UiText.plural(R.plurals.thread_comments, replyCount, replyCount)
        else -> UiText.plural(R.plurals.thread_replies, replyCount, replyCount)
    }

/**
 * The composer of a topic or thread: a closed topic takes messages from the forum's owner and administrators only; a
 * thread of a discussion group that does not ask to join first takes comments from those who are not members too.
 */
internal fun ThreadState.composer(
    composer: ComposerUiState,
    supergroup: Supergroup?,
): ComposerUiState {
    val status = supergroup?.status
    val isAdmin = status is ChatMemberStatus.Creator || status is ChatMemberStatus.Administrator
    val closed = this is ThreadState.Topic && topic.isClosed && !isAdmin
    val opensToAll = this is ThreadState.Replies && supergroup.takesCommentsFromAnyone()
    val savedFromElsewhere = this is ThreadState.SavedTopic && topic != null && topic.kind != SavedTopicKind.MyNotes
    return when {
        closed && composer is ComposerUiState.Available -> {
            ComposerUiState.Unavailable(UiText.resource(R.string.composer_topic_closed))
        }

        savedFromElsewhere && composer is ComposerUiState.Available -> {
            ComposerUiState.Unavailable(UiText.resource(R.string.composer_saved_topic))
        }

        opensToAll && composer is ComposerUiState.Unavailable -> {
            // Sent at once: the composer offers no schedule in a thread.
            ComposerUiState.Available(canSchedule = false)
        }

        else -> {
            composer
        }
    }
}

/** A discussion group the user is not in, which lets anyone comment (td_api.tl `supergroup.join_to_send_messages`). */
private fun Supergroup?.takesCommentsFromAnyone(): Boolean = this != null && !status.isMember && !joinToSendMessages

/**
 * Stage 7.5: caps thread requests by message/thread id. One in flight per id; a deterministic failure
 * ([ErrorToastGuard.isDeterministic], e.g. TDLib 400) is never retried in this gate's life; a transient
 * failure backs off 30s, doubling to a 5-minute cap. Main thread only, like its callers.
 */
internal class ThreadRequestGate(
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private class Failure(
        val count: Int,
        val deterministic: Boolean,
        val retryAtMillis: Long,
    )

    private val inFlight = mutableSetOf<Long>()
    private val failures = mutableMapOf<Long, Failure>()

    /** Whether a request for [id] may start now; marks it in flight where it may. */
    fun begin(id: Long): Boolean {
        if (id in inFlight) return false
        val failure = failures[id]
        if (failure != null && (failure.deterministic || nowMillis() < failure.retryAtMillis)) return false
        inFlight += id
        return true
    }

    /** The request for [id] ended: [error] null clears its failure history, else the backoff grows. */
    fun finish(
        id: Long,
        error: DomainError?,
    ) {
        inFlight -= id
        if (error == null) {
            failures.remove(id)
            return
        }
        val count = (failures[id]?.count ?: 0) + 1
        val backoff = minOf(BASE_BACKOFF_MILLIS shl minOf(count - 1, MAX_BACKOFF_SHIFT), MAX_BACKOFF_MILLIS)
        failures[id] =
            Failure(
                count = count,
                deterministic = ErrorToastGuard.isDeterministic(error),
                retryAtMillis = nowMillis() + backoff,
            )
    }

    /** The request for [id] was cancelled: no failure recorded, a later attempt may start at once. */
    fun abandon(id: Long) {
        inFlight -= id
    }

    private companion object {
        const val BASE_BACKOFF_MILLIS = 30_000L
        const val MAX_BACKOFF_MILLIS = 300_000L
        const val MAX_BACKOFF_SHIFT = 4
    }
}
