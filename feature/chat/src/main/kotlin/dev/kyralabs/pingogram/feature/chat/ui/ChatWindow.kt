package dev.kyralabs.pingogram.feature.chat.ui

import android.util.Log
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.common.OpenChatLog
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Which messages of chat [chatId] the conversation shows, where its list shows them ([ListAnchor]) and how far pages
 * have loaded ([state]), for [ChatViewModel]. Everything runs in [scope] on the main thread; [onEffect] gets the errors
 * and the messages that are gone.
 *
 * - **Opening** ([open]): once the chat is known ([chat]), the messages it opens at load: around the message search
 *   found ([initialMessageId]), else around the first unread message (`lastReadInboxMessageId`, when anything is
 *   unread), else where the user left the conversation in this process ([place]), else the newest page
 *   ([MessageRepository.loadAround], [MessageRepository.loadNewest]); nothing loads when the history in memory holds
 *   them. Until then [WindowState.shown] is null, so the conversation never shows the newest messages first and then
 *   jumps. After process death ([KEY_ANCHOR] saved) it opens around the newest message the list last showed
 *   ([KEY_SHOWN_MESSAGE]), without highlight. Where the user left it, that message is at the bottom, as they left it.
 *   The unread divider is fixed first ([KEY_UNREAD_AFTER]), where it stays while the screen lives.
 * - **Paging**: older pages load for as long as the screen reports that the oldest message is near
 *   ([onNearOldestChanged]), one at a time, until the start; newer ones while the newest loaded message is near
 *   ([onNearNewestChanged]) and the history does not reach the chat's newest message. A failure shows; nothing is
 *   retried by itself: [retry], or the end coming near again, tries again.
 * - **Jumps**: [showMessage] anchors a loaded message at once; one far back anchors from the local read around it
 *   on its first frame, highlighted, while the exact page fills in behind it silently (stage 7.8), and only when
 *   nothing local holds it loads the messages around it first, as the older pages' indicator shows;
 *   [ChatEffect.MessageUnavailable] when it no longer exists. [showNewest] loads the
 *   newest page in place of the loaded one. A new jump, or leaving the screen, cancels the one still loading. While a
 *   jump loads, the old messages stay; the new ones and the anchor show in one state ([ShownWindow]), so the list never
 *   draws them where the old ones were.
 *
 * [history] is the view model's history, [content] what the screen shows now; [place] where the list is, which the
 * view model keeps up to date.
 */
