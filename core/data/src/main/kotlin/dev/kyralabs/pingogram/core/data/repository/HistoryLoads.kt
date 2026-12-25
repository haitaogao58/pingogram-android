package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.OpenChatLog
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.mapper.toMessage
import dev.kyralabs.pingogram.core.data.repository.HistoryPage.Kind
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Runs the loads of [TdlibMessageRepository] on the windows of [store].
 *
 * Stage 9.1, aligned with the official client's architecture: TDLib requests are independent and
 * run concurrently — there is no per-history serial lock for a hung server fetch to poison and
 * spread to other chats (the 9.0 root cause). Single-flight is per load ([loads]: callers asking
 * for the same load share it), a replacing intent (a jump, the newest page) still supersedes the
 * loads it replaces, and pages merge into the window in landing order under the generation guards
 * of [HistoryWindow.finishingLoad], with the changes that arrived meanwhile applied again to the
 * merged page. Loads run in [scope], the application's, so a caller that leaves does not cancel
 * one for the others waiting for it, and it still ends up in the window; TDLib could not cancel
 * the request anyway. Only a prefetch's load ([load] with `cancellable`) stops when its caller
 * leaves, and only while no other caller has joined it: the window then stays as it was.
 */
internal class HistoryLoads(
    private val store: UpdateStore<HistoryCache>,
    private val scope: CoroutineScope,
) {
    /** The loads running or waiting, which concurrent calls of the same load share. */
    private val loads = ConcurrentHashMap<LoadKey, Running>()

    /** Tells loads apart, across evictions and TDLib restarts. */
    private val loadIds = AtomicLong()

    /**
     * The newest around-load asked for per history, by sequence (stage 7.1: rapid search
     * navigation taps supersede each other; only the final tap's load may fetch, an earlier
     * one that has not started yet skips its fetch entirely).
     */
    private val aroundSeqs = AtomicLong()
    private val latestAround = ConcurrentHashMap<HistoryKey, Long>()

    /**
     * Runs load [key] once for every caller that asks while it runs, merging the page [fetch]
     * answers for the window: null when there is nothing to load. A replacing intent (the newest
     * page, a page around a message) supersedes the history's other loads; superseded callers
     * answer success silently (background work nobody waits for), and cancelling the running
     * fetch drops its late answer. A [cancellable] caller that leaves stops the load while no
     * other caller has joined it; one that joins a load a prefetch stopped meanwhile starts it again.
     */
    suspend fun load(
        key: LoadKey,
        cancellable: Boolean = false,
        fetch: suspend (HistoryWindow) -> Outcome<HistoryPage?>,
    ): Outcome<Unit> {
        var result: Outcome<Unit>? = null
        while (result == null) {
            val running = running(key, fetch)
            // The newest around-load asked for is the one that may fetch; re-asking for a
            // running one (same message) re-asserts it as the newest intent.
            if (key.kind == LoadKind.Around) latestAround[key.history] = running.aroundSeq
            if (!cancellable) running.joined = true
            // Stage 9.1: only a replacing intent supersedes. Without the serial lock a
            // newer page no longer has to cancel an older page to get through, and a local
            // read racing the exact fill is resolved by the replacing-sequence guard at
            // merge time instead of by cancellation — both may land, the newer intent wins.
            if (key.kind == LoadKind.Newest || key.kind == LoadKind.Around) {
                supersedeOthers(key.history, running)
            }
            running.load.start()
            result =
                try {
                    running.load.await()
                } catch (cancelled: CancellationException) {
                    // Stopped by a prefetch, not by this caller leaving: load again.
                    currentCoroutineContext().ensureActive()
                    when {
                        // Stage 7.2: superseded by a newer intent for this history; the
                        // caller was background work, so this is a silent success, not a
                        // failure to toast or retry at once.
                        running.superseded -> Outcome.Success(Unit)
                        cancellable -> throw cancelled
                        else -> null
                    }
                } finally {
                    if (cancellable && !running.joined && !currentCoroutineContext().isActive) {
                        loads.remove(key, running)
                        running.load.cancel()
                    }
                }
        }
        return result
    }

    /** Load [key] running or waiting, or a new one; never one a prefetch stopped. */
    private fun running(
        key: LoadKey,
        fetch: suspend (HistoryWindow) -> Outcome<HistoryPage?>,
    ): Running =
        checkNotNull(
            loads.compute(key) { _, current -> current?.takeUnless { it.load.isCancelled } ?: newLoad(key, fetch) },
        ) { "compute never maps a load to null here" }

    /** Marks every other load of [history] superseded and cancels it; [keep] owns the window now. */
    private fun supersedeOthers(
        history: HistoryKey,
        keep: Running,
    ) {
        for (other in loads.values) {
            if (other === keep || other.key.history != history) continue
            other.superseded = true
            other.load.cancel()
        }
    }

    /** Load [key], lazy so it cannot finish, and remove itself, before it is in [loads]. */
    private fun newLoad(
        key: LoadKey,
        fetch: suspend (HistoryWindow) -> Outcome<HistoryPage?>,
    ): Running {
        val aroundSeq = if (key.kind == LoadKind.Around) aroundSeqs.incrementAndGet() else 0L
        val running =
            Running(
                scope.async(start = CoroutineStart.LAZY) {
                    val self = coroutineContext[Job]
                    try {
                        // Superseded before it started: a newer jump owns the window now, and this
                        // page would only replace it with a stale one nobody is waiting for.
                        if (
                            loads[key]?.superseded == true ||
                            (key.kind == LoadKind.Around && latestAround[key.history] != aroundSeq)
                        ) {
                            Outcome.Success(Unit)
                        } else {
                            loadPage(key.history, fetch)
                        }
                    } finally {
                        // Unless a newer load took its place after a prefetch stopped this one.
                        loads.computeIfPresent(key) { _, entry -> entry.takeUnless { it.load === self } }
                    }
                },
                key = key,
                aroundSeq = aroundSeq,
            )
        // Stage 9.0: remove the entry on any completion, including a lazy load cancelled
        // before it ever ran (its finally inside the block then never executes, and the
        // dead entry stayed in the process-wide map).
        running.load.invokeOnCompletion {
            loads.computeIfPresent(key) { _, entry -> entry.takeUnless { it === running } }
        }
        return running
    }

    private suspend fun loadPage(
        history: HistoryKey,
        fetch: suspend (HistoryWindow) -> Outcome<HistoryPage?>,
    ): Outcome<Unit> {
        val loadId = loadIds.incrementAndGet()
        store.update { cache -> cache.startingLoad(history, loadId) }
        // Stage 9.1: the snapshot this load pages from, and the generation it belongs to;
        // concurrent loads each take their own, and the merge guards sort out landing order.
        val window = store.state.value.windows[history]
        val generation = window?.generation ?: 0L
        var page: Outcome<HistoryPage?>? = null
        try {
            // Stage 9.0/9.1: one budget for the whole fetch. Its steps each had their own
            // 30s request timeout (last-message lookup, then the page). The budget no
            // longer frees a lock — there is none — it bounds the caller's indicator and
            // lets its silent retry ask again instead of joining a hung request forever;
            // recovery in seconds, attributed in the log.
            page =
                if (window == null) {
                    Outcome.Success(null)
                } else {
                    withTimeoutOrNull(LOAD_FETCH_TIMEOUT_MILLIS) { fetch(window) }
                        ?: Outcome.Failure(DomainError.Network).also {
                            OpenChatLog.log(
                                "load-timeout kind=${history.topic?.javaClass?.simpleName ?: "chat"} " +
                                    "budgetMs=$LOAD_FETCH_TIMEOUT_MILLIS",
                            )
                        }
                }
        } finally {
            // A stopped load ends with nothing, so the window takes changes again as before.
            store.update { cache -> cache.finishingLoad(history, loadId, page?.getOrNull(), generation) }
        }
        return page.map {}
    }

    /** A load running or waiting: [joined] once a caller other than a prefetch waits for it too. */
    private class Running(
        val load: Deferred<Outcome<Unit>>,
        val key: LoadKey,
        /** This load's place among the history's around-loads; 0 for other kinds. */
        val aroundSeq: Long = 0L,
    ) {
        @Volatile
        var joined = false

        /** Stage 7.2: a newer intent for this history replaced this load; answer silent success. */
        @Volatile
        var superseded = false
    }
}

