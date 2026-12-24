package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.FileState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet

/**
 * The Downloads page (`REQUIREMENTS.md` "Downloads", `docs/DESIGN_SYSTEM.md` §6 "Downloads"): the part of TDLib's
 * downloads list chosen with the filter chips ([filter]), the list's [counts], that part's [list] and, in selection
 * mode, the [selection], and the dialog asking before files are removed ([confirm]).
 */
@Immutable
data class DownloadsUiState(
    val filter: DownloadsFilter = DownloadsFilter.Downloading,
    val counts: DownloadCounts = DownloadCounts(),
    val list: DownloadsList = DownloadsList.Loading,
    val selection: DownloadsSelectionState? = null,
    val confirm: DownloadsConfirm? = null,
) {
    /** "Pause all" while anything downloads, "Resume all" once everything left is paused, else neither. */
    val bulkAction: BulkAction?
        get() =
            when {
                counts.active > 0 -> BulkAction.PauseAll
                counts.paused > 0 -> BulkAction.ResumeAll
                else -> null
            }
}

/**
 * Selection mode: the selected files ([fileIds], loaded or not), and whether the selection bar offers Pause
 * ([canPause]) and Resume ([canResume]): while some selected file still downloads, or is paused.
 */
@Immutable
data class DownloadsSelectionState(
    val fileIds: ImmutableSet<Int>,
    val canPause: Boolean,
    val canResume: Boolean,
) {
    val count: Int get() = fileIds.size
}

/**
 * The dialog asking before files leave the list: [count] files with [bytes] of them on the phone, taken off the list
 * or, with [deleteFromPhone], deleted from the phone too.
 */
@Immutable
sealed interface DownloadsConfirm {
    val count: Int
    val bytes: Long
    val deleteFromPhone: Boolean

    /** "Remove from downloads" or "Delete from phone" of the selected files, or of one row's. */
    data class Selected(
        override val count: Int,
        override val bytes: Long,
        override val deleteFromPhone: Boolean,
    ) : DownloadsConfirm

    /** "Clear downloaded", with the choice in the dialog: Remove at first. */
    data class ClearDownloaded(
        override val count: Int,
        override val bytes: Long,
        override val deleteFromPhone: Boolean = false,
    ) : DownloadsConfirm
}

/** The top bar's action on every download of the list. */
enum class BulkAction { PauseAll, ResumeAll }

/** The chosen part of the list. */
@Immutable
sealed interface DownloadsList {
    /** Its first page is loading. */
    data object Loading : DownloadsList

    /** Its first page could not be loaded: [error] is why. */
    data class Failed(
        val error: DomainError,
    ) : DownloadsList

    /** It has no files. */
    data object Empty : DownloadsList

    /** Its [rows] loaded so far, newest first; [hasMore] while more follow. */
    data class Content(
        val rows: ImmutableList<DownloadRow>,
        val hasMore: Boolean,
    ) : DownloadsList {
        override fun toString() = "Content(rows=${rows.size}, hasMore=$hasMore)"
    }
}

/**
 * A file of the list as its row shows it: the [entry], its chat's [chatTitle] (empty until known), while it downloads
 * its [state] (null until known), once downloaded when it finished ([finished], worded as the chat list's times).
 */
@Immutable
data class DownloadRow(
    val entry: DownloadEntry,
    val chatTitle: String,
    val state: FileState?,
    val finished: String,
) {
    val fileId: Int get() = entry.fileId
}

/** What the user does on the Downloads page, sent to `DownloadsViewModel.onEvent`. */
sealed interface DownloadsEvent {
    /** A filter chip was chosen. */
    data class ShowFilter(
        val filter: DownloadsFilter,
    ) : DownloadsEvent

    /** The last rows show: the next page loads. */
    data object ShowMore : DownloadsEvent

    /** "Try again" after the first page failed. */
    data object Retry : DownloadsEvent

    /** A row was tapped: its message opens in its chat. */
    data class Open(
        val row: DownloadRow,
    ) : DownloadsEvent

    /** A row's pause or resume button: file [fileId] pauses ([paused]) or resumes. */
    data class SetPaused(
        val fileId: Int,
        val paused: Boolean,
    ) : DownloadsEvent

    /** A row's cancel button or menu: file [fileId]'s download stops for real and it leaves the list (stage 8.1). */
    data class Cancel(
        val fileId: Int,
    ) : DownloadsEvent

    /** The top bar's [BulkAction]. */
    data class Bulk(
        val action: BulkAction,
    ) : DownloadsEvent

    /** The "Automatic download" row. */
    data object OpenAutomaticDownload : DownloadsEvent

    /** A long press on a row, or a tap in selection mode: the row's file is selected, or no longer. */
    data class ToggleSelected(
        val row: DownloadRow,
    ) : DownloadsEvent

    /** "Select all": every file of the part shown, those not loaded too. */
    data object SelectAll : DownloadsEvent

    /** Close, or back: selection mode ends. */
    data object CloseSelection : DownloadsEvent

    /** The selection bar's Pause ([paused]) or Resume, for the selected files that allow it. */
    data class SetSelectedPaused(
        val paused: Boolean,
    ) : DownloadsEvent

    /** The selection bar's "Remove from downloads", or "Delete from phone" ([deleteFromPhone]): it asks first. */
    data class RemoveSelected(
        val deleteFromPhone: Boolean,
    ) : DownloadsEvent

    /** A row's "Remove from downloads" or "Delete from phone" ([deleteFromPhone]) for screen readers: it asks first. */
    data class RemoveFile(
        val row: DownloadRow,
        val deleteFromPhone: Boolean,
    ) : DownloadsEvent

    /** The overflow menu's "Clear downloaded": it asks first. */
    data object ClearDownloaded : DownloadsEvent

    /** "Clear downloaded"'s choice in its dialog. */
    data class ChooseDeleteFromPhone(
        val deleteFromPhone: Boolean,
    ) : DownloadsEvent

    /** The dialog's confirm button. */
    data object ConfirmRemoval : DownloadsEvent

    /** The dialog was dismissed. */
    data object DismissRemoval : DownloadsEvent
}

/** One-off effects of `DownloadsViewModel`, handled by the page once each. */
sealed interface DownloadsEffect {
    /** Opens message [messageId] in chat [chatId], highlighted. */
    data class OpenMessage(
        val chatId: Long,
        val messageId: Long,
    ) : DownloadsEffect

    /** Opens Data and storage → Automatic download. */
    data object OpenAutomaticDownload : DownloadsEffect

    /** Files left the list: [count] of them, and [freedBytes] freed where they were deleted from the phone too. */
    data class Removed(
        val count: Int,
        val freedBytes: Long?,
    ) : DownloadsEffect

    /** An action failed: [error] is why, for a snackbar. */
    data class Failed(
        val error: DomainError,
    ) : DownloadsEffect
}
