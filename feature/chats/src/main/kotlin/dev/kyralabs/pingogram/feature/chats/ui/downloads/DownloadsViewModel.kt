package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.feature.chats.ui.ChatListTimeFormatter
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Locale
import javax.inject.Inject

/**
 * The Downloads page (`REQUIREMENTS.md` "Downloads", `docs/DESIGN_SYSTEM.md` §6 "Downloads") as [uiState]: one part
 * of TDLib's downloads list at a time, chosen with the filter chips, as [DownloadsPager] loads it and follows its
 * changes.
 *
 * - **The part shown** is the one the user chose, kept across process death; until they choose, Downloading while
 *   anything downloads, else Downloaded, as the list's counts say once Downloading's first page came (Downloading if
 *   that page failed). Its first page loads once the page collects [uiState] (`docs/PERFORMANCE.md` §4), the next
 *   ones as its end shows.
 * - **Rows** carry their chats' titles and, while they download, their progress ([DownloadRowSources]); a downloaded
 *   file says when it finished as the chat list words its times, renewed each minute.
 * - **Actions**: a row's pause or resume, "Pause all" or "Resume all"; a refusal is a snackbar
 *   ([DownloadsEffect.Failed]). A tap opens the file's message ([DownloadsEffect.OpenMessage]).
 * - **Selection** ([DownloadsSelection]): a long press starts it, "Select all" takes the whole part; the selected files
 *   pause or resume. Showing the other part ends it.
 * - **Removing** ([DownloadsRemoval]): the selected files, or every downloaded one, leave the list or the phone once
 *   the dialog is confirmed; a snackbar says how many, or how much was freed ([DownloadsEffect.Removed]).
 *
 * Tests replace the clock, time patterns and language ([locale]).
 */
