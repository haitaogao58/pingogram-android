package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.TimeSource

/**
 * Plays animated (TGS) stickers in the conversation and the sticker panel (`REQUIREMENTS.md` FR-C4, FR-C5;
 * `docs/PERFORMANCE.md` §4), and animated custom emoji in texts ([CustomEmojiRenderer]), one instance per process,
 * which `:app` provides through [LocalAnimatedStickers]:
 *
 * - **Files**: a sticker's file is downloaded from TDLib at visible priority when it first shows ([files]), then
 *   decoded by [decoder] on [renderDispatcher]; decoded animations stay in an LRU by file id, of at most
 *   [DECODED_BYTES] as each animation counts itself ([StickerAnimation.byteCount]): a few large ones or many small.
 * - **Frame cache**, by sticker and size: the first frame of each sticker at each size it shows at, at most
 *   [FIRST_FRAMES_BYTES] of bitmaps, so a sticker that scrolls back, and every sticker beyond the [slots], shows at
 *   once and still. A whole animation is not kept: a 72 dp panel sticker at 30 frames per second would take about
 *   17 MB for 3 seconds. Playing ones render their frames ahead of time on [renderDispatcher] instead, into two bitmaps
 *   of their own (`AnimatedSticker`).
 * - **At most [maxAnimating] play at once** ([slots]), stickers and custom emoji alike (each custom emoji that plays
 *   counts as one); the others show their first frame until one stops. They play at
 *   most [MAX_FRAMES_PER_SECOND] frames per second, only while on screen and while the window has the focus, and not at
 *   all with animations off (or [animate] false, as in previews and screenshots). While [still] is true (power saving,
 *   `PowerSaving.stillStickers`), none play: each shows its first frame, and plays on once it is false again. While
 *   [loop] is false (Settings → Stickers → "Loop animated stickers" off), each plays once where it shows, then rests on
 *   its first frame.
 *
 * - **Video stickers** (`docs/adr/0048-animated-content-plays-in-the-chat.md`) draw on the CPU at a cost that leaves
 *   little margin: at most [MAX_VIDEO_PLAYING] play at once ([videoSlots]), apart from the others, on threads of their
 *   own ([videoDispatcher]) so the others keep their pace; a renderer frees its decoders whenever its sticker stops.
 *   They hold still while [videoStill] is true: power saving's stickers or autoplay part.
 * - **Malformed files** keep their still: whatever their renderer throws is caught, and a file it throws on, or whose
 *   frames do not fit their size, is not drawn again until [clear] ([StickerFailures]); with [logProblems] (debug
 *   builds), why is logged once.
 *
 * File ids belong to one TDLib instance: [clear] after TDLib closes. Once the app's screens are out of sight, both
 * caches keep their most recently used quarter, the rest decoded or drawn again when it shows: [onUiHidden] registers
 * that trim as the player is made (`trimWhenUiHidden` in the app).
 */
