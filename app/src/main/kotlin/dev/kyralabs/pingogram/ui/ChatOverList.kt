package dev.kyralabs.pingogram.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.component.CoveringPanes
import dev.kyralabs.pingogram.core.ui.component.CoveringPanesState
import dev.kyralabs.pingogram.core.ui.component.HideNavigationBar
import dev.kyralabs.pingogram.core.ui.component.NavigationBarGestureReveal
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace
import dev.kyralabs.pingogram.core.ui.trace.tracedDisposal
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The conversation a tap in the chat list opens with one pane (`docs/adr/0049-chat-list-under-the-conversation.md`):
 * drawn over the list ([CoveringPanes]) instead of pushed, so the list stays composed under it and Back composes
 * nothing in it. [chatId] is the chat open, saved with the Chats destination; [shownChatId] the one the cover shows,
 * which it keeps while it leaves.
 */
@Stable
internal class ChatOverList(
    private val saved: MutableState<Long?>,
    private val scope: CoroutineScope,
    private val springs: State<Springs>,
    private val onUncovered: State<(chatId: Long) -> Unit>,
    listWaits: Boolean,
    private val chatComing: () -> Boolean,
) {
    /** The covering layers, covering from the start when a chat was open (restored). */
    val panes = CoveringPanesState(covering = saved.value != null)

    /**
     * Whether the list is not composed yet: at a cold start that shows a chat over it (restored, or one another app
     * asked for), until the conversation's first frame, so that frame composes the conversation alone.
     */
    var listWaits by mutableStateOf(listWaits)
        private set

    /** The chat open over the list; null while the list shows, and from the moment Back closes it. */
    val chatId: Long? get() = saved.value

    /** The chat the cover shows: [chatId], or the one it leaves with. */
    var shownChatId by mutableStateOf(saved.value)
        private set

    /** Opens chat [chatId] over the list, in place of the one open; at once while the list waits, as none shows. */
    fun open(chatId: Long) {
        // Stage 3.8: avatar-shape diffusion reverted (owner: 割裂); the
        // centre band unfolds linearly and Back folds it back the same way.
        saved.value = chatId
        shownChatId = chatId
        val spec = if (listWaits) springs.value.instant else springs.value.enter
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Stage 3.5 first-tap linearity: composing the chat the first
            // time (class loading, first backdrop record) takes a few
            // frames. If the unfold clock starts before that composition,
            // progress leaps past those frames and the band jumps — the
            // 卡几帧 the owner saw on the first tap, every cold start.
            // Let the chat compose once (band still closed, list still
            // showing), then unfold at one linear speed. Stage 4.3:
            // one frame, not two — the second dead frame read as a
            // stall after the tap (owner: 点击卡一瞬然后才进入, Back
            // smooth because it never waits). Composition lands in
            // the waited frame; the slide starts on the next.
            if (!listWaits && !panes.isCovering) {
                panes.beginCover()
                withFrameNanos { }
            }
            panes.cover(spec)
        }
    }

    /** Ends [listWaits] once the conversation over the list has drawn its first frame, or at once if no chat comes. */
    suspend fun composeListAfterChat() {
        if (!listWaits) return
        snapshotFlow { shownChatId != null || !chatComing() }.first { it }
        if (shownChatId != null) {
            // The first frame that has the conversation, then the next one composes the list.
            withFrameNanos { }
            withFrameNanos { }
        }
        listWaits = false
    }

    /**
     * Closes the chat open, back to the list: by the button, or as a back [gesture] is committed, the cover then
     * leaving from where it was released. Its `closeChat` trace ends after the first frame that places the list again,
     * and then the list takes the focus ([onUncovered]) unless another chat covers it by then.
     */
    fun close(gesture: Boolean = false) {
        val chatId = saved.value ?: return
        returning?.cancel()
        CloseChatTrace.begin()
        saved.value = null
        listWaits = false
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            panes.uncover(if (gesture) springs.value.gestureExit else springs.value.exit)
        }
        scope.launch {
            withFrameNanos { }
            withFrameNanos { }
            CloseChatTrace.end()
            if (saved.value == null) onUncovered.value(chatId)
        }
    }

    /** The window lost its second pane: chat [chatId], which the detail pane showed, covers the list at once. */
    fun takeOver(chatId: Long) {
        saved.value = chatId
        shownChatId = chatId
        scope.launch(start = CoroutineStart.UNDISPATCHED) { panes.cover(springs.value.instant) }
    }

    /** The window took two panes: the chat leaves the cover at once, for the detail pane to show it. */
    fun handOver(): Long? {
        val chatId = saved.value ?: return null
        saved.value = null
        shownChatId = null
        scope.launch(start = CoroutineStart.UNDISPATCHED) { panes.uncover(springs.value.instant) }
        return chatId
    }

    /** A cancelled back gesture's way back to full size, which a new gesture or Back takes over from where it is. */
    private var returning: Job? = null

    /** A back gesture began: the list below is placed and started again, from where a cancelled one's return was. */
    fun startBack() {
        returning?.cancel()
        panes.startBack()
    }

    /**
     * The back gesture was cancelled: the chat returns to full size on the default spatial spring, as every surface's
     * cancelled back does (`docs/DESIGN_SYSTEM.md` §5), rather than in one frame.
     */
    fun cancelBack() {
        returning = scope.launch { panes.cancelBack(springs.value.enter) }
    }

    /** The motion scheme's springs it moves on: shared axis X's, and the gesture's fade as it leaves. */
    class Springs(
        val enter: AnimationSpec<Float>,
        // Stage 3.3: Back by the button folds away on the fast spring, and
        // the cover stops taking touches from its first frame (CoverLayer),
        // so the list is scrollable immediately, not after the spring settles.
        val exit: AnimationSpec<Float>,
        val gestureExit: AnimationSpec<Float>,
        val instant: AnimationSpec<Float>,
    )
}