@Suppress("LongParameterList") // What it reads and changes, from the view model.
internal class ChatWindow(
    private val chatId: Long,
    private val repository: MessageRepository,
    private val savedState: SavedStateHandle,
    private val scope: CoroutineScope,
    private val chat: Flow<Chat>,
    private val history: Flow<ChatHistory>,
    private val content: () -> ChatContent,
    private val initialMessageId: Long?,
    val place: ChatPlaces.Place,
    private val onEffect: (ChatEffect) -> Unit,
    /**
     * Stage 6.7: the ids of the first screenful the opening shows, reported as soon as they are decided —
     * before the list composes behind the enter gate — so entering and leaving at once still clears the
     * unread badge (owner: 点进去立刻返回徽标也已清). The list's own visible report stays authoritative
     * for everything after.
     */
    private val onFirstShown: (Set<Long>) -> Unit = {},
    /**
     * Stage 7.6: which entry opened this conversation ("chat", "forum-topic", "thread", …), for
     * [OpenChatLog] only — never an id. A topic's opening used to be indistinguishable from a whole
     * chat's in the exported log, so its spinner could not be attributed after the fact.
     */
    private val topicKind: String = "chat",
) {
    private val mutableState = MutableStateFlow(WindowState())

    /** The messages shown and how far pages have loaded. */
    val state: StateFlow<WindowState> = mutableState.asStateFlow()

    /** The screen shows the oldest message, or close to it. */
    private var isNearOldest = false

    /** The screen shows the newest loaded message, or close to it. */
    private var isNearNewest = false

    /** Loading the messages the conversation opens at. */
    private var opening: Job? = null

    /** The jump loading its messages. */
    private var jump: Job? = null

    /** Stage 7.2: the silent newer-pages catch-up toward the live end, while it runs. */
    private var catchUp: Job? = null

    /** Stage 7.2: whether the live catch-up collector is running. */
    private var liveWatching = false

    /** Stage 7.6: the background sync behind shown messages, while it runs ([syncInBackground]). */
    private var sync: Job? = null

    /**
     * Stage 7.6: the user has dragged the list in this conversation. Near-end page loads before
     * that are the opening's own artifact — a short topic window sits near both ends at once and
     * its ends are merely unproven (a topic's local opening page never proves reachedEnd, stage
     * 7.2), so the list reported both ends near on its first layout and both page indicators
     * spun over messages that had just rendered (owner recording: small spinner above the jump
     * button right after entering a forum topic). Automatic loads are deferred while the opening
     * (its fill, sync or catch-up) is still proving the ends, then run silently; only paging the
     * user drives by dragging — or an explicit jump/retry — may show a page indicator.
     */
    private var userDragged = false

    /** Stage 7.6: an older/newer page load is running, indicator or silent (the flags show only the former). */
    private var olderInFlight = false
    private var newerInFlight = false

    /**
     * Stage 9.0: the page-load jobs themselves, so a flag left set by a cancelled load (the
     * poisoned-process spinner: once it appeared it stayed for the whole run, over messages
     * that did render, and only killing the app cleared it) can be told from a load that is
     * really running and reset on re-entry. The flags are also cleared in a finally now.
     */
    private var olderJob: Job? = null
    private var newerJob: Job? = null

    /** Stage 9.0: the silent newer-page retry waiting out its backoff, if any. */
    private var newerRetry: Job? = null

    /** Stage 9.0: consecutive newer-page failures, for the newer-fail log and its recovery line. */
    private var newerFailures = 0

    /** Stage 7.6: the silent/deferred auto-page log lines already written, once per edge. */
    private var loggedSilentOlder = false
    private var loggedSilentNewer = false

    /**
     * Loads the messages the conversation opens at, and shows them with their anchor, unless a jump asked for first
     * showed its message; again after a failure.
     */
    /** Stage 9.0: [open] has run at least once, so re-entry healing may reopen. */
    private var openedOnce = false

    fun open() {
        openedOnce = true
        watchLive()
        opening?.cancel()
        OpenChatLog.log("open-start kind=$topicKind")
        opening =
            scope.launch {
                val startedAt = System.currentTimeMillis()
                // Stage 9.0: one budget for every wait that can hold the central spinner
                // (local read, chat lookup, pending jump, cold load). Each wait used to get
                // its own 10s, so a topic whose local page filtered empty could spin for
                // the sum of them — pinned bar up, no messages, centre spinner — although
                // every single wait was "bounded". Past the budget the opening ends in the
                // error state (retry joins the still-running load) or on shown history.
                fun remainingMillis(): Long =
                    (OPEN_TOTAL_TIMEOUT_MILLIS - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0)

                // Stage 6.7, history first (owner: 别的项目都是先看见历史消息，然后后加；他这个是先遮罩，
                // 然后再加载): whatever history is already in memory shows at once, before waiting for the
                // chat, the target or any load. The old order waited for chat.first(), then required the
                // cache to already hold the exact opening target (showsTarget: newest page reached the end,
                // the unread divider's message present, …) — a stale window, a discussion group (thread
                // history has no local-only read, it always asks the server) or a slow proxy left the
                // full-screen spinner up over messages that were already here, while typing indicators
                // kept updating behind it. Now the spinner is only for a truly empty local history, and
                // every wait below has a terminal timeout.
                val restored = savedState.get<Long>(KEY_SHOWN_MESSAGE)?.takeIf { KEY_ANCHOR in savedState }
                var provisional: AnchorTarget? = null
                // Shows [history] at a guessed anchor before the chat/target are known; the real
                // target re-anchors below. No-op once anything is shown, so the watcher below and
                // this opening can race on the main thread and only the first one lands.
                suspend fun showProvisional(history: ChatHistory) {
                    if (history.messages.isEmpty() || mutableState.value.shown != null) return
                    // Anchor guess without the chat: a known message if there is one, else the newest.
                    val leftGuess = place.left
                    val guess =
                        when {
                            restored != null -> AnchorTarget.Message(restored, highlight = false, atBottom = true)
                            initialMessageId != null -> AnchorTarget.Message(initialMessageId)
                            leftGuess != null -> AnchorTarget.Message(leftGuess, highlight = false, atBottom = true)
                            else -> AnchorTarget.Newest
                        }
                    provisional = guess
                    showLoaded(guess, unavailable = false, snapshot = history)
                    // Only a known-message guess reports read early: a newest guess could over-read
                    // past an unread divider the chat has not told us about yet.
                    if (guess is AnchorTarget.Message) reportFirstShown(guess, NO_UNREAD_DIVIDER, history)
                    Log.i(
                        "BGlass",
                        "open history-first cache=${history.messages.size} " +
                            "elapsed=${System.currentTimeMillis() - startedAt}ms",
                    )
                    OpenChatLog.log(
                        "history-first kind=$topicKind shown=${history.messages.size} " +
                            "elapsed=${System.currentTimeMillis() - startedAt}ms",
                    )
                }
                var cached = repository.history(chatId).first()
                if (cached.messages.isEmpty()) {
                    // Stage 7.3 cold start (owner: 杀一下后台进去又要转半天): render the moment
                    // any history reaches the window — the local read below, or a sync update
                    // landing meanwhile — instead of only checking once after the local read.
                    // The old check had a 2s cap: on a cold start that read queues inside a
                    // TDLib still opening its database and syncing, so it timed out, the opening
                    // fell into the cold server path, and its load queued behind the still-running
                    // local read on the history lock — the big spinner, over history that was on
                    // the device the whole time. Bounded, so the watcher never outlives the opening
                    // by much; showLoaded clears any open error it overtakes.
                    val watcher =
                        scope.launch {
                            withTimeoutOrNull(PROVISIONAL_WATCH_MILLIS) {
                                repository.history(chatId).first { it.messages.isNotEmpty() }
                            }?.let { showProvisional(it) }
                        }
                    // Stage 6.8: memory empty is not "nothing local". 6.7 only looked in memory,
                    // so after process death / window eviction / a thread (never prefetched) it
                    // fell through to the server load and spun for the whole round trip (owner:
                    // 他肯定又在检测有没有消息, 3-4s). Read TDLib's local database first —
                    // no server question — and render that; the exact page fills in behind.
                    // Stage 7.3: no short cap abandoning it (see above); the wait ends when the
                    // local read answers, when history arrives by another path (the watcher has
                    // already rendered it), or at the opening timeout, which is terminal below.
                    val local = scope.async { repository.loadLocalOpening(chatId) }
                    val localCount =
                        withTimeoutOrNull(remainingMillis().coerceAtLeast(1)) {
                            select {
                                local.onAwait { it }
                                watcher.onJoin { repository.history(chatId).first().messages.size }
                            }
                        } ?: 0
                    OpenChatLog.log(
                        "local-open kind=$topicKind count=$localCount " +
                            "elapsed=${System.currentTimeMillis() - startedAt}ms",
                    )
                    if (localCount > 0) cached = repository.history(chatId).first()
                }
                showProvisional(cached)
                val chat = withTimeoutOrNull(remainingMillis().coerceAtLeast(1)) { chat.first() }
                if (chat == null) {
                    Log.i("BGlass", "open chat timeout provisional=${provisional != null}")
                    if (provisional != null) {
                        syncInBackground(AnchorTarget.Newest, NO_UNREAD_DIVIDER)
                    } else {
                        mutableState.update { it.copy(openError = DomainError.Network) }
                    }
                    return@launch
                }
                val unreadAfter =
                    savedState.get<Long>(KEY_UNREAD_AFTER)
                        ?: chat.unreadAfterId().also { savedState[KEY_UNREAD_AFTER] = it }
                // A jump asked for before the conversation opened (the pinned messages page's, when the conversation's
                // view model was cleared while the page showed) is where it opens; the opening follows only a failed
                // one. Bounded: a stuck jump must not hold the opening (and its spinner) hostage.
                withTimeoutOrNull(remainingMillis().coerceAtLeast(1)) { jump?.join() }
                if (mutableState.value.shown != null && provisional == null) return@launch
                // Left at the newest message, it opens at the newest message, whatever came since.
                val left = place.left?.takeIf { it < (chat.lastMessage?.id ?: Long.MAX_VALUE) }
                val target = openTarget(restored, initialMessageId, unreadAfter, left)
                val fresh = repository.history(chatId).first()
                if (fresh.showsTarget(target, unreadAfter)) {
                    if (provisional != target) showLoaded(target, unavailable = false)
                    reportFirstShown(target, unreadAfter, fresh)
                    Log.i(
                        "BGlass",
                        "open cache-hit target=$target elapsed=${System.currentTimeMillis() - startedAt}ms",
                    )
                    syncInBackground(target, unreadAfter)
                    maybeCatchUp(chat)
                    return@launch
                }
                // A found message that is gone says so; one the list showed before process death does not.
                val foundMessage = target is AnchorTarget.Message && target.highlight
                if (provisional != null) {
                    // History is on screen; the exact page loads behind it (small syncing pill), and a
                    // failure or timeout keeps the cached messages instead of replacing them with an
                    // error or a spinner.
                    // Stage 6.8: no syncing indicator. The pill's little spinner over already-shown
                    // history read as "still loading" for the whole server round trip; background
                    // fill is silent now (owner: 宁可不要指示也不要圈).
                    try {
                        val result =
                            withTimeoutOrNull(OPEN_TIMEOUT_MILLIS) {
                                repository.loadFor(chatId, target, unreadAfter)
                            }
                        Log.i(
                            "BGlass",
                            "open behind-cache result=${result?.javaClass?.simpleName ?: "timeout"} " +
                                "elapsed=${System.currentTimeMillis() - startedAt}ms",
                        )
                        if (result is Outcome.Success) {
                            // Stage 6.9: re-anchoring to the target already shown made a bubble
                            // flash/stretch as the list re-laid out; the history flow merges the
                            // filled page by itself when the anchor does not change.
                            // Stage 7.2: nor re-anchor over a jump the user made meanwhile
                            // (its load superseded this fill, which then answers success).
                            val anchorUnchanged = mutableState.value.shown?.anchor?.target == provisional
                            if (provisional != target && anchorUnchanged) {
                                showLoaded(target, unavailable = foundMessage)
                            }
                            reportFirstShown(target, unreadAfter, repository.history(chatId).first())
                            maybeCatchUp(chat)
                        } else {
                            // Stage 6.9: background fill failure is silent (never a toast over
                            // shown history), logged, and retried with backoff.
                            // Stage 7.5: counted silently by the guard, never a toast.
                            when (result) {
                                is Outcome.Failure -> ErrorToastGuard.silent("background-fill", result.error)
                                else -> ErrorToastGuard.silent("background-fill", "Timeout")
                            }
                            syncInBackground(target, unreadAfter)
                        }
                    } finally {
                        OpenChatLog.log(
                            "behind-cache kind=$topicKind done elapsed=${System.currentTimeMillis() - startedAt}ms",
                        )
                    }
                    return@launch
                }
                // Truly nothing local: the one path that may show the spinner, bounded by a timeout
                // that ends in the error state (retry joins the still-running load) instead of
                // spinning forever on a slow proxy.
                OpenChatLog.log("cold-open kind=$topicKind spinner source=no-local-history")
                val result =
                    withTimeoutOrNull(remainingMillis().coerceAtLeast(1)) {
                        repository.loadFor(chatId, target, unreadAfter)
                    }
                Log.i(
                    "BGlass",
                    "open cold result=${result?.javaClass?.simpleName ?: "timeout"} " +
                        "elapsed=${System.currentTimeMillis() - startedAt}ms",
                )
                OpenChatLog.log(
                    "cold-open kind=$topicKind done result=${result?.javaClass?.simpleName ?: "timeout"} " +
                        "spinnerMs=${System.currentTimeMillis() - startedAt}",
                )
                when (result) {
                    null -> mutableState.update { it.copy(openError = DomainError.Network) }
                    is Outcome.Failure -> mutableState.update { it.copy(openError = result.error) }
                    is Outcome.Success -> {
                        showLoaded(target, unavailable = foundMessage)
                        reportFirstShown(target, unreadAfter, repository.history(chatId).first())
                        maybeCatchUp(chat)
                    }
                }
            }
        // Stage 7.6: near-end auto paging deferred during the opening is re-evaluated once it
        // ends (and again when its sync/catch-up ends); the deferral check inside makes a
        // superseded opening's handler a no-op while its replacement still runs.
        val thisOpening = opening
        thisOpening?.invokeOnCompletion { cause ->
            // Stage 9.0: an opening that ends with nothing shown and no error (cancelled
            // by a superseding path, or a branch that returned early) used to leave the
            // content mapping on Loading forever in this view model — the spinner that
            // then met every re-entry until the process was killed. Give it a terminal
            // error state instead; retry reopens. A newer opening owns the state, and a
            // shown window is the empty-watchdog's business below.
            if (opening === thisOpening && mutableState.value.shown == null &&
                mutableState.value.openError == null
            ) {
                OpenChatLog.log(
                    "topic-empty kind=$topicKind source=opening-ended shown=false " +
                        "cancelled=${cause != null}",
                )
                mutableState.update { it.copy(openError = DomainError.Network) }
            }
            reevaluateNearEnds()
            healEmptyWindow()
        }
    }

    /**
     * Stage 9.0: re-entering the conversation heals poisoned in-process state instead of
     * inheriting it (owner: 只要本次运行时出现基本上就会一直出现，后台划掉就好了).
     * Page flags whose job is gone are reset, a stuck newer error becomes a silent retry,
     * and an opening that never landed (nothing shown, nothing running, no error) runs
     * again. Called on every Started; a healthy conversation is untouched.
     */
    fun onReentered() {
        var healed = false
        if (olderInFlight && olderJob?.isActive != true) {
            olderInFlight = false
            healed = true
        }
        if (newerInFlight && newerJob?.isActive != true) {
            newerInFlight = false
            healed = true
        }
        val state = mutableState.value
        if (state.isLoading && olderJob?.isActive != true ||
            state.isLoadingNewer && newerJob?.isActive != true ||
            state.isFindingMessage && jump?.isActive != true ||
            state.isFindingNewest && jump?.isActive != true
        ) {
            mutableState.update {
                it.copy(
                    isLoading = it.isLoading && olderJob?.isActive == true,
                    isLoadingNewer = it.isLoadingNewer && newerJob?.isActive == true,
                    isFindingMessage = it.isFindingMessage && jump?.isActive == true,
                    isFindingNewest = it.isFindingNewest && jump?.isActive == true,
                )
            }
            healed = true
        }
        if (healed) OpenChatLog.log("poison-reset kind=$topicKind source=reentered")
        if (mutableState.value.newerError != null) {
            mutableState.update { it.copy(newerError = null) }
            loadNewerPage(indicator = false)
        }
        if (openedOnce && mutableState.value.shown == null && opening?.isActive != true) {
            // Stage 9.0: re-entry retries the opening by itself — including after a
            // whole-page no-connection error — instead of waiting for a manual retry
            // tap; the local read renders first, the server fill follows when it can.
            OpenChatLog.log(
                "topic-empty kind=$topicKind source=reentered-reopen shown=false " +
                    "hadError=${mutableState.value.openError != null}",
            )
            open()
        } else {
            healEmptyWindow()
        }
    }

    /**
     * Stage 9.0: a shown window whose history is empty and has not reached the start maps
     * to Loading with no terminal state (the 7.7 audit's deferred empty-window self-heal,
     * now seen with the pinned bar up and the centre spinner resident). Reload the newest
     * page silently a bounded number of times; still empty after that is the error state
     * with its retry, never an endless spinner. A truly empty chat reaches the start and
     * shows its empty state without touching this.
     */
    private var emptyHeal: Job? = null

    private fun healEmptyWindow() {
        if (emptyHeal?.isActive == true || opening?.isActive == true) return
        if (mutableState.value.shown == null) return
        emptyHeal =
            scope.launch {
                var attempt = 0
                while (attempt <= EMPTY_HEAL_RETRIES) {
                    val history = repository.history(chatId).first()
                    if (history.messages.isNotEmpty() || history.reachedStart) return@launch
                    if (mutableState.value.shown == null) return@launch
                    OpenChatLog.log(
                        "topic-empty kind=$topicKind source=shown-empty attempt=$attempt " +
                            "reachedEnd=${history.reachedEnd}",
                    )
                    if (attempt == EMPTY_HEAL_RETRIES) break
                    attempt++
                    val result =
                        withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MILLIS) { repository.loadNewest(chatId) }
                    if (result is Outcome.Failure) {
                        ErrorToastGuard.silent("empty-window-heal", result.error)
                    } else if (result == null) {
                        ErrorToastGuard.silent("empty-window-heal", "Timeout")
                    }
                    if (attempt <= EMPTY_HEAL_RETRIES) {
                        delay(BACKGROUND_RETRY_BASE_MILLIS * attempt)
                    }
                }
                val history = repository.history(chatId).first()
                if (history.messages.isEmpty() && !history.reachedStart &&
                    mutableState.value.shown != null
                ) {
                    OpenChatLog.log("topic-empty kind=$topicKind source=heal-exhausted shown=true")
                    mutableState.update { it.copy(openError = DomainError.Network) }
                }
            }
    }


    /** Whether [onFirstShown] already reported this opening's first screenful. */
    private var firstShownReported = false

    /**
     * Reports the first screenful around [target] once (stage 6.7): the newest [FIRST_SCREENFUL] messages,
     * the first unread ones after the divider, or those around the target message — what the list is about
     * to show, so read receipts do not wait for the enter gate, the first layout and the visible report.
     */
    private fun reportFirstShown(
        target: AnchorTarget,
        unreadAfter: Long,
        history: ChatHistory,
    ) {
        if (firstShownReported) return
        val messages = history.messages
        if (messages.isEmpty()) return
        val ids =
            when (target) {
                AnchorTarget.Newest -> messages.take(FIRST_SCREENFUL)
                AnchorTarget.Unread -> messages.filter { it.id > unreadAfter }.takeLast(FIRST_SCREENFUL)
                is AnchorTarget.Message -> {
                    val at = messages.indexOfFirst { it.id == target.messageId }
                    if (at < 0) messages.take(FIRST_SCREENFUL)
                    else messages.subList(maxOf(0, at - FIRST_SCREENFUL / 2), minOf(messages.size, at + FIRST_SCREENFUL / 2))
                }
            }.map { it.id }.toSet()
        if (ids.isEmpty()) return
        firstShownReported = true
        onFirstShown(ids)
    }

    /** The opening refresh behind already-shown cached messages ([WindowState.isSyncing]); failure is silent. */
    private fun syncInBackground(
        target: AnchorTarget,
        unreadAfter: Long,
    ) {
        // Stage 6.8: silent background fill, no indicator (see open()).
        // Stage 6.9: a failed fill retries quietly with backoff and only logs; it never
        // becomes an error toast over history the user is already reading.
        val startedAt = System.currentTimeMillis()
        sync = scope.launch {
            var attempt = 0
            while (true) {
                // Stage 7.3: bounded like the opening waits; a hung fill must not
                // pin this retry loop (and the history lock behind it) forever.
                val result = withTimeoutOrNull(OPEN_TIMEOUT_MILLIS) { repository.loadFor(chatId, target, unreadAfter) }
                if (result is Outcome.Success || attempt >= BACKGROUND_RETRIES) {
                    if (result !is Outcome.Success) {
                        when (result) {
                            is Outcome.Failure -> ErrorToastGuard.silent("background-sync", result.error)
                            else -> ErrorToastGuard.silent("background-sync", "Timeout")
                        }
                    }
                    break
                }
                attempt++
                delay(BACKGROUND_RETRY_BASE_MILLIS * attempt)
            }
            OpenChatLog.log(
                "background-sync kind=$topicKind done elapsed=${System.currentTimeMillis() - startedAt}ms",
            )
        }
        sync?.invokeOnCompletion { reevaluateNearEnds() }
    }

    /**
     * Stage 7.2: watches the chat's last message while the conversation is open. Typing
     * arrives on its own small state and shows at once, but a live new message only joins
     * the window when it already reaches the end ([HistoryWindow] excludes it otherwise,
     * as messages between could be missing) — and nothing paged newer unless the user
     * scrolled to the newest loaded message or tapped the jump button, whose load then
     * queued behind the opening fill. So a window short of the live end now catches up by
     * itself: silent newer pages (local first) until it reaches the end, after which
     * updates join the list at typing speed. Bounded pages and window size, so reading
     * far back in history is not evicted by the catch-up; a large gap is the jump
     * button's loadNewest, which now supersedes background loads instead of queueing.
     */
    private fun watchLive() {
        if (liveWatching) return
        liveWatching = true
        scope.launch {
            var lastSeenId = 0L
            chat.collect { current ->
                val lastId = current.lastMessage?.id ?: 0L
                if (lastId != lastSeenId) {
                    lastSeenId = lastId
                    // Stage 9.0: sync reaching this chat again after a whole-page
                    // no-connection error reopens by itself; no manual retry tap.
                    if (mutableState.value.shown == null && mutableState.value.openError != null &&
                        opening?.isActive != true
                    ) {
                        OpenChatLog.log("topic-empty kind=$topicKind source=sync-reopen shown=false")
                        open()
                    } else {
                        maybeCatchUp(current)
                    }
                }
            }
        }
        scope.launch {
            var newestSeenId = 0L
            history.collect { current ->
                // Stage 9.0: local history landing by any path renders at once, even
                // after the opening already ended in the no-connection error state —
                // the error page must never sit over history the device holds.
                if (mutableState.value.shown == null && current.messages.isNotEmpty() &&
                    (opening?.isActive != true || mutableState.value.openError != null)
                ) {
                    OpenChatLog.log(
                        "topic-empty kind=$topicKind source=history-landed shown=${current.messages.size}",
                    )
                    showLoaded(AnchorTarget.Newest, unavailable = false, snapshot = current)
                    syncInBackground(AnchorTarget.Newest, NO_UNREAD_DIVIDER)
                }
                val newestId = current.messages.firstOrNull()?.id ?: 0L
                if (newestId != 0L && newestId != newestSeenId) {
                    if (newestSeenId != 0L && mutableState.value.shown != null) {
                        OpenChatLog.live(
                            "history-newest advanced reachedEnd=${current.reachedEnd} size=${current.messages.size}",
                        )
                    }
                    newestSeenId = newestId
                }
            }
        }
    }

    /** Pages newer silently toward the live end when the shown window falls short of it. */
    private fun maybeCatchUp(current: Chat) {
        if (mutableState.value.shown == null || catchUp?.isActive == true || jump?.isActive == true) return
        val lastId = current.lastMessage?.id ?: return
        catchUp =
            scope.launch {
                val startedAt = System.currentTimeMillis()
                // Stage 9.0: one budget for every wait that can hold the central spinner
                // (local read, chat lookup, pending jump, cold load). Each wait used to get
                // its own 10s, so a topic whose local page filtered empty could spin for
                // the sum of them — pinned bar up, no messages, centre spinner — although
                // every single wait was "bounded". Past the budget the opening ends in the
                // error state (retry joins the still-running load) or on shown history.
                fun remainingMillis(): Long =
                    (OPEN_TOTAL_TIMEOUT_MILLIS - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0)

                var pages = 0
                while (pages < LIVE_CATCH_UP_PAGES) {
                    val window = repository.history(chatId).first()
                    val newestId = window.messages.firstOrNull()?.id ?: break
                    if (window.reachedEnd || newestId >= lastId) break
                    if (window.messages.size > LIVE_CATCH_UP_MAX_WINDOW) break
                    // Stage 7.3: bounded, so a hung page cannot pin catchUp active
                    // and block every later live catch-up for this conversation.
                    val result = withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MILLIS) { repository.loadNewer(chatId) }
                    pages++
                    if (result !is Outcome.Success) {
                        when (result) {
                            is Outcome.Failure -> ErrorToastGuard.silent("live-catch-up", result.error)
                            else -> ErrorToastGuard.silent("live-catch-up", "Timeout")
                        }
                        break
                    }
                    val after = repository.history(chatId).first()
                    if ((after.messages.firstOrNull()?.id ?: 0L) <= newestId && !after.reachedEnd) break
                }
                if (pages > 0) {
                    val window = repository.history(chatId).first()
                    OpenChatLog.live(
                        "catch-up kind=$topicKind pages=$pages reachedEnd=${window.reachedEnd} " +
                            "elapsed=${System.currentTimeMillis() - startedAt}ms",
                    )
                }
            }
        catchUp?.invokeOnCompletion { reevaluateNearEnds() }
    }

    /** Stage 7.6: whether the opening (its fill, background sync or live catch-up) is still proving the ends. */
    private fun openingPhaseActive(): Boolean =
        opening?.isActive == true || sync?.isActive == true || catchUp?.isActive == true

    /**
     * Stage 7.6: the user dragged the list, so paging from here is theirs: a silent auto load
     * already running at an edge gains its indicator, and a near edge whose auto load was
     * deferred by the opening loads now, with its indicator.
     */
    fun onUserDragged() {
        userDragged = true
        if (olderInFlight && !mutableState.value.isLoading) {
            mutableState.update { it.copy(isLoading = true) }
            OpenChatLog.log("page-indicator kind=$topicKind edge=older source=user-drag")
        }
        if (newerInFlight && !mutableState.value.isLoadingNewer) {
            mutableState.update { it.copy(isLoadingNewer = true) }
            OpenChatLog.log("page-indicator kind=$topicKind edge=newer source=user-drag")
        }
        val content = content() as? ChatContent.Content ?: return
        if (isNearOldest && !content.reachedStart) loadOlderPage(indicator = true)
        if (isNearNewest && !content.reachedEnd) loadNewerPage(indicator = true, userDriven = true)
    }

    /**
     * Stage 7.6: auto paging deferred while the opening proved the ends, once it has: a near
     * edge that still does not reach its end loads silently (the user never asked for this page;
     * dragging upgrades it to an indicator). Nothing while the opening phase still runs, before
     * anything is shown, or at a proven end.
     */
    private fun reevaluateNearEnds() {
        if (openingPhaseActive() || mutableState.value.shown == null) return
        val content = content() as? ChatContent.Content ?: return
        if (isNearOldest && !content.reachedStart) loadOlderPage(indicator = userDragged)
        if (isNearNewest && !content.reachedEnd) loadNewerPage(indicator = userDragged)
    }

    /** The oldest message coming near loads the next page, also after a failure; once at the start nothing. */
    fun onNearOldestChanged(nearOldest: Boolean) {
        isNearOldest = nearOldest
        val reachedStart = (content() as? ChatContent.Content)?.reachedStart == true
        if (!nearOldest || reachedStart) return
        when {
            userDragged -> loadOlderPage(indicator = true)
            // Stage 7.6: deferred, not dropped — reevaluateNearEnds loads it silently once the
            // opening has proved (or failed to prove) the start. Loading it now would also be
            // superseded by the opening fill and never re-trigger, as the near flag stays set.
            openingPhaseActive() -> logSilentPage(older = true, deferred = true)
            else -> loadOlderPage(indicator = false)
        }
    }

    /** The newest loaded message coming near loads the next newer page, also after a failure; nothing at the end. */
    fun onNearNewestChanged(nearNewest: Boolean) {
        isNearNewest = nearNewest
        val content = content() as? ChatContent.Content
        if (!nearNewest || content == null || content.reachedEnd) return
        when {
            userDragged -> loadNewerPage(indicator = true, userDriven = true)
            openingPhaseActive() -> logSilentPage(older = false, deferred = true)
            else -> loadNewerPage(indicator = false)
        }
    }

    /** Stage 7.6: one log line per edge for a silent or deferred auto page, so the source is attributable. */
    private fun logSilentPage(
        older: Boolean,
        deferred: Boolean,
    ) {
        if (older) {
            if (loggedSilentOlder) return
            loggedSilentOlder = true
        } else {
            if (loggedSilentNewer) return
            loggedSilentNewer = true
        }
        val edge = if (older) "older" else "newer"
        val source = if (deferred) "opening-auto-deferred" else "opening-auto-silent"
        OpenChatLog.log("page-silent kind=$topicKind edge=$edge source=$source")
    }

    /**
     * Shows message [messageId] with a new anchor: at once when it is loaded; [ChatEffect.MessageUnavailable] when it
     * is not but lies among the loaded messages, which are consecutive, so it was deleted; otherwise [jumpFar]: the
     * local read around it anchors it on the first frame when it holds it (stage 7.8), and only a jump nothing local
     * can place waits for the messages around it ([MessageRepository.loadAround]) with the older pages' indicator,
     * and the error if that fails.
     */
    fun showMessage(messageId: Long) {
        startJump { job ->
            val startedAt = System.currentTimeMillis()
            val messages = history.first().messages
            val inWindow = messages.findById(messageId) != null
            OpenChatLog.log("jump-start kind=$topicKind inWindow=$inWindow")
            when {
                inWindow -> {
                    showLoaded(AnchorTarget.Message(messageId))
                    OpenChatLog.log(
                        "jump-done kind=$topicKind source=local result=Success attempts=0 " +
                            "elapsed=${System.currentTimeMillis() - startedAt}ms",
                    )
                }

                messages.isNotEmpty() && messageId > messages.last().id && messageId < messages.first().id -> {
                    onEffect(ChatEffect.MessageUnavailable)
                    OpenChatLog.log(
                        "jump-done kind=$topicKind source=local result=Unavailable attempts=0 " +
                            "elapsed=${System.currentTimeMillis() - startedAt}ms",
                    )
                }

                else -> {
                    jumpFar(messageId, job, startedAt)
                }
            }
        }
    }

    /**
     * Stage 7.8: a jump to a message outside the loaded window (a tapped quote far back, a search, pinned or
     * mention hit), in two stages. It used to wait for the whole [MessageRepository.loadAround] page before
     * anchoring, and a local page that did not span the target was discarded for a server round trip — seconds on
     * a slow proxy over a message the quote already showed. First the local read around the target
     * ([MessageRepository.loadLocalAround]: TDLib's local database, and the replied message kept in memory): when
     * it places the target, that window anchors at once, centred and highlighted, with no finding indicator, and
     * the exact page fills in behind it ([fillJumpContext]). Only when nothing local holds the target does the
     * jump wait as before, indicator and `user:jump-to-message` error included.
     */
    private suspend fun jumpFar(
        messageId: Long,
        job: Job,
        startedAt: Long,
    ) {
        val localStartedAt = System.currentTimeMillis()
        // Bounded well under the waiting path's timeout: a local read that has not answered
        // by then is queueing inside a TDLib that is not ready, and the jump shows its
        // indicator and waits for the exact page instead of sitting silent. That page's
        // load supersedes the local one still running.
        val count =
            withTimeoutOrNull(LOCAL_JUMP_TIMEOUT_MILLIS) { repository.loadLocalAround(chatId, messageId) } ?: 0
        val localHistory = repository.history(chatId).first()
        val hasTarget = localHistory.messages.findById(messageId) != null
        OpenChatLog.log(
            "jump-local kind=$topicKind count=$count hasTarget=$hasTarget " +
                "elapsed=${System.currentTimeMillis() - localStartedAt}ms",
        )
        // A jump replaced by a newer one (or left) while the local read ran must not anchor:
        // its window is the newer jump's to replace.
        if (jump !== job) return
        if (hasTarget) {
            // The one new anchor of this jump, with the local window as its snapshot, so the
            // target and its highlight show in the same state (stage 7.7's hide-until-anchored
            // then waits only for that layout). The background fill merges through the
            // history flow under this anchor: no second anchor, no alpha flash, no restarted
            // highlight.
            showLoaded(AnchorTarget.Message(messageId), snapshot = localHistory)
            fillJumpContext(messageId, job, startedAt)
            return
        }
        mutableState.update { it.copy(isFindingMessage = true) }
        OpenChatLog.log("page-indicator kind=$topicKind edge=older source=jump-to-message")
        var attempts = 0
        val result =
            try {
                // Stage 7.3: the jump indicator is bounded; past the
                // timeout it ends as an error, never a resident spinner.
                withTimeoutOrNull(OPEN_TIMEOUT_MILLIS) {
                    attempts++
                    var loaded = repository.loadAround(chatId, messageId)
                    // Stage 7.1: a queued around-load superseded by a newer jump skips
                    // its fetch and still answers success; if this jump is still the
                    // current one and its message is not in the window, load once more
                    // (now the newest intent) instead of anchoring to a missing message.
                    if (
                        loaded is Outcome.Success && jump === job &&
                        repository.history(chatId).first().messages.findById(messageId) == null
                    ) {
                        attempts++
                        loaded = repository.loadAround(chatId, messageId)
                    }
                    loaded
                } ?: Outcome.Failure(DomainError.Network)
            } finally {
                if (jump === job) mutableState.update { it.copy(isFindingMessage = false) }
            }
        when (result) {
            // Stage 6.9: a jump replaced by a newer one (or left) must not toast:
            // its failure belongs to a request nobody is waiting for any more.
            is Outcome.Failure -> {
                if (jump === job) {
                    onEffect(ChatEffect.ShowError(result.error, source = "user:jump-to-message"))
                } else {
                    ErrorToastGuard.silent("jump-superseded", result.error)
                }
            }

            // Stage 7.2: a superseded jump answers success too; only the
            // current jump may anchor.
            is Outcome.Success -> {
                if (jump === job) showLoaded(AnchorTarget.Message(messageId), unavailable = true)
            }
        }
        val label =
            when {
                jump !== job -> "Superseded"
                result is Outcome.Failure -> "Failure"
                repository.history(chatId).first().messages.findById(messageId) == null -> "Unavailable"
                else -> "Success"
            }
        OpenChatLog.log(
            "jump-done kind=$topicKind source=server result=$label attempts=$attempts " +
                "elapsed=${System.currentTimeMillis() - startedAt}ms",
        )
    }

    /**
     * Stage 7.8: the exact page around a jump target already shown from the local read, filling in behind it
     * ([MessageRepository.loadAround] with `force`, which the already-loaded shortcut would otherwise skip). It
     * never re-anchors — the history flow merges the page under the provisional anchor — and a failure is silent:
     * the target stays shown on its local context, nothing rolls back, and near-end paging still reaches the rest.
     * Only a page that lands without the target says so ([ChatEffect.MessageUnavailable]): it was deleted after
     * the quote kept it. A newer jump cancels this segment with its own; the guards keep it from anchoring or
     * toasting over that jump meanwhile.
     */
    private suspend fun fillJumpContext(
        messageId: Long,
        job: Job,
        startedAt: Long,
    ) {
        val backgroundStartedAt = System.currentTimeMillis()
        var attempts = 0
        val result =
            try {
                withTimeoutOrNull(OPEN_TIMEOUT_MILLIS) {
                    attempts++
                    var loaded = repository.loadAround(chatId, messageId, force = true)
                    // Stage 7.1, in the background segment: a fill superseded by a newer
                    // intent answers success without its page; if this jump is still the
                    // current one and the window lost the target meanwhile, load once more.
                    if (
                        loaded is Outcome.Success && jump === job &&
                        repository.history(chatId).first().messages.findById(messageId) == null
                    ) {
                        attempts++
                        loaded = repository.loadAround(chatId, messageId, force = true)
                    }
                    loaded
                }
            } catch (cancelled: CancellationException) {
                OpenChatLog.log(
                    "jump-background kind=$topicKind result=Cancelled " +
                        "elapsed=${System.currentTimeMillis() - backgroundStartedAt}ms",
                )
                throw cancelled
            }
        val present = repository.history(chatId).first().messages.findById(messageId) != null
        val label =
            when {
                jump !== job -> "Superseded"
                result == null -> "Timeout"
                result is Outcome.Failure -> "Failure"
                !present -> "Unavailable"
                else -> "Success"
            }
        if (jump === job) {
            when {
                result is Outcome.Failure -> ErrorToastGuard.silent("jump-background", result.error)
                result == null -> ErrorToastGuard.silent("jump-background", "Timeout")
                !present -> onEffect(ChatEffect.MessageUnavailable)
            }
        } else if (result is Outcome.Failure) {
            ErrorToastGuard.silent("jump-background-superseded", result.error)
        }
        OpenChatLog.log(
            "jump-background kind=$topicKind result=$label " +
                "elapsed=${System.currentTimeMillis() - backgroundStartedAt}ms",
        )
        OpenChatLog.log(
            "jump-done kind=$topicKind source=provisional+server result=$label attempts=$attempts " +
                "elapsed=${System.currentTimeMillis() - startedAt}ms",
        )
    }

    /**
     * Shows the chat's newest message: loads the newest page in place of the loaded messages, if they do not reach it,
     * with the newer pages' indicator, and anchors the list there.
     */
    fun showNewest() {
        startJump { job ->
            mutableState.update { it.copy(isFindingNewest = true) }
            OpenChatLog.log("page-indicator kind=$topicKind edge=newer source=jump-to-newest")
            val result =
                try {
                    withTimeoutOrNull(OPEN_TIMEOUT_MILLIS) { repository.loadNewest(chatId) }
                        ?: Outcome.Failure(DomainError.Network)
                } finally {
                    if (jump === job) mutableState.update { it.copy(isFindingNewest = false) }
                }
            when (result) {
                is Outcome.Failure -> {
                    if (jump === job) {
                        onEffect(ChatEffect.ShowError(result.error, source = "user:jump-to-newest"))
                    } else {
                        ErrorToastGuard.silent("jump-to-newest-superseded", result.error)
                    }
                }

                is Outcome.Success -> {
                    if (jump === job) showLoaded(AnchorTarget.Newest)
                }
            }
        }
    }

    /** Opens again if that failed, and loads the pages that failed; false if nothing failed here. */
    fun retry(): Boolean {
        val state = mutableState.value
        // Stage 9.0: retry also heals a poisoned opening (nothing shown, no error, no
        // opening running) and a shown-but-empty window, instead of reporting that
        // nothing failed while the spinner stays.
        val stuckOpening = state.shown == null && opening?.isActive != true
        if (state.openError != null || stuckOpening) open()
        if (state.error != null) loadOlderPage()
        if (state.newerError != null) loadNewerPage(indicator = true, userDriven = true)
        if (state.shown != null && state.openError == null) healEmptyWindow()
        return state.openError != null || stuckOpening || state.error != null || state.newerError != null
    }

    /**
     * Shows the history as the repository holds it now, with a new anchor to [target]: in one state, whichever path
     * the history then takes to the view model ([ShownWindow]). [ChatEffect.MessageUnavailable] if [target] is a
     * message the history does not hold and [unavailable].
     */
    private suspend fun showLoaded(
        target: AnchorTarget,
        unavailable: Boolean = false,
        snapshot: ChatHistory? = null,
    ) {
        // Stage 7.3: a caller that already holds the history it shows (the provisional
        // first frame) passes it as [snapshot], so showing it does not suspend: on the
        // main thread the shown==null guard and this update are then one step, and a
        // racing opening target cannot be overwritten by the provisional guess.
        val loaded = snapshot ?: repository.history(chatId).first()
        val anchor = ListAnchor(id = (savedState.get<Int>(KEY_ANCHOR) ?: 0) + 1, target = target)
        savedState[KEY_ANCHOR] = anchor.id
        mutableState.update { it.copy(shown = ShownWindow(anchor, loaded), openError = null) }
        if (unavailable && target is AnchorTarget.Message && loaded.messages.findById(target.messageId) == null) {
            onEffect(ChatEffect.MessageUnavailable)
        }
    }

    /**
     * Runs [block] as the jump, replacing one still running, whose indicator goes. Started lazily, so [jump] names it
     * before it runs: a replaced jump, ending as it is cancelled, then leaves the indicators to this one.
     */
    private fun startJump(block: suspend (Job) -> Unit) {
        jump?.cancel()
        mutableState.update { it.copy(isFindingMessage = false, isFindingNewest = false) }
        val started = scope.launch(start = CoroutineStart.LAZY) { block(coroutineContext.job) }
        jump = started
        started.start()
    }

    /**
     * Loads the page before the oldest loaded message; nothing while one loads. A page that succeeds while the screen
     * still shows the oldest message loads the next one, until the start; a failed page waits for [retry] or the oldest
     * message coming near again. Stage 7.6: [indicator] only for paging the user drives (drag, retry); the opening's
     * automatic page loads silently, with no spinner and no error row over the rendered messages.
     */
    private fun loadOlderPage(indicator: Boolean = true) {
        if (olderInFlight && olderJob?.isActive == true) return
        if (olderInFlight) {
            // Stage 9.0: flag set but its job gone — poisoned state, reset and load.
            OpenChatLog.log("poison-reset kind=$topicKind edge=older source=stale-flag")
        }
        olderInFlight = true
        if (indicator) {
            mutableState.update { it.copy(isLoading = true, error = null) }
            OpenChatLog.log("page-indicator kind=$topicKind edge=older source=user-paging")
        } else {
            mutableState.update { it.copy(error = null) }
            logSilentPage(older = true, deferred = false)
        }
        olderJob =
            scope.launch {
                try {
                    val edgeBefore = repository.history(chatId).first().messages.lastOrNull()?.id
                    // Stage 6.9: a failed page retries quietly with backoff while the edge stays near;
                    // the inline error (with its retry) is only for a failure that outlasts the retries.
                    // Stage 7.3: each attempt is bounded and a timeout is terminal (no quiet
                    // retry rejoining the same hung load), ending in the inline error.
                    var result = withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MILLIS) { repository.loadOlder(chatId) }
                    var attempt = 0
                    while (result is Outcome.Failure && attempt < BACKGROUND_RETRIES && isNearOldest) {
                        ErrorToastGuard.silent("history-older-page", result.error)
                        attempt++
                        delay(BACKGROUND_RETRY_BASE_MILLIS * attempt)
                        result = withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MILLIS) { repository.loadOlder(chatId) }
                    }
                    // The repository has applied the page by now; a fresh look tells whether it reached the start.
                    val history = repository.history(chatId).first()
                    // Stage 7.3 root cause of the two resident spinners: a newer page (or a
                    // jump) supersedes this older load, which then answers silent Success
                    // with no page applied (HistoryLoads, stage 7.2). The old code read
                    // that as a loaded page and, the edge still near (a short thread is
                    // near both ends at once), loaded older again — which the next newer
                    // page superseded again, ping-ponging both indicators forever over
                    // already-rendered messages. Only a page that moved the edge may
                    // chain into the next one; no progress stops here, flag cleared.
                    val progressed =
                        edgeBefore != null && (history.messages.lastOrNull()?.id ?: Long.MAX_VALUE) < edgeBefore
                    if (result is Outcome.Success && !progressed && !history.reachedStart) {
                        OpenChatLog.log("older-page kind=$topicKind no-progress (superseded or empty), indicator off")
                    }
                    val pageError =
                        when (result) {
                            null -> DomainError.Network
                            is Outcome.Failure -> result.error
                            is Outcome.Success -> null
                        }
                    if (result == null) ErrorToastGuard.silent("history-older-page", "Timeout")
                    olderInFlight = false
                    // Stage 7.6: a silent auto page that fails leaves no error row over the messages;
                    // dragging to the edge (or the retry of a shown error) asks again, with indicator.
                    val shownError = pageError.takeIf { indicator || userDragged }
                    mutableState.update { it.copy(isLoading = false, error = shownError) }
                    if (result is Outcome.Success && progressed && !history.reachedStart && isNearOldest) {
                        loadOlderPage(indicator = indicator || userDragged)
                    }
                } finally {
                    // Stage 9.0: a cancelled load must not leave its flag/indicator set for
                    // the rest of the process (the poisoned spinner). Only the current
                    // job clears them; a chained successor owns them by then.
                    if (olderJob === coroutineContext[Job]) {
                        olderInFlight = false
                        mutableState.update { it.copy(isLoading = false) }
                    }
                }
            }
    }

    /**
     * Loads the page after the newest loaded message, as [loadOlderPage] does before the oldest, until the end.
     *
     * Stage 9.0 (owner screenshot: messages rendered, 「无法加载更新的消息」+重试 hung at the
     * bottom): a newer-page failure over shown messages never becomes an inline error row
     * any more. It used to whenever the user had ever dragged ([userDragged] never resets),
     * so an automatic background fill failing on a slow proxy scared the reader with an
     * error under messages that were fine. Failures now retry silently with backoff
     * ([scheduleNewerRetry]) and fill in when the network returns; only a load the user
     * drove themselves (dragged to the newest end, tapped retry) that still fails after
     * every silent retry earns one small capsule ([ChatEffect.ShowError], user: source).
     */
    private fun loadNewerPage(
        indicator: Boolean = true,
        userDriven: Boolean = false,
        silentAttempt: Int = 0,
    ) {
        if (newerInFlight && newerJob?.isActive == true) return
        if (newerInFlight) {
            OpenChatLog.log("poison-reset kind=$topicKind edge=newer source=stale-flag")
        }
        // A fresh ask supersedes a pending silent retry; it restarts the backoff itself.
        if (silentAttempt == 0) {
            newerRetry?.cancel()
            newerRetry = null
        }
        newerInFlight = true
        if (indicator) {
            mutableState.update { it.copy(isLoadingNewer = true, newerError = null) }
            OpenChatLog.log("page-indicator kind=$topicKind edge=newer source=user-paging")
        } else {
            mutableState.update { it.copy(newerError = null) }
            logSilentPage(older = false, deferred = false)
        }
        newerJob =
            scope.launch {
                try {
                    val edgeBefore = repository.history(chatId).first().messages.firstOrNull()?.id
                    // Stage 7.3: bounded attempts, terminal timeout, and only an
                    // edge-moving page chains onward — see loadOlderPage for the
                    // superseded-success ping-pong this stops.
                    var result = withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MILLIS) { repository.loadNewer(chatId) }
                    var attempt = 0
                    while (result is Outcome.Failure && attempt < BACKGROUND_RETRIES && isNearNewest) {
                        ErrorToastGuard.silent("history-newer-page", result.error)
                        attempt++
                        delay(BACKGROUND_RETRY_BASE_MILLIS * attempt)
                        result = withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MILLIS) { repository.loadNewer(chatId) }
                    }
                    val history = repository.history(chatId).first()
                    val progressed =
                        edgeBefore != null && (history.messages.firstOrNull()?.id ?: Long.MIN_VALUE) > edgeBefore
                    if (result is Outcome.Success && !progressed && !history.reachedEnd) {
                        OpenChatLog.log("newer-page kind=$topicKind no-progress (superseded or empty), indicator off")
                    }
                    val pageError =
                        when (result) {
                            null -> DomainError.Network
                            is Outcome.Failure -> result.error
                            is Outcome.Success -> null
                        }
                    if (result == null) ErrorToastGuard.silent("history-newer-page", "Timeout")
                    newerInFlight = false
                    // Stage 9.0: no inline newer error over shown messages, ever (see above).
                    mutableState.update { it.copy(isLoadingNewer = false, newerError = null) }
                    when {
                        pageError == null -> {
                            if (newerFailures > 0) {
                                OpenChatLog.log(
                                    "newer-fail kind=$topicKind recovered failures=$newerFailures " +
                                        "reachedEnd=${history.reachedEnd}",
                                )
                                newerFailures = 0
                            }
                            if (progressed && !history.reachedEnd && isNearNewest) {
                                loadNewerPage(indicator = indicator || userDragged, userDriven = userDriven)
                            }
                        }

                        history.reachedEnd -> newerFailures = 0

                        else -> scheduleNewerRetry(pageError, userDriven, silentAttempt)
                    }
                } finally {
                    // Stage 9.0: as loadOlderPage — cancellation never poisons the flags.
                    if (newerJob === coroutineContext[Job]) {
                        newerInFlight = false
                        mutableState.update { it.copy(isLoadingNewer = false) }
                    }
                }
            }
    }

    /**
     * Stage 9.0: one silent newer-page retry after a backoff, counted in the log as
     * newer-fail; after [NEWER_SILENT_RETRIES] the background fill gives up quietly (the
     * live watch and the next near-end report ask again), and only a user-driven load
     * surfaces one small capsule. Success anywhere resets the failure count.
     */
    private fun scheduleNewerRetry(
        error: DomainError,
        userDriven: Boolean,
        silentAttempt: Int,
    ) {
        newerFailures++
        ErrorToastGuard.silent("history-newer-page", error)
        if (silentAttempt >= NEWER_SILENT_RETRIES) {
            OpenChatLog.log(
                "newer-fail kind=$topicKind exhausted failures=$newerFailures userDriven=$userDriven",
            )
            if (userDriven) {
                onEffect(ChatEffect.ShowError(error, source = "user:newer-page"))
            }
            return
        }
        val backoff = NEWER_RETRY_BASE_MILLIS shl silentAttempt
        OpenChatLog.log(
            "newer-fail kind=$topicKind failures=$newerFailures attempt=${silentAttempt + 1} " +
                "userDriven=$userDriven nextDelayMs=$backoff",
        )
        newerRetry =
            scope.launch {
                delay(backoff)
                newerRetry = null
                val content = content() as? ChatContent.Content ?: return@launch
                if (!content.reachedEnd) {
                    loadNewerPage(indicator = false, userDriven = userDriven, silentAttempt = silentAttempt + 1)
                }
            }
    }

    companion object {
        /** The last message read when the chat was first shown ([NO_UNREAD_DIVIDER] if nothing was unread). */
        const val KEY_UNREAD_AFTER = "chat.unreadAfterId"

        /** The id of the latest [ListAnchor], which the list keeps too, so neither moves it again after restoring. */
        const val KEY_ANCHOR = "chat.anchor"

        /** The newest message the list showed, which the conversation opens around after process death. */
        const val KEY_SHOWN_MESSAGE = "chat.shownMessage"
    }
}

