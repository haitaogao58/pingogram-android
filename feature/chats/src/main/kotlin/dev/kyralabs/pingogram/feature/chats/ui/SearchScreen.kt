package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.ChipShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialHorizontalDivider as HorizontalDivider
import androidx.compose.material3.Icon
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialLinearWavyProgressIndicator as LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SearchBarColors
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SelectableChipColors
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSnackbarHost as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.EmptyState
import dev.kyralabs.pingogram.core.ui.component.LoadingIndicatorDelay
import dev.kyralabs.pingogram.core.ui.illustration.Illustrations
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.preview.PingogramVariantPreviews
import dev.kyralabs.pingogram.core.ui.text.bidiIsolated
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.LocalNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.SearchPreviewData
import dev.kyralabs.pingogram.feature.chats.ui.preview.SearchPreviewStates
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Global search (`REQUIREMENTS.md` FR-L6; `docs/DESIGN_SYSTEM.md` §6, "Global search"): the expanded search bar, its
 * field at the top, the tabs under it, and the results below. Full screen on compact and medium windows, a
 * destination pushed above the tabs; docked in the Chats tab's list pane on expanded ones (`SearchPane`).
 *
 * - **Search bar**: Material 3 Expressive's expanded search bar, from its parts: the search bar's
 *   [SearchBarDefaults.InputField] (on [textFieldState], with an expanded search bar state), with a back arrow that
 *   leaves ([onBack]) and a clear button while there is text, over the search bar's container color and divider.
 *   material3 1.5's `ExpandedFullScreenSearchBar` shows them in a dialog window that expands from a collapsed
 *   `SearchBar`: as a navigation destination, that window would stay above the conversation a result pushes until
 *   search left the composition, and would sit outside Navigation's predictive back. Every edit of the field goes to
 *   [SearchEvent.QueryChanged]; the keyboard closes on the search action and once the results are scrolled.
 * - **Tabs** ([SearchTabRow]) under the field, one [SearchFilter] each, over a `HorizontalPager` of their pages: the
 *   page settled on sends [SearchEvent.FilterChanged], and only its page shows the results; the others are empty
 *   until they settle, as only the tab in view searches.
 * - **Progress**: while anything searches ([SearchContent.isSearching]), one `LinearWavyProgressIndicator` over the
 *   divider below the tabs, after [LoadingIndicatorDelay] so that fast answers never flash it, fading in on the
 *   default effects spring. It overlaps the divider rather than taking space, so the list never moves for it.
 * - **Results** ([SearchResultsList]): the suggestions, or the sections of the query's results; an empty state before
 *   anything was ever searched or opened ([SearchContent.Suggestions.isEmpty]), and when the query (or, without one,
 *   the Contacts, Media or Links tab) found nothing.
 * - **Screen readers** hear the number of results once every section has searched (the divider's polite live region).
 * - **Layout**: edge to edge, the list ending above the keyboard; on wide windows the field and the list keep a
 *   comfortable width ([sizes][dev.kyralabs.pingogram.core.ui.theme.PingogramSizes.contentMaxWidth]), centred, and
 *   the tabs run across the header from where the field starts.
 *
 * Stateless: [SearchRoute] hoists the view model and the field's state, and focuses the field on entry through
 * [focusRequester].
 */
@Composable
internal fun SearchScreen(
    state: SearchUiState,
    textFieldState: TextFieldState,
    onEvent: (SearchEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    listState: LazyListState = rememberLazyListState(),
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { currentOnEvent(SearchEvent.QueryChanged(it)) }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.filter { it }.collect { keyboard?.hide() }
    }
    val pagerState = rememberPagerState(initialPage = state.filter.ordinal) { SearchFilter.entries.size }
    LaunchedEffect(pagerState) {
        // The page settled on searches; a page only passed through on the way does not.
        snapshotFlow { pagerState.settledPage }
            .drop(1)
            .collect { page -> currentOnEvent(SearchEvent.FilterChanged(SearchFilter.entries[page])) }
    }
    LaunchedEffect(state.filter) {
        // A tab restored after process death arrives after the first frame; a swipe in progress wins.
        if (pagerState.settledPage != state.filter.ordinal && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(state.filter.ordinal)
        }
    }
    // While the page folds away, the IME inset is frozen where it stood: the keyboard
    // hiding on its own clock would relayout the results and drift the band's centre.
    val exiting =
        LocalNavAnimatedVisibilityScope.current?.transition?.targetState == EnterExitState.PostExit
    val exitingNow by rememberUpdatedState(exiting)
    val density = LocalDensity.current
    var frozenImeBottom by remember { mutableIntStateOf(0) }
    val ime = WindowInsets.ime
    LaunchedEffect(density, ime) {
        snapshotFlow { ime.getBottom(density) }.collect { bottom ->
            if (!exitingNow) frozenImeBottom = bottom
        }
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            // Opaque: the results scroll under the top bar, which the Scaffold places above them. A surfaceContainerLow
            // block with extraLarge bottom corners over the results' surfaceContainer (`docs/DESIGN_SYSTEM.md` §13.4).
            val headerShape = MaterialTheme.shapes.extraLarge.copy(topStart = ZeroCornerSize, topEnd = ZeroCornerSize)
            val headerColor = MaterialTheme.colorScheme.surfaceContainerLow
            Column(Modifier.headerBackground(headerColor, headerShape, MaterialTheme.spacing.small)) {
                SearchHeader(
                    textFieldState = textFieldState,
                    pagerState = pagerState,
                    focusRequester = focusRequester,
                    onBack = onBack,
                    onEvent = onEvent,
                )
                ResultCountDivider(state.content, Color.Transparent)
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets =
            ScaffoldDefaults.contentWindowInsets.union(
                if (exiting) WindowInsets(bottom = frozenImeBottom) else WindowInsets.ime,
            ),
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            key = { SearchFilter.entries[it] },
        ) { page ->
            // Only the tab whose search is shown has content; a neighbour swiped into view searches once it settles.
            if (page == state.filter.ordinal) {
                SearchBody(state.content, onEvent, listState, innerPadding)
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * The search field, then the tabs over [pagerState]'s pages, at most
 * [contentMaxWidth][dev.kyralabs.pingogram.core.ui.theme.PingogramSizes.contentMaxWidth] wide and below the status bar.
 */
@Composable
private fun SearchHeader(
    textFieldState: TextFieldState,
    pagerState: PagerState,
    focusRequester: FocusRequester,
    onBack: () -> Unit,
    onEvent: (SearchEvent) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    SearchBarDefaults.fullScreenWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val width =
            Modifier
                .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                .fillMaxWidth()
        // The pill keeps the block's margin around it (§13.4).
        SearchField(
            textFieldState = textFieldState,
            colors = searchBarColors(),
            onBack = onBack,
            onClear = {
                textFieldState.clearText()
                onEvent(SearchEvent.ClearQuery)
            },
            modifier = width.padding(horizontal = MaterialTheme.spacing.medium).focusRequester(focusRequester),
        )
        SearchTabRow(pagerState, Modifier.fillMaxWidth())
    }
}

/**
 * The search bar's input field: the back arrow, the query with its placeholder, and the clear button while there is
 * text.
 */
@Composable
private fun SearchField(
    textFieldState: TextFieldState,
    colors: SearchBarColors,
    onBack: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier,
) {
    // Always expanded: the field is the expanded search bar's, full screen from the start.
    val searchBarState = rememberSearchBarState(initialValue = SearchBarValue.Expanded)
    val keyboard = LocalSoftwareKeyboardController.current
    val hasText = textFieldState.text.isNotEmpty()
    // Liquid glass (stage 2): the search field is a glass capsule refracting the results.
    Box(
        modifier =
            modifier.chatsGlass(
                shape = SearchBarDefaults.inputFieldShape,
                tint = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.62f),
            ),
    ) {
    SearchBarDefaults.InputField(
        textFieldState = textFieldState,
        searchBarState = searchBarState,
        onSearch = { keyboard?.hide() },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.search_placeholder)) },
        leadingIcon = {
            ChatsGlassIconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.search_back),
                )
            }
        },
        trailingIcon =
            if (hasText) {
                {
                    ChatsGlassIconButton(onClick = onClear) {
                        Icon(
                            painter = painterResource(UiR.drawable.ic_close),
                            contentDescription = stringResource(R.string.search_clear),
                        )
                    }
                }
            } else {
                null
            },
        colors = colors.inputFieldColors,
    )
    }
}