/**
 * The Chats tab's [ChatOverList], its chat saved with the destination; [onUncovered] gets the chat that Back closed
 * once the list shows again. With one pane ([twoPanes] false), the list waits for the conversation when one is open
 * from the start (restored) or on its way ([chatComing]: asked for by another app, or [chatAsked] of the tab).
 */
@Composable
internal fun rememberChatOverList(
    twoPanes: Boolean,
    chatAsked: Boolean,
    chatComing: () -> Boolean = { false },
    onUncovered: (chatId: Long) -> Unit = {},
): ChatOverList {
    val saved = rememberSaveable { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val motionScheme = MaterialTheme.motionScheme
    val specs =
        remember(motionScheme) {
            ChatOverList.Springs(
                enter = dev.kyralabs.pingogram.core.ui.theme.pagePushProgressSpec,
                exit = dev.kyralabs.pingogram.core.ui.theme.pagePopProgressSpec,
                gestureExit = dev.kyralabs.pingogram.core.ui.theme.pagePopProgressSpec,
                instant = snap(),
            )
        }
    val currentSprings = rememberUpdatedState(specs)
    val currentOnUncovered = rememberUpdatedState(onUncovered)
    // The app reports another app's chat handled once it asked the tab for it, so the tab's request counts too.
    val asked = rememberUpdatedState(chatAsked)
    val currentChatComing = rememberUpdatedState(chatComing)
    return remember(saved, scope) {
        val listWaits = !twoPanes && (saved.value != null || chatAsked || chatComing())
        ChatOverList(saved, scope, currentSprings, currentOnUncovered, listWaits) {
            asked.value || currentChatComing.value()
        }
    }
}

/**
 * The layout [content] with [overList]'s conversation ([chat]) over it while one is open, the floating navigation bar
 * hidden, and Back closing it: the button at once, a back gesture following the finger (`docs/DESIGN_SYSTEM.md` §5),
 * the list placed and started from the gesture's first frame and covered again if it is cancelled.
 */
@Composable
internal fun ChatOverListLayout(
    overList: ChatOverList,
    chat: @Composable (chatId: Long) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    // Read here, not in the layout around, so closing composes only this.
    val open = overList.chatId != null
    // The bottom bar hides as the cover comes in and returns on the
    // cover's own way-out progress (stage 4.1b): finger seek, committed
    // gesture and Back all reveal it with the same fraction the cover
    // has left, so it never waits for the slide to finish and then
    // starts a second motion. It starts below the screen edge, so
    // Back's first frame still shows no flash of it.
    HideNavigationBar(hidden = open)
    val barReveal = remember(overList) { { overList.panes.barReveal() } }
    NavigationBarGestureReveal(barReveal)
    PredictiveBackHandler(enabled = open) { events ->
        var gesture = false
        var button = false
        try {
            events.collect { event ->
                // A button Back arrives as one event at full progress;
                // seeking the clip to it folded the cover instantly and
                // the exit animation then replayed from full — a flash.
                // Only a real gesture (progress seen growing) seeks.
                if (!gesture && event.progress >= 0.99f) {
                    button = true
                } else {
                    if (!gesture) overList.startBack()
                    gesture = true
                    overList.panes.seekBack(event.progress)
                }
            }
            overList.close(gesture && !button)
        } catch (cancelled: CancellationException) {
            // This coroutine can no longer animate: the way back runs in the overlay's scope.
            overList.cancelBack()
            throw cancelled
        }
    }
    LaunchedEffect(overList) { overList.composeListAfterChat() }
    CoveringPanes(
        state = overList.panes,
        // Read here, so the list's arrival composes only this.
        below = { if (!overList.listWaits) Box(modifier, content = content) },
        // Its disposal comes after the way back's last frame (CoveringPanes), traced to show which frame it lands in.
        cover = { tracedDisposal(CloseChatTrace.TEARDOWN) { overList.shownChatId?.let { chat(it) } } },
    )
}