/**
 * The messages shown ([shown], null until the conversation opened at them, or [openError] if that failed), how far
 * older ([isLoading], [error]) and newer ([isLoadingNewer], [newerError]) pages have loaded, and whether the messages
 * around a tapped quote's message ([isFindingMessage]) or the newest ones ([isFindingNewest]) load.
 */
internal data class WindowState(
    val isLoading: Boolean = false,
    val error: DomainError? = null,
    val isFindingMessage: Boolean = false,
    val isLoadingNewer: Boolean = false,
    val newerError: DomainError? = null,
    val isFindingNewest: Boolean = false,
    val shown: ShownWindow? = null,
    val openError: DomainError? = null,
    /** Cached messages are shown while the opening refresh runs behind them (stage 5.3). */
    val isSyncing: Boolean = false,
) {
    /** [live], or what [shown] took from the repository while [live] comes from before that ([ShownWindow]). */
    fun historyFor(live: ChatHistory): ChatHistory = shown?.snapshot?.takeIf { live.windowId < it.windowId } ?: live
}

/**
 * The messages the conversation shows and where its list shows them, as a load (opening, a jump) left them:
 * [snapshot] is the repository's history right after it. The history reaches the view model on another path, a little
 * later; until it does ([ChatHistory.windowId] older than the snapshot's), the items come from [snapshot], so the new
 * messages and the [anchor] show in the same state.
 */
