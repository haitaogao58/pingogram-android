package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSnackbarHost as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTopAppBar as TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.component.EmptyState
import dev.kyralabs.pingogram.core.ui.component.rememberScrollingListState
import dev.kyralabs.pingogram.core.ui.illustration.Illustrations
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.errorText
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.BarAction
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatTransfers
import dev.kyralabs.pingogram.feature.chat.ui.LiftedBubble
import dev.kyralabs.pingogram.feature.chat.ui.LiftedMessageMenu
import dev.kyralabs.pingogram.feature.chat.ui.MessageActionsBottomSheet
import dev.kyralabs.pingogram.feature.chat.ui.MessageActionsSheet
import dev.kyralabs.pingogram.feature.chat.ui.MessageLiftState
import dev.kyralabs.pingogram.feature.chat.ui.MoreMenu
import dev.kyralabs.pingogram.feature.chat.ui.PausedUnderMenu
import dev.kyralabs.pingogram.feature.chat.ui.PressedLinkMenu
import dev.kyralabs.pingogram.feature.chat.ui.TappedLinkDialog
import dev.kyralabs.pingogram.feature.chat.ui.TonalBarButton
import dev.kyralabs.pingogram.feature.chat.ui.blurBehindMenu
import dev.kyralabs.pingogram.feature.chat.ui.liftedBubble
import dev.kyralabs.pingogram.feature.chat.ui.rememberMessageLiftState
import dev.kyralabs.pingogram.feature.chat.ui.search.SearchTopBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.titleHeight
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationBackdropBox
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationSheet
import kotlinx.collections.immutable.persistentListOf
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The pinned messages page (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page") laid out as the conversation: the
 * conversation's compact top bar ("Pinned messages" over Telegram's count, back, and "More options" with the search and
 * "Unpin all" where the user may unpin), which the search bar replaces while searching; below it, on the
 * conversation's sheet with its rounded corners, [PinnedPageList] from the bottom up, opening at the newest pin, or a
 * loading indicator once loading takes a moment, the empty state, or an error with "Try again". The conversation's
 * message menu ([actions]) floats over the blurred page with the pin a long press lifted ([lift]), or opens in its
 * sheet for screen readers and short windows, as in the conversation.
 */