@HiltViewModel
class DownloadsViewModel internal constructor(
    private val repository: DownloadsRepository,
    rowSources: DownloadRowSources,
    private val savedStateHandle: SavedStateHandle,
    private val clock: WallClock,
    private val timePatterns: TimePatterns,
    private val locale: () -> Locale,
) : ViewModel() {
    @Inject
    constructor(
        repository: DownloadsRepository,
        rowSources: DownloadRowSources,
        savedStateHandle: SavedStateHandle,
        clock: WallClock,
        timePatterns: TimePatterns,
    ) : this(repository, rowSources, savedStateHandle, clock, timePatterns, Locale::getDefault)

    private val effectChannel = Channel<DownloadsEffect>(Channel.BUFFERED)

    private val pager = DownloadsPager(repository, viewModelScope).also { it.start() }

    private val selection = DownloadsSelection(repository, viewModelScope, ::fail).also { it.start() }

    private val removal = DownloadsRemoval(repository, viewModelScope, selection, { effectChannel.trySend(it) }, ::fail)

    private var timeFormatter: ChatListTimeFormatter? = null

    /** One-off effects for the page: opening a message or Automatic download, removals and refusals as snackbars. */
    val effects: Flow<DownloadsEffect> = effectChannel.receiveAsFlow()

    /** The part the user chose, null until they do. */
    private val chosen = savedStateHandle.getStateFlow<DownloadsFilter?>(KEY_FILTER, null)

    private val filter: Flow<DownloadsFilter> =
        combine(chosen, pager.counts, pager.lists) { chosen, counts, lists ->
            // Downloading's first page failed before the counts came: it shows why, and "Try again".
            val failed = lists[DownloadsFilter.Downloading]?.status == LoadStatus.Failed
            chosen ?: counts?.firstFilter ?: DownloadsFilter.Downloading.takeIf { failed }
        }.filterNotNull()
            .distinctUntilChanged()

    private val titles =
        rowSources.titles(
            pager.lists.map { lists -> lists.values.flatMapTo(HashSet()) { part -> part.entries.map { it.chatId } } },
        )

    private val states =
        rowSources.states(
            pager.lists.map { lists ->
                lists[DownloadsFilter.Downloading]?.entries.orEmpty().mapTo(HashSet()) { it.fileId }
            },
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<DownloadsUiState> =
        filter
            .onEach(pager::load)
            .flatMapLatest { filter ->
                combine(pager.lists, pager.counts, titles, states, clock.minutes) { parts, counts, names, files, now ->
                    val list = parts[filter].toList(names, files, now)
                    DownloadsUiState(filter = filter, counts = counts ?: DownloadCounts(), list = list)
                }.combine(selection.selected) { state, chosen -> state.copy(selection = chosen?.toSelectionState()) }
                    .combine(removal.confirm) { state, confirm -> state.copy(confirm = confirm) }
            }.onStart {
                // Downloading's first page gives the counts that choose the part shown first.
                pager.load(chosen.value ?: DownloadsFilter.Downloading)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), DownloadsUiState())

    fun onEvent(event: DownloadsEvent) {
        when (event) {
            is DownloadsEvent.ShowFilter -> showFilter(event.filter)
            DownloadsEvent.ShowMore -> pager.loadMore(uiState.value.filter)
            DownloadsEvent.Retry -> pager.load(uiState.value.filter)
            is DownloadsEvent.Open -> openMessage(event.row)
            is DownloadsEvent.SetPaused -> act { repository.setPaused(listOf(event.fileId), event.paused) }
            is DownloadsEvent.Cancel -> act { repository.remove(listOf(event.fileId), deleteFromPhone = false) }
            is DownloadsEvent.Bulk -> act { repository.setAllPaused(event.action == BulkAction.PauseAll) }
            DownloadsEvent.OpenAutomaticDownload -> effectChannel.trySend(DownloadsEffect.OpenAutomaticDownload)
            is DownloadsEvent.ToggleSelected -> selection.toggle(event.row.entry)
            DownloadsEvent.SelectAll -> selection.selectAll(uiState.value.filter)
            DownloadsEvent.CloseSelection -> selection.clear()
            is DownloadsEvent.SetSelectedPaused -> selection.setPaused(event.paused)
            is DownloadsEvent.RemoveSelected -> removal.askRemoveSelected(event.deleteFromPhone, loadedStates())
            is DownloadsEvent.RemoveFile -> removal.askRemove(event.row, event.deleteFromPhone)
            DownloadsEvent.ClearDownloaded -> removal.askClearDownloaded()
            is DownloadsEvent.ChooseDeleteFromPhone -> removal.choose(event.deleteFromPhone)
            DownloadsEvent.ConfirmRemoval -> removal.confirm()
            DownloadsEvent.DismissRemoval -> removal.dismiss()
        }
    }

    /** The files of the rows shown, by id, as they are now. */
    private fun loadedStates(): Map<Int, FileState?> =
        (uiState.value.list as? DownloadsList.Content)?.rows.orEmpty().associate { it.fileId to it.state }

    /** Shows [filter]'s part; a selection, of the other part, ends. */
    private fun showFilter(filter: DownloadsFilter) {
        if (filter != uiState.value.filter) selection.clear()
        savedStateHandle[KEY_FILTER] = filter
    }

    private fun fail(error: DomainError) {
        effectChannel.trySend(DownloadsEffect.Failed(error))
    }

    private fun openMessage(row: DownloadRow) {
        effectChannel.trySend(DownloadsEffect.OpenMessage(row.entry.chatId, row.entry.messageId))
    }

    private fun act(action: suspend () -> Outcome<Unit>) {
        viewModelScope.launch { action().onFailure(::fail) }
    }

    /** The part as the page shows it: loading until its first page came, then its rows or why it failed. */
    private fun LoadedDownloads?.toList(
        titles: Map<Long, String>,
        states: Map<Int, FileState>,
        now: Instant,
    ): DownloadsList {
        val error = this?.error
        return when {
            this == null || (entries.isEmpty() && status == LoadStatus.Loading) -> {
                DownloadsList.Loading
            }

            entries.isEmpty() && status == LoadStatus.Failed && error != null -> {
                DownloadsList.Failed(error)
            }

            entries.isEmpty() && nextOffset.isEmpty() -> {
                DownloadsList.Empty
            }

            else -> {
                val formatter = timeFormatter()
                val rows =
                    entries.map { entry ->
                        DownloadRow(
                            entry = entry,
                            chatTitle = titles[entry.chatId].orEmpty(),
                            state = states[entry.fileId],
                            finished = if (entry.isCompleted) formatter.format(entry.completedAt, now) else "",
                        )
                    }
                DownloadsList.Content(rows.toImmutableList(), hasMore = nextOffset.isNotEmpty())
            }
        }
    }

    /** The formatter for the current time zone, language and clock setting, which can change while the app runs. */
    private fun timeFormatter(): ChatListTimeFormatter {
        val zone = clock.zone()
        val locale = locale()
        val is24HourClock = timePatterns.is24HourClock()
        return timeFormatter?.takeIf { it.isFor(zone, locale, is24HourClock) }
            ?: ChatListTimeFormatter(zone, locale, is24HourClock, timePatterns).also { timeFormatter = it }
    }

    private companion object {
        const val KEY_FILTER = "downloads.filter"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** The part shown first: Downloading while anything downloads or is paused, else Downloaded. */
private val DownloadCounts.firstFilter: DownloadsFilter
    get() = if (downloading > 0) DownloadsFilter.Downloading else DownloadsFilter.Downloaded