internal class ShownWindow(
    val anchor: ListAnchor,
    val snapshot: ChatHistory,
)

/** The last message read when the chat is first shown, if anything is unread; else [NO_UNREAD_DIVIDER]. */
private fun Chat.unreadAfterId(): Long = if (unreadCount > 0) lastReadInboxMessageId else NO_UNREAD_DIVIDER

/**
 * Where the conversation opens: around the newest message the list showed before process death ([restored]), the
 * message search found ([initialMessageId]), the unread divider, the newest message the list showed when the user left
 * the conversation ([left]), or the newest message.
 */
private fun openTarget(
    restored: Long?,
    initialMessageId: Long?,
    unreadAfter: Long,
    left: Long?,
): AnchorTarget =
    when {
        restored != null -> AnchorTarget.Message(restored, highlight = false, atBottom = true)
        initialMessageId != null -> AnchorTarget.Message(initialMessageId)
        unreadAfter != NO_UNREAD_DIVIDER && unreadAfter > 0 -> AnchorTarget.Unread
        left != null -> AnchorTarget.Message(left, highlight = false, atBottom = true)
        else -> AnchorTarget.Newest
    }

/**
 * Whether this history already holds what [target] opens at, so it can show before any load (stage 5.3):
 * the target message itself, the unread divider's message (or the newest run, when the divider's message
 * was deleted meanwhile), or the newest message.
 */
