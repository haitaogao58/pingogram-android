package dev.kyralabs.pingogram.feature.chat.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.navigation.ChatRoute as ChatDestination
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.core.ui.theme.PAGE_DIM_ALPHA
import dev.kyralabs.pingogram.core.ui.theme.PAGE_PARALLAX_FRACTION
import dev.kyralabs.pingogram.core.ui.theme.PAGE_POP_MS
import dev.kyralabs.pingogram.core.ui.theme.PAGE_PUSH_MS
import dev.kyralabs.pingogram.core.ui.theme.pagePopProgressSpec
import dev.kyralabs.pingogram.core.ui.theme.pagePushProgressSpec
import dev.kyralabs.pingogram.core.ui.trace.tracedDisposal
import dev.kyralabs.pingogram.core.ui.transition.LocalCoverSettled
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.core.ui.transition.rememberSeekableSteps
import dev.kyralabs.pingogram.feature.chat.ui.ChatRoute
import dev.kyralabs.pingogram.feature.chat.ui.rememberConversationViewModelStoreOwner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Adds the conversation of a chat, [ChatDestination], to the graph, opened at its message if the route names one, of
 * its forum topic or message thread if it names one (a forum without opens its topic list); [onBack] leaves it, and
 * [onOpenMedia] opens a tapped photo, video or GIF of the chat in the media viewer, which it grows into (the
 * destination provides its animated visibility scope for that container transform). [onOpenChat] opens the chat
 * messages were forwarded to, from the snackbar after forwarding, and a group or channel a mention names;
 * [onOpenProfile] a user's profile, from the title of a private chat, a sender's avatar or name, or a mention;
 * [onOpenChatInfo] the info page of a group or channel, from its title; [onOpenThread] pushes a forum topic or a
 * message thread opened from it, a [ChatDestination] too; [onOpenScheduledMessages] the list of the chat's scheduled
 * messages, from their bar (`scheduledMessagesScreen`); [onOpenWallpaper] a private or secret chat's own wallpaper
 * page, from More options. [onOpenNextChat] opens the next unread channel, which a read
 * channel offers, in the conversation's place ([onOpenChat] without it), and [onOpenNextTopic] the next unread forum
 * topic, which a read topic offers, in its place ([onOpenThread] without it). [onOpenMessage] opens a chat at a
 * message: the original of a post forwarded from a channel ([onOpenChat] without it). [onOpenMiniApp] opens a bot's
 * Mini App from its buttons.
 */
fun NavGraphBuilder.chatScreen(
    onBack: () -> Unit,
    onOpenMedia: (chatId: Long, messageId: Long) -> Unit,
    onOpenChat: (chatId: Long) -> Unit = {},
    onOpenThread: (ChatDestination) -> Unit = {},
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
    onOpenScheduledMessages: ((chatId: Long) -> Unit)? = null,
    onOpenWallpaper: ((chatId: Long) -> Unit)? = null,
    onOpenNextChat: ((chatId: Long) -> Unit)? = null,
    onOpenNextTopic: ((ChatDestination) -> Unit)? = null,
    onOpenMessage: ((chatId: Long, messageId: Long) -> Unit)? = null,
    onOpenMiniApp: ((MiniAppRoute) -> Unit)? = null,
) {
    composable<ChatDestination> { entry ->
        val route = entry.toRoute<ChatDestination>()
        ProvideNavAnimatedVisibilityScope(this) {
            ChatRoute(
                chatId = route.chatId,
                messageId = route.messageId,
                topic = route.topic,
                onBack = onBack,
                onOpenMedia = onOpenMedia,
                onOpenChat = onOpenChat,
                focusComposer = route.focusComposer,
                onOpenThread = { chatId, topic -> onOpenThread(destinationOf(chatId, topic)) },
                onOpenProfile = onOpenProfile,
                onOpenChatInfo = onOpenChatInfo,
                onOpenScheduledMessages = onOpenScheduledMessages,
                onOpenWallpaper = onOpenWallpaper,
                onOpenNextChat = onOpenNextChat,
                onOpenNextTopic =
                    onOpenNextTopic?.let { open ->
                        { chatId, topicId -> open(ChatDestination(chatId, topicId = topicId)) }
                    },
                onOpenMessage = onOpenMessage,
                onOpenMiniApp = onOpenMiniApp,
            )
        }
    }
}