/** What a load does, which with the history (and the message of [LoadKind.Around]) tells loads to share apart. */
internal enum class LoadKind {
    Older,
    Newer,
    Around,
    Newest,

    /**
     * Stage 6.8: a local-only read — the opening's (no message), or stage 7.8 a jump's around its
     * target message; never shared with (or joined to) a server load.
     */
    Local,
}

internal data class LoadKey(
    val history: HistoryKey,
    val kind: LoadKind,
    val messageId: Long = 0,
)

/**
 * The pages of a history as TDLib answers them, as `docs/PERFORMANCE.md` §3 says: a chat's (`getChatHistory`) first
 * only what TDLib has locally, then, when that is not enough, from the server; a forum topic's
 * (`getForumTopicHistory`) and a message thread's (`getMessageThreadHistory`), which TDLib cannot answer locally only,
 * as TDLib answers them. Whether a page reaches the newest message comes from the last message of the chat (`getChat`,
 * which TDLib answers from memory), of the topic (`getForumTopic`) or of the thread (`getMessageThread`).
 *
 * Stage 7.3: every request here is [requestWhenReady]. A plain request sent before TDLib's parameters — a cold
 * start that composes the chat list and the conversation from the sign-in hint while the database is still
 * opening — is refused, so the local opening read answered "nothing local" for a chat whose history was on the
 * device, and the opening fell into the server path and spun. Waiting for the database to open is local; the
 * connection and the sync behind it never gate a page.
 */