private fun ChatHistory.showsTarget(
    target: AnchorTarget,
    unreadAfter: Long,
): Boolean =
    messages.isNotEmpty() &&
        when (target) {
            is AnchorTarget.Message -> messages.findById(target.messageId) != null
            AnchorTarget.Unread -> messages.findById(unreadAfter) != null || reachedEnd
            AnchorTarget.Newest -> reachedEnd
        }

/** Loads the messages [target] shows: around its message, around the last message read, or the newest page. */
private suspend fun MessageRepository.loadFor(
    chatId: Long,
    target: AnchorTarget,
    unreadAfter: Long,
): Outcome<Unit> =
    when (target) {
        is AnchorTarget.Message -> loadAround(chatId, target.messageId)
        AnchorTarget.Unread -> loadAround(chatId, unreadAfter)
        AnchorTarget.Newest -> loadNewest(chatId)
    }

/**
 * Stage 6.7: bound on every opening wait (the chat, a pending jump, the cold load). Past it the opening
 * ends on cached history or the error state, never on an endless spinner.
 */
private const val OPEN_TIMEOUT_MILLIS = 10_000L

/**
 * Stage 9.0: total budget for the opening waits that can hold the central spinner (local
 * read + chat lookup + pending jump + cold load), instead of 10s each in sequence.
 */