/**
 * The search bar's divider below the tabs, with the progress indicator over it while anything searches
 * ([SearchProgress]). It tells screen readers how many results the query found once every section has searched, in
 * a polite live region: a node on screen, as live regions must be, and named only then.
 */
@Composable
private fun ResultCountDivider(
    content: SearchContent,
    color: Color,
) {
    val resources = LocalResources.current
    val count = (content as? SearchContent.Results)?.resultCount
    val announcement =
        when (count) {
            null -> null
            0 -> resources.getString(R.string.search_a11y_no_results)
            else -> resources.getQuantityString(R.plurals.search_a11y_results, count, count)
        }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    if (announcement != null) contentDescription = announcement
                },
        contentAlignment = Alignment.Center,
    ) {
        HorizontalDivider(color = color)
        SearchProgress(content.isSearching)
    }
}

/**
 * Search's one progress indicator (`docs/DESIGN_SYSTEM.md` §5, §6): a `LinearWavyProgressIndicator` once [searching]
 * has lasted [LoadingIndicatorDelay], fading in on the default effects spring and out on the fast one (read in the draw
 * phase), named for screen readers while it searches. It takes no height of its own ([overlapping]): it sits across
 * the divider.
 */
@Composable
private fun SearchProgress(searching: Boolean) {
    var shown by remember { mutableStateOf(false) }
    val alpha = remember { Animatable(0f) }
    val motionScheme = MaterialTheme.motionScheme
    LaunchedEffect(searching) {
        if (searching) {
            delay(LoadingIndicatorDelay)
            shown = true
            alpha.animateTo(1f, motionScheme.defaultEffectsSpec())
        } else if (shown) {
            // It fades out on the fast effects spring rather than leaving at once (M-024).
            alpha.animateTo(0f, motionScheme.fastEffectsSpec())
            shown = false
        }
    }
    if (!shown) return
    val description = stringResource(R.string.search_searching)
    LinearWavyProgressIndicator(
        modifier =
            Modifier
                .fillMaxWidth()
                .overlapping()
                .graphicsLayer { this.alpha = alpha.value }
                .semantics { if (searching) contentDescription = description },
    )
}

