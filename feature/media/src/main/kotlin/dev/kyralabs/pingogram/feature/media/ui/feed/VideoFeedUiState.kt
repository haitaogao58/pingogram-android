package dev.kyralabs.pingogram.feature.media.ui.feed

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.VideoFeedMode
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerUiState

/**
 * Identity of one feed item (Stage 7.8): message ids collide across chats, so a feed item is its
 * ([chatId], [messageId]) pair everywhere — pager keys, caches, overrides, the seen set.
 */
@Immutable
internal data class FeedKey(
    val chatId: Long,
    val messageId: Long,
)

/**
 * Everything the video feed （刷视频， Stage 7.8) shows, from [VideoFeedViewModel]. The ready phase carries the
 * viewer's own [MediaViewerUiState.Content] shape (count null: a feed has no "3 of 120"), so the Douyin chrome,
 * the comment drawer and the pages are the viewer's, unchanged.
 *
 * @property mode forward, reverse or random traversal (Stage 8.4), the saved preference.
 * @property session which run of the feed this is; it changes on every (re)start — mode switch, retry — so the
 *   pager starts again at the first item instead of keeping a page of the run before.
 */
@Immutable
data class VideoFeedUiState(
    val mode: VideoFeedMode = VideoFeedMode.Forward,
    val session: Int = 0,
    val phase: Phase = Phase.Loading,
) {
    /** Where the feed's loading stands. */
    @Immutable
    sealed interface Phase {
        /** The first batch is on its way: a small glass capsule, never a full-screen spinner. */
        data object Loading : Phase

        /** No video was found in any joined chat. */
        data object Empty : Phase

        /** The first batch failed; the screen offers an inline retry (no toast, stage 7.5). */
        data class Failed(
            val error: DomainError,
        ) : Phase

        /**
         * Videos to swipe through. [loadingMore] while the next batch loads near the end (a small capsule);
         * [exhausted] once there is nothing more this run — in random mode, once a fresh round from the top
         * found only videos this run already showed.
         */
        data class Ready(
            val content: MediaViewerUiState.Content,
            val loadingMore: Boolean = false,
            val exhausted: Boolean = false,
        ) : Phase
    }
}
