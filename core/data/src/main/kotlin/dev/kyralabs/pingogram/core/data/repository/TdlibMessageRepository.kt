package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.OpenChatLog
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.common.result.onSuccess
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.toInputMessageReplyTo
import dev.kyralabs.pingogram.core.data.mapper.toMessage
import dev.kyralabs.pingogram.core.data.mapper.toRichMessage
import dev.kyralabs.pingogram.core.data.mapper.toTdFormattedText
import dev.kyralabs.pingogram.core.data.mapper.toTdMessageTopic
import dev.kyralabs.pingogram.core.data.repository.HistoryPage.Kind
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.repository.LocalMessageKey
import dev.kyralabs.pingogram.core.domain.repository.LocalMessageTextRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalMessageTextState
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.repository.withLocalText
import dev.kyralabs.pingogram.core.tdlib.AccountSlot
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.reflect.KClass

/**
 * [MessageRepository] on TDLib's chat history. Each history someone observes, or loaded recently (a chat's, or one of
 * its forum topics' or message threads', [HistoryKey]), has a window of loaded messages ([HistoryCache]) that TDLib's
 * updates keep current; [history] counts its collectors, so observed windows are
 * never evicted, and [trimMemory] drops the others.
 *
 * Loads ask TDLib for a page ([HistoryPages]) as `docs/PERFORMANCE.md` §3 says: first only what TDLib has locally,
 * then, when that is not enough, from the server. [loadOlder] asks for the page before the oldest loaded message,
 * [loadNewer] for the one after the newest, [loadNewest] for the newest page and [loadAround] for a page around a
 * message (`getChatHistory` with a negative offset, which returns messages on both sides of it), the last two replacing
 * the window. Loads of a chat run concurrently (stage 9.1), shared by the callers that ask for the same load
 * meanwhile, in the application scope ([HistoryLoads]).
 *
 * [repliedMessage] serves the reply quotes of messages whose replied message is older than the loaded ones; the window
 * keeps what it fetched.
 *
 * [message] serves the composer's reply and edit bars from the window, or from TDLib.
 *
 * [loadFullRichMessage] puts the whole of a rich message Telegram sent only the start of into the windows that hold it.
 *
 * [sendText] and [setDraft] only send requests: the message being sent reaches the window through TDLib's updates, as
 * every other new message does, and the draft reaches the chat through `updateChatDraftMessage`.
 */