/**
 * The conversation of chat [chatId] in the detail pane of the Chats tab's list-detail layout (`docs/ARCHITECTURE.md`,
 * Navigation): the same screen as [ChatDestination], with the top bar's back button only where [onBack] is given,
 * i.e. when the pane shows alone, opened at [messageId] if not null (a message found by search), or in forum topic
 * [topicId] if not null (a topic the chat list's row names), whose back button then closes the pane. [onOpenMedia]
 * opens a tapped photo, video or GIF in the media viewer, full screen above the whole layout; [onOpenChat] the chat
 * messages were forwarded to; [onOpenProfile] a user's profile and [onOpenChatInfo] a group's or channel's info page,
 * which the layout pushes above itself or shows beside the conversation; [onOpenScheduledMessages] the chat's scheduled
 * messages, and [onOpenWallpaper] a chat's own wallpaper page, which it pushes above itself; [onOpenMessage] a chat at
 * a message, the original of a post forwarded from a channel; [onLeft] closes the pane once the user left or deleted
 * the chat from its More options ([onBack] where not given).
 *
 * Each chat, and each message it is opened at, gets a fresh composition and view model: its own saved UI state (the
 * scroll position), and a [ViewModelStoreOwner][androidx.lifecycle.ViewModelStoreOwner] of its own
 * ([rememberConversationViewModelStoreOwner]), which keeps the view model across rotations and clears it once the pane
 * shows another chat or leaves, closing the chat first: after the frame that disposes of the conversation, never in
 * it. In the store of the Chats tab every chat ever shown would keep its view model, and its messages, until logout
 * (`docs/PERFORMANCE.md` §3). The cost: the view model's `SavedStateHandle` (where the unread divider was) survives
 * rotations but not process death, since the tab's saved state holds only the handles of its own store.
 *
 * A forum topic or message thread opened in the pane (`REQUIREMENTS.md` FR-C9: a topic of the forum's topic list, a
 * post's comments) shows in the pane, in place of what opened it, on Material's shared axis X ([PaneThreads]); back,
 * and its top bar's back button, return to it. They are saved with the pane, so they survive rotation and process
 * death.
 *
 * With [focusComposer] (the chat was opened from the list with a hardware keyboard, `docs/DESIGN_SYSTEM.md` §9), the
 * composer's text field takes the focus once it shows, so typing can start at once; a chat without a composer
 * leaves the focus where it was.
 *
 * With [savedMessages] (the chat list's row said the chat is the user's own Saved Messages), the conversation shows
 * from its first frame without finding out what the chat is ([ChatRoute]).
 */