@Composable
internal fun PinnedMessagesScreen(
    state: PinnedPageUiState,
    onEvent: (PinnedPageEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    transfers: ChatTransfers = ChatTransfers.None,
    listState: LazyListState = rememberScrollingListState(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    actions: MessageActionsSheet? = null,
    lift: MessageLiftState = rememberMessageLiftState(),
) {
    val query = rememberTextFieldState(state.query)
    LaunchedEffect(query) { snapshotFlow { query.text.toString() }.collect { onEvent(PinnedPageEvent.Search(it)) } }
    val resources = rememberPinnedBubbleResources(state.canCopy, lift)
    val items = (state.content as? PinnedPageContent.Content)?.items ?: persistentListOf()
    val lifted = liftedBubble(actions, items, lift)
    val onMenuEvent: (ChatEvent) -> Unit = remember(onEvent) { { event -> onEvent(PinnedPageEvent.Menu(event)) } }
    // Over a Telegram wallpaper the wallpaper fills the window, blurred behind the top bar, as in the conversation.
    ConversationBackdropBox(modifier) {
        PausedUnderMenu(lift) {
            Scaffold(
                modifier = Modifier.fillMaxSize().blurBehindMenu(lift, MaterialTheme.sizes.messageMenuBlur),
                topBar = { ConversationBarSlot { barColor -> PinnedTopBar(state, query, onEvent, onBack, barColor) } },
                // The sheet paints the bar's container around itself (ContentSheet), as the conversation's does.
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { innerPadding ->
                ConversationSheet(innerPadding, Modifier.consumeWindowInsets(innerPadding)) { padding ->
                    val states = pinnedStates(state.content, onEvent)
                    PinnedPageList(state, items, listState, padding, onEvent, transfers, states, resources)
                }
            }
        }
        if (lifted != null) {
            LiftedMessageMenu(actions, lifted, lift, onMenuEvent) { privacy ->
                LiftedBubble(lifted, transfers, state.playback, resources, privacy)
            }
        }
        PressedLinkMenu(lift, onMenuEvent)
        TappedLinkDialog(lift, onMenuEvent)
    }
    if (lifted == null) actions?.let { MessageActionsBottomSheet(it, onMenuEvent) }
}

/**
 * The conversation's compact top bar with the page's title and count, its back and "More options" buttons
 * ([TonalBarButton], [MoreMenu]), or the conversation's search bar cross-fading in its place ([SearchTopBarSlot]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinnedTopBar(
    state: PinnedPageUiState,
    query: TextFieldState,
    onEvent: (PinnedPageEvent) -> Unit,
    onBack: () -> Unit,
    barColor: Color,
) {
    val height = titleHeight(ChatHeaderStyle.Compact)
    SearchTopBarSlot(
        searching = state.searching,
        query = query,
        height = height,
        onClose = {
            query.edit { replace(0, length, "") }
            onEvent(PinnedPageEvent.CloseSearch)
        },
    ) {
        TopAppBar(
            title = { PinnedTitle(state.total) },
            navigationIcon = { TonalBarButton(R.string.pinned_back, UiR.drawable.ic_arrow_back, onBack) },
            actions = { PinnedMoreMenu(canUnpinAll = state.canUnpin && state.total > 0, onEvent) },
            expandedHeight = height,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = barColor, scrolledContainerColor = barColor),
            // As the conversation's: back and More's 40 dp containers on the window margin (docs/DESIGN_SYSTEM.md §7).
            contentPadding = PaddingValues(horizontal = MaterialTheme.spacing.small),
        )
    }
}

/** "Pinned messages" over "23 messages", Telegram's count, as the conversation's name over its status; one heading. */
@Composable
private fun PinnedTitle(total: Int) {
    Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
        Text(
            text = stringResource(R.string.pinned_page_title),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMediumEmphasized,
        )
        if (total > 0) {
            Text(
                text = pluralStringResource(R.plurals.pinned_page_count, total, total),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** The conversation's "More options" with "Search pinned messages" and, where the user may, "Unpin all" at the end. */
@Composable
private fun PinnedMoreMenu(
    canUnpinAll: Boolean,
    onEvent: (PinnedPageEvent) -> Unit,
) {
    val search =
        remember(onEvent) {
            listOf(BarAction(R.string.pinned_search, UiR.drawable.ic_search, { onEvent(PinnedPageEvent.OpenSearch) }))
        }
    val unpinAll =
        remember(canUnpinAll, onEvent) {
            listOfNotNull(
                BarAction(R.string.pinned_unpin_all, UiR.drawable.ic_keep_off, { onEvent(PinnedPageEvent.UnpinAll) })
                    .takeIf { canUnpinAll },
            )
        }
    MoreMenu(items = search, destructive = unpinAll)
}

/** The list's loading, empty or error state in the place of the pins; null while there are pins. */
private fun pinnedStates(
    content: PinnedPageContent,
    onEvent: (PinnedPageEvent) -> Unit,
): (LazyListScope.() -> Unit)? =
    when (content) {
        is PinnedPageContent.Content -> {
            null
        }

        else -> {
            { item(key = "state", contentType = "state") { PinnedState(content, onEvent) } }
        }
    }

/** Loading after a moment, the empty states, or the error with "Try again", in the rest of the viewport. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LazyItemScope.PinnedState(
    content: PinnedPageContent,
    onEvent: (PinnedPageEvent) -> Unit,
) {
    val modifier = Modifier.fillMaxWidth().fillParentMaxHeight(STATE_HEIGHT)
    when (content) {
        PinnedPageContent.Loading -> {
            Box(modifier, contentAlignment = Alignment.Center) { DelayedLoadingIndicator() }
        }

        is PinnedPageContent.Empty -> {
            val filtered = content.filtered
            EmptyState(
                scene = Illustrations.s03,
                title = stringResource(if (filtered) R.string.pinned_none_found_title else R.string.pinned_empty_title),
                body = stringResource(if (filtered) R.string.pinned_none_found_body else R.string.pinned_empty_body),
                modifier = modifier,
            )
        }

        is PinnedPageContent.Error -> {
            EmptyState(
                scene = Illustrations.s06,
                title = stringResource(R.string.pinned_error_title),
                body = errorText(content.error),
                modifier = modifier,
                action = {
                    Button(onClick = { onEvent(PinnedPageEvent.Retry) }, shapes = ButtonDefaults.shapes()) {
                        Text(
                            stringResource(R.string.scheduled_retry),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                },
            )
        }

        is PinnedPageContent.Content -> {}
    }
}

/** The share of the viewport the states take. */
private const val STATE_HEIGHT = 1f

@PingogramPreviews
@Composable
private fun PinnedMessagesScreenPreview(
    @PreviewParameter(PinnedPagePreviewStates::class) state: PinnedPageUiState,
) {
    PingogramPreview { PinnedMessagesScreen(state = state, onEvent = {}, onBack = {}) }
}
