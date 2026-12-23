package dev.kyralabs.pingogram.feature.chats.ui.downloads

import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The downloads list's two parts as loaded so far ([lists]) and its [counts], for `DownloadsViewModel`, in [scope]:
 *
 * - each part loads its first page when first asked for ([load]) and the next one as the page nears its end
 *   ([loadMore]), newest first, one load at a time per part;
 * - the list's changes are followed from before the first page is asked for ([start]): a file added goes first in its
 *   part, one finished moves from Downloading to the top of Downloaded, one paused or resumed changes in place, one
 *   removed leaves; a finished file not loaded in Downloading reloads Downloaded, whose place for it is unknown;
 * - the counts are the latest TDLib gave, with a page or a change.
 *
 * A part not asked for yet is absent from [lists]. Main thread only.
 */
internal class DownloadsPager(
    private val repository: DownloadsRepository,
    private val scope: CoroutineScope,
) {
    private val mutableLists = MutableStateFlow<PersistentMap<DownloadsFilter, LoadedDownloads>>(persistentMapOf())
    val lists: StateFlow<PersistentMap<DownloadsFilter, LoadedDownloads>> = mutableLists.asStateFlow()

    private val mutableCounts = MutableStateFlow<DownloadCounts?>(null)

    /** The list's counts, null until the first page or change. */
    val counts: StateFlow<DownloadCounts?> = mutableCounts.asStateFlow()

    /** Follows the list's changes until [scope] ends; before any [load], as TDLib reports them once it was loaded. */
    fun start() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { repository.changes.collect(::apply) }
    }

    /** Loads [filter]'s first page unless it is loaded or loading; again after a failure. */
    fun load(filter: DownloadsFilter) {
        val loaded = mutableLists.value[filter]
        if (loaded == null || loaded.status == LoadStatus.Failed) fetch(filter, offset = "")
    }

    /** Loads [filter]'s next page, if it has one and none is loading. */
    fun loadMore(filter: DownloadsFilter) {
        val loaded = mutableLists.value[filter] ?: return
        if (loaded.status == LoadStatus.Idle && loaded.nextOffset.isNotEmpty()) fetch(filter, loaded.nextOffset)
    }

    private fun fetch(
        filter: DownloadsFilter,
        offset: String,
    ) {
        setPart(filter) { (it ?: LoadedDownloads()).copy(status = LoadStatus.Loading) }
        scope.launch {
            when (val page = repository.page(filter, offset)) {
                is Outcome.Success -> {
                    mutableCounts.value = page.value.counts
                    setPart(filter) { part ->
                        val before = part?.entries?.takeIf { offset.isNotEmpty() } ?: persistentListOf()
                        val known = before.mapTo(HashSet()) { it.fileId }
                        LoadedDownloads(
                            entries = before.addingAll(page.value.entries.filterNot { it.fileId in known }),
                            nextOffset = page.value.nextOffset,
                        )
                    }
                }

                is Outcome.Failure -> {
                    // Stage 7.5: paging is automatic; the list shows the failure inline, no toast.
                    ErrorToastGuard.silent("downloads-page", page.error)
                    setPart(filter) { (it ?: LoadedDownloads()).copy(status = LoadStatus.Failed, error = page.error) }
                }
            }
        }
    }

    private fun apply(change: DownloadsChange) {
        mutableCounts.value = change.counts
        when (change) {
            is DownloadsChange.Added -> {
                val filter = change.entry.filter
                setLoaded(filter) { entries ->
                    if (entries.any { it.fileId == change.entry.fileId }) entries else entries.addingAt(0, change.entry)
                }
            }

            is DownloadsChange.Changed -> {
                changed(change)
            }

            is DownloadsChange.Removed -> {
                DownloadsFilter.entries.forEach { filter ->
                    setLoaded(filter) { entries -> entries.removingAll { it.fileId == change.fileId } }
                }
            }
        }
    }

    private fun changed(change: DownloadsChange.Changed) {
        val entry =
            mutableLists.value[DownloadsFilter.Downloading]
                ?.entries
                ?.firstOrNull { it.fileId == change.fileId }
                ?.copy(completedAt = change.completedAt, isPaused = change.isPaused)
        if (change.completedAt <= 0) {
            setLoaded(DownloadsFilter.Downloading) { entries ->
                entries.map { if (it.fileId == change.fileId && entry != null) entry else it }.toPersistentList()
            }
            return
        }
        setLoaded(DownloadsFilter.Downloading) { entries -> entries.removingAll { it.fileId == change.fileId } }
        if (entry == null) {
            if (DownloadsFilter.Downloaded in mutableLists.value) fetch(DownloadsFilter.Downloaded, offset = "")
        } else {
            setLoaded(DownloadsFilter.Downloaded) { entries ->
                entries.removingAll { it.fileId == entry.fileId }.addingAt(0, entry)
            }
        }
    }

    private fun setPart(
        filter: DownloadsFilter,
        transform: (LoadedDownloads?) -> LoadedDownloads,
    ) {
        mutableLists.update { it.putting(filter, transform(it[filter])) }
    }

    /** Changes [filter]'s loaded files with [transform], if it was asked for. */
    private fun setLoaded(
        filter: DownloadsFilter,
        transform: (PersistentList<DownloadEntry>) -> PersistentList<DownloadEntry>,
    ) {
        mutableLists.update { lists ->
            val part = lists[filter] ?: return@update lists
            lists.putting(filter, part.copy(entries = transform(part.entries)))
        }
    }
}

/**
 * A part of the list as loaded: its files, newest first, where its next page starts (empty: none), its load, and why
 * the last one failed.
 */
internal data class LoadedDownloads(
    val entries: PersistentList<DownloadEntry> = persistentListOf(),
    val nextOffset: String = "",
    val status: LoadStatus = LoadStatus.Idle,
    val error: DomainError? = null,
)

internal enum class LoadStatus { Idle, Loading, Failed }

/** The part of the list this file is in. */
internal val DownloadEntry.filter: DownloadsFilter
    get() = if (isCompleted) DownloadsFilter.Downloaded else DownloadsFilter.Downloading
