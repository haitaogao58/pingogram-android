package dev.kyralabs.pingogram.feature.chat.ui.saved

import androidx.compose.animation.ExitTransition
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.ui.component.GrowingVisibility
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.trace.OpenChatTrace
import dev.kyralabs.pingogram.core.ui.transition.rememberSeekableSteps
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.rememberConversationViewModelStoreOwner

/**
 * Saved Messages with its tabs (`docs/DESIGN_SYSTEM.md` §6 "Saved Messages tabs") and its tags (§6 "Saved Messages
 * tags"): the [conversation] of the tab selected, "All" (the whole chat, at [messageId] if not null) or one of its
 * topics, and the tabs in its top bar ([LocalConversationTabs]) while there are two topics or more. A tab fades through
 * to the next on the effects springs, as the chat list's folders do. Each tab's conversation has a view model store of
 * its own, cleared once another tab shows, so a tab left keeps no history in memory; the tabs and the selection are
 * [SavedTabsViewModel]'s.
 *
 * On "All", the tags ([SavedTagsViewModel]) follow the tabs as chips; a selected tag shows the messages it filters
 * ([SavedTagScreen]) in the conversation's place, and a message tapped there opens the conversation at it.
 */
@Composable
internal fun SavedMessagesConversation(
    messageId: Long?,
    conversation: @Composable (topic: MessageTopic?, messageId: Long?) -> Unit,
) {
    val (viewModel, tagsViewModel, bookmarksViewModel) = savedViewModels()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tagsState by tagsViewModel.uiState.collectAsStateWithLifecycle()
    // The message a tag's list opened, which "All" shows; null for where the conversation was opened at.
    var openedMessageId by rememberSaveable { mutableStateOf<Long?>(null) }
    val onTagEvent = rememberTagEvents(tagsViewModel, viewModel) { openedMessageId = it }
    val showsTags = state.selectedTopicId == null
    val chips: @Composable () -> Unit = {
        SavedTagChips(
            state = tagsState,
            onSelect = tagsViewModel::select,
            onRename = { tag ->
                tagsViewModel.select(tag)
                tagsViewModel.startRename(tag)
            },
        )
    }
    val bookmarks = rememberBookmarksCard(showsTags, bookmarksViewModel)
    val tabs =
        rememberTabsSlot(state, viewModel, chips.takeIf { showsTags && tagsState.tags.isNotEmpty() }, bookmarks)
    val snackbars = remember { SnackbarHostState() }
    TagEffects(tagsViewModel, snackbars)
    // Back from a tag's messages swaps back to "All" in one opaque frame
    // (stage 4.0: no fade of two translucent pages); the seekable steps
    // still route the predictive back gesture to it.
    val shown = TagView(tagsState.selected?.takeIf { showsTags })
    val steps =
        rememberSeekableSteps(
            current = shown,
            backTo = TagView(null).takeIf { shown.tag != null },
            key = { it.tag != null },
            onBack = { onTagEvent(SavedTagEvent.ShowAll) },
        )
    steps.transition.AnimatedContent(
        transitionSpec = {
            androidx.compose.animation.EnterTransition.None togetherWith ExitTransition.None
        },
    ) { hasTag ->
        val tag = steps.stepOf(hasTag, shown).tag
        if (tag != null) {
            SavedTagScreen(tagsState, tag, chips, onTagEvent, snackbars = snackbars)
        } else {
            CompositionLocalProvider(LocalConversationTabs provides tabs) {
                AnimatedContent(
                    targetState = state.selectedTopicId,
                    transitionSpec = {
                        androidx.compose.animation.EnterTransition.None togetherWith ExitTransition.None
                    },
                    label = "savedTabs",
                ) { selected ->
                    CompositionLocalProvider(
                        LocalViewModelStoreOwner provides rememberConversationViewModelStoreOwner(),
                    ) {
                        val at = (openedMessageId ?: messageId).takeIf { selected == null }
                        conversation(selected?.let(MessageTopic::SavedMessages), at)
                    }
                }
            }
        }
    }
}