internal class HistoryPages(
    private val client: TdlibClient,
) {
    /**
     * The newest messages, replacing the window: those TDLib has locally, else the server's, where none means that the
     * chat has none.
     */
    suspend fun newest(
        key: HistoryKey,
        fill: Boolean = false,
    ): Outcome<HistoryPage> =
        localFirst(key, fromMessageId = 0, offset = 0, accept = { it.isNotEmpty() }, fill = fill)
            .map { (messages, local) ->
                val reachedStart = !local && messages.isEmpty()
                HistoryPage(messages, Kind.Replacing, reachedStart = reachedStart, reachedEnd = true)
            }

    /**
     * The opening page for a conversation's first frame; null when nothing is held.
     *
     * A whole chat reads only what TDLib's local database holds ([localMessages]): the newest
     * local page, read on locally to about a screenful, `reachedEnd` proven from the chat's
     * last message in TDLib's memory (stage 7.2, so live messages join at once). The server is
     * never asked for the first frame; whether anything is new is the background fill's question.
     *
     * Stage 9.1: a topic/thread races two first frames and takes the first non-empty one, as
     * the official client simply asks TDLib for the topic's own history
     * (`getForumTopicHistory` / `getMessageThreadHistory`, which TDLib answers from its local
     * database when it can and from the server when it must) while our verified local path
     * (stage 6.8/9.0: the chat's local history filtered to the topic, read on page by page)
     * never waits for the network. Whichever lands first renders; the loser is cancelled, and
     * the exact fill behind the opening still runs. An official page is the topic's newest
     * page by construction, so it also proves `reachedEnd` — live messages join immediately
     * instead of waiting for a catch-up page. Neither leg may hold the first frame hostage:
     * the official leg is bounded, the local leg only reads the database.
     */
    suspend fun localOpening(key: HistoryKey): Outcome<HistoryPage?> {
        if (key.topic == null) {
            val local = localMessages(key)
            if (local is Outcome.Failure) return local
            val messages = (local as Outcome.Success).value
            if (messages.isEmpty()) return Outcome.Success(null)
            val reachedEnd = messages.reaches(lastMessageId(key))
            return Outcome.Success(
                HistoryPage(messages, Kind.Replacing, reachedStart = false, reachedEnd = reachedEnd),
            )
        }
        return coroutineScope {
            val official =
                async {
                    true to
                        (withTimeoutOrNull(TOPIC_OFFICIAL_TIMEOUT_MILLIS) {
                            fetch(key, fromMessageId = 0, offset = 0, onlyLocal = false)
                        } ?: Outcome.Failure(DomainError.Network))
                }
            val local = async { false to localMessages(key) }
            var officialDone = false
            var localDone = false
            var page: HistoryPage? = null
            while (page == null && (!officialDone || !localDone)) {
                val (isOfficial, result) =
                    select {
                        if (!officialDone) official.onAwait { it }
                        if (!localDone) local.onAwait { it }
                    }
                if (isOfficial) officialDone = true else localDone = true
                val messages =
                    when (result) {
                        is Outcome.Success -> result.value
                        is Outcome.Failure -> emptyList()
                    }
                if (messages.isNotEmpty()) {
                    OpenChatLog.log(
                        "topic-open-page source=${if (isOfficial) "official" else "local"} " +
                            "count=${messages.size}",
                    )
                    page =
                        HistoryPage(
                            messages,
                            Kind.Replacing,
                            reachedStart = false,
                            reachedEnd = isOfficial,
                        )
                }
            }
            official.cancel()
            local.cancel()
            Outcome.Success(page)
        }
    }

    /**
     * Only what TDLib's local database already holds for [key]'s opening: a whole chat's newest
     * local page read on to about a screenful; a topic's messages filtered out of the chat's
     * local history, read on page by page toward older messages until a screenful of the
     * topic's own is held or the local history runs out (stage 9.0 — a forum topic's messages
     * are rarely in the chat's newest page, so one filtered read came back empty and the
     * opening fell into the cold server path although the history was on the device); a
     * thread also reads locally around its head message, where its replies sit.
     */
    private suspend fun localMessages(key: HistoryKey): Outcome<List<Message>> {
        val newest = localChatPage(key, fromMessageId = 0, offset = 0)
        if (newest is Outcome.Failure) return newest
        var messages = (newest as Outcome.Success).value
        val topic = key.topic
        if (topic == null && messages.isNotEmpty()) {
            messages = filled(key, messages)
        }
        if (topic != null && topic !is MessageTopic.Thread && messages.size < SCREENFUL) {
            messages = filledTopicLocally(key, messages)
        }
        if (topic is MessageTopic.Thread && messages.size < SCREENFUL) {
            val around = localChatPage(key, fromMessageId = topic.threadId, offset = -AROUND_NEWER)
            if (around is Outcome.Success) {
                messages = (messages + around.value).distinctBy { it.id }.sortedByDescending { it.id }
            }
        }
        return Outcome.Success(messages)
    }

    /**
     * Stage 7.8: only what TDLib's local database already holds around [messageId], for a jump's
     * first frame; null when it holds nothing this history shows there. As [localOpening], a
     * topic/thread reads the chat's local history around the message and keeps what the topic
     * holds, and a whole chat reads on locally toward older messages to about a screenful when
     * its first answer is sparse ([filled] asks the topic's own history, which may go to the
     * server, so a topic never fills). Unlike [around] the page is taken as it is, even when it
     * does not hold [messageId] or span it — the caller merges the replied message kept in memory
     * or leaves the window alone, and the exact page fills in behind. Neither end is proven
     * locally: reachedStart and reachedEnd stay false until that fill lands.
     */
    suspend fun localAround(
        key: HistoryKey,
        messageId: Long,
    ): Outcome<HistoryPage?> {
        val around = localChatPage(key, fromMessageId = messageId, offset = -AROUND_NEWER)
        if (around is Outcome.Failure) return around
        var messages = (around as Outcome.Success).value
        if (key.topic == null && messages.isNotEmpty()) {
            messages = filled(key, messages)
        }
        if (messages.isEmpty()) return Outcome.Success(null)
        return Outcome.Success(HistoryPage(messages, Kind.Replacing, reachedStart = false, reachedEnd = false))
    }

    /**
     * Stage 9.0: [messages] (the topic's, from the newest local page) with the topic's
     * older local messages read on until about a screenful: each next local page starts
     * at the oldest raw message of the previous one, filtered to the topic, bounded by
     * [MAX_TOPIC_LOCAL_READS] pages and by the local history running out (an empty page
     * or a cursor that stops moving).
     */
    private suspend fun filledTopicLocally(
        key: HistoryKey,
        messages: List<Message>,
    ): List<Message> {
        var held = messages
        var cursor = 0L
        var reads = 0
        while (held.size < SCREENFUL && reads < MAX_TOPIC_LOCAL_READS) {
            reads++
            val page = localChatPageRaw(key, fromMessageId = cursor, offset = 0)
            if (page !is Outcome.Success) break
            val (filtered, oldestRawId, rawCount) = page.value
            if (rawCount == 0 || oldestRawId == 0L || oldestRawId == cursor) break
            cursor = oldestRawId
            held = (held + filtered).distinctBy { it.id }.sortedByDescending { it.id }
        }
        return held
    }

    /** One local page: the topic's messages in it, its oldest raw message id, and its raw size. */
    private suspend fun localChatPageRaw(
        key: HistoryKey,
        fromMessageId: Long,
        offset: Int,
    ): Outcome<Triple<List<Message>, Long, Int>> =
        client
            .requestWhenReady(TdApi.GetChatHistory(key.chatId, fromMessageId, offset, PAGE_SIZE, true))
            .map { history ->
                val raw = history.messages.filterNotNull().map { it.toMessage() }
                Triple(raw.filter(key::holds), raw.lastOrNull()?.id ?: 0L, raw.size)
            }

    /** One page of the chat's own history from TDLib's local database only, filtered to [key]'s topic. */
    private suspend fun localChatPage(
        key: HistoryKey,
        fromMessageId: Long,
        offset: Int,
    ): Outcome<List<Message>> =
        client
            .requestWhenReady(TdApi.GetChatHistory(key.chatId, fromMessageId, offset, PAGE_SIZE, true))
            .map { history ->
                history.messages
                    .filterNotNull()
                    .map { it.toMessage() }
                    .filter(key::holds)
            }

    /**
     * The messages before [fromMessageId]: those TDLib has locally, else the server's. TDLib can answer with fewer
     * messages than asked although there are more; only none from the server means that there are none.
     */
    suspend fun older(
        key: HistoryKey,
        fromMessageId: Long,
    ): Outcome<HistoryPage> =
        // Offset 0: from fromMessageId itself on, which is loaded already.
        localFirst(key, fromMessageId, offset = 0, accept = { page -> page.any { it.id < fromMessageId } })
            .map { (messages, local) ->
                val older = messages.filter { it.id < fromMessageId }
                HistoryPage(older, Kind.Older, reachedStart = !local && older.isEmpty())
            }

    /**
     * The messages after [fromMessageId]: those TDLib has locally, else the server's; the window then reaches the
     * newest message when they include the chat's last one, or when the server has none.
     */
    suspend fun newer(
        key: HistoryKey,
        fromMessageId: Long,
    ): Outcome<HistoryPage> {
        val lastMessageId = lastMessageId(key)
        return localFirst(
            key,
            fromMessageId,
            offset = -PAGE_SIZE,
            accept = { page -> page.any { it.id > fromMessageId } },
        ).map { (messages, local) ->
            val newer = messages.filter { it.id > fromMessageId }
            val reachedEnd = (!local && newer.isEmpty()) || newer.reaches(lastMessageId)
            HistoryPage(newer, Kind.Newer, reachedEnd = reachedEnd)
        }
    }

    /**
     * A page around [messageId], [AROUND_NEWER] of it newer, replacing the window: TDLib's local messages when they
     * hold it or lie on both sides of it, else the server's. It reaches the newest message when it includes the chat's
     * last one; the start only when the server has no messages there at all (an empty chat).
     */
    suspend fun around(
        key: HistoryKey,
        messageId: Long,
        fill: Boolean = false,
    ): Outcome<HistoryPage> {
        val lastMessageId = lastMessageId(key)
        val spans = { page: List<Message> ->
            page.any { it.id == messageId } || (page.any { it.id < messageId } && page.any { it.id > messageId })
        }
        return localFirst(key, messageId, offset = -AROUND_NEWER, accept = spans, fill = fill)
            .map { (messages, local) ->
                val empty = !local && messages.isEmpty()
                val reachedEnd = empty || messages.reaches(lastMessageId)
                HistoryPage(messages, Kind.Replacing, reachedStart = empty, reachedEnd = reachedEnd)
            }
    }

    /**
     * The history from [fromMessageId] with [offset]: a chat's first only what TDLib has locally, then, unless [accept]
     * takes that, from the server; a topic's as TDLib answers; with whether the answer is the local one.
     */
    private suspend fun localFirst(
        key: HistoryKey,
        fromMessageId: Long,
        offset: Int,
        accept: (List<Message>) -> Boolean,
        fill: Boolean = false,
    ): Outcome<Pair<List<Message>, Boolean>> {
        // A topic's history comes as TDLib has it, local or not.
        val local = if (key.topic == null) fetch(key, fromMessageId, offset, onlyLocal = true) else null
        return when {
            local == null || (local is Outcome.Success && !accept(local.value)) -> {
                fetch(key, fromMessageId, offset, onlyLocal = false).map { it to false }
            }

            fill && local is Outcome.Success -> {
                Outcome.Success(filled(key, local.value) to true)
            }

            else -> {
                local.map { it to true }
            }
        }
    }

    /**
     * [page] with the older messages TDLib has locally after it, read on until about a screenful ([SCREENFUL]) or until
     * TDLib has no older one: its first local answer often holds a single message.
     */
    private suspend fun filled(
        key: HistoryKey,
        page: List<Message>,
    ): List<Message> {
        var messages = page
        var reads = 0
        var more = true
        while (more && messages.size < SCREENFUL && reads < MAX_FILL_READS) {
            reads++
            val oldestId = messages.last().id
            val older =
                (fetch(key, oldestId, offset = 0, onlyLocal = true) as? Outcome.Success)
                    ?.value
                    ?.filter { it.id < oldestId }
                    .orEmpty()
            more = older.isNotEmpty()
            messages = messages + older
        }
        return messages
    }

    /**
     * Up to a page of messages from [fromMessageId] (0: the newest) on, -[offset] of them newer than it, those the
     * history holds ([HistoryKey.holds]). td_api.tl allows null entries in the list.
     */
    private suspend fun fetch(
        key: HistoryKey,
        fromMessageId: Long,
        offset: Int,
        onlyLocal: Boolean,
    ): Outcome<List<Message>> {
        val request =
            when (val topic = key.topic) {
                null -> {
                    TdApi.GetChatHistory(key.chatId, fromMessageId, offset, PAGE_SIZE, onlyLocal)
                }

                is MessageTopic.Forum -> {
                    TdApi.GetForumTopicHistory(key.chatId, topic.topicId, fromMessageId, offset, PAGE_SIZE)
                }

                is MessageTopic.Thread -> {
                    TdApi.GetMessageThreadHistory(key.chatId, topic.threadId, fromMessageId, offset, PAGE_SIZE)
                }

                is MessageTopic.SavedMessages -> {
                    TdApi.GetSavedMessagesTopicHistory(topic.topicId, fromMessageId, offset, PAGE_SIZE)
                }

                is MessageTopic.DirectMessages -> {
                    TdApi.GetDirectMessagesChatTopicHistory(key.chatId, topic.topicId, fromMessageId, offset, PAGE_SIZE)
                }
            }
        return client.requestWhenReady(request).map { messages ->
            messages.messages
                .filterNotNull()
                .map { it.toMessage() }
                .filter(key::holds)
        }
    }

    /**
     * The id of the last message of the history, from TDLib's memory where it has it: the chat's, the topic's, the
     * thread's last reply or the Saved Messages topic's newest message; 0 when it has none, and [UNKNOWN_LAST_MESSAGE]
     * when it cannot be fetched, which no page reaches: a newer page from the server then tells.
     */
    private suspend fun lastMessageId(key: HistoryKey): Long {
        val lastId =
            when (val topic = key.topic) {
                null -> {
                    client.requestWhenReady(TdApi.GetChat(key.chatId)).map { it.lastMessage?.id ?: 0 }
                }

                is MessageTopic.Forum -> {
                    client.requestWhenReady(TdApi.GetForumTopic(key.chatId, topic.topicId)).map { it.lastMessage?.id ?: 0 }
                }

                is MessageTopic.Thread -> {
                    client
                        .requestWhenReady(TdApi.GetMessageThread(key.chatId, topic.threadId))
                        .map { it.replyInfo?.lastMessageId ?: 0 }
                }

                // td_api.tl has no getSavedMessagesTopic: the newest message of its history.
                is MessageTopic.SavedMessages -> {
                    client
                        .requestWhenReady(TdApi.GetSavedMessagesTopicHistory(topic.topicId, 0, 0, 1))
                        .map { it.messages.firstOrNull()?.id ?: 0 }
                }

                is MessageTopic.DirectMessages -> {
                    client
                        .requestWhenReady(TdApi.GetDirectMessagesChatTopic(key.chatId, topic.topicId))
                        .map { it.lastMessage?.id ?: 0 }
                }
            }
        return lastId.getOrNull() ?: UNKNOWN_LAST_MESSAGE
    }
}