@Stable
class AnimatedStickers(
    private val files: FileRepository,
    private val decoder: StickerAnimationDecoder,
    internal val renderDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(RENDER_THREADS),
    maxAnimating: Int = MAX_ANIMATING,
    internal val animate: Boolean = true,
    internal val still: StateFlow<Boolean> = MutableStateFlow(false),
    internal val loop: StateFlow<Boolean> = MutableStateFlow(true),
    internal val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    internal val videoStill: StateFlow<Boolean> = still,
    internal val videoDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(MAX_VIDEO_PLAYING),
    private val videoPlayable: () -> Boolean = { false },
    logProblems: Boolean = false,
    onUiHidden: (trim: () -> Unit) -> Unit = {},
) {
    /** One permit per sticker that may play now. */
    internal val slots = Semaphore(maxAnimating)

    /** One permit per video sticker that may play now. */
    internal val videoSlots = Semaphore(MAX_VIDEO_PLAYING)

    private val decoded =
        object : LruCache<Int, StickerAnimation>(DECODED_BYTES) {
            override fun sizeOf(
                key: Int,
                value: StickerAnimation,
            ) = value.byteCount.coerceAtLeast(1)
        }

    /** One lock per file being decoded: a file shown twice is decoded once, and different files side by side. */
    private val decoding = ConcurrentHashMap<Int, Mutex>()

    private val firstFrames =
        object : LruCache<FrameKey, Bitmap>(FIRST_FRAMES_BYTES) {
            override fun sizeOf(
                key: FrameKey,
                value: Bitmap,
            ) = value.allocationByteCount
        }

    init {
        // Playing stickers keep their own frames; what showed last is there at once when the screens show again.
        onUiHidden {
            decoded.trimToSize(DECODED_BYTES / KEPT_WHEN_TRIMMED)
            firstFrames.trimToSize(FIRST_FRAMES_BYTES / KEPT_WHEN_TRIMMED)
        }
    }

    /** Files that failed to draw; every decoded animation goes through its guard. */
    private val failures = StickerFailures(logProblems) { decoded.remove(it) }

    /** How many times [clear] ran: an animation whose download began before the last one is not kept. */
    @Volatile
    private var generation = 0

    /**
     * The animation of TDLib file [fileId], downloading the file first if needed; null when it cannot be downloaded or
     * holds no animation, or failed to draw. A file is decoded once however many show it at a time, and different files
     * decode side by side on [renderDispatcher]: no sticker waits for another's file.
     */
    internal suspend fun animation(fileId: Int): StickerAnimation? {
        if (fileId in failures) return null
        val since = generation
        return decoded[fileId] ?: downloadedPath(fileId)?.let { path ->
            val lock = decoding.getOrPut(fileId) { Mutex() }
            try {
                lock.withLock { decoded[fileId] ?: decode(fileId, path, since) }
            } finally {
                // Whoever still waits on it finds the animation decoded; a later caller gets a new lock.
                decoding.remove(fileId, lock)
            }
        }
    }

    /**
     * File [fileId] at [path] decoded; kept unless [clear] ran since its download began ([since]), as it is then
     * another TDLib's file.
     */
    private suspend fun decode(
        fileId: Int,
        path: String,
        since: Int,
    ): StickerAnimation? =
        withContext(renderDispatcher) { decoder.decode(File(path)) }
            ?.let { failures.guard(fileId, it) }
            ?.also { if (generation == since) decoded.put(fileId, it) }

    /**
     * The first frame of [animation] (file [fileId]) at [width] × [height] pixels, from the frame cache; null when it
     * cannot be drawn, and the sticker keeps its still.
     */
    internal suspend fun firstFrame(
        fileId: Int,
        animation: StickerAnimation,
        width: Int,
        height: Int,
    ): Bitmap? {
        val key = FrameKey(fileId, width, height)
        firstFrames[key]?.let { return it }
        val since = generation
        val bitmap =
            withContext(dispatcherFor(animation)) {
                val renderer = animation.newRenderer()
                try {
                    createBitmap(width, height).takeIf { renderer.render(0, it) }
                } finally {
                    renderer.release()
                }
            }
        if (bitmap != null && generation == since) firstFrames.put(key, bitmap)
        return bitmap
    }

    /**
     * Whether video stickers play on this device ([VideoStickerDecoder.playsHere]): where they do not, they keep their
     * thumbnail and their files are not downloaded to play. Found out off the main thread, as it lists the decoders.
     */
    suspend fun playsVideo(): Boolean = withContext(videoDispatcher) { videoPlayable() }

    /** Where [animation]'s frames are drawn. */
    internal fun dispatcherFor(animation: StickerAnimation) =
        if (animation.isVideo) videoDispatcher else renderDispatcher

    /** The permits [animation] plays with. */
    internal fun slotsFor(animation: StickerAnimation) = if (animation.isVideo) videoSlots else slots

    /** While this is true, [animation] holds still. */
    internal fun stillFor(animation: StickerAnimation) = if (animation.isVideo) videoStill else still

    /** The first frame of file [fileId] at [width] × [height] pixels if the frame cache holds it; never waits. */
    internal fun cachedFirstFrame(
        fileId: Int,
        width: Int,
        height: Int,
    ): Bitmap? = firstFrames[FrameKey(fileId, width, height)]

    /** How many first frames the frame cache holds, of every sticker and size; for tests. */
    internal val firstFrameCount: Int get() = firstFrames.snapshot().size

    /**
     * Forgets every animation and frame, and the ones still loading: TDLib closed or another account became active, and
     * file ids belong to one TDLib instance.
     */
    fun clear() {
        generation++
        failures.clear()
        decoded.evictAll()
        firstFrames.evictAll()
    }

    /**
     * The local path of file [fileId] once it is downloaded, starting the download if it has not started; null if it
     * cannot be downloaded or the download stops.
     */
    private suspend fun downloadedPath(fileId: Int): String? {
        var requested = false
        var started = false
        return files
            .observe(fileId)
            .mapNotNull { state ->
                when (state) {
                    is FileState.Downloaded -> {
                        Download(state.path.ifEmpty { null })
                    }

                    is FileState.NotDownloaded -> {
                        when {
                            !state.canBeDownloaded -> {
                                Download(path = null)
                            }

                            requested -> {
                                null
                            }

                            else -> {
                                requested = true
                                val result = files.download(fileId, DownloadPriority.Visible)
                                if (result is Outcome.Failure) {
                                    // Stage 7.5: sticker downloads are automatic — silent and counted.
                                    ErrorToastGuard.silent("sticker-download", result.error)
                                    Download(path = null)
                                } else {
                                    null
                                }
                            }
                        }
                    }

                    is FileState.Downloading -> {
                        if (state.isActive) started = true
                        // Stopped after it ran: nothing more will come.
                        if (started && !state.isActive) Download(path = null) else null
                    }
                }
            }.first()
            .path
    }

    /** How waiting for a file ended: its [path], or null if it will not be downloaded. */
    private class Download(
        val path: String?,
    )

    private data class FrameKey(
        val fileId: Int,
        val width: Int,
        val height: Int,
    )

    companion object {
        /** `docs/PERFORMANCE.md` §4: at most this many stickers animate at once. */
        const val MAX_ANIMATING = 8

        /** `docs/adr/0048-animated-content-plays-in-the-chat.md`: at most this many video stickers play at once. */
        const val MAX_VIDEO_PLAYING = 2

        /** The most frames per second a sticker plays: TGS stickers are made at 60, and every other frame will do. */
        const val MAX_FRAMES_PER_SECOND = 30

        /** Threads that decode and render; drawing a frame takes a few milliseconds at most. */
        private const val RENDER_THREADS = 2

        /** About 48 stickers of an average size, as [StickerAnimation.byteCount] counts them. */
        internal const val DECODED_BYTES = 8 * 1024 * 1024

        /** About 50 first frames of panel stickers, or 12 of stickers in messages, at 3 pixels per dp. */
        private const val FIRST_FRAMES_BYTES = 8 * 1024 * 1024

        /** Once the app's screens are out of sight, each cache keeps a quarter of its limit. */
        private const val KEPT_WHEN_TRIMMED = 4
    }
}

/**
 * The [AnimatedStickers] of the app, which `:app` provides; null in previews and screenshots, where animated stickers
 * show their thumbnail, as they do before their file is downloaded.
 */
val LocalAnimatedStickers = staticCompositionLocalOf<AnimatedStickers?> { null }