/** Saved Messages' view models, their making traced ([OpenChatTrace.SAVED_VIEW_MODELS]). */
@Composable
private fun savedViewModels(): Triple<SavedTabsViewModel, SavedTagsViewModel, SavedBookmarksViewModel> =
    OpenChatTrace.section(OpenChatTrace.SAVED_VIEW_MODELS) {
        Triple(
            hiltViewModel(key = "saved-tabs"),
            hiltViewModel(key = "saved-tags"),
            hiltViewModel(key = "saved-bookmarks"),
        )
    }

/** What the conversation's place shows: a tag's messages, or the conversation where [tag] is null. */
private data class TagView(
    val tag: SavedTagChip?,
)

/** Shows the tags' snackbars: a tag renamed, or why Telegram refused. */
@Composable
private fun TagEffects(
    viewModel: SavedTagsViewModel,
    snackbars: SnackbarHostState,
) {
    val resources = LocalResources.current
    LaunchedEffect(viewModel, snackbars) {
        viewModel.effects.collect { effect ->
            val text =
                when (effect) {
                    SavedTagsEffect.Renamed -> resources.getString(R.string.saved_tags_renamed)
                    is SavedTagsEffect.ShowError -> {
                        if (ErrorToastGuard.mayShow("user:saved-tag", effect.error)) {
                            errorMessage(resources, effect.error, showDetails = false)
                        } else {
                            ""
                        }
                    }
                }
            if (text.isNotEmpty()) snackbars.showSnackbar(text)
        }
    }
}

/**
 * What the tag's screen does: [tags] changes, and a message opened goes to [onOpen] and shows "All" again, without a
 * tag.
 */
@Composable
private fun rememberTagEvents(
    tags: SavedTagsViewModel,
    tabs: SavedTabsViewModel,
    onOpen: (Long) -> Unit,
): (SavedTagEvent) -> Unit =
    remember(tags, tabs, onOpen) {
        { event ->
            when (event) {
                SavedTagEvent.ShowAll -> {
                    tags.select(null)
                }

                SavedTagEvent.LoadMore -> {
                    tags.loadMore()
                }

                SavedTagEvent.Retry -> {
                    tags.retry()
                }

                is SavedTagEvent.Rename -> {
                    tags.startRename(event.tag)
                }

                is SavedTagEvent.SaveLabel -> {
                    tags.rename(event.label)
                }

                SavedTagEvent.DismissRename -> {
                    tags.dismissRename()
                }

                is SavedTagEvent.Open -> {
                    onOpen(event.messageId)
                    tabs.select(null)
                    tags.select(null)
                }
            }
        }
    }

/**
 * The top bar's slot: the topic tabs while there are any, then the tag [chips] and the [bookmarks] card where they
 * show; null for none.
 */
@Composable
private fun rememberTabsSlot(
    state: SavedTabsUiState,
    viewModel: SavedTabsViewModel,
    chips: (@Composable () -> Unit)?,
    bookmarks: (@Composable () -> Unit)?,
): (@Composable () -> Unit)? =
    if (state.tabs.isEmpty() && chips == null && bookmarks == null) {
        null
    } else {
        {
            Column {
                if (state.tabs.isNotEmpty()) SavedTabs(state, viewModel::select, viewModel::loadMore)
                // The tags' chips grow in once the tags load, and shrink away on a topic's tab.
                val lastChips = remember { arrayOfNulls<@Composable () -> Unit>(1) }
                if (chips != null) lastChips[0] = chips
                GrowingVisibility(visible = chips != null) { lastChips[0]?.invoke() }
                // The Bookmarks card shows once a message is bookmarked, on "All" only (board 34c).
                val lastBookmarks = remember { arrayOfNulls<@Composable () -> Unit>(1) }
                if (bookmarks != null) lastBookmarks[0] = bookmarks
                GrowingVisibility(visible = bookmarks != null) { lastBookmarks[0]?.invoke() }
            }
        }
    }