/** Whether these messages include the chat's last message [lastMessageId], or anything newer (0: the chat has none). */
private fun List<Message>.reaches(lastMessageId: Long): Boolean = lastMessageId == 0L || any { it.id >= lastMessageId }

/** Messages per page, `docs/PERFORMANCE.md` §3. */
private const val PAGE_SIZE = 50

/**
 * Total budget for one history fetch (last-message lookup + page); past it the fetch is
 * cancelled and the caller's silent retry asks again (stage 9.0/9.1).
 */
private const val LOAD_FETCH_TIMEOUT_MILLIS = 20_000L

/**
 * How many of a page around a message are newer than it: enough for a few screens of unread messages below the first
 * one, with older ones above to scroll back to.
 */
private const val AROUND_NEWER = 30

/** About a screenful of messages: a prefetched page reads on locally until it has this many ([HistoryPages.newest]). */
private const val SCREENFUL = 20

/** The most local reads a prefetched page adds, however few messages each brings. */
private const val MAX_FILL_READS = 5

/** Stage 9.0: most local pages a topic's opening reads through for its own messages. */
private const val MAX_TOPIC_LOCAL_READS = 10

/** Stage 9.1: bound on a topic opening's official-history leg; the local leg renders meanwhile. */
private const val TOPIC_OFFICIAL_TIMEOUT_MILLIS = 10_000L

/** A last message id no page reaches. */
private const val UNKNOWN_LAST_MESSAGE = Long.MAX_VALUE
