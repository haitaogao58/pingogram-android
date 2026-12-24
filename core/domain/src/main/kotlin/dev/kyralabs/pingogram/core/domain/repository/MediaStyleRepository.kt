package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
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
     * Whether the video feed (Stage 7.8) shuffles instead of going newest first, then every change. Sequential
     * (false) by default. The default implementation keeps test fakes working; the DataStore one overrides it.
     */
    val videoFeedRandom: Flow<Boolean> get() = flowOf(false)

    /** Saves [videoFeedRandom]; fails with `DomainError.Unknown` if it cannot be written (a full disk). */
    suspend fun setVideoFeedRandom(random: Boolean): Outcome<Unit> = Outcome.Success(Unit)
}