@Suppress("LongParameterList") // The chat and where in it, what it opens elsewhere, and the composer's focus.
@Composable
fun ChatPane(
    chatId: Long,
    onBack: (() -> Unit)?,
    onOpenMedia: (chatId: Long, messageId: Long) -> Unit,
    modifier: Modifier = Modifier,
    onOpenChat: (chatId: Long) -> Unit = {},
    messageId: Long? = null,
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
    focusComposer: Boolean = false,
    onOpenScheduledMessages: ((chatId: Long) -> Unit)? = null,
    onOpenWallpaper: ((chatId: Long) -> Unit)? = null,
    onOpenMessage: ((chatId: Long, messageId: Long) -> Unit)? = null,
    topicId: Int? = null,
    onOpenMiniApp: ((MiniAppRoute) -> Unit)? = null,
    onLeft: (() -> Unit)? = onBack,
    savedMessages: Boolean = false,
) {
    key(chatId, messageId, topicId) {
        var threads by rememberSaveable(stateSaver = PaneThreads.Saver) { mutableStateOf(PaneThreads()) }
        // Stage 7.6 (owner recording: forum topic list -> topic, messages render at once but the pages ghost
        // over each other translucently for seconds, now and then): this transition was the one page change in
        // the app with none of the cover's guards. A chat opened from the list slides in as CoveringPanes'
        // cover — one opaque layer, the list parallaxing under a dimming scrim, heavy messages held by
        // LocalCoverSettled until the slide's tail — and a pushed destination is held by its navigation
        // transition the same way. A topic opened here had neither: the seekable transition ran on its default
        // spring clock past the push's duration, the new conversation's messages composed and crossfaded from
        // Loading in the middle of the slide (the outer cover was long settled, so its gate stood open),
        // dropping the slide's frames while both pages' glass sampled and redrew, and the page leaving stayed
        // touchable in the strip the slide had not covered yet, so a second tap — the same topic again, or the
        // next row — pushed another page into the same transition and three translucent pages stacked. The
        // guards below are the cover's, in this pane: one push in flight, the page clock itself, messages
        // held until settled, the page below dimmed and out of reach, every page on an opaque root.
        var pushInFlight by remember { mutableStateOf(false) }
        fun pushThread(entry: PaneThread) {
            if (pushInFlight || threads.entries.lastOrNull() == entry) return
            pushInFlight = true
            threads = threads.pushed(entry)
        }
        // A read topic's next unread topic takes its place among the threads opened here.
        fun replaceThread(entry: PaneThread) {
            if (pushInFlight || threads.entries.lastOrNull() == entry) return
            pushInFlight = true
            threads = threads.popped().pushed(entry)
        }
        // Back from a topic or thread follows the predictive back gesture, the one below sliding in with its progress
        // (docs/DESIGN_SYSTEM.md §5.1, Q-08).
        val steps =
            rememberSeekableSteps(
                current = threads,
                backTo = threads.popped().takeIf { threads.entries.isNotEmpty() },
                key = { it.entries },
                // The one page clock (PageMotion.kt): push 320, pop 280, the iOS curve driving the fraction.
                specFor = { from, to -> if (to.size >= from.size) pagePushProgressSpec else pagePopProgressSpec },
                onBack = { threads = threads.popped() },
            )
        // The push in flight ends when the transition has taken the reported threads and finished on them —
        // not when it merely looks settled, and not before it has started (its target is still the old page
        // until the effect that animates it runs). A pop meanwhile retargets the same wait. The timeout is the
        // terminal guard the enter gate already has: a transition interrupted out of existence must not leave
        // topic taps dead for the pane's life.
        LaunchedEffect(threads, steps) {
            if (!pushInFlight) return@LaunchedEffect
            withTimeoutOrNull(PUSH_IN_FLIGHT_TIMEOUT_MILLIS) {
                snapshotFlow { steps.seekable.targetState == threads.entries && steps.isFinished() }.first { it }
            }
            pushInFlight = false
        }
        // Heavy content in either page waits for this transition, not the outer cover's long-settled one
        // (MessagesAfterEnter reads LocalCoverSettled): messages fill in on the slide's tail, as they do over
        // the chat list, instead of composing and crossfading through it.
        val coverSettled = remember(steps) { { steps.isSettled() } }
        steps.transition.AnimatedContent(
            transitionSpec = {
                // Linear child specs of the page durations: the fraction already carries the iOS curve
                // (specFor above), so the easing applies once and a back gesture's seek moves the pages
                // one-to-one with the finger, as the cover's does. The offsets are PageMotion's own: the new
                // page full-width from the end edge, the page below parallaxing a quarter width away.
                val forward = targetState.size >= initialState.size
                if (forward) {
                    slideIntoContainer(
                        towards = SlideDirection.Start,
                        animationSpec = tween(durationMillis = PAGE_PUSH_MS, easing = LinearEasing),
                        initialOffset = { fullOffset -> fullOffset },
                    ) togetherWith
                        slideOutOfContainer(
                            towards = SlideDirection.Start,
                            animationSpec = tween(durationMillis = PAGE_PUSH_MS, easing = LinearEasing),
                            targetOffset = { fullOffset -> -(fullOffset * PAGE_PARALLAX_FRACTION).toInt() },
                        )
                } else {
                    slideIntoContainer(
                        towards = SlideDirection.End,
                        animationSpec = tween(durationMillis = PAGE_POP_MS, easing = LinearEasing),
                        initialOffset = { fullOffset -> -(fullOffset * PAGE_PARALLAX_FRACTION).toInt() },
                    ) togetherWith
                        slideOutOfContainer(
                            towards = SlideDirection.End,
                            animationSpec = tween(durationMillis = PAGE_POP_MS, easing = LinearEasing),
                            targetOffset = { fullOffset -> fullOffset },
                        )
                }
            },
            contentKey = { it.lastOrNull() },
        ) { shown ->
            val top = shown.lastOrNull()
            val isTarget = shown == threads.entries
            // The page below the travelling one: leaving under a push (or a next-topic replace), previewed
            // under a back gesture, or returning under a pop. It takes the cover's dimming scrim on the same
            // fraction; every other page is the travelling one and takes none.
            val isBelow =
                shown.size < threads.entries.size ||
                    (!isTarget && shown.size == threads.entries.size) ||
                    (isTarget && steps.seekable.currentState.size > threads.entries.size)
            CompositionLocalProvider(
                LocalCoverSettled provides coverSettled,
                LocalViewModelStoreOwner provides rememberConversationViewModelStoreOwner(),
            ) {
                // One opaque page layer, as the cover's root is: whatever a page leaves transparent (its
                // scaffold, its sheet's surround, a wallpaper still loading) shows this surface, never the
                // page travelling under it.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .then(
                            if (isTarget) {
                                Modifier
                            } else {
                                // The page leaving (or previewed below a gesture) is out of reach from the
                                // first frame: no touch, focus or screen reader finds it in the strip the
                                // slide has not covered yet, so no second tap pushes into this transition.
                                Modifier
                                    .clearAndSetSemantics {}
                                    .focusProperties { canFocus = false }
                                    .focusGroup()
                            },
                        ),
                ) {
                    tracedDisposal("chat.route.dispose") {
                        ChatRoute(
                            chatId = top?.chatId ?: chatId,
                            messageId = messageId.takeIf { top == null },
                            topic = top?.topic ?: topicId?.let(MessageTopic::Forum),
                            onBack = if (top == null) onBack else ({ threads = threads.popped() }),
                            onOpenMedia = onOpenMedia,
                            modifier = modifier,
                            onOpenChat = onOpenChat,
                            onOpenThread = { opened, topic -> pushThread(PaneThread(opened, topic)) },
                            onOpenNextTopic =
                                if (top != null) {
                                    { opened, topicId ->
                                        replaceThread(PaneThread(opened, MessageTopic.Forum(topicId)))
                                    }
                                } else {
                                    null
                                },
                            onOpenProfile = onOpenProfile,
                            onOpenChatInfo = onOpenChatInfo,
                            focusComposer = focusComposer && top == null,
                            onOpenScheduledMessages = onOpenScheduledMessages,
                            onOpenWallpaper = onOpenWallpaper,
                            onOpenMessage = onOpenMessage,
                            onOpenMiniApp = onOpenMiniApp,
                            onLeft = onLeft,
                            savedMessages = savedMessages && top == null,
                        )
                    }
                    if (isBelow || !isTarget) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // Read in the draw phase, off the one fraction: the dim deepens as a
                                    // push covers the page below, lifts as a pop or a back gesture
                                    // uncovers it, and is gone once the transition finishes.
                                    alpha =
                                        when {
                                            steps.isFinished() -> 0f
                                            isBelow && steps.isSeeking -> PAGE_DIM_ALPHA * (1f - steps.fraction)
                                            isBelow && !isTarget -> PAGE_DIM_ALPHA * steps.fraction
                                            isBelow -> PAGE_DIM_ALPHA * (1f - steps.fraction)
                                            else -> 0f
                                        }.coerceIn(0f, PAGE_DIM_ALPHA)
                                }.background(Color.Black)
                                .then(
                                    if (isTarget) {
                                        Modifier
                                    } else {
                                        // Takes every touch over the page that is not the target, in the
                                        // initial pass, so none reaches its rows or buttons underneath.
                                        Modifier.pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    awaitPointerEvent(PointerEventPass.Initial)
                                                        .changes
                                                        .forEach { it.consume() }
                                                }
                                            }
                                        }
                                    },
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** Longest a topic push may hold the pane against the next one, whatever the transition does (stage 7.6). */
private const val PUSH_IN_FLIGHT_TIMEOUT_MILLIS = 700L