/** Lays this content out with no height of its own, centred on where it is placed, so it overlaps what is around it. */
private fun Modifier.overlapping(): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        layout(placeable.width, 0) { placeable.place(0, -placeable.height / 2) }
    }

/** The list, or an empty state: the hint before anything was searched, and a query that found nothing. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchBody(
    content: SearchContent,
    onEvent: (SearchEvent) -> Unit,
    listState: LazyListState,
    innerPadding: PaddingValues,
) {
    val bodyModifier =
        Modifier
            .fillMaxSize()
            .consumeWindowInsets(innerPadding)
    when {
        content is SearchContent.Suggestions && content.isEmpty -> {
            EmptyState(
                scene = Illustrations.s03,
                title = stringResource(R.string.search_hint_title),
                body = stringResource(R.string.search_hint_body),
                modifier = bodyModifier.padding(innerPadding),
            )
        }

        content is SearchContent.Results && content.isEmpty -> {
            val (title, body) =
                when {
                    content.query.isNotEmpty() -> {
                        stringResource(R.string.search_no_results_title, content.query.bidiIsolated()).bidiIsolated() to
                            stringResource(R.string.search_no_results_body)
                    }

                    else -> {
                        emptyTab(content.filter)
                    }
                }
            EmptyState(
                scene = Illustrations.s03,
                title = title,
                body = body,
                modifier = bodyModifier.padding(innerPadding),
            )
        }

        else -> {
            SearchResultsList(
                content = content,
                onEvent = onEvent,
                listState = listState,
                contentPadding = innerPadding,
                modifier = bodyModifier,
            )
        }
    }
}

/** What a tab without a query says when it finds nothing: its title and body. */
@Composable
@ReadOnlyComposable
private fun emptyTab(filter: SearchFilter): Pair<String, String> {
    val (title, body) =
        when (filter) {
            SearchFilter.Channels -> {
                R.string.search_no_channels_title to R.string.search_no_channels_body
            }

            SearchFilter.Apps -> {
                R.string.search_no_apps_title to R.string.search_no_apps_body
            }

            SearchFilter.Contacts -> {
                R.string.search_no_contacts_title to R.string.search_no_contacts_body
            }

            SearchFilter.Links -> {
                R.string.search_no_links_title to R.string.search_no_links_body
            }

            // Chats and Posts search nothing without a query: the suggestions show instead.
            SearchFilter.Media, SearchFilter.Chats, SearchFilter.Posts -> {
                R.string.search_no_media_title to R.string.search_no_media_body
            }
        }
    return stringResource(title) to stringResource(body)
}

@PingogramPreviews
@PingogramVariantPreviews
@Composable
private fun SearchScreenPreview(
    @PreviewParameter(SearchPreviewStates::class) state: SearchUiState,
) {
    PingogramPreview {
        SearchScreen(
            state = state,
            textFieldState = remember { TextFieldState(SearchPreviewData.queryOf(state)) },
            onEvent = {},
            onBack = {},
        )
    }
}