private const val OPEN_TOTAL_TIMEOUT_MILLIS = 12_000L

/** Stage 9.0: silent reloads of a shown-but-empty window before its error state. */
private const val EMPTY_HEAL_RETRIES = 2

/** Stage 9.0: silent newer-page retries (backoff doubling from [NEWER_RETRY_BASE_MILLIS]). */
private const val NEWER_SILENT_RETRIES = 5

/** Stage 9.0: first silent newer-page retry delay; each next doubles (2s…32s). */
private const val NEWER_RETRY_BASE_MILLIS = 2_000L

/**
 * Stage 7.8: bound on a jump's local read around its target before the jump falls back to
 * waiting for the exact page with its indicator. The read itself is a local database page
 * (milliseconds once TDLib is ready); past this it is queueing inside a TDLib that is not,
 * and silence would read as a dead tap.
 */
private const val LOCAL_JUMP_TIMEOUT_MILLIS = 2_000L

/**
 * Stage 7.3: bound on one older/newer page (and one live catch-up page). Past it the
 * page indicator ends in the inline error with its retry, instead of a resident
 * spinner over messages that are already rendered; the load itself may still land
 * in the window behind, which the reached-start/end gating then reflects.
 */
private const val PAGE_LOAD_TIMEOUT_MILLIS = 12_000L

/**
 * Stage 7.3: how long the opening watches for history reaching the window by any path (the local
 * read, a sync update) and renders it provisionally. Past the opening and cold-load timeouts, so a
 * late local page still replaces the spinner/error instead of waiting for a retry.
 */
private const val PROVISIONAL_WATCH_MILLIS = 60_000L

/** Stage 6.7: about one screenful, for the opening's early read report ([ChatWindow.reportFirstShown]). */
private const val FIRST_SCREENFUL = 20

/** Stage 6.9: quiet retries of a background fill/page before it is left to the inline retry. */
private const val BACKGROUND_RETRIES = 3

/** Stage 6.9: first background-retry delay; each next attempt waits a multiple of it. */
private const val BACKGROUND_RETRY_BASE_MILLIS = 1_000L

/** Stage 7.2: newer pages one live catch-up may page silently (50 messages each). */
private const val LIVE_CATCH_UP_PAGES = 2

/** Stage 7.2: above this window size the catch-up leaves the live end to the jump button. */
private const val LIVE_CATCH_UP_MAX_WINDOW = 200
