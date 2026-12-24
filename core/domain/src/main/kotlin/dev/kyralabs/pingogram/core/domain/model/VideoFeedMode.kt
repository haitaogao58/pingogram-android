package dev.kyralabs.pingogram.core.domain.model

/**
 * How the video feed （刷视频） orders and traverses videos (Stage 8.4).
 *
 * [Forward] keeps the search's newest-first order: it starts at the newest video, swiping up moves to older
 * videos, and later batches append at the end. [Reverse] stores the loaded videos oldest-first and also starts
 * at the newest video (the last item): swiping down moves to older videos, swiping up returns towards newer
 * ones, and later, older batches prepend at the beginning. [Random] shuffles batches and swipes up through
 * them, as before.
 */
enum class VideoFeedMode {
    Forward,
    Reverse,
    Random,
}
