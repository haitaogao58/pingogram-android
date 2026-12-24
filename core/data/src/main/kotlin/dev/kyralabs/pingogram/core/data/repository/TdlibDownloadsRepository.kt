package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.tdlibPriority
import dev.kyralabs.pingogram.core.data.mapper.toDownloadCounts
import dev.kyralabs.pingogram.core.data.mapper.toDownloadEntry
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.DownloadsPage
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/**
 * [DownloadsRepository] on TDLib's downloads list: `searchFileDownloads` (newest first, paged by TDLib's offset, with
 * an empty query), `addFileToDownloads`, `toggleDownloadIsPaused`, `toggleAllDownloadsArePaused`,
 * `removeFileFromDownloads`, `removeAllFilesFromDownloads`, and the updates that change it:
 * `updateFileAddedToDownloads`, `updateFileDownload` and `updateFileRemovedFromDownloads`. Nothing is cached, so it
 * is no `TdlibUpdateCache`. Nothing about a file or its message is logged.
 *
 * A file added or resumed is one of the user's downloads in [TdlibTransferRepository] (the transfers notification,
 * `docs/DESIGN_SYSTEM.md` §6 "Notifications") until it ends; one paused or removed ends there with its download.
 */
@AccountScoped
class TdlibDownloadsRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        private val transfers: TdlibTransferRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) : DownloadsRepository {
        override suspend fun page(
            filter: DownloadsFilter,
            offset: String,
            limit: Int,
        ): Outcome<DownloadsPage> {
            val downloading = filter == DownloadsFilter.Downloading
            val search = TdApi.SearchFileDownloads("", downloading, !downloading, offset, limit)
            return client.request(search).map { found ->
                DownloadsPage(
                    entries = found.files.mapNotNull { it?.toDownloadEntry() }.toImmutableList(),
                    counts = found.totalCounts.toDownloadCounts(),
                    nextOffset = found.nextOffset.orEmpty(),
                )
            }
        }

        override val changes: Flow<DownloadsChange> =
            client.updateRouter(scope).updates(DOWNLOADS_UPDATES).mapNotNull { update ->
                when (update) {
                    is TdApi.UpdateFileAddedToDownloads -> {
                        update.fileDownload?.toDownloadEntry()?.let {
                            DownloadsChange.Added(it, update.counts.toDownloadCounts())
                        }
                    }

                    is TdApi.UpdateFileDownload -> {
                        DownloadsChange.Changed(
                            update.fileId,
                            update.completeDate.toLong(),
                            update.isPaused,
                            update.counts.toDownloadCounts(),
                        )
                    }

                    is TdApi.UpdateFileRemovedFromDownloads -> {
                        DownloadsChange.Removed(update.fileId, update.counts.toDownloadCounts())
                    }

                    else -> {
                        null
                    }
                }
            }

        override suspend fun add(
            fileId: Int,
            chatId: Long,
            messageId: Long,
        ): Outcome<Unit> {
            transfers.clearUserCancelled(fileId)
            return transfers.follow(fileId) {
                val priority = DownloadPriority.Requested.tdlibPriority
                client.request(TdApi.AddFileToDownloads(fileId, chatId, messageId, priority))
            }
        }

        override suspend fun setPaused(
            fileIds: Collection<Int>,
            paused: Boolean,
        ): Outcome<Unit> =
            all(fileIds) { fileId ->
                val toggle = suspend { client.request(TdApi.ToggleDownloadIsPaused(fileId, paused)).map { } }
                if (paused) {
                    // Stage 8.1: pausing the list entry alone left a plain download of the same file (auto
                    // download, prefetch, streaming) running, so the row read paused while bytes kept coming.
                    // Stop that download too and mark it, so prefetch does not restart it this session.
                    transfers.markUserCancelled(listOf(fileId))
                    client.request(TdApi.CancelDownloadFile(fileId, false))
                    toggle()
                } else {
                    transfers.clearUserCancelled(fileId)
                    transfers.resuming(listOf(fileId), toggle)
                }
            }

        override suspend fun setAllPaused(paused: Boolean): Outcome<Unit> {
            val toggle = suspend { client.request(TdApi.ToggleAllDownloadsArePaused(paused)).map { } }
            if (paused) {
                // As setPaused: also stop each file's plain download and mark it user-cancelled (stage 8.1).
                val active = downloadingFiles()
                if (active is Outcome.Success) {
                    transfers.markUserCancelled(active.value)
                    all(active.value) { client.request(TdApi.CancelDownloadFile(it, false)).map { } }
                }
                return toggle()
            }
            // The paused files are found first, so each is followed from before TDLib resumes it.
            return when (val found = pausedFiles()) {
                is Outcome.Success -> {
                    found.value.forEach(transfers::clearUserCancelled)
                    transfers.resuming(found.value, toggle)
                }

                is Outcome.Failure -> found
            }
        }

        override suspend fun remove(
            fileIds: Collection<Int>,
            deleteFromPhone: Boolean,
        ): Outcome<Unit> {
            // Stage 8.1: removing (the row's Cancel) must stop the file for real: off the list, its plain
            // download cancelled, and marked so auto download and prefetch do not restart it this session.
            transfers.markUserCancelled(fileIds)
            return all(fileIds) { fileId ->
                client.request(TdApi.CancelDownloadFile(fileId, false))
                client.request(TdApi.RemoveFileFromDownloads(fileId, deleteFromPhone)).map { }
            }
        }

        override suspend fun clearDownloaded(deleteFromPhone: Boolean): Outcome<Unit> =
            client.request(TdApi.RemoveAllFilesFromDownloads(false, true, deleteFromPhone)).map { }

        /** Runs [request] for every one of [fileIds] at once, so one refused leaves none untried; the first refusal. */
        private suspend fun all(
            fileIds: Collection<Int>,
            request: suspend (fileId: Int) -> Outcome<Unit>,
        ): Outcome<Unit> {
            val results = coroutineScope { fileIds.map { async { request(it) } }.awaitAll() }
            return results.firstOrNull { it is Outcome.Failure } ?: Outcome.Success(Unit)
        }

        /** The files of the list's paused downloads, every page of them. */
        private suspend fun pausedFiles(): Outcome<List<Int>> = listedFiles { it.isPaused }

        /** The files of the list's downloads still running, every page of them. */
        private suspend fun downloadingFiles(): Outcome<List<Int>> = listedFiles { !it.isPaused }

        /** The files of the list's downloading part that [take] accepts, every page of them. */
        private suspend fun listedFiles(take: (TdApi.FileDownload) -> Boolean): Outcome<List<Int>> {
            val files = mutableListOf<Int>()
            var offset = ""
            do {
                val found =
                    when (val page = client.request(TdApi.SearchFileDownloads("", true, false, offset, PAUSED_PAGE))) {
                        is Outcome.Success -> page.value
                        is Outcome.Failure -> return page
                    }
                found.files.filter(take).mapTo(files) { it.fileId }
                offset = found.nextOffset.orEmpty()
            } while (offset.isNotEmpty())
            return Outcome.Success(files)
        }
    }

/** How many of the list's downloads one search for the paused ones reads. */
private const val PAUSED_PAGE = 100

/** The updates [TdlibDownloadsRepository.changes] reads. */
private val DOWNLOADS_UPDATES =
    setOf(
        TdApi.UpdateFileAddedToDownloads::class,
        TdApi.UpdateFileDownload::class,
        TdApi.UpdateFileRemovedFromDownloads::class,
    )
