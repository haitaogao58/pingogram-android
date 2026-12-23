package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The downloads of the viewer's full files (`docs/PERFORMANCE.md` §3), for [MediaViewerViewModel], through
 * [FileRepository] in [scope]:
 *
 * - the shown item's at [DownloadPriority.Visible], its neighbours' at [DownloadPriority.Prefetch], so turning the
 *   page shows the next one at once; a neighbour that becomes the shown item moves up, and back down when it is a
 *   neighbour again;
 * - downloads it asked for of items more than [KEEP_DISTANCE] pages away are cancelled (what was downloaded stays,
 *   and the download continues from there), and so are the unfinished ones when the viewer closes ([cancelAll]); but
 *   never the file of an item that was shown: its bubble in the conversation may be waiting for the same file (a photo
 *   whose bubble shows its largest size), and TDLib finishes it for the bubble
 *   (`docs/audit/performance-review-2026-11.md`, M6);
 * - a file is asked for once per priority, once its state is known, and not at all once it is on the device;
 * - a video that streams as it plays ([focus]'s `streamed`) is left to its stream, which downloads from where it plays
 *   (`docs/adr/0028-streaming-media.md`): two downloads of one file would move each other's offset.
 *
 * A refused download of the shown item goes to [onError]; a neighbour's would only repeat it. Main thread only.
 */
internal class MediaDownloads(
    private val files: FileRepository,
    private val scope: CoroutineScope,
    private val onError: (source: String, error: DomainError) -> Unit,
) {
    /** The files asked for, by id, at the priority they were last asked for at. */
    private val requested = mutableMapOf<Int, DownloadPriority>()

    /** The files of the items shown so far: never cancelled, as their bubbles may wait for them. */
    private val shown = mutableSetOf<Int>()

    /**
     * Downloads around the item at [currentIndex] of [fileIds] (each item's full file, in pager order), whose known
     * states are [states], and cancels what is out of reach; the shown item's file [streamed] (if not null) is its
     * stream's to download, and a live photo's [motion] downloads after its photo, while it is shown.
     */
    fun focus(
        fileIds: List<Int>,
        currentIndex: Int,
        states: Map<Int, FileState>,
        streamed: Int? = null,
        motion: Int? = null,
    ) {
        // Neither asked for again nor cancelled: the stream downloads it now.
        if (streamed != null) requested.remove(streamed)
        val wanted =
            buildMap {
                fileIds.getOrNull(currentIndex)?.let { put(it, DownloadPriority.Visible) }
                // Two pages each way (Stage 7.0, download plan D1): swiping on quickly, in either direction of
                // either pager, lands on media already on its way. The direction is the index's, whichever way
                // the pager runs.
                for (distance in 1..PREFETCH_DISTANCE) {
                    fileIds.getOrNull(currentIndex - distance)?.let { putIfAbsent(it, DownloadPriority.Prefetch) }
                    fileIds.getOrNull(currentIndex + distance)?.let { putIfAbsent(it, DownloadPriority.Prefetch) }
                }
                motion?.let { putIfAbsent(it, DownloadPriority.Prefetch) }
            }
        fileIds.getOrNull(currentIndex)?.let(shown::add)
        for ((fileId, priority) in wanted) {
            if (!needsAsking(fileId, priority, streamed, states)) continue
            requested[fileId] = priority
            scope.launch {
                files.download(fileId, priority).onFailure {
                        // Stage 7.5: shown/prefetch downloads are automatic; only an explicit save
                        // (requestForSave) may toast. The source says which, the guard decides.
                        onError(
                            if (priority == DownloadPriority.Visible) {
                                "media-visible-download"
                            } else {
                                "media-prefetch-download"
                            },
                            it,
                        )
                    }
            }
        }
        val inReach = (currentIndex - KEEP_DISTANCE..currentIndex + KEEP_DISTANCE).mapNotNull(fileIds::getOrNull)
        for (fileId in requested.keys - inReach.toSet() - setOfNotNull(motion)) cancel(fileId, scope)
    }

    /**
     * Whether [fileId] is to be asked for at [priority]: not [streamed], not asked for at it already, missing from the
     * device ([states]), and not saved by the user ([requestForSave]), whose download stays theirs, at its priority.
     */
    private fun needsAsking(
        fileId: Int,
        priority: DownloadPriority,
        streamed: Int?,
        states: Map<Int, FileState>,
    ): Boolean {
        val asked = requested[fileId]
        return fileId != streamed && asked != priority && asked != DownloadPriority.Requested &&
            states[fileId].needsDownload
    }

    /**
     * The user saves the item of message [messageId] in chat [chatId], whose file [fileId] is not on the device yet
     * ([states]): its download becomes theirs, in the background, on the downloads list and in the transfers
     * notification ([FileRepository.downloadFromMessage], `REQUIREMENTS.md` "Downloads"). Once per file. Never
     * cancelled here: a save is of the shown item, whose file [cancel] leaves alone.
     */
    fun requestForSave(
        fileId: Int,
        chatId: Long,
        messageId: Long,
        states: Map<Int, FileState>,
    ) {
        if (requested[fileId] == DownloadPriority.Requested || !states[fileId].needsDownload) return
        requested[fileId] = DownloadPriority.Requested
        scope.launch {
            files.downloadFromMessage(fileId, chatId, messageId).onFailure { onError("user:media-save", it) }
        }
    }

    /**
     * Cancels, in [scope], every download asked for that is not known to be complete by [states]: the viewer closes,
     * so its own scope is gone.
     */
    fun cancelAll(
        states: Map<Int, FileState>,
        scope: CoroutineScope,
    ) {
        for (fileId in requested.keys.toList()) {
            if (states[fileId] is FileState.Downloaded) requested.remove(fileId) else cancel(fileId, scope)
        }
    }

    private fun cancel(
        fileId: Int,
        scope: CoroutineScope,
    ) {
        requested.remove(fileId)
        if (fileId !in shown) scope.launch { files.cancelDownload(fileId) }
    }

    private companion object {
        /** How many pages each way from the shown item prefetch at [DownloadPriority.Prefetch] (Stage 7.0, D1). */
        const val PREFETCH_DISTANCE = 2

        /**
         * How many pages away from the shown item downloads it asked for go on: one past the prefetch, so turning
         * back a page does not restart what the page before it had nearly finished.
         */
        const val KEEP_DISTANCE = 3
    }
}

/**
 * The file is known to be missing, in part or whole, and TDLib can download it. Not while TDLib has not reported it
 * yet: it reports every followed file at once, and it may be on the device already.
 */
private val FileState?.needsDownload: Boolean
    get() =
        when (this) {
            is FileState.NotDownloaded -> canBeDownloaded
            is FileState.Downloading -> true
            is FileState.Downloaded, null -> false
        }