@AccountScoped
@Suppress("TooManyFunctions") // One function per request of MessageRepository.
class TdlibMessageRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        slot: AccountSlot,
        localMessageText: LocalMessageTextRepository,
        @ApplicationScope private val scope: CoroutineScope,
        private val linkPreviews: SecretChatLinkPreviews,
        // Null where links go as written; the app always has one.
        private val outgoingLinks: OutgoingLinkCleaner? = null,
        // Null where options go as given; the app always has one.
        private val sendDefaults: SendDefaults? = null,
    ) : MessageRepository,
        TdlibUpdateCache {
        private val store = UpdateStore(client, scope, HISTORY_UPDATES, HistoryCache(), HistoryCache::reduce)

        // Stage 9.7: this account's local message-text rewrites, applied to every message this
        // repository hands out, and mirrored into LocalMessageTextState for previews. The windows
        // keep the real messages; only what leaves here is rewritten, on this device only.
        private val overrides: StateFlow<Map<LocalMessageKey, String>> =
            localMessageText.overrides(slot.index.coerceAtLeast(0))
                .stateIn(scope, SharingStarted.Eagerly, initialValue = emptyMap())

        private val loads = HistoryLoads(store, scope)

        private val pages = HistoryPages(client)

        init {
            // Stage 7.2 live segment log: registered after the store's handler, so the
            // window already reflects this update when this runs (router calls handlers in
            // registration order). Counts only — never content or ids.
            client.updateRouter(scope).onUpdates(setOf(TdApi.UpdateNewMessage::class)) { update ->
                val message = (update as TdApi.UpdateNewMessage).message
                val windows = store.state.value.windowsOf(message.chatId)
                if (windows.isNotEmpty() && message.schedulingState == null) {
                    val applied = windows.any { window -> window.messages.any { it.id == message.id } }
                    val excluded =
                        !applied && windows.any { window ->
                            !window.reachedEnd && (window.messages.firstOrNull()?.id ?: Long.MAX_VALUE) < message.id
                        }
                    if (applied || excluded) {
                        OpenChatLog.live(
                            "new-message ${if (applied) "applied" else "excluded-not-reached-end"} " +
                                "windows=${windows.size} reachedEnd=${windows.count { it.reachedEnd }}",
                        )
                    }
                }
            }
        }

        override fun history(
            chatId: Long,
            topic: MessageTopic?,
        ): Flow<ChatHistory> =
            flow {
                val key = HistoryKey(chatId, topic)
                store.update { cache -> cache.observing(key) }
                try {
                    emitAll(
                        combine(store.state, overrides) { cache, local ->
                            LocalMessageTextState.update(local)
                            cache.windows[key]?.history?.withLocalText(local)
                        }.mapNotNull { it }.distinctUntilChanged(),
                    )
                } finally {
                    store.update { cache -> cache.releasing(key) }
                }
            }

        override fun knownMessage(
            chatId: Long,
            messageId: Long,
        ): Message? =
            store.state.value.windows.firstNotNullOfOrNull { (key, window) ->
                val shown = key.chatId == chatId && window.collectors > 0
                if (shown) window.messages.firstOrNull { it.id == messageId }?.withLocalText(overrides.value) else null
            }

        override suspend fun loadOlder(
            chatId: Long,
            topic: MessageTopic?,
        ): Outcome<Unit> {
            val key = HistoryKey(chatId, topic)
            return loads.load(LoadKey(key, LoadKind.Older)) { window ->
                val oldestId = window.messages.lastOrNull()?.id
                when {
                    window.reachedStart -> Outcome.Success(null)
                    oldestId == null -> pages.newest(key)
                    else -> pages.older(key, oldestId)
                }
            }
        }

        override suspend fun loadNewer(
            chatId: Long,
            topic: MessageTopic?,
        ): Outcome<Unit> {
            val key = HistoryKey(chatId, topic)
            return loads.load(LoadKey(key, LoadKind.Newer)) { window ->
                val newestId = window.messages.firstOrNull()?.id
                if (window.reachedEnd || newestId == null) Outcome.Success(null) else pages.newer(key, newestId)
            }
        }

        override suspend fun loadAround(
            chatId: Long,
            messageId: Long,
            topic: MessageTopic?,
            force: Boolean,
        ): Outcome<Unit> = around(HistoryKey(chatId, topic), messageId, prefetch = false, force = force)

        override suspend fun loadNewest(
            chatId: Long,
            topic: MessageTopic?,
        ): Outcome<Unit> = newest(HistoryKey(chatId, topic), prefetch = false)

        /**
         * Stage 6.8: the local-only opening read. Memory first; else TDLib's local database page
         * ([HistoryPages.localOpening]) into the window. Its own [LoadKind.Local] load, so it never
         * joins a server load already running — joining one was the 3-4s spinner: the visible-rows
         * prefetch asked the server around the unread divider, the tap's opening joined that load,
         * and local history sat unread behind it.
         */
        override suspend fun loadLocalOpening(
            chatId: Long,
            topic: MessageTopic?,
        ): Int {
            val key = HistoryKey(chatId, topic)
            store.state.value.windows[key]?.messages?.size?.takeIf { it > 0 }?.let { return it }
            loads.load(LoadKey(key, LoadKind.Local)) { window ->
                if (window.messages.isNotEmpty()) Outcome.Success(null) else pages.localOpening(key)
            }
            return store.state.value.windows[key]?.messages?.size ?: 0
        }

        /**
         * Stage 7.8: the local-only read around a jump's target. The jump used to wait for the
         * whole [loadAround] page before anchoring, and a local page that did not span the
         * target was discarded for a server round trip — seconds on a slow proxy, although the
         * quoted message was usually already kept in [HistoryWindow.replied] for its quote.
         * Now TDLib's local page around the target ([HistoryPages.localAround]) replaces the
         * window at once, with the kept message merged in when the page does not hold it, and
         * the exact page fills in behind ([loadAround] with `force`). A local page that
         * neither holds the target nor can be completed from memory leaves the window as it
         * was — replacing what is shown with a page missing the target would flash it away
         * before the waiting load lands — and answers 0, so the jump waits as before. Its own
         * [LoadKind.Local] load naming the message, so it supersedes background loads instead
         * of queueing behind them ([HistoryLoads]) and never joins a server load.
         */
        override suspend fun loadLocalAround(
            chatId: Long,
            messageId: Long,
            topic: MessageTopic?,
        ): Int {
            val key = HistoryKey(chatId, topic)
            loads.load(LoadKey(key, LoadKind.Local, messageId)) { window ->
                if (window.messages.indexOfId(messageId) >= 0) {
                    Outcome.Success(null)
                } else {
                    // What memory already holds of the target: the replied message kept for
                    // its quote, with its album's other messages wherever they are kept, so
                    // merging it never splits an album the local page holds only in part.
                    val cached = cachedAround(key, window, messageId)
                    when (val local = pages.localAround(key, messageId)) {
                        is Outcome.Success -> {
                            val page = local.value
                            val messages = page?.messages.orEmpty()
                            when {
                                messages.any { it.id == messageId } && cached.all { held ->
                                    messages.any { it.id == held.id }
                                } -> {
                                    Outcome.Success(page)
                                }

                                cached.isNotEmpty() -> {
                                    val merged =
                                        (messages + cached).distinctBy { it.id }.sortedByDescending { it.id }
                                    Outcome.Success(
                                        HistoryPage(merged, Kind.Replacing, reachedStart = false, reachedEnd = false),
                                    )
                                }

                                else -> {
                                    Outcome.Success(null)
                                }
                            }
                        }

                        // The kept message alone still places the jump; without it the
                        // failure stands and the waiting load decides.
                        is Outcome.Failure -> {
                            if (cached.isEmpty()) {
                                local
                            } else {
                                val merged = cached.sortedByDescending { it.id }
                                Outcome.Success(
                                    HistoryPage(merged, Kind.Replacing, reachedStart = false, reachedEnd = false),
                                )
                            }
                        }
                    }
                }
            }
            val messages = store.state.value.windows[key]?.messages
            return if (messages != null && messages.indexOfId(messageId) >= 0) messages.size else 0
        }

        /**
         * Message [messageId] as this chat's windows keep it ([HistoryWindow.message]: loaded, or
         * kept in [HistoryWindow.replied] for a quote), with the other messages of its album, for
         * [loadLocalAround] to merge into the local page; empty when memory does not hold it or
         * [key]'s history does not ([HistoryKey.holds] — a thread's head, say, is shown by the
         * conversation itself, never by its history).
         */
        private fun cachedAround(
            key: HistoryKey,
            window: HistoryWindow,
            messageId: Long,
        ): List<Message> {
            val windows = store.state.value.windowsOf(key.chatId)
            val target =
                window.message(messageId)
                    ?: windows.firstNotNullOfOrNull { it.message(messageId) }
                    ?: return emptyList()
            if (!key.holds(target)) return emptyList()
            if (target.mediaAlbumId == 0L) return listOf(target)
            val kept =
                windows.flatMap { it.messages + it.replied.values }
                    .filter { it.mediaAlbumId == target.mediaAlbumId && key.holds(it) }
            return (listOf(target) + kept).distinctBy { it.id }
        }

        /**
         * Stage 6.8: prefetching reads the local database only. It used to ask the server for the
         * exact opening page (around the unread divider); under a slow proxy that load ran for
         * seconds, held the history's lock, and the conversation the user tapped joined it and
         * spun — although the local history was already on the device. The exact page is the
         * opened conversation's background fill now, never a prefetch's server question.
         */
        override suspend fun prefetchOpening(chatId: Long): Outcome<Unit> {
            loadLocalOpening(chatId)
            return Outcome.Success(Unit)
        }

        private var visiblePrefetch: kotlinx.coroutines.Job? = null

        /**
         * Stage 5.3: the chat list's shown chats read their opening page ahead, a few at a time, so entering
         * any of them is instant. A chat held fresh is skipped; a stale one refreshes. Each call replaces the
         * previous queue (the list scrolled on), but a load a conversation joined is never cancelled by this:
         * the loads themselves run in the application scope ([HistoryLoads]).
         */
        override fun prefetchVisible(chatIds: Collection<Long>) {
            visiblePrefetch?.cancel()
            val wanted =
                chatIds.distinct().filter { chatId ->
                    val window = store.state.value.windows[HistoryKey(chatId, topic = null)]
                    window == null || window.stale || window.messages.isEmpty()
                }
            if (wanted.isEmpty()) return
            visiblePrefetch =
                scope.launch {
                    val gate = Semaphore(3)
                    wanted
                        .map { chatId ->
                            async {
                                gate.withPermit { prefetchOpening(chatId) }
                            }
                        }.forEach { it.await() }
                }
        }

        override fun holdsHistory(
            chatId: Long,
            topic: MessageTopic?,
        ): Boolean =
            store.state.value.windows[HistoryKey(chatId, topic)]
                ?.let { it.messages.isNotEmpty() || it.reachedStart } ==
                true

        /**
         * The page around [messageId]; a [prefetch] one reads on locally to a screenful, and stops when left alone.
         * A [force] one loads even when the window holds the message: stage 7.8's jump already shows it from the
         * local read, and this page is the exact context filling in behind that first frame.
         */
        private suspend fun around(
            key: HistoryKey,
            messageId: Long,
            prefetch: Boolean,
            force: Boolean = false,
        ): Outcome<Unit> =
            loads.load(LoadKey(key, LoadKind.Around, messageId), cancellable = prefetch) { window ->
                // A stale window (stage 5.3) refetches its page: edits made while the chat was closed were
                // not reported, and the kept messages only bridge until this answer replaces them.
                if (!force && !window.stale && window.messages.indexOfId(messageId) >= 0) {
                    Outcome.Success(null)
                } else {
                    pages.around(key, messageId, fill = prefetch)
                }
            }

        /** The newest page; a [prefetch] one reads on locally to a screenful, and stops when left alone. */
        private suspend fun newest(
            key: HistoryKey,
            prefetch: Boolean,
        ): Outcome<Unit> =
            loads.load(LoadKey(key, LoadKind.Newest), cancellable = prefetch) { window ->
                val reachesNewest =
                    !window.stale && window.reachedEnd && (window.messages.isNotEmpty() || window.reachedStart)
                if (reachesNewest) Outcome.Success(null) else pages.newest(key, fill = prefetch)
            }

        /**
         * The replied message from the chat's window, loaded or kept there, else `getRepliedMessage`, whose answer the
         * window keeps when it is a message of the chat. An update that overtakes that answer is not applied to it:
         * the quote may show the replied message as it was until its next change.
         */
        override suspend fun repliedMessage(
            chatId: Long,
            messageId: Long,
        ): Outcome<Message> {
            store.state.value
                .windowsOf(chatId)
                .firstNotNullOfOrNull { it.repliedTo(messageId) }
                ?.let { return Outcome.Success(it.withLocalText(overrides.value)) }
            val replied = client.request(TdApi.GetRepliedMessage(chatId, messageId)).map { it.toMessage() }
            replied.onSuccess { message -> store.update { cache -> cache.keepingReplied(chatId, message) } }
            return replied.map { it.withLocalText(overrides.value) }
        }

        /** The message from the chat's window, loaded or kept there, else `getMessage`. */
        override suspend fun message(
            chatId: Long,
            messageId: Long,
        ): Outcome<Message> {
            store.state.value
                .windowsOf(chatId)
                .firstNotNullOfOrNull { it.message(messageId) }
                ?.let { return Outcome.Success(it.withLocalText(overrides.value)) }
            return client.request(TdApi.GetMessage(chatId, messageId))
                .map { it.toMessage().withLocalText(overrides.value) }
        }

        /**
         * `getFullRichMessage`, whose answer replaces the content of the message in every window that holds it: TDLib
         * sends no update for it.
         */
        override suspend fun loadFullRichMessage(
            chatId: Long,
            messageId: Long,
        ): Outcome<Unit> =
            client.request(TdApi.GetFullRichMessage(chatId, messageId)).map { rich ->
                val full = MessageContent.RichMessage(rich.toRichMessage())
                store.update { cache ->
                    cache.editing(chatId, messageId) { message ->
                        if (message.content is MessageContent.RichMessage) message.copy(content = full) else message
                    }
                }
            }

        override fun trimMemory() = store.update { cache -> cache.trimmed() }

        /**
         * `sendMessage` of an `inputMessageText` that clears the draft, its links without tracking parameters while the
         * setting says so ([OutgoingLinkCleaner]), with TDLib's default link preview (none in a secret chat unless
         * allowed, [SecretChatLinkPreviews]) and [options]' notification, scheduling and topic,
         * replying as [replyTo] says (a message of the chat or of another one, with its quote). TDLib puts the message
         * into the chat as being sent (`updateNewMessage`) before it answers, so the window shows it at once
         * (`docs/PERFORMANCE.md` §1: tap to bubble ≤ 50 ms); `updateMessageSendSucceeded` or `updateMessageSendFailed`
         * replace it. The answer itself is not applied: the update has it.
         */
        override suspend fun sendText(
            chatId: Long,
            text: FormattedText,
            options: SendOptions,
            replyTo: ReplyTarget?,
        ): Outcome<Unit> {
            val sent = outgoingLinks?.clean(text) ?: text
            val content = TdApi.InputMessageText(sent.toTdFormattedText(), linkPreviews.optionsFor(chatId), true)
            val tdReplyTo = replyTo?.toInputMessageReplyTo()
            val resolved = sendDefaults?.resolve(options) ?: options
            val send = TdApi.SendMessage(chatId, resolved.tdTopic(), tdReplyTo, resolved.toTdOptions(), null, content)
            return client.request(send).map {}
        }

        /**
         * `setChatDraftMessage` of the chat itself (no topic) with a text draft replying as [replyTo] says, or none for
         * an empty [text] without a reply. TDLib dates the draft itself, and reports it in `updateChatDraftMessage`.
         */
        override suspend fun setDraft(
            chatId: Long,
            text: FormattedText,
            replyTo: ReplyTarget?,
        ): Outcome<Unit> {
            val draft =
                if (text.text.isEmpty() && replyTo == null) {
                    null
                } else {
                    TdApi.DraftMessage(
                        replyTo?.toInputMessageReplyTo(),
                        0,
                        TdApi.DraftMessageContentText(text.toTdFormattedText(), null),
                        0,
                        null,
                    )
                }
            return client.request(TdApi.SetChatDraftMessage(chatId, null, draft)).map {}
        }
    }

