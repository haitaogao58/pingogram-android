package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.VideoFeedMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Which chrome the media viewer wears (Stage 7.0): the Douyin-style one (a right-hand rail of avatar, heart,
 * comments, favorite star and forward over the media, the author and caption at the lower left, a thin progress
 * bar) or the original Telegram-style one (top and bottom bars with a toolbar). Kept on this device, shared by the
 * viewer's own switch and Settings → Appearance, and on (Douyin-style) by default.
 */
interface MediaStyleRepository {
    /** Whether the Douyin-style chrome is on, then every change. Never fails: unreadable settings read as on. */
    val douyinStyle: Flow<Boolean>

    /** Saves it; fails with `DomainError.Unknown` if it cannot be written (a full disk). */
    suspend fun setDouyinStyle(enabled: Boolean): Outcome<Unit>

    /**
     * How the video feed traverses videos (Stage 8.4: forward, reverse or random), then every change. Forward
     * by default. The default implementation keeps test fakes working; the DataStore one overrides it.
     */
    val videoFeedMode: Flow<VideoFeedMode> get() = flowOf(VideoFeedMode.Forward)

    /** Saves [videoFeedMode]; fails with `DomainError.Unknown` if it cannot be written (a full disk). */
    suspend fun setVideoFeedMode(mode: VideoFeedMode): Outcome<Unit> = Outcome.Success(Unit)
}
