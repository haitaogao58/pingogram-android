// Stage 3: miuix-ui brings a newer Compose where these APIs are deprecated;
// migration is upstream work, suppress so -Werror does not block the fork.
@file:Suppress("DEPRECATION")

package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListPrefetchScope
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState.PrefetchHandle
import androidx.compose.foundation.lazy.layout.NestedPrefetchScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.abs
import kotlin.math.ceil

/**
 * The state of a long list that the user flings through, the chat list and the conversation (`docs/PERFORMANCE.md`
 * §4): a [LazyListState] that prefetches about half a screen ahead of the scroll ([AheadPrefetchStrategy]). Items
 * compose ahead in the frames' idle time, rather than one at a time as they come into view; none is composed during a
 * frame's measure pass, and those the list scrolled past are disposed, their slots reused. Saved like
 * [rememberLazyListState].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberScrollingListState(
    initialFirstVisibleItemIndex: Int = 0,
    initialFirstVisibleItemScrollOffset: Int = 0,
): LazyListState =
    rememberLazyListState(
        initialFirstVisibleItemIndex = initialFirstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = initialFirstVisibleItemScrollOffset,
        prefetchStrategy = remember { AheadPrefetchStrategy() },
    )

/**
 * A [rememberScrollingListState] made outside composition, at [firstVisibleItemIndex] scrolled
 * [firstVisibleItemScrollOffset] past it: for a list whose holder keeps its state, such as each chat folder's (not
 * saved by itself).
 */
@OptIn(ExperimentalFoundationApi::class)
fun scrollingListState(
    firstVisibleItemIndex: Int = 0,
    firstVisibleItemScrollOffset: Int = 0,
): LazyListState = LazyListState(firstVisibleItemIndex, firstVisibleItemScrollOffset, AheadPrefetchStrategy())

/**
 * Prefetches the items within [aheadFraction] of a viewport beyond the last visible item while the list scrolls
 * forward, or before the first while it scrolls back, at most [maxAhead] of them, nearest first. Each is scheduled with
 * [LazyListPrefetchScope.schedulePrefetch], so it composes and measures in the frames' idle time; the nearest is marked
 * urgent once the next scroll would bring it into view. Unlike a cache window it keeps nothing behind the viewport and
 * never composes an item in the measure pass, so a change to the list's items costs at most the items that come into
 * view. How many items fill the window is estimated from the visible items' average size. [prefetch] schedules one
 * item; tests replace it, since Compose's [PrefetchHandle] is sealed.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class AheadPrefetchStrategy(
    private val aheadFraction: Float = AHEAD_FRACTION,
    private val maxAhead: Int = MAX_AHEAD,
    private val prefetch: LazyListPrefetchScope.(index: Int) -> Prefetch = { HandlePrefetch(schedulePrefetch(it)) },
) : LazyListPrefetchStrategy {
    private val scheduled = LinkedHashMap<Int, Prefetch>()
    private var forward = true

    override fun LazyListPrefetchScope.onScroll(
        delta: Float,
        layoutInfo: LazyListLayoutInfo,
    ) {
        val visible = layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) return
        // A negative delta moves the content up: the list scrolls towards its end.
        val scrollingForward = delta < 0
        if (scrollingForward != forward) cancelAll()
        forward = scrollingForward
        val window = window(layoutInfo)
        cancelOutside(window)
        window.forEach { index -> if (index !in scheduled) scheduled[index] = prefetch(index) }
        val nearest = window.firstOrNull() ?: return
        val distance =
            if (forward) {
                val last = visible.last()
                last.offset + last.size + layoutInfo.mainAxisItemSpacing - layoutInfo.viewportEndOffset
            } else {
                layoutInfo.viewportStartOffset - visible.first().offset
            }
        if (distance < abs(delta)) scheduled[nearest]?.markAsUrgent()
    }

    override fun LazyListPrefetchScope.onVisibleItemsUpdated(layoutInfo: LazyListLayoutInfo) {
        if (layoutInfo.visibleItemsInfo.isEmpty()) {
            cancelAll()
        } else {
            // The items or their order changed: what the window held may be other items now.
            cancelOutside(window(layoutInfo))
        }
    }

    override fun NestedPrefetchScope.onNestedPrefetch(firstVisibleItemIndex: Int) {
        repeat(NESTED_PREFETCH) { schedulePrecomposition(firstVisibleItemIndex + it) }
    }

    /** The indices to prefetch, nearest first, in the direction of the last scroll. */
    private fun window(layoutInfo: LazyListLayoutInfo): IntProgression {
        val visible = layoutInfo.visibleItemsInfo
        val averageSize = visible.sumOf { it.size + layoutInfo.mainAxisItemSpacing }.toFloat() / visible.size
        val viewport = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        val count =
            if (averageSize <= 0f) 1 else ceil(viewport * aheadFraction / averageSize).toInt().coerceIn(1, maxAhead)
        return if (forward) {
            val first = visible.last().index + 1
            first..minOf(first + count - 1, layoutInfo.totalItemsCount - 1)
        } else {
            val first = visible.first().index - 1
            first downTo maxOf(first - count + 1, 0)
        }
    }

    /** Cancels what is scheduled outside [window]; an item already in view stays, its cancel a no-op. */
    private fun cancelOutside(window: IntProgression) {
        val iterator = scheduled.entries.iterator()
        while (iterator.hasNext()) {
            val (index, handle) = iterator.next()
            if (index !in window) {
                handle.cancel()
                iterator.remove()
            }
        }
    }

    private fun cancelAll() {
        scheduled.values.forEach(Prefetch::cancel)
        scheduled.clear()
    }

    /** An item scheduled by [prefetch]. */
    interface Prefetch {
        fun cancel()

        fun markAsUrgent()
    }

    private class HandlePrefetch(
        private val handle: PrefetchHandle,
    ) : Prefetch {
        override fun cancel() = handle.cancel()

        override fun markAsUrgent() = handle.markAsUrgent()
    }

    private companion object {
        /** Half a viewport ahead, as the cache window had. */
        const val AHEAD_FRACTION = 0.5f

        /** At most this many items ahead, whatever their size: a bound on the idle-time work after each frame. */
        const val MAX_AHEAD = 8

        /** As Compose's default strategy: the first items of a nested list inside a prefetched item. */
        const val NESTED_PREFETCH = 2
    }
}