/** The forum topic or message thread of a [ChatDestination]; null for the whole chat. */
private val ChatDestination.topic: MessageTopic?
    get() =
        topicId?.let(MessageTopic::Forum)
            ?: threadId?.let(MessageTopic::Thread)
            ?: directMessagesTopicId?.let(MessageTopic::DirectMessages)

/** The destination of [topic] of chat [chatId]. */
internal fun destinationOf(
    chatId: Long,
    topic: MessageTopic,
) = when (topic) {
    is MessageTopic.Forum -> ChatDestination(chatId, topicId = topic.topicId)

    is MessageTopic.Thread -> ChatDestination(chatId, threadId = topic.threadId)

    // Saved Messages shows its topics as tabs of its own conversation.
    is MessageTopic.SavedMessages -> ChatDestination(chatId)

    is MessageTopic.DirectMessages -> ChatDestination(chatId, directMessagesTopicId = topic.topicId)
}

/** A forum topic or message thread [topic] of chat [chatId], opened in the detail pane. */
private data class PaneThread(
    val chatId: Long,
    val topic: MessageTopic,
)

/** The forum topics and message threads opened in the detail pane, oldest first: the last one shows. */
private data class PaneThreads(
    val entries: List<PaneThread> = emptyList(),
) {
    fun pushed(entry: PaneThread) = PaneThreads(entries + entry)

    fun popped() = PaneThreads(entries.dropLast(1))

    companion object {
        /**
         * Saves them as a flat list of chat id, kind (0 topic, 1 thread, 2 Saved Messages topic, 3 direct messages
         * topic) and id.
         */
        val Saver: Saver<PaneThreads, LongArray> =
            Saver(
                save = { threads ->
                    threads.entries
                        .flatMap { (chatId, topic) ->
                            when (topic) {
                                is MessageTopic.Forum -> listOf(chatId, KIND_TOPIC, topic.topicId.toLong())
                                is MessageTopic.Thread -> listOf(chatId, KIND_THREAD, topic.threadId)
                                is MessageTopic.SavedMessages -> listOf(chatId, KIND_SAVED, topic.topicId)
                                is MessageTopic.DirectMessages -> listOf(chatId, KIND_DIRECT, topic.topicId)
                            }
                        }.toLongArray()
                },
                restore = { saved ->
                    PaneThreads(
                        saved.toList().chunked(SAVED_FIELDS).map { (chatId, kind, id) ->
                            val topic =
                                when (kind) {
                                    KIND_TOPIC -> MessageTopic.Forum(id.toInt())
                                    KIND_SAVED -> MessageTopic.SavedMessages(id)
                                    KIND_DIRECT -> MessageTopic.DirectMessages(id)
                                    else -> MessageTopic.Thread(id)
                                }
                            PaneThread(chatId, topic)
                        },
                    )
                },
            )

        private const val KIND_TOPIC = 0L
        private const val KIND_THREAD = 1L
        private const val KIND_SAVED = 2L
        private const val KIND_DIRECT = 3L
        private const val SAVED_FIELDS = 3
    }
}