/**
 * A reply to the whole message [messageId] of the same chat, without a quote (td_api.tl `inputMessageReplyToMessage`:
 * no checklist task, no poll option).
 */
internal fun replyToMessage(messageId: Long) = TdApi.InputMessageReplyToMessage(messageId, null, 0, "")

/**
 * The forum topic or message thread the message goes into (td_api.tl `sendMessage.topic_id`); null for the chat. A
 * Saved Messages topic is not passed: what the user sends to Saved Messages goes into their notes, as in Telegram's
 * apps, whichever topic shows.
 */
internal fun SendOptions.tdTopic(): TdApi.MessageTopic? =
    topic?.takeUnless { it is MessageTopic.SavedMessages }?.toTdMessageTopic()

/**
 * `messageSendOptions` for [SendOptions]: silent disables the notification (a [SendOptions] left to the default is
 * resolved first, [SendDefaults]), a scheduled time holds the message until
 * then (`messageSchedulingStateSendAtDate`, repeated every [SendOptions.repeatPeriod] seconds where that is more than
 * 0), both together where both are asked; a suggested post goes free, at any time (`inputSuggestedPostInfo` without a
 * price or date); everything else is TDLib's default for a user's message.
 */
internal fun SendOptions.toTdOptions(): TdApi.MessageSendOptions =
    TdApi.MessageSendOptions().also { options ->
        options.disableNotification = silent == true
        options.schedulingState =
            scheduledAt?.let { TdApi.MessageSchedulingStateSendAtDate(it.toInt(), repeatPeriod.coerceAtLeast(0)) }
        if (suggestAsPost) options.suggestedPostInfo = TdApi.InputSuggestedPostInfo(null, 0)
    }

/** [this] history with the local rewrites of [local] applied (stage 9.7); itself without any for its chat. */
private fun ChatHistory.withLocalText(local: Map<LocalMessageKey, String>): ChatHistory =
    if (local.isEmpty() || messages.none { LocalMessageKey(it.chatId, it.id) in local }) {
        this
    } else {
        copy(messages = messages.map { it.withLocalText(local) }.toImmutableList())
    }

/** The updates its store's reducer handles. */
private val HISTORY_UPDATES: Set<KClass<out TdApi.Update>> =
    setOf(
        TdApi.UpdateDeleteMessages::class,
        TdApi.UpdateMessageContent::class,
        TdApi.UpdateMessageContentOpened::class,
        TdApi.UpdateMessageEdited::class,
        TdApi.UpdateMessageInteractionInfo::class,
        TdApi.UpdateMessageIsPinned::class,
        TdApi.UpdateMessageMentionRead::class,
        TdApi.UpdateMessageSendFailed::class,
        TdApi.UpdateMessageSendSucceeded::class,
        TdApi.UpdateMessageSuggestedPostInfo::class,
        TdApi.UpdateNewMessage::class,
        TdApi.UpdatePoll::class,
    )
